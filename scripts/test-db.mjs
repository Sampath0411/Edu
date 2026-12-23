// Runs every SQL migration and a role-by-role behaviour suite against an
// in-process Postgres (PGlite). Supabase's hosted stack adds GoTrue/PostgREST,
// but RLS, formulas, RPCs, triggers and the auth hook are real Postgres here.

import { PGlite } from '@electric-sql/pglite';
import { readFile, readdir } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import assert from 'node:assert/strict';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const db = new PGlite();
let checks = 0;

function ok(name, condition, detail = '') {
  checks += 1;
  if (!condition) {
    console.error(`FAIL  ${name}${detail ? ` — ${detail}` : ''}`);
    throw new Error(`Check failed: ${name}`);
  }
  console.log(`ok    ${name}`);
}

async function q(sql, params = []) {
  const result = await db.query(sql, params);
  return result.rows;
}

async function one(sql, params = []) {
  const rows = await q(sql, params);
  return rows[0];
}

async function deny(sql, params, pattern, label) {
  let failed = false;
  let message = '';
  try {
    await q(sql, params);
  } catch (error) {
    failed = true;
    message = String(error?.message ?? error);
  }
  ok(label, failed && pattern.test(message), message || 'query unexpectedly succeeded');
}

const recentAmr = () => [{ method: 'password', timestamp: Math.floor(Date.now() / 1000) }];
const sessionForUser = (userId) => `9${userId.slice(1)}`;

async function become(role, userId = null) {
  await db.exec('reset role;');
  if (role === 'authenticated' && userId) {
    const sessionId = sessionForUser(userId);
    await q(
      `insert into private.active_sessions (profile_id, session_id, claimed_at, last_seen_at)
       values ($1, $2, now(), now())
       on conflict (profile_id) do update
       set session_id = excluded.session_id, claimed_at = now(), last_seen_at = now()`,
      [userId, sessionId],
    );
    await db.exec(`set role ${role};`);
    await q(`select set_config('request.jwt.claim.sub', $1, false), set_config('request.jwt.claims', $2, false)`, [
      userId,
      JSON.stringify({ sub: userId, session_id: sessionId, amr: recentAmr() }),
    ]);
    return;
  }
  await db.exec(`set role ${role};`);
  await q(`select set_config('request.jwt.claim.sub', $1, false), set_config('request.jwt.claims', '', false)`, [
    userId ?? '',
  ]);
}

async function becomeSession(userId, sessionId, { stale = false } = {}) {
  await db.exec('reset role; set role authenticated;');
  const claims = { sub: userId, session_id: sessionId };
  claims.amr = stale
    ? [{ method: 'password', timestamp: Math.floor(Date.now() / 1000) - 3600 }]
    : recentAmr();
  await q(`select set_config('request.jwt.claim.sub', $1, false), set_config('request.jwt.claims', $2, false)`, [
    userId,
    JSON.stringify(claims),
  ]);
}

async function asPostgres() {
  await db.exec('reset role;');
  await q(`select set_config('request.jwt.claim.sub', '', false), set_config('request.jwt.claims', '', false)`);
}

async function rpc(fn, params = []) {
  const args = params.map((_, index) => `$${index + 1}`).join(', ');
  const rows = await q(`select public.${fn}(${args}) as result`, params);
  return rows[0]?.result;
}

const ID = {
  sectionA: '10000000-0000-4000-8000-000000000001',
  sectionB: '10000000-0000-4000-8000-000000000002',
  admin: '20000000-0000-4000-8000-000000000001',
  crA: '20000000-0000-4000-8000-000000000002',
  lrA: '20000000-0000-4000-8000-000000000003',
  crB: '20000000-0000-4000-8000-000000000004',
  s1: '20000000-0000-4000-8000-000000000011',
  s2: '20000000-0000-4000-8000-000000000012',
  s3: '20000000-0000-4000-8000-000000000013',
  subA1: '30000000-0000-4000-8000-000000000001',
  subA2: '30000000-0000-4000-8000-000000000002',
  subB1: '30000000-0000-4000-8000-000000000003',
  sBatch: '20000000-0000-4000-8000-000000000014',
};

try {
  // --- Minimal Supabase scaffolding -----------------------------------------
  await db.exec(`
    create schema auth;
    create table auth.users (id uuid primary key, email text);
    create role anon nologin;
    create role authenticated nologin;
    create role service_role nologin bypassrls;

    create or replace function auth.uid() returns uuid
    language sql stable as $$
      select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid
    $$;

    grant usage on schema auth to anon, authenticated, service_role;
    grant execute on function auth.uid() to anon, authenticated, service_role;
  `);

  // --- Migrations ------------------------------------------------------------
  const dir = path.join(root, 'supabase', 'migrations');
  const files = (await readdir(dir)).filter((f) => f.endsWith('.sql')).sort();
  for (const file of files) {
    const sql = await readFile(path.join(dir, file), 'utf8');
    try {
      await db.exec(sql);
    } catch (error) {
      console.error(`Migration failed: ${file}\n${error.message}`);
      throw error;
    }
  }
  console.log(`Applied ${files.length} migrations`);

  // --- Formula helpers -------------------------------------------------------
  const formulaCases = [
    // attended, total, threshold, canSkip, mustAttend
    [0, 0, 75, 0, 0],
    [10, 13, 75, 0, 0],
    [13, 13, 75, 4, 0],
    [8, 13, 75, 0, 7],
    [0, 10, 75, 0, 30],
    [3, 4, 75, 0, 0],
    [2, 4, 80, 0, 6],
    [10, 10, 100, 0, 0],
    [9, 10, 100, 0, 1],
    [0, 1, 75, 0, 3],
    [7, 10, 75, 0, 2],
    [1, 2, 65, 0, 1],
    [100, 100, 75, 33, 0],
  ];
  for (const [attended, total, threshold, skip, must] of formulaCases) {
    const row = await one(
      `select private.can_skip($1,$2,$3) as skip, private.must_attend($1,$2,$3) as must`,
      [attended, total, threshold],
    );
    ok(`formula ${attended}/${total} @${threshold}%`, row.skip === skip && row.must === must, `got skip=${row.skip} must=${row.must}`);
  }
  const riskRows = {
    '0/0': 'neutral',
    '3/4': 'warning',
    '79/100': 'warning',
    '80/100': 'safe',
    '4/5': 'safe',
    '74/100': 'danger',
  };
  for (const [label, expected] of Object.entries(riskRows)) {
    const [attended, total] = label.split('/').map(Number);
    const row = await one(`select private.risk_for($1,$2) as state`, [attended, total]);
    ok(`risk ${label} → ${expected}`, row.state === expected, `got ${row.state}`);
  }

  // --- Fixtures --------------------------------------------------------------
  await asPostgres();
  await db.exec(`
    select set_config('app.risk_managed', 'on', false);
    select set_config('app.audit_reason', 'Seed fixture', false);
    select set_config('app.enrollment_start', (current_date - 30)::text, false);
  `);

  await q(`insert into auth.users (id, email) values
    ($1,'admin@x'),($2,'cr@x'),($3,'lr@x'),($4,'crb@x'),($5,'s1@x'),($6,'s2@x'),($7,'s3@x')`,
    [ID.admin, ID.crA, ID.lrA, ID.crB, ID.s1, ID.s2, ID.s3]);
  await q(`insert into public.sections (id, name, year, department) values
    ($1,'CSE-A',3,'Computer Science'),($2,'CSE-B',3,'Computer Science')`, [ID.sectionA, ID.sectionB]);
  await q(`insert into public.profiles (id, reg_no, full_name, role, section_id, must_change_password) values
    ($1,'ADMIN','Admin Person','admin',null,false),
    ($2,'CRA','Rep A','cr',$8,false),
    ($3,'LRA','Lady Rep A','lr',$8,false),
    ($4,'CRB','Rep B','cr',$9,false),
    ($5,'S001','Student One','student',$8,false),
    ($6,'S002','Student Two','student',$8,false),
    ($7,'S003','Student Three','student',$9,false)`,
    [ID.admin, ID.crA, ID.lrA, ID.crB, ID.s1, ID.s2, ID.s3, ID.sectionA, ID.sectionB]);
  await q(`insert into public.section_reps (section_id, profile_id, rep_type) values
    ($1,$2,'CR'),($1,$3,'LR'),($4,$5,'CR')`, [ID.sectionA, ID.crA, ID.lrA, ID.sectionB, ID.crB]);
  await q(`insert into public.subjects (id, section_id, name, code, faculty_name) values
    ($1,$4,'Data Structures','CS201','Dr. Rao'),
    ($2,$4,'Database Systems','CS202','Dr. Iyer'),
    ($3,$5,'Operating Systems','CS203','Dr. Khan')`, [ID.subA1, ID.subA2, ID.subB1, ID.sectionA, ID.sectionB]);

  await db.exec(`select set_config('app.risk_managed', 'off', false); select set_config('app.audit_reason', '', false);`);

  // --- RLS: student isolation ------------------------------------------------
  await become('authenticated', ID.s1);
  let rows = await q(`select id from public.profiles`);
  ok('student sees only own profile', rows.length === 1 && rows[0].id === ID.s1, JSON.stringify(rows));
  rows = await q(`select id from public.sections`);
  ok('student can read section directory', rows.length === 2);
  rows = await q(`select id from public.subjects`);
  ok('student sees only own-section subjects', rows.length === 2 && rows.every((r) => r.id !== ID.subB1));
  rows = await q(`select id from public.attendance_records where student_id <> $1`, [ID.s1]);
  ok('student sees no foreign attendance rows', rows.length === 0);
  await deny(`insert into public.attendance_records (session_id, student_id, status) values (gen_random_uuid(), $1, 'present')`, [ID.s1], /permission denied|row-level security/i, 'student cannot write attendance directly');
  const mine0 = await rpc('get_my_attendance');
  ok('zero held classes → zero counts', mine0.overall.total === 0 && mine0.overall.attended === 0 && mine0.subjects.length === 2, JSON.stringify(mine0.overall));

  // --- RLS: rep scope --------------------------------------------------------
  await become('authenticated', ID.crA);
  rows = await q(`select id from public.profiles order by reg_no`);
  ok('CR A sees self, LR and own students only', rows.map((r) => r.id).sort().join() === [ID.s1, ID.s2, ID.crA, ID.lrA].sort().join(), JSON.stringify(rows.map((r) => r.id)));
  await deny(`select public.save_attendance_batch($1, '{}'::jsonb, '[]'::jsonb)`, [ID.sectionB], /own section/i, 'CR A cannot mark section B');

  // --- Marking flow for S1 and S2 -------------------------------------------
  const dates = ['2026-12-01', '2026-12-02', '2026-12-03', '2026-12-04', '2026-12-07', '2026-12-08', '2026-12-09'];
  const sessionId = (p) => `40000000-0000-4000-8000-00000000000${p}`;
  const sessionPayload = (period, date, subject = ID.subA1) => ({
    subject_id: subject,
    date,
    period_no: period,
    start_time: '09:00',
    end_time: '10:00',
    room: 'LH-1',
    is_substitute: false,
  });
  async function mark(period, date, s1Status, s2Status = 'present') {
    return rpc('save_attendance_batch', [
      ID.sectionA,
      JSON.stringify(sessionPayload(period, date)),
      JSON.stringify([
        { student_id: ID.s1, status: s1Status },
        { student_id: ID.s2, status: s2Status },
      ]),
      null,
    ]);
  }
  async function myAtt() {
    await become('authenticated', ID.s1);
    const att = await rpc('get_my_attendance');
    await become('authenticated', ID.crA);
    return att;
  }
  async function notes() {
    await become('authenticated', ID.s1);
    const rows = await q(`select type, title, body, data from public.notifications where profile_id = $1 order by created_at, id`, [ID.s1]);
    await become('authenticated', ID.crA);
    return rows;
  }

  await mark(1, dates[0], 'present');
  await mark(2, dates[0], 'present');
  await mark(3, dates[0], 'present');
  let att = await myAtt();
  ok('3 present → 100% counts', att.overall.total === 3 && att.overall.attended === 3);
  ok('no notification while safe', (await notes()).length === 0);

  const fourth = await mark(1, dates[1], 'absent');
  att = await myAtt();
  ok('3/4 = 75% counts', att.overall.total === 4 && att.overall.attended === 3);
  let n = await notes();
  ok('crossing below 80% sends one warning', n.length === 1 && n[0].type === 'attendance_warning', JSON.stringify(n));

  await mark(2, dates[1], 'absent');
  att = await myAtt();
  n = await notes();
  ok('crossing below 75% sends one danger', n.length === 2 && n[1].type === 'attendance_danger' && n[1].title === 'Attendance below 75%', JSON.stringify(n));

  await mark(3, dates[1], 'absent');
  n = await notes();
  ok('staying in danger does not spam', n.length === 2, `got ${n.length}`);

  // Cancel one absent class: 3/5 = 60%, still danger, no new notification.
  const cancelled = await rpc('set_session_state', [
    ID.sectionA,
    JSON.stringify(sessionPayload(3, dates[1])),
    'cancelled',
    'Faculty on leave',
  ]);
  att = await myAtt();
  n = await notes();
  ok('cancelling a class recomputes totals', att.overall.total === 5 && att.overall.attended === 3, JSON.stringify(att.overall));
  ok('cancelling does not notify while still danger', n.length === 2);

  // Restore the class, then recover to 80% by editing an absent record.
  await rpc('set_session_state', [ID.sectionA, JSON.stringify(sessionPayload(3, dates[1])), 'held', 'Class was held after all']);
  att = await myAtt();
  ok('restoring a held class brings records back', att.overall.total === 6 && att.overall.attended === 3);
  const realRec = await one(`select ar.id from public.attendance_records ar join public.class_sessions cs on cs.id=ar.session_id where ar.student_id=$1 and cs.date=$2 and cs.period_no=3`, [ID.s1, dates[1]]);
  await deny(`select public.update_attendance_record($1,'present','')`, [realRec.id], /reason/i, 'empty edit reason is rejected');
  await deny(`select public.update_attendance_record($1,'present','x')`, [realRec.id], /reason/i, 'too-short edit reason is rejected');
  await rpc('update_attendance_record', [realRec.id, 'present', 'Marked present by mistake']);
  att = await myAtt();
  ok('editing 3/6 → 4/6 = 66.7%', att.overall.attended === 4 && att.overall.total === 6);
  let audit = await q(`select old_status, new_status, reason, changed_by from public.attendance_audit_log where record_id=$1 order by id`, [realRec.id]);
  ok('edit is audit logged with actor and reason', audit.length === 2 && audit[1].old_status === 'absent' && audit[1].new_status === 'present' && audit[1].reason === 'Marked present by mistake' && audit[1].changed_by === ID.crA, JSON.stringify(audit));

  // Edit both remaining absences to present → 6/6 safe (silent recovery).
  const absents = await q(`select ar.id from public.attendance_records ar join public.class_sessions cs on cs.id=ar.session_id where ar.student_id=$1 and cs.date=$2 and ar.status='absent'`, [ID.s1, dates[1]]);
  for (const row of absents) await rpc('update_attendance_record', [row.id, 'present', 'Correction']);
  att = await myAtt();
  n = await notes();
  ok('recovery to 100% is silent', att.overall.attended === 6 && n.length === 2, `notes=${n.length}`);

  // Drop again: 6/7 is still safe, 6/8 = 75% warns, 6/9 = 66.7% notifies danger.
  await mark(1, dates[2], 'absent');
  n = await notes();
  ok('a small drop while safe sends nothing', n.length === 2, `notes=${n.length}`);
  await mark(2, dates[2], 'absent');
  n = await notes();
  ok('fresh drop after recovery warns again', n.length === 3 && n[2].type === 'attendance_warning', `notes=${n.length}`);
  await mark(3, dates[2], 'absent');
  n = await notes();
  ok('fresh drop after recovery notifies danger again', n.length === 4 && n[3].type === 'attendance_danger', `notes=${n.length}`);

  // Same batch twice is idempotent: no new audit rows, no extra notifications.
  const auditBefore = await one(`select count(*)::int as c from public.attendance_audit_log`);
  await mark(3, dates[2], 'absent');
  const auditAfter = await one(`select count(*)::int as c from public.attendance_audit_log`);
  ok('replaying the same batch creates no duplicate audit rows', auditBefore.c === auditAfter.c, `${auditBefore.c} vs ${auditAfter.c}`);
  ok('replaying the same batch creates no extra notification', (await notes()).length === 4);

  // Last-write-wins by LR also logs.
  await become('authenticated', ID.lrA);
  const p2rec = await one(`select ar.id from public.attendance_records ar join public.class_sessions cs on cs.id=ar.session_id where ar.student_id=$1 and cs.date=$2 and cs.period_no=2`, [ID.s1, dates[1]]);
  await rpc('update_attendance_record', [p2rec.id, 'od', 'OD duty']);
  audit = await q(`select old_status, new_status, changed_by, reason from public.attendance_audit_log where record_id=$1 order by id`, [p2rec.id]);
  ok('LR edits are logged with the LR as actor', audit.at(-1).changed_by === ID.lrA && audit.at(-1).new_status === 'od');
  await become('authenticated', ID.crA);

  // --- Disputes --------------------------------------------------------------
  await become('authenticated', ID.s1);
  const absentRec = await one(`select ar.id from public.attendance_records ar join public.class_sessions cs on cs.id=ar.session_id where ar.student_id=$1 and cs.date=$2 and cs.period_no=1`, [ID.s1, dates[2]]);
  const dispute = await rpc('submit_dispute', [absentRec.id, 'I was present, sir had marked me absent by mistake.']);
  ok('student can dispute own absent record', dispute.status === 'pending');
  await deny(`select public.submit_dispute($1,'Another duplicate dispute')`, [absentRec.id], /already open/i, 'duplicate pending dispute is blocked');
  const s2Rec = await one(`select ar.id from public.attendance_records ar join public.class_sessions cs on cs.id=ar.session_id where cs.date=$1 and cs.period_no=1`, [dates[2]]).catch(() => null);
  await become('authenticated', ID.s2);
  await deny(`select public.submit_dispute($1,'Trying to dispute someone else''s record')`, [absentRec.id], /not yours/i, 'student cannot dispute another student’s record');
  rows = await q(`select id from public.disputes`);
  ok('other student sees no disputes', rows.length === 0);
  await become('authenticated', ID.crA);
  rows = await q(`select id from public.disputes`);
  ok('CR A sees own-section disputes', rows.length === 1);
  await become('authenticated', ID.crB);
  await deny(`select public.resolve_dispute($1, true)`, [dispute.dispute_id], /own section/i, 'CR B cannot resolve section A dispute');
  await become('authenticated', ID.crA);
  const resolved = await rpc('resolve_dispute', [dispute.dispute_id, true]);
  ok('CR approves dispute', resolved.status === 'approved');
  att = await myAtt();
  ok('approved dispute flips the record to present', att.overall.attended === 7 && att.overall.total === 9, JSON.stringify(att.overall));
  const lastNote = (await notes()).at(-1);
  ok('dispute outcome notifies the student', lastNote.type === 'dispute_approved');
  const recAfter = await one(`select status from public.attendance_records where id=$1`, [absentRec.id]);
  ok('record is present after approval', recAfter.status === 'present');
  audit = await q(`select old_status, new_status, reason from public.attendance_audit_log where record_id=$1 order by id desc limit 1`, [absentRec.id]);
  ok('dispute approval is audit logged', audit[0].reason === 'Dispute approved' && audit[0].new_status === 'present');

  // --- Reports / overview ----------------------------------------------------
  await become('authenticated', ID.crA);
  const overview = await rpc('get_section_overview', [ID.sectionA]);
  ok('overview lists section students and representatives with counts', overview.students.length === 4 && overview.students.find((s) => s.reg_no === 'S001').total === 9 && overview.students.some((s) => s.reg_no === 'CRA') && overview.students.some((s) => s.reg_no === 'LRA'));
  const report = await rpc('get_section_report', [ID.sectionA, dates[0], dates[2]]);
  ok('report has students, subjects and matrix', report.students.length === 4 && report.subjects.length === 2 && report.matrix.length === 8);
  const s1Report = report.students.find((s) => s.reg_no === 'S001');
  ok('report totals match', s1Report.total === 9 && s1Report.attended === 7, JSON.stringify(s1Report));
  await deny(`select public.get_section_report($1, '2026-12-01', '2026-12-02')`, [ID.sectionB], /own section/i, 'CR A cannot read section B report');

  // --- CR/LR attendance: representatives are students too --------------------
  const repSession = await rpc('save_attendance_batch', [
    ID.sectionA,
    JSON.stringify(sessionPayload(1, '2026-12-10')),
    JSON.stringify([
      { student_id: ID.crA, status: 'present' },
      { student_id: ID.lrA, status: 'present' },
      { student_id: ID.s1, status: 'present' },
      { student_id: ID.s2, status: 'present' },
    ]),
    null,
  ]);
  ok('CR marks their own attendance in the section batch', Boolean(repSession.session_id), JSON.stringify(repSession));
  await become('authenticated', ID.crA);
  const crAtt = await rpc('get_my_attendance');
  ok('CR has a personal attendance record', crAtt.overall.total === 10 && crAtt.overall.attended === 1, JSON.stringify(crAtt.overall));
  await become('authenticated', ID.lrA);
  const lrAtt = await rpc('get_my_attendance');
  ok('LR has a personal attendance record', lrAtt.overall.total === 10 && lrAtt.overall.attended === 1, JSON.stringify(lrAtt.overall));
  await asPostgres();
  const repRisk = await q(`select profile_id, state from public.attendance_risk_state where profile_id in ($1,$2) order by profile_id`, [ID.crA, ID.lrA]);
  ok('CR/LR risk states are tracked', repRisk.length === 2 && repRisk.every((r) => r.state === 'danger'), JSON.stringify(repRisk));
  const repNotes = await q(`select profile_id, type from public.notifications where profile_id in ($1,$2) and type = 'attendance_danger'`, [ID.crA, ID.lrA]);
  ok('CR/LR receive risk alerts like students', repNotes.length === 2, JSON.stringify(repNotes));
  await become('authenticated', ID.crA);
  const repOverview = await rpc('get_section_overview', [ID.sectionA]);
  const crRow = repOverview.students.find((s) => s.reg_no === 'CRA');
  const lrRow = repOverview.students.find((s) => s.reg_no === 'LRA');
  ok('overview includes CR/LR self attendance', crRow.total === 10 && crRow.attended === 1 && lrRow.total === 10 && lrRow.attended === 1, JSON.stringify({ crRow, lrRow }));
  const repReport = await rpc('get_section_report', [ID.sectionA, dates[0], '2026-12-10']);
  const crReport = repReport.students.find((s) => s.reg_no === 'CRA');
  ok('report includes CR/LR attendance', repReport.students.length === 4 && crReport.total === 10 && crReport.attended === 1, JSON.stringify(crReport));

  // --- Suspicious devices ----------------------------------------------------
  await asPostgres();
  const hash = 'a'.repeat(64);
  await q(`insert into public.trusted_devices (profile_id, visitor_hash) values ($1,$3),($2,$3)`, [ID.s1, ID.s2, hash]);
  await become('authenticated', ID.crA);
  const susA = await rpc('get_suspicious_activity', [30]);
  ok('CR A sees a shared device inside own section', susA.devices.length === 1 && susA.devices[0].accounts.length === 2 && susA.devices[0].total_accounts === 2, JSON.stringify(susA));
  ok('suspicious list exposes only a hash prefix', susA.devices[0].device_ref.length === 12 && !susA.devices[0].device_ref.includes(hash));
  await become('authenticated', ID.crB);
  const susB = await rpc('get_suspicious_activity', [30]);
  ok('CR B does not see section A accounts', susB.devices.length === 0, JSON.stringify(susB));
  await become('authenticated', ID.s1);
  await deny(`select public.get_suspicious_activity(30)`, [], /representatives and admins/i, 'student cannot read suspicious activity');
  await become('authenticated', ID.admin);
  const susAdmin = await rpc('get_suspicious_activity', [30]);
  ok('admin sees cross-section shared devices', susAdmin.devices.length === 1 && susAdmin.devices[0].accounts.length === 2);

  // --- CR/LR self-service: timetable and notices -----------------------------
  await asPostgres();
  const foreignSlot = await one(
    `insert into public.timetable_slots (section_id, subject_id, day_of_week, period_no, start_time, end_time, room)
     values ($1, $2, 1, 1, '09:00', '10:00', 'LH-201') returning id`,
    [ID.sectionB, ID.subB1],
  );

  await become('authenticated', ID.crA);
  const newSubject = await rpc('rep_save_subject', [null, 'Software Engineering', 'CS299', 'Dr. Test']);
  ok('CR adds a subject to own section', newSubject.code === 'CS299' && newSubject.section_id === ID.sectionA, JSON.stringify(newSubject));
  const editedSubject = await rpc('rep_save_subject', [newSubject.id, 'Software Engineering II', 'CS299', null]);
  ok('CR edits a subject in own section', editedSubject.name === 'Software Engineering II' && editedSubject.faculty_name === null);
  await deny(`select public.rep_save_subject($1, 'Bad', 'bad code', null)`, [newSubject.id], /subject code/i, 'CR subject code is validated');
  await deny(`select public.rep_save_subject($1, 'Hijack', 'CS777', null)`, [ID.subB1], /not found in your section/i, 'CR cannot edit another section subject');

  const newSlot = await rpc('rep_save_timetable_slot', [null, newSubject.id, 6, 5, '14:00', '15:00', 'LH-303']);
  ok('CR adds a timetable period to own section', newSlot.period_no === 5 && newSlot.day_of_week === 6 && newSlot.room === 'LH-303', JSON.stringify(newSlot));
  await deny(`select public.rep_save_timetable_slot(null, $1, 6::smallint, 5::smallint, '15:00', '16:00', null)`, [newSubject.id], /already has a class/i, 'CR cannot double-book a period');
  await deny(`select public.rep_save_timetable_slot(null, $1, 6::smallint, 6::smallint, '16:00', '15:00', null)`, [newSubject.id], /end time must be after/i, 'CR slot end time must follow start time');
  await deny(`select public.rep_save_timetable_slot(null, $1, 6::smallint, 6::smallint, '14:00', '15:00', null)`, [ID.subB1], /active subject from your section/i, 'CR cannot schedule another section subject');
  await deny(`select public.rep_save_timetable_slot($1, $2, 1::smallint, 2::smallint, '10:00', '11:00', null)`, [foreignSlot.id, ID.subA1], /not found in your section/i, 'CR cannot edit another section slot');
  await deny(`select public.rep_delete_timetable_slot($1)`, [foreignSlot.id], /not found in your section/i, 'CR cannot delete another section slot');

  await become('authenticated', ID.lrA);
  const lrEdited = await rpc('rep_save_timetable_slot', [newSlot.slot_id, newSubject.id, 6, 5, '14:15', '15:15', 'LH-304']);
  ok('LR has equal rights to edit the section timetable', lrEdited.slot_id === newSlot.slot_id && lrEdited.room === 'LH-304');
  const lrSubject = await rpc('rep_save_subject', [newSubject.id, 'Software Engineering II', 'CS299', 'Prof. LR']);
  ok('LR has equal rights to edit section subjects', lrSubject.faculty_name === 'Prof. LR');

  await become('authenticated', ID.s1);
  await deny(`select public.rep_save_subject(null, 'Student Subject', 'CS888', null)`, [], /Only a CR or LR/i, 'student cannot add subjects');
  await deny(`select public.rep_send_notice('Hello', 'Student notice')`, [], /Only a CR or LR/i, 'student cannot send notices');

  await become('authenticated', ID.crA);
  const sent = await rpc('rep_send_notice', ['Class cancelled', 'Period 2 is cancelled tomorrow.']);
  ok('CR sends a notice to section students', sent.recipients === 2 && Boolean(sent.notice_id), JSON.stringify(sent));
  await deny(`select public.rep_send_notice('Hi', 'Too short title')`, [], /3-120/i, 'notice title length is validated');
  await asPostgres();
  const noticeRows = await q(`select profile_id, type, title, body, link, data from public.notifications where data ->> 'notice_id' = $1 order by profile_id`, [sent.notice_id]);
  ok('notice fans out only to current section students', noticeRows.length === 2 && noticeRows.some((r) => r.profile_id === ID.s1) && noticeRows.some((r) => r.profile_id === ID.s2) && noticeRows.every((r) => r.type === 'general' && r.link === '/notifications'), JSON.stringify(noticeRows));
  ok('notice body and metadata are stored', noticeRows[0].title === 'Class cancelled' && noticeRows[0].data.section_id === ID.sectionA);

  await become('authenticated', ID.crB);
  const otherNotices = await q(`select id from public.section_notices`);
  ok('CR B cannot see section A notices', otherNotices.length === 0, JSON.stringify(otherNotices));
  await deny(`select public.rep_delete_timetable_slot($1)`, [newSlot.slot_id], /not found in your section/i, 'CR B cannot delete section A slot');

  await become('authenticated', ID.s1);
  const studentNotices = await q(`select id from public.section_notices`);
  ok('students cannot read the section notice table directly', studentNotices.length === 0);
  const studentInbox = await q(`select id from public.notifications where profile_id = $1 and type = 'general'`, [ID.s1]);
  ok('student receives the notice in notifications', studentInbox.length === 1);

  await become('authenticated', ID.crA);
  const removed = await rpc('rep_delete_timetable_slot', [newSlot.slot_id]);
  ok('CR removes a slot from own section', removed.deleted === true);
  await asPostgres();
  await q(`delete from public.timetable_slots where id = $1`, [foreignSlot.id]);

  // --- Admin tools -----------------------------------------------------------
  await become('authenticated', ID.crA);
  await deny(`select public.admin_create_section('IT-B', 2, 'IT')`, [], /only the admin/i, 'CR cannot create sections');
  await become('authenticated', ID.admin);
  const sectionC = await rpc('admin_create_section', ['IT-B', 2, 'Information Technology']);
  ok('admin creates a section', sectionC.name === 'IT-B');
  const s2OverviewBefore = await rpc('get_section_overview', [ID.sectionA]).then((r) => r.students.length);
  await rpc('admin_move_student', [ID.s2, ID.sectionB, new Date().toISOString().slice(0, 10)]);
  const s2Enroll = await q(`select section_id, ended_on from public.section_enrollments where profile_id=$1 order by started_on`, [ID.s2]);
  ok('moving a student closes old enrollment and opens the new one', s2Enroll.length === 2 && s2Enroll[0].ended_on !== null && s2Enroll[1].section_id === ID.sectionB);
  const afterMove = await rpc('get_section_overview', [ID.sectionA]);
  ok('moved student leaves the old section roster', afterMove.students.length === s2OverviewBefore - 1);
  const settings = await rpc('admin_update_settings', [75, 80, false, 'Asia/Kolkata']);
  ok('admin updates rules', settings.attendance_threshold === 75 && settings.excused_counts_present === false);
  await rpc('admin_update_settings', [75, 80, true, 'Asia/Kolkata']);

  const timeoutOff = await rpc('admin_update_settings', [75, 80, true, 'Asia/Kolkata', false]);
  ok('admin can disable the student session timeout', timeoutOff.student_session_timeout_enabled === false);
  await become('authenticated', ID.s1);
  const timeoutSetting = await one(`select value from public.settings where key = 'student_session_timeout_enabled'`);
  ok('student can read the session timeout setting', timeoutSetting.value === false, JSON.stringify(timeoutSetting));
  await become('authenticated', ID.crA);
  await deny(`select public.admin_update_settings(75, 80, true, 'Asia/Kolkata', true)`, [], /only the admin/i, 'CR cannot change rules or the timeout');
  await become('authenticated', ID.admin);
  const timeoutOn = await rpc('admin_update_settings', [75, 80, true, 'Asia/Kolkata', true]);
  ok('admin can enable the student session timeout', timeoutOn.student_session_timeout_enabled === true);

  await become('authenticated', ID.s1);
  await deny(`select public.admin_send_notice('Hello', 'Student notice')`, [], /only the admin/i, 'student cannot send admin notices');
  await become('authenticated', ID.crA);
  await deny(`select public.admin_send_notice('Hello', 'Rep notice')`, [], /only the admin/i, 'CR cannot send admin notices');
  await become('authenticated', ID.admin);
  await deny(`select public.admin_send_notice('Hi', 'Too short title')`, [], /3-120/i, 'admin notice title length is validated');
  await deny(`select public.admin_send_notice('Hello', 'Hi')`, [], /3-1000/i, 'admin notice body length is validated');
  const adminNotice = await rpc('admin_send_notice', ['Exam schedule', 'Mid exams start Monday.', ID.sectionA]);
  ok('admin notice fans out to the chosen section students', adminNotice.recipients === 1 && adminNotice.section_id === ID.sectionA, JSON.stringify(adminNotice));
  await asPostgres();
  const adminNoticeRows = await q(`select profile_id, type, title, body, link, data from public.notifications where data ->> 'notice_id' = $1`, [adminNotice.notice_id]);
  ok('admin notice is stored as a section notification', adminNoticeRows.length === 1 && adminNoticeRows[0].profile_id === ID.s1 && adminNoticeRows[0].type === 'general' && adminNoticeRows[0].link === '/notifications', JSON.stringify(adminNoticeRows));
  ok('admin notice metadata identifies it as an admin notice', adminNoticeRows[0].data.kind === 'admin_notice' && adminNoticeRows[0].data.section_id === ID.sectionA);

  await become('authenticated', ID.admin);
  const globalNotice = await rpc('admin_send_notice', ['College closed', 'Campus is closed on Friday.']);
  ok('admin notice without a section reaches every student', globalNotice.recipients === 3 && globalNotice.section_id === null, JSON.stringify(globalNotice));
  await asPostgres();
  const globalNoticeRows = await q(
    `select p.role from public.notifications n join public.profiles p on p.id = n.profile_id where n.data ->> 'notice_id' = $1`,
    [globalNotice.notice_id],
  );
  ok('admin notice fan-out excludes representatives and admins', globalNoticeRows.length === 3 && globalNoticeRows.every((r) => r.role === 'student'), JSON.stringify(globalNoticeRows));

  await become('authenticated', ID.s1);
  const studentAdminNotices = await q(`select id from public.admin_notices`);
  ok('students cannot read the admin notice table directly', studentAdminNotices.length === 0);
  await become('authenticated', ID.admin);
  const adminNoticeList = await q(`select id from public.admin_notices`);
  ok('admin can read the admin notice history', adminNoticeList.length === 2);

  // --- CR/LR student management: register range and moves --------------------
  await asPostgres();
  const rangeChecks = await q(
    `select private.is_batch_reg_no('325506402001') as first,
            private.is_batch_reg_no('325506402600') as last,
            private.is_batch_reg_no('325506402000') as zero,
            private.is_batch_reg_no('325506402601') as over,
            private.is_batch_reg_no('23CS001') as legacy`,
  );
  ok(
    'batch register number range is 325506402001–325506402600',
    rangeChecks[0].first === true &&
      rangeChecks[0].last === true &&
      rangeChecks[0].zero === false &&
      rangeChecks[0].over === false &&
      rangeChecks[0].legacy === false,
    JSON.stringify(rangeChecks[0]),
  );
  await q(`insert into auth.users (id, email) values ($1, 'batch@test.local') on conflict (id) do nothing`, [ID.sBatch]);
  await q(`insert into public.profiles (id, reg_no, full_name, role, section_id, must_change_password) values ($1, '325506402001', 'Batch Student', 'student', $2, false)`, [ID.sBatch, ID.sectionA]);
  await q(`update public.section_enrollments set started_on = current_date - 3 where profile_id = $1`, [ID.sBatch]);

  await become('authenticated', ID.crA);
  const movedByCr = await rpc('rep_move_student', [ID.sBatch, ID.sectionB, new Date().toISOString().slice(0, 10)]);
  ok('CR moves a student out of own section', movedByCr.from_section_id === ID.sectionA && movedByCr.to_section_id === ID.sectionB);
  await asPostgres();
  const batchEnroll = await q(`select section_id, ended_on from public.section_enrollments where profile_id=$1 order by started_on`, [ID.sBatch]);
  ok('rep move closes old enrollment and opens the new one', batchEnroll.length === 2 && batchEnroll[0].ended_on !== null && batchEnroll[1].section_id === ID.sectionB);
  const moveNotice = await one(`select count(*)::int as c from public.notifications where profile_id=$1 and data ->> 'to_section_id' = $2`, [ID.sBatch, ID.sectionB]);
  ok('moved student is notified of the new section', moveNotice.c === 1);

  await become('authenticated', ID.lrA);
  await deny(`select public.rep_move_student($1, $2, null)`, [ID.sBatch, ID.sectionA], /only move students out of your own section/i, 'LR cannot pull a student out of another section');
  await become('authenticated', ID.crB);
  const yesterday = new Date(Date.now() - 86_400_000).toISOString().slice(0, 10);
  await deny(`select public.rep_move_student($1, $2, $3)`, [ID.sBatch, ID.sectionA, yesterday], /cannot be in the past/i, 'rep move rejects a backdated effective date');

  await become('authenticated', ID.crA);
  const endedView = await q(`select id from public.profiles where id = $1`, [ID.sBatch]);
  ok('rep can no longer view a student whose enrollment in their section ended', endedView.length === 0, JSON.stringify(endedView));

  await asPostgres();
  await q(`update public.profiles set section_id = $2 where id = $1`, [ID.sBatch, ID.sectionB]);
  await become('authenticated', ID.crA);
  await deny(`select public.rep_move_student($1, $2, null)`, [ID.sBatch, sectionC.id], /only move students out of your own section/i, 'CR cannot move a student between two other sections');
  await deny(`select public.rep_move_student($1, $2, null)`, [ID.sBatch, ID.sectionB], /already in that section/i, 'CR cannot move a student into their current section');

  await become('authenticated', ID.s1);
  await deny(`select public.rep_move_student($1, $2, null)`, [ID.sBatch, ID.sectionB], /Only a CR or LR/i, 'student cannot move students');
  await asPostgres();
  await q(`delete from public.profiles where id = $1`, [ID.sBatch]);

  // --- Auth hook lockout -----------------------------------------------------
  await asPostgres();
  const hook = async (userId, valid) =>
    (await one(`select public.hook_password_verification_attempt(jsonb_build_object('user_id',$1::uuid,'valid',$2::boolean)) as r`, [userId, valid])).r;
  for (let i = 0; i < 4; i += 1) {
    const h = await hook(ID.s1, false);
    ok(`hook allows default failure #${i + 1}`, h.decision === 'continue', JSON.stringify(h));
  }
  const fifth = await hook(ID.s1, false);
  ok('5th failure locks the account', fifth.decision === 'reject' && /10 minutes/.test(fifth.message), JSON.stringify(fifth));
  const duringLock = await hook(ID.s1, true);
  ok('correct password is rejected during lock', duringLock.decision === 'reject' && /Try again/.test(duringLock.message));
  await q(`update private.login_attempts set locked_until = now() - interval '1 minute' where user_id=$1`, [ID.s1]);
  const afterLock = await hook(ID.s1, true);
  ok('valid login after lock expiry clears attempts', afterLock.decision === 'continue');
  const leftover = await one(`select count(*)::int as c from private.login_attempts where user_id=$1`, [ID.s1]);
  ok('attempts row removed after success', leftover.c === 0);

  // --- Single-device sessions ------------------------------------------------
  await asPostgres();
  await q(`delete from private.active_sessions`);
  const sid1 = '90000000-0000-4000-8000-000000000001';
  const sid2 = '90000000-0000-4000-8000-000000000002';

  await becomeSession(ID.s3, sid1);
  const claimed1 = await rpc('claim_active_session', [sid1, true]);
  ok('first login claims the active session', claimed1 === true);
  ok('active session check returns true for its own session', (await rpc('check_active_session', [sid1])) === true);
  let sessRows = await q(`select id from public.profiles`);
  ok('active session can read its profile', sessRows.length === 1 && sessRows[0].id === ID.s3);
  ok('active session can call app RPCs', (await rpc('get_my_attendance')).overall.total === 0);
  await deny(`select public.claim_active_session($1, $2)`, [sid2, true], /does not match/i, 'claim cannot supply another session id');

  await becomeSession(ID.s3, sid2);
  const claimed2 = await rpc('claim_active_session', [sid2, true]);
  ok('second device login claims the account', claimed2 === true);
  ok('old session check returns false after replacement', (await rpc('check_active_session', [sid1])) === false);
  ok('new session check returns true after replacement', (await rpc('check_active_session', [sid2])) === true);

  await becomeSession(ID.s3, sid1);
  const reclaim = await rpc('claim_active_session', [sid1, false]);
  ok('old device cannot silently reclaim the account on reload', reclaim === false);
  sessRows = await q(`select id from public.profiles`);
  ok('replaced session is blocked by RLS', sessRows.length === 0, JSON.stringify(sessRows));
  await deny(`select public.get_my_attendance()`, [], /signed in on another device/i, 'replaced session cannot call app RPCs');
  await deny(`select public.complete_password_change()`, [], /signed in on another device/i, 'replaced session cannot complete password change');
  await deny(`select public.mark_notifications_read()`, [], /signed in on another device/i, 'replaced session cannot mark notifications read');
  const releasedOld = await rpc('release_active_session', [sid1]);
  ok('old session cannot release the new device session', releasedOld === false);
  ok('old check still false after old release attempt', (await rpc('check_active_session', [sid1])) === false);

  await becomeSession(ID.s3, sid1, { stale: true });
  await deny(`select public.claim_active_session($1, true)`, [sid1], /Sign in again/i, 'stale session cannot force-replace a newer device');
  await becomeSession(ID.s3, sid1);
  await deny(`select public.claim_active_session($1, true)`, [sid2], /does not match/i, 'fresh session cannot claim with another session id');

  await becomeSession(ID.s3, sid2);
  ok('new session remains usable after old device check', (await rpc('check_active_session', [sid2])) === true);
  const releasedNew = await rpc('release_active_session', [sid2]);
  ok('active session can release itself on sign out', releasedNew === true);
  ok('released session check returns false', (await rpc('check_active_session', [sid2])) === false);

  // Fail-closed: with no active session row, the released token has no access
  // and an old (non-fresh) token cannot re-establish the session.
  await becomeSession(ID.s3, sid2, { stale: true });
  sessRows = await q(`select id from public.profiles`);
  ok('released session without a row is blocked by RLS (fail closed)', sessRows.length === 0, JSON.stringify(sessRows));
  await deny(`select public.get_my_attendance()`, [], /signed in on another device/i, 'released session without a row cannot call app RPCs');
  const reclaimOld = await rpc('claim_active_session', [sid2, false]);
  ok('old released token cannot reclaim the account without a fresh sign-in', reclaimOld === false);

  await becomeSession(ID.s3, sid2);
  const reclaimed = await rpc('claim_active_session', [sid2, false]);
  ok('a fresh sign-in can claim the account again', reclaimed === true);

  await becomeSession(ID.s3, sid1);
  await deny(`select public.service_active_session_matches($1, $2)`, [ID.s3, sid2], /permission denied/i, 'authenticated cannot call service session helper');
  await deny(`select public.service_claim_active_session($1, $2)`, [ID.s3, sid1], /permission denied/i, 'authenticated cannot call service claim helper');

  await asPostgres();
  await q(`delete from private.active_sessions`);
  await db.exec('reset role; set role service_role;');
  ok('service session helper denies when there is no active row', (await rpc('service_active_session_matches', [ID.s3, sid2])) === false);
  await rpc('service_claim_active_session', [ID.s3, sid2]);
  ok('service session helper accepts matching session', (await rpc('service_active_session_matches', [ID.s3, sid2])) === true);
  ok('service session helper rejects mismatched session', (await rpc('service_active_session_matches', [ID.s3, sid1])) === false);
  await rpc('service_claim_active_session', [ID.s3, sid1]);
  ok('service claim replaces the old session', (await rpc('service_active_session_matches', [ID.s3, sid1])) === true && (await rpc('service_active_session_matches', [ID.s3, sid2])) === false);
  ok('auth rate limit first hit is allowed', (await rpc('service_auth_rate_limit', ['test:limit', 2, 60])) === true);
  ok('auth rate limit second hit is allowed', (await rpc('service_auth_rate_limit', ['test:limit', 2, 60])) === true);
  ok('auth rate limit third hit is blocked', (await rpc('service_auth_rate_limit', ['test:limit', 2, 60])) === false);

  await become('authenticated', ID.s1);
  await deny(`select public.service_auth_rate_limit('test:x', 1, 60)`, [], /permission denied/i, 'authenticated cannot call the auth rate limit helper');

  await db.exec('reset role; set role anon;');
  const keep = await one(`select public.keep_alive() as v`);
  ok('anon keep-alive RPC returns 1', keep.v === 1);
  await deny(`select * from public.profiles`, [], /permission denied/i, 'anon still cannot read app tables');

  await asPostgres();
  await q(`delete from private.active_sessions`);

  // --- Session guard on admin_notices ---------------------------------------
  const inactiveSid = '90000000-0000-4000-8000-0000000000ff';
  await becomeSession(ID.admin, inactiveSid);
  const hiddenNotices = await q(`select id from public.admin_notices`);
  ok('inactive session cannot read admin notices', hiddenNotices.length === 0, JSON.stringify(hiddenNotices));
  await become('authenticated', ID.admin);
  const visibleNotices = await q(`select id from public.admin_notices`);
  ok('active admin session can read admin notices', visibleNotices.length >= 2, `got ${visibleNotices.length}`);

  // --- must_change_password enforced by RLS ---------------------------------
  await asPostgres();
  const guardUser = '20000000-0000-4000-8000-000000000099';
  await q(`insert into auth.users (id, email) values ($1, 'guard@test.local') on conflict (id) do nothing`, [guardUser]);
  await q(
    `insert into public.profiles (id, reg_no, full_name, role, section_id, must_change_password)
     values ($1, 'S099', 'Temp Password Student', 'student', $2, true)`,
    [guardUser, ID.sectionA],
  );
  await become('authenticated', guardUser);
  const ownProfile = await q(`select id, must_change_password from public.profiles`);
  ok('temporary-password user can read only their own profile', ownProfile.length === 1 && ownProfile[0].id === guardUser && ownProfile[0].must_change_password === true, JSON.stringify(ownProfile));
  const guardSections = await q(`select id from public.sections`);
  ok('temporary-password user cannot read sections through RLS', guardSections.length === 0, JSON.stringify(guardSections));
  const guardSettings = await q(`select key from public.settings`);
  ok('temporary-password user cannot read settings through RLS', guardSettings.length === 0, JSON.stringify(guardSettings));
  await deny(`select public.get_my_attendance()`, [], /Change your temporary password/i, 'temporary-password user cannot call app RPCs');
  await rpc('complete_password_change');
  const afterChangeProfile = await q(`select must_change_password from public.profiles where id = $1`, [guardUser]);
  ok('complete_password_change clears the flag and RLS opens up', afterChangeProfile[0]?.must_change_password === false, JSON.stringify(afterChangeProfile));
  const reopenedSections = await q(`select id from public.sections`);
  ok('user can read normal data after changing the temporary password', reopenedSections.some((s) => s.id === ID.sectionA) && reopenedSections.some((s) => s.id === ID.sectionB), JSON.stringify(reopenedSections));
  await asPostgres();
  await q(`delete from public.profiles where id = $1`, [guardUser]);
  await q(`delete from auth.users where id = $1`, [guardUser]);

  // --- Push subscription ownership ------------------------------------------
  await q(`delete from public.push_subscriptions where endpoint = 'https://push.example.test/owned'`);
  await become('authenticated', ID.s1);
  await rpc('register_push_subscription', ['https://push.example.test/owned', 'p256dh-key', 'auth-key', 'test-agent']);
  await become('authenticated', ID.s2);
  await deny(
    `select public.register_push_subscription('https://push.example.test/owned', 'attacker-key', 'attacker-auth', 'test-agent')`,
    [],
    /another account/i,
    'another student cannot take over a push subscription endpoint',
  );
  await asPostgres();
  const pushOwner = await one(`select profile_id from public.push_subscriptions where endpoint = 'https://push.example.test/owned'`);
  ok('push subscription stays owned by the original account', pushOwner?.profile_id === ID.s1, JSON.stringify(pushOwner));
  await q(`delete from public.push_subscriptions where endpoint = 'https://push.example.test/owned'`);

  // --- save_attendance_batch bounds -----------------------------------------
  await become('authenticated', ID.crA);
  const tooMany = JSON.stringify(Array.from({ length: 501 }, (_, i) => ({ student_id: `40000000-0000-4000-8000-${String(i).padStart(12, '0')}`, status: 'present' })));
  await deny(
    `select public.save_attendance_batch($1, $2::jsonb, $3::jsonb, null)`,
    [ID.sectionA, JSON.stringify(sessionPayload(4, dates[0])), tooMany],
    /Too many attendance records/i,
    'save_attendance_batch rejects oversized record arrays',
  );
  await deny(
    `select public.save_attendance_batch($1, $2::jsonb, $3::jsonb, $4)`,
    [ID.sectionA, JSON.stringify(sessionPayload(4, dates[0])), JSON.stringify([{ student_id: ID.s1, status: 'present' }]), 'x'.repeat(301)],
    /300 characters/i,
    'save_attendance_batch bounds the reason length',
  );
  await deny(
    `select public.save_attendance_batch($1, $2::jsonb, $3::jsonb, null)`,
    [ID.sectionA, JSON.stringify({ ...sessionPayload(4, dates[0]), room: 'R'.repeat(81) }), JSON.stringify([{ student_id: ID.s1, status: 'present' }])],
    /80 characters/i,
    'save_attendance_batch bounds the room name length',
  );

  await asPostgres();
  await q(`delete from private.active_sessions`);

  // --- Direct role check: authenticated cannot call internal helpers via RPC -
  await become('authenticated', ID.s1);
  await deny(`select public.configure_dispatch('https://example.supabase.co/functions/v1/notify-dispatch','0123456789abcdef')`, [], /permission denied/i, 'authenticated cannot reconfigure cron');

  console.log(`\nAll ${checks} database checks passed.`);
} finally {
  await db.close();
}
