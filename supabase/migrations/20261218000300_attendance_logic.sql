-- Attendance rules, exact bunk formulas and risk-crossing notifications.

create or replace function private.danger_threshold()
returns integer
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce((select (value #>> '{}')::integer from public.settings where key = 'attendance_threshold'), 75);
$$;

create or replace function private.warning_threshold()
returns integer
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce((select (value #>> '{}')::integer from public.settings where key = 'warning_threshold'), 80);
$$;

create or replace function private.excused_counts_present()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce((select (value #>> '{}')::boolean from public.settings where key = 'excused_counts_present'), true);
$$;

-- Bunk calculator, using exact rational arithmetic. Mirrors src/lib/attendance.ts.
create or replace function private.can_skip(p_attended integer, p_total integer, p_threshold integer)
returns integer
language sql
immutable
set search_path = ''
as $$
  select case
    when p_total <= 0 or p_attended <= 0 then 0
    else greatest(
      0,
      floor(
        (p_attended::numeric * 100 - least(greatest(p_threshold, 1), 100)::numeric * p_total)
        / least(greatest(p_threshold, 1), 100)::numeric
      )::integer
    )
  end;
$$;

create or replace function private.must_attend(p_attended integer, p_total integer, p_threshold integer)
returns integer
language sql
immutable
set search_path = ''
as $$
  select case
    when p_total <= 0 then 0
    when p_attended >= p_total then 0
    when p_threshold >= 100 then greatest(0, p_total - p_attended)
    else greatest(
      0,
      ceil(
        (least(greatest(p_threshold, 0), 100)::numeric * p_total - p_attended::numeric * 100)
        / (100 - least(greatest(p_threshold, 0), 100))::numeric
      )::integer
    )
  end;
$$;

create or replace function private.risk_for(p_attended integer, p_total integer)
returns public.risk_state
language sql
stable
security definer
set search_path = ''
as $$
  select case
    when p_total <= 0 then 'neutral'::public.risk_state
    when p_attended * 100 < private.danger_threshold() * p_total then 'danger'::public.risk_state
    when p_attended * 100 < private.warning_threshold() * p_total then 'warning'::public.risk_state
    else 'safe'::public.risk_state
  end;
$$;

-- Overall (or subject-specific) counts for one student across every section they
-- were enrolled in when the class was held. Missing records count as missed.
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
    and p.role = 'student'
    and (p_subject is null or cs.subject_id = p_subject);
$$;

-- Counts restricted to one section and an optional date range, used by reports.
create or replace function private.student_section_counts(
  p_student uuid,
  p_section uuid,
  p_from date default null,
  p_to date default null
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
   and cs.date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
  left join public.attendance_records ar
    on ar.session_id = cs.id and ar.student_id = p_student
  where e.profile_id = p_student
    and e.section_id = p_section
    and (p_from is null or cs.date >= p_from)
    and (p_to is null or cs.date <= p_to);
$$;

-- Recompute one student's risk and notify only when they cross into a stricter
-- state. Recovery silently resets the stored state so a later drop notifies again.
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
  if not exists (select 1 from public.profiles where id = p_student and role = 'student') then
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

-- Statement-level safety nets for writes that bypass the RPCs (service role, SQL).
create or replace function private.trg_attendance_risk_new()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_student uuid;
begin
  if current_setting('app.risk_managed', true) = 'on' then
    return null;
  end if;

  for v_student in select distinct student_id from new_rows loop
    perform private.recompute_attendance_risk(v_student);
  end loop;

  return null;
end;
$$;

create or replace function private.trg_attendance_risk_old()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_student uuid;
begin
  if current_setting('app.risk_managed', true) = 'on' then
    return null;
  end if;

  for v_student in select distinct student_id from old_rows loop
    perform private.recompute_attendance_risk(v_student);
  end loop;

  return null;
end;
$$;

create trigger attendance_records_risk_insert
after insert on public.attendance_records
referencing new table as new_rows
for each statement execute function private.trg_attendance_risk_new();

create trigger attendance_records_risk_update
after update on public.attendance_records
referencing new table as new_rows
for each statement execute function private.trg_attendance_risk_new();

create trigger attendance_records_risk_delete
after delete on public.attendance_records
referencing old table as old_rows
for each statement execute function private.trg_attendance_risk_old();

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
      join public.profiles p on p.id = e.profile_id and p.role = 'student'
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
      join public.profiles p on p.id = e.profile_id and p.role = 'student'
      where e.section_id = v_row.section_id
        and v_row.date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
    loop
      perform private.recompute_attendance_risk(v_student);
    end loop;
  end loop;

  return null;
end;
$$;

create trigger class_sessions_risk_insert
after insert on public.class_sessions
referencing new table as new_rows
for each statement execute function private.trg_session_risk_new();

create trigger class_sessions_risk_update
after update on public.class_sessions
referencing new table as new_rows
for each statement execute function private.trg_session_risk_new();

create trigger class_sessions_risk_delete
after delete on public.class_sessions
referencing old table as old_rows
for each statement execute function private.trg_session_risk_old();
