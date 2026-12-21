-- CR/LR attendance: representatives are students too, so include roles
-- 'student', 'cr' and 'lr' in rosters, marking, risk calculations and reports.
-- Reps are enrolled in their section when created (or backfilled below) and
-- appear in the marking roster so they can mark their own attendance.

create or replace function private.handle_new_profile()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_start date := coalesce(nullif(current_setting('app.enrollment_start', true), '')::date, current_date);
begin
  insert into public.notification_preferences (profile_id) values (new.id)
  on conflict (profile_id) do nothing;

  insert into public.attendance_risk_state (profile_id, state) values (new.id, 'neutral')
  on conflict (profile_id) do nothing;

  if new.role in ('student', 'cr', 'lr') and new.section_id is not null then
    insert into public.section_enrollments (profile_id, section_id, started_on)
    values (new.id, new.section_id, v_start);
  end if;

  return new;
end;
$$;

create or replace function private.sync_student_enrollment()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_effective date := coalesce(
    nullif(current_setting('app.enrollment_effective_on', true), '')::date,
    current_date
  );
  v_active public.section_enrollments%rowtype;
begin
  if new.role not in ('student', 'cr', 'lr') then
    return new;
  end if;

  if old.role in ('student', 'cr', 'lr') and old.section_id is not distinct from new.section_id then
    return new;
  end if;

  if old.role in ('student', 'cr', 'lr') and old.section_id is not null then
    select * into v_active
    from public.section_enrollments
    where profile_id = new.id and ended_on is null
    for update;

    if found then
      if v_effective <= v_active.started_on then
        delete from public.section_enrollments where id = v_active.id;
      else
        update public.section_enrollments set ended_on = v_effective - 1 where id = v_active.id;
      end if;
    end if;
  end if;

  if new.section_id is not null then
    insert into public.section_enrollments (profile_id, section_id, started_on)
    values (new.id, new.section_id, v_effective);
  end if;

  return new;
end;
$$;

create or replace function private.student_counts(p_student uuid, p_subject uuid default null)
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
  from public.profiles p
  join public.section_enrollments e on e.profile_id = p.id
  join public.class_sessions cs
    on cs.section_id = e.section_id
   and cs.status = 'held'
   and cs.date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
  left join public.attendance_records ar
    on ar.session_id = cs.id and ar.student_id = p.id
  where p.id = p_student
    and p.role in ('student', 'cr', 'lr')
    and (p_subject is null or cs.subject_id = p_subject);
$$;

create or replace function private.recompute_attendance_risk(p_student uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_total integer;
  v_attended integer;
  v_state public.risk_state;
  v_old public.risk_state;
  v_old_rank integer;
  v_new_rank integer;
  v_danger integer;
  v_warn integer;
  v_pct numeric;
  v_pct_text text;
  v_must integer;
  v_skip integer;
  v_title text;
  v_body text;
  v_type public.notification_type;
begin
  if not exists (select 1 from public.profiles where id = p_student and role in ('student', 'cr', 'lr')) then
    return;
  end if;

  select sc.total, sc.attended into v_total, v_attended
  from private.student_counts(p_student, null) sc;

  v_danger := private.danger_threshold();
  v_warn := private.warning_threshold();
  v_state := private.risk_for(v_attended, v_total);

  insert into public.attendance_risk_state (profile_id, state)
  values (p_student, 'neutral')
  on conflict (profile_id) do nothing;

  select state into v_old
  from public.attendance_risk_state
  where profile_id = p_student
  for update;

  update public.attendance_risk_state
  set state = v_state, updated_at = now()
  where profile_id = p_student;

  v_old_rank := case v_old when 'warning' then 1 when 'danger' then 2 else 0 end;
  v_new_rank := case v_state when 'warning' then 1 when 'danger' then 2 else 0 end;

  if v_new_rank <= v_old_rank or v_state not in ('warning', 'danger') then
    return;
  end if;

  v_pct := round((v_attended::numeric * 100) / v_total, 1);
  v_pct_text := to_char(v_pct, 'FM999990.0') || '%';
  v_must := private.must_attend(v_attended, v_total, v_danger);
  v_skip := private.can_skip(v_attended, v_total, v_danger);

  if v_state = 'danger' then
    v_type := 'attendance_danger';
    v_title := 'Attendance below ' || v_danger || '%';
    v_body := 'You are at ' || v_pct_text || ' (' || v_attended || ' of ' || v_total
      || ' classes). Attend the next ' || v_must || ' class' || case when v_must = 1 then '' else 'es' end
      || ' to reach ' || v_danger || '%.';
  else
    v_type := 'attendance_warning';
    v_title := 'Attendance below ' || v_warn || '%';
    v_body := 'You are at ' || v_pct_text || ' (' || v_attended || ' of ' || v_total
      || ' classes). You can skip ' || v_skip || ' more class' || case when v_skip = 1 then '' else 'es' end
      || ' and stay at or above ' || v_danger || '%.';
  end if;

  insert into public.notifications (profile_id, type, title, body, link, data)
  values (
    p_student,
    v_type,
    v_title,
    v_body,
    '/',
    jsonb_build_object(
      'student_id', p_student,
      'percentage', v_pct,
      'attended', v_attended,
      'total', v_total,
      'state', v_state,
      'can_skip', v_skip,
      'must_attend', v_must
    )
  );
end;
$$;

create or replace function private.trg_session_risk_new()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_row record;
  v_student uuid;
begin
  if current_setting('app.risk_managed', true) = 'on' then
    return null;
  end if;

  for v_row in select distinct section_id, date from new_rows loop
    for v_student in
      select e.profile_id
      from public.section_enrollments e
      join public.profiles p on p.id = e.profile_id and p.role in ('student', 'cr', 'lr')
      where e.section_id = v_row.section_id
        and v_row.date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
    loop
      perform private.recompute_attendance_risk(v_student);
    end loop;
  end loop;

  return null;
end;
$$;

create or replace function private.trg_session_risk_old()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_row record;
  v_student uuid;
begin
  if current_setting('app.risk_managed', true) = 'on' then
    return null;
  end if;

  for v_row in select distinct section_id, date from old_rows loop
    for v_student in
      select e.profile_id
      from public.section_enrollments e
      join public.profiles p on p.id = e.profile_id and p.role in ('student', 'cr', 'lr')
      where e.section_id = v_row.section_id
        and v_row.date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
    loop
      perform private.recompute_attendance_risk(v_student);
    end loop;
  end loop;

  return null;
end;
$$;

create or replace function public.get_my_attendance()
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_role public.user_role;
  v_current_section uuid;
  v_total integer;
  v_attended integer;
  v_subjects jsonb := '[]'::jsonb;
  v_row record;
  v_sub record;
begin
  perform private.assert_active_actor();

  select role, section_id into v_role, v_current_section
  from public.profiles where id = v_uid;

  if v_role not in ('student', 'cr', 'lr') then
    raise exception 'Only students have an attendance record.' using errcode = '42501';
  end if;

  select sc.total, sc.attended into v_total, v_attended
  from private.student_counts(v_uid, null) sc;

  for v_row in
    select s.id, s.name, s.code, s.section_id
    from public.subjects s
    where s.id in (
      select s2.id
      from public.subjects s2
      where s2.section_id = v_current_section and s2.is_active
      union
      select cs.subject_id
      from public.class_sessions cs
      join public.section_enrollments e
        on e.profile_id = v_uid
       and cs.section_id = e.section_id
       and cs.status = 'held'
       and cs.date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
    )
    order by (s.section_id = v_current_section) desc, s.name
  loop
    select cc.total, cc.attended into v_sub
    from private.student_counts(v_uid, v_row.id) cc;

    v_subjects := v_subjects || jsonb_build_array(
      jsonb_build_object(
        'subject_id', v_row.id,
        'name', v_row.name,
        'code', v_row.code,
        'is_current', v_row.section_id = v_current_section,
        'total', v_sub.total,
        'attended', v_sub.attended,
        'missed', greatest(0, v_sub.total - v_sub.attended)
      )
    );
  end loop;

  return jsonb_build_object(
    'threshold', private.danger_threshold(),
    'warning_threshold', private.warning_threshold(),
    'excused_counts_present', private.excused_counts_present(),
    'overall', jsonb_build_object(
      'total', v_total,
      'attended', v_attended,
      'missed', greatest(0, v_total - v_attended)
    ),
    'subjects', v_subjects
  );
end;
$$;

create or replace function public.save_attendance_batch(
  p_section_id uuid,
  p_session jsonb,
  p_records jsonb,
  p_reason text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_actor uuid := auth.uid();
  v_session_id uuid;
  v_subject_id uuid;
  v_slot_id uuid;
  v_date date;
  v_period smallint;
  v_start time;
  v_end time;
  v_room text;
  v_substitute boolean;
  v_reason text;
  v_count integer := 0;
  v_student uuid;
  v_bad integer;
begin
  perform private.assert_section_manager(p_section_id);

  if p_session is null or jsonb_typeof(p_session) <> 'object' then
    raise exception 'A class session is required.';
  end if;
  if p_records is null or jsonb_typeof(p_records) <> 'array' then
    raise exception 'Attendance records are required.';
  end if;

  v_subject_id := nullif(p_session ->> 'subject_id', '')::uuid;
  v_slot_id := nullif(p_session ->> 'slot_id', '')::uuid;
  v_date := nullif(p_session ->> 'date', '')::date;
  v_period := nullif(p_session ->> 'period_no', '')::smallint;
  v_start := nullif(p_session ->> 'start_time', '')::time;
  v_end := nullif(p_session ->> 'end_time', '')::time;
  v_room := nullif(btrim(coalesce(p_session ->> 'room', '')), '');
  v_substitute := coalesce((p_session ->> 'is_substitute')::boolean, false);
  v_reason := coalesce(nullif(btrim(coalesce(p_reason, '')), ''), 'Attendance marked');

  if v_subject_id is null or v_date is null or v_period is null then
    raise exception 'Subject, date and period are required.';
  end if;
  if v_period < 1 or v_period > 12 then
    raise exception 'Period must be between 1 and 12.';
  end if;
  if (v_start is null) <> (v_end is null) then
    raise exception 'Start and end time must be provided together.';
  end if;
  if v_start is not null and v_end <= v_start then
    raise exception 'The class end time must be after its start time.';
  end if;
  if not exists (
    select 1 from public.subjects s
    where s.id = v_subject_id and s.section_id = p_section_id and s.is_active
  ) then
    raise exception 'That subject does not belong to this section or is archived.';
  end if;
  if v_slot_id is not null and not exists (
    select 1 from public.timetable_slots ts
    where ts.id = v_slot_id and ts.section_id = p_section_id and ts.subject_id = v_subject_id
  ) then
    raise exception 'That timetable slot does not match the subject and section.';
  end if;

  if jsonb_array_length(p_records) = 0 then
    raise exception 'At least one attendance record is required.';
  end if;

  if exists (
    select 1
    from jsonb_array_elements(p_records) r
    where r ->> 'student_id' is null
       or r ->> 'status' is null
       or r ->> 'status' not in ('present', 'absent', 'od', 'medical')
  ) then
    raise exception 'Every record needs a student and a valid attendance status.';
  end if;

  select count(*) - count(distinct r ->> 'student_id') into v_bad
  from jsonb_array_elements(p_records) r;
  if v_bad > 0 then
    raise exception 'A student appears more than once in the attendance list.';
  end if;

  if exists (
    select 1
    from jsonb_array_elements(p_records) r
    where not private.is_enrolled_on((r ->> 'student_id')::uuid, p_section_id, v_date)
  ) then
    raise exception 'One or more students were not enrolled in this section on that date.';
  end if;

  perform set_config('app.risk_managed', 'on', true);
  perform set_config('app.audit_reason', v_reason, true);
  perform set_config('app.actor_id', v_actor::text, true);

  insert into public.class_sessions (
    section_id, subject_id, slot_id, date, period_no, start_time, end_time, room,
    status, is_substitute, created_by
  )
  values (
    p_section_id, v_subject_id, v_slot_id, v_date, v_period, v_start, v_end, v_room,
    'held', v_substitute, v_actor
  )
  on conflict (section_id, date, period_no) do update
  set subject_id = excluded.subject_id,
      slot_id = excluded.slot_id,
      start_time = excluded.start_time,
      end_time = excluded.end_time,
      room = excluded.room,
      status = 'held',
      is_substitute = excluded.is_substitute
  returning id into v_session_id;

  insert into public.attendance_records (session_id, student_id, status, marked_by)
  select v_session_id, (r ->> 'student_id')::uuid, (r ->> 'status')::public.attendance_status, v_actor
  from jsonb_array_elements(p_records) r
  on conflict (session_id, student_id) do update
  set status = excluded.status,
      marked_by = excluded.marked_by,
      updated_at = now()
  where attendance_records.status is distinct from excluded.status;

  get diagnostics v_count = row_count;

  perform set_config('app.risk_managed', 'off', true);

  for v_student in
    select e.profile_id
    from public.section_enrollments e
    join public.profiles p on p.id = e.profile_id and p.role in ('student', 'cr', 'lr')
    where e.section_id = p_section_id
      and v_date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
  loop
    perform private.recompute_attendance_risk(v_student);
  end loop;

  return jsonb_build_object(
    'session_id', v_session_id,
    'status', 'held',
    'changed_records', v_count
  );
end;
$$;

create or replace function public.set_session_state(
  p_section_id uuid,
  p_session jsonb,
  p_status public.session_status,
  p_reason text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_actor uuid := auth.uid();
  v_session_id uuid;
  v_subject_id uuid;
  v_slot_id uuid;
  v_date date;
  v_period smallint;
  v_start time;
  v_end time;
  v_room text;
  v_substitute boolean;
  v_reason text := nullif(btrim(coalesce(p_reason, '')), '');
  v_student uuid;
begin
  perform private.assert_section_manager(p_section_id);

  if v_reason is null or char_length(v_reason) < 3 then
    raise exception 'Give a short reason for this change.';
  end if;
  if p_session is null or jsonb_typeof(p_session) <> 'object' then
    raise exception 'A class session is required.';
  end if;

  v_subject_id := nullif(p_session ->> 'subject_id', '')::uuid;
  v_slot_id := nullif(p_session ->> 'slot_id', '')::uuid;
  v_date := nullif(p_session ->> 'date', '')::date;
  v_period := nullif(p_session ->> 'period_no', '')::smallint;
  v_start := nullif(p_session ->> 'start_time', '')::time;
  v_end := nullif(p_session ->> 'end_time', '')::time;
  v_room := nullif(btrim(coalesce(p_session ->> 'room', '')), '');
  v_substitute := coalesce((p_session ->> 'is_substitute')::boolean, false);

  if v_subject_id is null or v_date is null or v_period is null then
    raise exception 'Subject, date and period are required.';
  end if;
  if v_period < 1 or v_period > 12 then
    raise exception 'Period must be between 1 and 12.';
  end if;
  if (v_start is null) <> (v_end is null) or (v_start is not null and v_end <= v_start) then
    raise exception 'Class times are not valid.';
  end if;
  if not exists (
    select 1 from public.subjects s
    where s.id = v_subject_id and s.section_id = p_section_id and s.is_active
  ) then
    raise exception 'That subject does not belong to this section or is archived.';
  end if;
  if v_slot_id is not null and not exists (
    select 1 from public.timetable_slots ts
    where ts.id = v_slot_id and ts.section_id = p_section_id and ts.subject_id = v_subject_id
  ) then
    raise exception 'That timetable slot does not match the subject and section.';
  end if;

  perform set_config('app.risk_managed', 'on', true);
  perform set_config('app.audit_reason', v_reason, true);
  perform set_config('app.actor_id', v_actor::text, true);

  insert into public.class_sessions (
    section_id, subject_id, slot_id, date, period_no, start_time, end_time, room,
    status, is_substitute, created_by
  )
  values (
    p_section_id, v_subject_id, v_slot_id, v_date, v_period, v_start, v_end, v_room,
    p_status, v_substitute, v_actor
  )
  on conflict (section_id, date, period_no) do update
  set subject_id = excluded.subject_id,
      slot_id = excluded.slot_id,
      start_time = excluded.start_time,
      end_time = excluded.end_time,
      room = excluded.room,
      status = excluded.status,
      is_substitute = excluded.is_substitute
  returning id into v_session_id;

  perform set_config('app.risk_managed', 'off', true);

  for v_student in
    select e.profile_id
    from public.section_enrollments e
    join public.profiles p on p.id = e.profile_id and p.role in ('student', 'cr', 'lr')
    where e.section_id = p_section_id
      and v_date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
  loop
    perform private.recompute_attendance_risk(v_student);
  end loop;

  return jsonb_build_object('session_id', v_session_id, 'status', p_status);
end;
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
    where section_id = p_section_id and role in ('student', 'cr', 'lr')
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
    where section_id = p_section_id and role in ('student', 'cr', 'lr')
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
    select id from public.profiles where role in ('student', 'cr', 'lr')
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

-- Backfill missing enrollments for representatives who were created with a
-- rep role directly (so they have no section_enrollments row yet).
insert into public.section_enrollments (profile_id, section_id, started_on)
select p.id, p.section_id, current_date
from public.profiles p
where p.role in ('student', 'cr', 'lr')
  and p.section_id is not null
  and not exists (
    select 1 from public.section_enrollments e
    where e.profile_id = p.id
      and e.section_id = p.section_id
      and e.ended_on is null
  );
