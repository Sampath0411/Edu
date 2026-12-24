// Admin-only bulk import: creates student accounts with random temporary passwords.
// POST { section_id, rows: [{ reg_no, full_name, contact_email? }] }

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { requireAdmin, serviceClient, syntheticEmail } from '../_shared/auth.ts';
import { logAdminAction } from '../_shared/adminLog.ts';
import {
  generateTempPassword,
  normalizeEmail,
  normalizeName,
  normalizeRegNo,
  validateStudentRow,
} from '../_shared/util.ts';

const MAX_ROWS = 200;

interface Failure {
  reg_no: string;
  full_name: string;
  error: string;
}

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const admin = await requireAdmin(req);
    const body = await readJson(req);
    const sectionId = String(body.section_id ?? '').trim();
    const rawRows = Array.isArray(body.rows) ? body.rows : null;

    if (!/^[0-9a-f-]{36}$/i.test(sectionId)) throw new HttpError(400, 'Choose a section to import into.');
    if (!rawRows || rawRows.length === 0) throw new HttpError(400, 'There are no students to import.');
    if (rawRows.length > MAX_ROWS) throw new HttpError(413, `Import at most ${MAX_ROWS} students at a time.`);

    const db = serviceClient();
    const { data: section, error: sectionError } = await db
      .from('sections')
      .select('id, name')
      .eq('id', sectionId)
      .maybeSingle();
    if (sectionError) throw new HttpError(500, 'Could not verify the section.');
    if (!section) throw new HttpError(404, 'That section does not exist.');

    // Normalize + de-duplicate the batch before touching Auth.
    const seen = new Set<string>();
    const prepared: { reg_no: string; full_name: string; contact_email: string | null; error?: string }[] = [];
    for (const raw of rawRows) {
      const row = (raw ?? {}) as Record<string, unknown>;
      const reg_no = normalizeRegNo(row.reg_no);
      const full_name = normalizeName(row.full_name);
      const contact_email = normalizeEmail(row.contact_email);
      let error = validateStudentRow({ reg_no, full_name, contact_email });
      if (!error && seen.has(reg_no)) error = 'This register number appears more than once in the sheet.';
      if (reg_no) seen.add(reg_no);
      prepared.push({ reg_no, full_name, contact_email, error });
    }

    // Reject register numbers that already exist in one query.
    const candidates = prepared.filter((r) => !r.error).map((r) => r.reg_no);
    if (candidates.length > 0) {
      const { data: existing, error: existingError } = await db
        .from('profiles')
        .select('reg_no')
        .in('reg_no', candidates);
      if (existingError) throw new HttpError(500, 'Could not check existing register numbers.');
      const taken = new Set((existing ?? []).map((r: { reg_no: string }) => r.reg_no));
      for (const row of prepared) {
        if (!row.error && taken.has(row.reg_no)) row.error = 'An account with this register number already exists.';
      }
    }

    const created: { reg_no: string; full_name: string; temp_password: string; profile_id: string }[] = [];
    const failed: Failure[] = [];

    for (const row of prepared) {
      if (row.error) {
        failed.push({ reg_no: row.reg_no, full_name: row.full_name, error: row.error });
        continue;
      }

      const temp_password = generateTempPassword(14);
      const { data: authUser, error: createError } = await db.auth.admin.createUser({
        email: syntheticEmail(row.reg_no),
        password: temp_password,
        email_confirm: true,
        user_metadata: { reg_no: row.reg_no, full_name: row.full_name },
      });

      if (createError || !authUser.user) {
        const duplicate = /already|exists|registered/i.test(createError?.message ?? '');
        failed.push({
          reg_no: row.reg_no,
          full_name: row.full_name,
          error: duplicate ? 'An account with this register number already exists.' : 'Could not create the account.',
        });
        continue;
      }

      const { error: profileError } = await db.from('profiles').insert({
        id: authUser.user.id,
        reg_no: row.reg_no,
        full_name: row.full_name,
        role: 'student',
        section_id: sectionId,
        contact_email: row.contact_email,
        must_change_password: true,
      });

      if (profileError) {
        // Roll back the orphaned Auth user so the register number can be retried.
        await db.auth.admin.deleteUser(authUser.user.id).catch(() => undefined);
        failed.push({ reg_no: row.reg_no, full_name: row.full_name, error: 'Could not save the student profile.' });
        continue;
      }

      created.push({
        reg_no: row.reg_no,
        full_name: row.full_name,
        temp_password,
        profile_id: authUser.user.id,
      });
    }

    await db
      .auth.admin.updateUserById(admin.id, { user_metadata: { last_import_at: new Date().toISOString() } })
      .catch(() => undefined);

    await logAdminAction(
      db,
      admin,
      'students.import',
      `Imported ${created.length} of ${prepared.length} student${prepared.length === 1 ? '' : 's'} into ${section.name}`,
      {
        targetType: 'section',
        targetId: section.id,
        sectionId: section.id,
        details: { created: created.length, failed: failed.length, reg_nos: created.map((row) => row.reg_no) },
      },
    );

    return json(req, {
      section: { id: section.id, name: section.name },
      created,
      failed,
    });
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('admin-import-students failed', error);
    return fail(req, 500, 'The import could not be completed. Please try again.');
  }
});
