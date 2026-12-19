-- Student Attendance demo seed.
--
-- ⚠️  DEMO DATA ONLY — never run this against production.
-- Every demo account signs in with the password  Attendance@2026
-- (except the admin below, which also uses it) and is forced to change it on
-- first sign-in. Create real admins with `npm run seed:admin`.
--
-- Demo accounts (register numbers → synthetic login email):
--   ADMIN001  admin
--   23CS001   CR  — CSE-A     23CS002  LR — CSE-A     23CS003  CR — CSE-B
--   23CS101 … 23CS108  students, CSE-A
--   23CS201 … 23CS204  students, CSE-B

create schema if not exists extensions;
create extension if not exists pgcrypto with schema extensions;

-- ---------------------------------------------------------------------------
-- Auth users + identities (GoTrue)
-- ---------------------------------------------------------------------------
do $$
declare
  v_password text := extensions.crypt('Attendance@2026', extensions.gen_salt('bf', 10));
  v_user record;
  v_email text;
begin
  for v_user in
    select * from (values
      ('20000000-0000-4000-8000-000000000001'::uuid, 'ADMIN001'),
      ('20000000-0000-4000-8000-000000000002'::uuid, '23CS001'),
      ('20000000-0000-4000-8000-000000000003'::uuid, '23CS002'),
      ('20000000-0000-4000-8000-000000000004'::uuid, '23CS003'),
      ('20000000-0000-4000-8000-000000000011'::uuid, '23CS101'),
      ('20000000-0000-4000-8000-000000000012'::uuid, '23CS102'),
      ('20000000-0000-4000-8000-000000000013'::uuid, '23CS103'),
      ('20000000-0000-4000-8000-000000000014'::uuid, '23CS104'),
      ('20000000-0000-4000-8000-000000000015'::uuid, '23CS105'),
      ('20000000-0000-4000-8000-000000000016'::uuid, '23CS106'),
      ('20000000-0000-4000-8000-000000000017'::uuid, '23CS107'),
      ('20000000-0000-4000-8000-000000000018'::uuid, '23CS108'),
      ('20000000-0000-4000-8000-000000000021'::uuid, '23CS201'),
      ('20000000-0000-4000-8000-000000000022'::uuid, '23CS202'),
      ('20000000-0000-4000-8000-000000000023'::uuid, '23CS203'),
      ('20000000-0000-4000-8000-000000000024'::uuid, '23CS204')
    ) as t(id, reg_no)
  loop
    v_email := lower(v_user.reg_no) || '@students.student-attendance.local';

    insert into auth.users (
      instance_id, id, aud, role, email, encrypted_password, email_confirmed_at,
      raw_app_meta_data, raw_user_meta_data, created_at, updated_at,
      confirmation_token, email_change, email_change_token_new, recovery_token
    ) values (
      '00000000-0000-0000-0000-000000000000', v_user.id, 'authenticated', 'authenticated',
      v_email, v_password, now(),
      '{"provider":"email","providers":["email"]}'::jsonb,
      jsonb_build_object('reg_no', v_user.reg_no),
      now(), now(), '', '', '', ''
    );

    insert into auth.identities (
      id, user_id, identity_data, provider, provider_id, last_sign_in_at, created_at, updated_at
    ) values (
      gen_random_uuid(), v_user.id,
      jsonb_build_object(
        'sub', v_user.id::text,
        'email', v_email,
        'email_verified', true,
        'phone_verified', false
      ),
      'email', v_user.id::text, now(), now(), now()
    );
  end loop;
end;
$$;

-- ---------------------------------------------------------------------------
-- College data
-- ---------------------------------------------------------------------------
do $$
begin
  perform set_config('app.enrollment_start', (current_date - 60)::text, false);
  perform set_config('app.risk_managed', 'on', false);
  perform set_config('app.audit_reason', 'Demo seed', false);
end;
$$;

insert into public.sections (id, name, year, department) values
  ('10000000-0000-4000-8000-000000000001', 'CSE-A', 3, 'Computer Science and Engineering'),
  ('10000000-0000-4000-8000-000000000002', 'CSE-B', 3, 'Computer Science and Engineering');

insert into public.profiles (id, reg_no, full_name, role, section_id, contact_email, must_change_password) values
  ('20000000-0000-4000-8000-000000000001', 'ADMIN001', 'Dr. Meera Nair',        'admin',   null,                                   'meera.nair@college.example',       false),
  ('20000000-0000-4000-8000-000000000002', '23CS001',  'Aarav Sharma',          'cr',      '10000000-0000-4000-8000-000000000001', 'aarav.sharma@college.example',     true),
  ('20000000-0000-4000-8000-000000000003', '23CS002',  'Diya Patel',            'lr',      '10000000-0000-4000-8000-000000000001', 'diya.patel@college.example',       true),
  ('20000000-0000-4000-8000-000000000004', '23CS003',  'Rohan Verma',           'cr',      '10000000-0000-4000-8000-000000000002', 'rohan.verma@college.example',      true),
  ('20000000-0000-4000-8000-000000000011', '23CS101',  'Ishita Rao',            'student', '10000000-0000-4000-8000-000000000001', 'ishita.rao@example.com',           true),
  ('20000000-0000-4000-8000-000000000012', '23CS102',  'Kabir Menon',           'student', '10000000-0000-4000-8000-000000000001', 'kabir.menon@example.com',          true),
  ('20000000-0000-4000-8000-000000000013', '23CS103',  'Ananya Iyer',           'student', '10000000-0000-4000-8000-000000000001', 'ananya.iyer@example.com',          true),
  ('20000000-0000-4000-8000-000000000014', '23CS104',  'Vivaan Gupta',          'student', '10000000-0000-4000-8000-000000000001', 'vivaan.gupta@example.com',         true),
  ('20000000-0000-4000-8000-000000000015', '23CS105',  'Saanvi Reddy',          'student', '10000000-0000-4000-8000-000000000001', 'saanvi.reddy@example.com',         true),
  ('20000000-0000-4000-8000-000000000016', '23CS106',  'Arjun Singh',           'student', '10000000-0000-4000-8000-000000000001', 'arjun.singh@example.com',          true),
  ('20000000-0000-4000-8000-000000000017', '23CS107',  'Meher Kulkarni',        'student', '10000000-0000-4000-8000-000000000001', null,                               true),
  ('20000000-0000-4000-8000-000000000018', '23CS108',  'Zoya Khan',             'student', '10000000-0000-4000-8000-000000000001', 'zoya.khan@example.com',            true),
  ('20000000-0000-4000-8000-000000000021', '23CS201',  'Neel Joshi',            'student', '10000000-0000-4000-8000-000000000002', 'neel.joshi@example.com',           true),
  ('20000000-0000-4000-8000-000000000022', '23CS202',  'Tara Nambiar',          'student', '10000000-0000-4000-8000-000000000002', 'tara.nambiar@example.com',         true),
  ('20000000-0000-4000-8000-000000000023', '23CS203',  'Dev Malhotra',          'student', '10000000-0000-4000-8000-000000000002', 'dev.malhotra@example.com',         true),
  ('20000000-0000-4000-8000-000000000024', '23CS204',  'Riya Chatterjee',       'student', '10000000-0000-4000-8000-000000000002', 'riya.chatterjee@example.com',      true);

insert into public.section_reps (section_id, profile_id, rep_type) values
  ('10000000-0000-4000-8000-000000000001', '20000000-0000-4000-8000-000000000002', 'CR'),
  ('10000000-0000-4000-8000-000000000001', '20000000-0000-4000-8000-000000000003', 'LR'),
  ('10000000-0000-4000-8000-000000000002', '20000000-0000-4000-8000-000000000004', 'CR');

insert into public.subjects (id, section_id, name, code, faculty_name) values
  ('30000000-0000-4000-8000-000000000001', '10000000-0000-4000-8000-000000000001', 'Design and Analysis of Algorithms', 'CS301', 'Dr. Kavita Deshmukh'),
  ('30000000-0000-4000-8000-000000000002', '10000000-0000-4000-8000-000000000001', 'Database Management Systems',       'CS302', 'Prof. Suresh Babu'),
  ('30000000-0000-4000-8000-000000000003', '10000000-0000-4000-8000-000000000001', 'Operating Systems',                 'CS303', 'Dr. Farah Siddiqui'),
  ('30000000-0000-4000-8000-000000000004', '10000000-0000-4000-8000-000000000001', 'Computer Networks',                 'CS304', 'Dr. Anil Kapoor'),
  ('30000000-0000-4000-8000-000000000011', '10000000-0000-4000-8000-000000000002', 'Design and Analysis of Algorithms', 'CS301', 'Dr. Kavita Deshmukh'),
  ('30000000-0000-4000-8000-000000000012', '10000000-0000-4000-8000-000000000002', 'Database Management Systems',       'CS302', 'Prof. Suresh Babu'),
  ('30000000-0000-4000-8000-000000000013', '10000000-0000-4000-8000-000000000002', 'Operating Systems',                 'CS303', 'Dr. Farah Siddiqui');

-- Timetable: CSE-A (Mon–Fri, 3 periods) and CSE-B (Mon–Fri, 2 periods).
insert into public.timetable_slots (section_id, subject_id, day_of_week, period_no, start_time, end_time, room)
values
  -- CSE-A · Monday
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000001', 1, 1, '09:00', '10:00', 'LH-101'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000002', 1, 2, '10:15', '11:15', 'LH-101'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000003', 1, 3, '11:30', '12:30', 'LH-101'),
  -- CSE-A · Tuesday
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000002', 2, 1, '09:00', '10:00', 'LH-102'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000004', 2, 2, '10:15', '11:15', 'LH-102'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000001', 2, 3, '11:30', '12:30', 'LH-102'),
  -- CSE-A · Wednesday
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000003', 3, 1, '09:00', '10:00', 'LH-101'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000001', 3, 2, '10:15', '11:15', 'LH-101'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000004', 3, 3, '11:30', '12:30', 'LH-101'),
  -- CSE-A · Thursday
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000004', 4, 1, '09:00', '10:00', 'LH-102'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000003', 4, 2, '10:15', '11:15', 'LH-102'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000002', 4, 3, '11:30', '12:30', 'LH-102'),
  -- CSE-A · Friday
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000001', 5, 1, '09:00', '10:00', 'LH-101'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000002', 5, 2, '10:15', '11:15', 'LH-101'),
  ('10000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000004', 5, 3, '11:30', '12:30', 'LH-101'),
  -- CSE-B · Monday
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000011', 1, 1, '09:00', '10:00', 'LH-201'),
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000012', 1, 2, '10:15', '11:15', 'LH-201'),
  -- CSE-B · Tuesday
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000013', 2, 1, '09:00', '10:00', 'LH-202'),
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000011', 2, 2, '10:15', '11:15', 'LH-202'),
  -- CSE-B · Wednesday
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000012', 3, 1, '09:00', '10:00', 'LH-201'),
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000013', 3, 2, '10:15', '11:15', 'LH-201'),
  -- CSE-B · Thursday
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000011', 4, 1, '09:00', '10:00', 'LH-202'),
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000013', 4, 2, '10:15', '11:15', 'LH-202'),
  -- CSE-B · Friday
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000012', 5, 1, '09:00', '10:00', 'LH-201'),
  ('10000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000011', 5, 2, '10:15', '11:15', 'LH-201');

insert into public.holidays (section_id, date, title, created_by) values
  (null, current_date + 10, 'College Foundation Day', '20000000-0000-4000-8000-000000000001');

-- ---------------------------------------------------------------------------
-- Four weeks of held classes with a realistic spread of attendance.
-- Each student has a base attendance rate; a deterministic hash of
-- (student, date, period) decides present / OD / medical / absent.
-- ---------------------------------------------------------------------------
do $$
declare
  v_day date;
  v_section uuid;
  v_student record;
  v_slot record;
  v_session_id uuid;
  v_rate integer;
  v_roll integer;
  v_status public.attendance_status;
  v_marked_by uuid;
  v_medical_week integer;
begin
  for v_day in
    select d::date
    from generate_series(current_date - 28, current_date - 1, interval '1 day') as d
    where extract(isodow from d) between 1 and 5
      and not exists (
        select 1 from public.holidays h
        where h.date = d::date and h.section_id is null
      )
  loop
    for v_section in
      select id from public.sections
      where id in ('10000000-0000-4000-8000-000000000001', '10000000-0000-4000-8000-000000000002')
    loop
      v_marked_by := case
        when v_section = '10000000-0000-4000-8000-000000000001' then '20000000-0000-4000-8000-000000000002'::uuid
        else '20000000-0000-4000-8000-000000000004'::uuid
      end;

      for v_slot in
        select ts.subject_id, ts.period_no, ts.start_time, ts.end_time, ts.room
        from public.timetable_slots ts
        where ts.section_id = v_section
          and ts.day_of_week = extract(isodow from v_day)::smallint
        order by ts.period_no
      loop
        insert into public.class_sessions (
          section_id, subject_id, slot_id, date, period_no, start_time, end_time,
          room, status, created_by
        )
        select
          v_section, v_slot.subject_id, ts.id, v_day, v_slot.period_no,
          v_slot.start_time, v_slot.end_time, v_slot.room, 'held', v_marked_by
        from public.timetable_slots ts
        where ts.section_id = v_section
          and ts.day_of_week = extract(isodow from v_day)::smallint
          and ts.period_no = v_slot.period_no
        returning id into v_session_id;

        for v_student in
          select p.id, p.reg_no,
                 case p.reg_no
                   when '23CS101' then 97 when '23CS102' then 92 when '23CS103' then 87
                   when '23CS104' then 83 when '23CS105' then 79 when '23CS106' then 74
                   when '23CS107' then 67 when '23CS108' then 57
                   when '23CS201' then 93 when '23CS202' then 85 when '23CS203' then 77
                   when '23CS204' then 64
                   else 85
                 end as rate
          from public.profiles p
          where p.section_id = v_section and p.role = 'student'
        loop
          v_rate := v_student.rate;
          v_roll := (hashtext(v_student.reg_no || v_day::text || v_slot.period_no::text) & 2147483647) % 100;
          v_medical_week := extract(week from v_day)::integer;

          if v_roll < v_rate then
            v_status := 'present';
          elsif v_roll < v_rate + 2 and (v_medical_week + v_slot.period_no) % 3 = 0 then
            v_status := 'od';
          elsif v_roll < v_rate + 3 and (v_medical_week + v_slot.period_no) % 3 = 1 then
            v_status := 'medical';
          else
            v_status := 'absent';
          end if;

          insert into public.attendance_records (session_id, student_id, status, marked_by)
          values (v_session_id, v_student.id, v_status, v_marked_by)
          on conflict (session_id, student_id) do nothing;
        end loop;
      end loop;
    end loop;
  end loop;
end;
$$;

-- Recompute risk states and emit the first-crossing notifications for students
-- who start below a threshold.
do $$
declare
  v_student uuid;
begin
  perform set_config('app.risk_managed', 'off', false);
  perform set_config('app.audit_reason', '', false);

  for v_student in select id from public.profiles where role = 'student' loop
    perform private.recompute_attendance_risk(v_student);
  end loop;

  perform set_config('app.enrollment_start', '', false);
end;
$$;
