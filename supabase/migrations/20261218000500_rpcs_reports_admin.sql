-- Section overview, reports, suspicious-activity review and admin actions.

create or replace function private.student_subject_section_counts(
  p_student uuid,
  p_section uuid,
  p_subject uuid,
  p_from date,
  p_to date
)
returns table (total integer, attended integer)
language sql
stable
security definer
set search_path = ''
as $$
  select
    count(cs.id)::integer as total,
    count(cs.id) filter (
      where ar.status = 'present'
         or (private.excused_counts_present() and ar.status in ('od', 'medical'))
    )::integer as attended
  from public.section_enrollments e
  join public.class_sessions cs
    on cs.section_id = e.section_id
   and cs.status = 'held'
   and cs.subject_id = p_subject
   and cs.date between greatest(e.started_on, p_from) and least(coalesce(e.ended_on, 'infinity'::date), p_to)
  left join public.attendance_records ar
    on ar.session_id = cs.id and ar.student_id = p_student
  where e.profile_id = p_student
    and e.section_id = p_section;
$$;

create or replace function public.get_section_overview(p_section_id uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_students jsonb := '[]'::jsonb;
  v_row record;
  v_total integer;
  v_attended integer;
begin
  perform private.assert_active_actor();

  if not (private.is_admin() or private.is_rep_of(p_section_id)) then
    raise exception 'You can only view your own section.' using errcode = '42501';
  end if;
  if not exists (select 1 from public.sections where id = p_section_id) then
    raise exception 'Section not found.';
  end if;

  for v_row in
    select id, reg_no, full_name, contact_email, must_change_password
    from public.profiles
    where section_id = p_section_id and role = 'student'
    order by reg_no
  loop
    select sc.total, sc.attended into v_total, v_attended
    from private.student_counts(v_row.id, null) sc;

    v_students := v_students || jsonb_build_array(
      jsonb_build_object(
        'student_id', v_row.id,
        'reg_no', v_row.reg_no,
        'full_name', v_row.full_name,
        'contact_email', v_row.contact_email,
        'must_change_password', v_row.must_change_password,
        'total', v_total,
        'attended', v_attended,
        'missed', greatest(0, v_total - v_attended)
      )
    );
  end loop;

  return jsonb_build_object(
    'section_id', p_section_id,
    'threshold', private.danger_threshold(),
    'warning_threshold', private.warning_threshold(),
    'students', v_students
  );
end;
$$;

create or replace function public.get_section_report(
  p_section_id uuid,
  p_from date,
  p_to date
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_students jsonb := '[]'::jsonb;
  v_matrix jsonb := '[]'::jsonb;
  v_subjects jsonb := '[]'::jsonb;
  v_subject_ids uuid[];
  v_subject_meta jsonb[];
  v_sum_total integer[] := '{}'::integer[];
  v_sum_attended integer[] := '{}'::integer[];
  v_row record;
  v_student_row record;
  v_total integer;
  v_attended integer;
  v_held integer;
  v_i integer;
  v_n integer;
  v_avg numeric;
begin
  perform private.assert_active_actor();

  if not (private.is_admin() or private.is_rep_of(p_section_id)) then
    raise exception 'You can only view reports for your own section.' using errcode = '42501';
  end if;
  if p_from is null or p_to is null or p_from > p_to then
    raise exception 'Choose a valid date range.';
  end if;
  if p_to - p_from > 366 then
    raise exception 'Reports can cover at most one year at a time.';
  end if;

  select
    coalesce(array_agg(s.id order by s.code), '{}'::uuid[]),
    coalesce(array_agg(jsonb_build_object('subject_id', s.id, 'code', s.code, 'name', s.name) order by s.code), '{}'::jsonb[])
  into v_subject_ids, v_subject_meta
  from public.subjects s
  where s.section_id = p_section_id;

  v_n := coalesce(array_length(v_subject_ids, 1), 0);
  for v_i in 1..v_n loop
    v_sum_total[v_i] := 0;
    v_sum_attended[v_i] := 0;
  end loop;

  for v_row in
    select id, reg_no, full_name
    from public.profiles
    where section_id = p_section_id and role = 'student'
    order by reg_no
  loop
    select rc.total, rc.attended into v_total, v_attended
    from private.student_section_counts(v_row.id, p_section_id, p_from, p_to) rc;

    v_students := v_students || jsonb_build_array(
      jsonb_build_object(
        'student_id', v_row.id,
        'reg_no', v_row.reg_no,
        'full_name', v_row.full_name,
        'total', v_total,
        'attended', v_attended,
        'missed', greatest(0, v_total - v_attended)
      )
    );

    for v_i in 1..v_n loop
      select mc.total, mc.attended into v_total, v_attended
      from private.student_subject_section_counts(
        v_row.id, p_section_id, v_subject_ids[v_i], p_from, p_to
      ) mc;

      v_sum_total[v_i] := v_sum_total[v_i] + v_total;
      v_sum_attended[v_i] := v_sum_attended[v_i] + v_attended;

      v_matrix := v_matrix || jsonb_build_array(
        jsonb_build_object(
          'student_id', v_row.id,
          'subject_id', v_subject_ids[v_i],
          'total', v_total,
          'attended', v_attended,
          'missed', greatest(0, v_total - v_attended)
        )
      );
    end loop;
  end loop;

  for v_i in 1..v_n loop
    select count(*)::integer into v_held
    from public.class_sessions cs
    where cs.section_id = p_section_id
      and cs.subject_id = v_subject_ids[v_i]
      and cs.status = 'held'
      and cs.date between p_from and p_to;

    v_avg := case
      when v_sum_total[v_i] > 0 then round((v_sum_attended[v_i]::numeric * 100) / v_sum_total[v_i], 1)
      else 0
    end;

    v_subjects := v_subjects || jsonb_build_array(
      v_subject_meta[v_i] || jsonb_build_object(
        'held_classes', v_held,
        'total_marks', v_sum_total[v_i],
        'attended_marks', v_sum_attended[v_i],
        'average_percentage', v_avg
      )
    );
  end loop;

  return jsonb_build_object(
    'section_id', p_section_id,
    'from', p_from,
    'to', p_to,
    'threshold', private.danger_threshold(),
    'warning_threshold', private.warning_threshold(),
    'students', v_students,
    'subjects', v_subjects,
    'matrix', v_matrix
  );
end;
$$;

create or replace function public.get_suspicious_activity(p_days integer default null)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_admin boolean := private.is_admin();
  v_rep_section uuid := private.rep_section_id();
  v_days integer;
  v_devices jsonb;
begin
  perform private.assert_active_actor();

  if not (v_admin or v_rep_section is not null) then
    raise exception 'Only class representatives and admins can review device signals.' using errcode = '42501';
  end if;

  v_days := coalesce(
    p_days,
    (select (value #>> '{}')::integer from public.settings where key = 'suspicious_window_days'),
    30
  );
  v_days := least(greatest(v_days, 1), 365);

  with windowed as (
    select td.profile_id, td.visitor_hash, td.last_seen,
           p.reg_no, p.full_name, p.section_id, sec.name as section_name
    from public.trusted_devices td
    join public.profiles p on p.id = td.profile_id and p.role = 'student'
    left join public.sections sec on sec.id = p.section_id
    where td.last_seen >= now() - make_interval(days => v_days)
  ),
  flagged as (
    select visitor_hash, count(distinct profile_id)::integer as total_accounts, max(last_seen) as last_seen
    from windowed
    group by visitor_hash
    having count(distinct profile_id) >= 2
  )
  select coalesce(jsonb_agg(
    jsonb_build_object(
      'device_ref', left(f.visitor_hash, 12),
      'total_accounts', f.total_accounts,
      'last_seen', f.last_seen,
      'accounts', coalesce((
        select jsonb_agg(
          jsonb_build_object(
            'profile_id', w.profile_id,
            'reg_no', w.reg_no,
            'full_name', w.full_name,
            'section_id', w.section_id,
            'section_name', w.section_name,
            'last_seen', w.last_seen
          ) order by w.last_seen desc
        )
        from windowed w
        where w.visitor_hash = f.visitor_hash
          and (v_admin or w.section_id = v_rep_section)
      ), '[]'::jsonb)
    ) order by f.last_seen desc
  ), '[]'::jsonb)
  into v_devices
  from flagged f
  where v_admin
     or exists (
       select 1 from windowed w
       where w.visitor_hash = f.visitor_hash and w.section_id = v_rep_section
     );

  return jsonb_build_object('window_days', v_days, 'devices', coalesce(v_devices, '[]'::jsonb));
end;
$$;

create or replace function public.admin_create_section(
  p_name text,
  p_year integer,
  p_department text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_row public.sections%rowtype;
  v_name text := btrim(coalesce(p_name, ''));
  v_department text := btrim(coalesce(p_department, ''));
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can create sections.' using errcode = '42501';
  end if;
  if char_length(v_name) < 1 or char_length(v_name) > 80 then
    raise exception 'Section name must be 1 to 80 characters.';
  end if;
  if char_length(v_department) < 1 or char_length(v_department) > 120 then
    raise exception 'Department must be 1 to 120 characters.';
  end if;
  if p_year is null or p_year < 1 or p_year > 6 then
    raise exception 'Year must be between 1 and 6.';
  end if;

  begin
    insert into public.sections (name, year, department)
    values (v_name, p_year, v_department)
    returning * into v_row;
  exception when unique_violation then
    raise exception 'A section with that name, year and department already exists.';
  end;

  return jsonb_build_object(
    'id', v_row.id, 'name', v_row.name, 'year', v_row.year, 'department', v_row.department
  );
end;
$$;

create or replace function public.admin_move_student(
  p_student_id uuid,
  p_section_id uuid,
  p_effective_on date default current_date
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_student public.profiles%rowtype;
  v_old_section uuid;
  v_started date;
  v_effective date := coalesce(p_effective_on, current_date);
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can move students between sections.' using errcode = '42501';
  end if;

  select * into v_student from public.profiles where id = p_student_id for update;
  if not found or v_student.role <> 'student' then
    raise exception 'Student not found.';
  end if;
  if not exists (select 1 from public.sections where id = p_section_id) then
    raise exception 'Target section not found.';
  end if;
  if v_student.section_id = p_section_id then
    raise exception 'The student is already in that section.';
  end if;
  if v_effective > current_date then
    raise exception 'The effective date cannot be in the future.';
  end if;

  select section_id, started_on into v_old_section, v_started
  from public.section_enrollments
  where profile_id = p_student_id and ended_on is null;

  if found and v_effective < v_started then
    raise exception 'The effective date cannot be before the current enrollment started.';
  end if;

  perform set_config('app.enrollment_effective_on', v_effective::text, true);
  update public.profiles set section_id = p_section_id where id = p_student_id;

  perform private.recompute_attendance_risk(p_student_id);

  return jsonb_build_object(
    'student_id', p_student_id,
    'from_section_id', v_old_section,
    'to_section_id', p_section_id,
    'effective_on', v_effective
  );
end;
$$;

create or replace function public.admin_update_settings(
  p_attendance_threshold integer,
  p_warning_threshold integer,
  p_excused_counts_present boolean,
  p_timezone text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_tz text := btrim(coalesce(p_timezone, ''));
  v_student uuid;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can change attendance rules.' using errcode = '42501';
  end if;
  if p_attendance_threshold is null or p_attendance_threshold < 1 or p_attendance_threshold > 100 then
    raise exception 'The attendance threshold must be between 1 and 100.';
  end if;
  if p_warning_threshold is null
     or p_warning_threshold < p_attendance_threshold
     or p_warning_threshold > 100 then
    raise exception 'The warning threshold must be at least the attendance threshold and at most 100.';
  end if;
  if not exists (select 1 from pg_timezone_names where name = v_tz) then
    raise exception 'Choose a valid IANA timezone.';
  end if;

  insert into public.settings (key, value, updated_at, updated_by)
  values ('attendance_threshold', to_jsonb(p_attendance_threshold), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  insert into public.settings (key, value, updated_at, updated_by)
  values ('warning_threshold', to_jsonb(p_warning_threshold), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  insert into public.settings (key, value, updated_at, updated_by)
  values ('excused_counts_present', to_jsonb(coalesce(p_excused_counts_present, true)), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  insert into public.settings (key, value, updated_at, updated_by)
  values ('timezone', to_jsonb(v_tz), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  for v_student in
    select id from public.profiles where role = 'student'
  loop
    perform private.recompute_attendance_risk(v_student);
  end loop;

  return jsonb_build_object(
    'attendance_threshold', p_attendance_threshold,
    'warning_threshold', p_warning_threshold,
    'excused_counts_present', coalesce(p_excused_counts_present, true),
    'timezone', v_tz
  );
end;
$$;
