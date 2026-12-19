-- Security-definer RPCs for marking, edits, disputes and personal settings.

create or replace function private.assert_active_actor()
returns void
language plpgsql
stable
security definer
set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'Sign in to continue.' using errcode = '42501';
  end if;
  if private.actor_must_change_password() then
    raise exception 'Change your temporary password before continuing.' using errcode = '42501';
  end if;
end;
$$;

create or replace function private.assert_section_manager(p_section uuid)
returns void
language plpgsql
stable
security definer
set search_path = ''
as $$
begin
  perform private.assert_active_actor();
  if not (private.is_admin() or private.is_rep_of(p_section)) then
    raise exception 'You can only manage your own section.' using errcode = '42501';
  end if;
end;
$$;

create or replace function public.complete_password_change()
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'Sign in to continue.' using errcode = '42501';
  end if;
  update public.profiles set must_change_password = false where id = auth.uid();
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

  if v_role is distinct from 'student' then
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
    join public.profiles p on p.id = e.profile_id and p.role = 'student'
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
    join public.profiles p on p.id = e.profile_id and p.role = 'student'
    where e.section_id = p_section_id
      and v_date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
  loop
    perform private.recompute_attendance_risk(v_student);
  end loop;

  return jsonb_build_object('session_id', v_session_id, 'status', p_status);
end;
$$;

create or replace function public.update_attendance_record(
  p_record_id uuid,
  p_status public.attendance_status,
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
  v_student_id uuid;
  v_section_id uuid;
  v_old public.attendance_status;
  v_reason text := nullif(btrim(coalesce(p_reason, '')), '');
begin
  perform private.assert_active_actor();

  if v_reason is null or char_length(v_reason) < 3 then
    raise exception 'Give a short reason for editing attendance.';
  end if;

  select ar.session_id, ar.student_id, ar.status, cs.section_id
  into v_session_id, v_student_id, v_old, v_section_id
  from public.attendance_records ar
  join public.class_sessions cs on cs.id = ar.session_id
  where ar.id = p_record_id
  for update of ar;

  if not found then
    raise exception 'Attendance record not found.';
  end if;

  if not (private.is_admin() or private.is_rep_of(v_section_id)) then
    raise exception 'You can only edit attendance for your own section.' using errcode = '42501';
  end if;

  if v_old = p_status then
    return jsonb_build_object('updated', false, 'record_id', p_record_id, 'status', p_status);
  end if;

  perform set_config('app.risk_managed', 'on', true);
  perform set_config('app.audit_reason', v_reason, true);
  perform set_config('app.actor_id', v_actor::text, true);

  update public.attendance_records
  set status = p_status, marked_by = v_actor
  where id = p_record_id;

  perform set_config('app.risk_managed', 'off', true);
  perform private.recompute_attendance_risk(v_student_id);

  return jsonb_build_object('updated', true, 'record_id', p_record_id, 'status', p_status);
end;
$$;

create or replace function public.submit_dispute(p_record_id uuid, p_message text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_student uuid;
  v_attendance public.attendance_status;
  v_session_status public.session_status;
  v_message text := nullif(btrim(coalesce(p_message, '')), '');
  v_id uuid;
begin
  perform private.assert_active_actor();

  if v_message is null or char_length(v_message) < 5 or char_length(v_message) > 1000 then
    raise exception 'Explain briefly why this absence is wrong (5 to 1000 characters).';
  end if;

  select ar.student_id, ar.status, cs.status
  into v_student, v_attendance, v_session_status
  from public.attendance_records ar
  join public.class_sessions cs on cs.id = ar.session_id
  where ar.id = p_record_id;

  if not found or v_student <> v_uid then
    raise exception 'That attendance record is not yours.' using errcode = '42501';
  end if;
  if v_attendance <> 'absent' then
    raise exception 'Only an absent mark can be disputed.';
  end if;
  if v_session_status <> 'held' then
    raise exception 'Only a held class can be disputed.';
  end if;
  if exists (
    select 1 from public.disputes where record_id = p_record_id and status = 'pending'
  ) then
    raise exception 'A dispute is already open for this class.';
  end if;

  insert into public.disputes (record_id, student_id, message)
  values (p_record_id, v_uid, v_message)
  returning id into v_id;

  return jsonb_build_object('dispute_id', v_id, 'status', 'pending');
end;
$$;

create or replace function public.resolve_dispute(p_dispute_id uuid, p_approve boolean)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_actor uuid := auth.uid();
  v_dispute public.disputes%rowtype;
  v_record public.attendance_records%rowtype;
  v_session public.class_sessions%rowtype;
  v_subject_name text;
  v_section_id uuid;
  v_status public.dispute_status;
  v_when text;
begin
  perform private.assert_active_actor();

  select * into v_dispute
  from public.disputes
  where id = p_dispute_id
  for update;

  if not found then
    raise exception 'Dispute not found.';
  end if;
  if v_dispute.status <> 'pending' then
    raise exception 'This dispute has already been resolved.';
  end if;

  select * into v_record from public.attendance_records where id = v_dispute.record_id;
  select * into v_session from public.class_sessions where id = v_record.session_id;
  v_section_id := v_session.section_id;

  if not (private.is_admin() or private.is_rep_of(v_section_id)) then
    raise exception 'You can only resolve disputes for your own section.' using errcode = '42501';
  end if;

  select s.name into v_subject_name from public.subjects s where s.id = v_session.subject_id;
  v_when := to_char(v_session.date, 'DD Mon') || ' (period ' || v_session.period_no || ')';

  if coalesce(p_approve, false) then
    v_status := 'approved';

    perform set_config('app.risk_managed', 'on', true);
    perform set_config('app.audit_reason', 'Dispute approved', true);
    perform set_config('app.actor_id', v_actor::text, true);

    update public.attendance_records
    set status = 'present', marked_by = v_actor
    where id = v_record.id and status is distinct from 'present';

    perform set_config('app.risk_managed', 'off', true);
    perform private.recompute_attendance_risk(v_dispute.student_id);

    insert into public.notifications (profile_id, type, title, body, link, data)
    values (
      v_dispute.student_id,
      'dispute_approved',
      'Dispute approved',
      'Your absence in ' || coalesce(v_subject_name, 'class') || ' on ' || v_when
        || ' is now marked present.',
      '/calendar',
      jsonb_build_object('dispute_id', v_dispute.id, 'record_id', v_record.id, 'status', 'approved')
    );
  else
    v_status := 'rejected';

    insert into public.notifications (profile_id, type, title, body, link, data)
    values (
      v_dispute.student_id,
      'dispute_rejected',
      'Dispute not approved',
      'Your dispute for ' || coalesce(v_subject_name, 'class') || ' on ' || v_when
        || ' was reviewed and not approved. Talk to your CR or LR if you have more details.',
      '/calendar',
      jsonb_build_object('dispute_id', v_dispute.id, 'record_id', v_record.id, 'status', 'rejected')
    );
  end if;

  update public.disputes
  set status = v_status, resolved_by = v_actor, resolved_at = now()
  where id = v_dispute.id;

  return jsonb_build_object('dispute_id', v_dispute.id, 'status', v_status);
end;
$$;

create or replace function public.mark_notifications_read(p_ids uuid[] default null)
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_count integer;
begin
  if auth.uid() is null then
    raise exception 'Sign in to continue.' using errcode = '42501';
  end if;

  update public.notifications
  set read_at = now()
  where profile_id = auth.uid()
    and read_at is null
    and (p_ids is null or id = any (p_ids));

  get diagnostics v_count = row_count;
  return v_count;
end;
$$;

create or replace function public.update_notification_preferences(
  p_daily_reminder boolean,
  p_email_fallback boolean
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_row public.notification_preferences%rowtype;
begin
  perform private.assert_active_actor();

  insert into public.notification_preferences (profile_id, daily_reminder, email_fallback)
  values (v_uid, coalesce(p_daily_reminder, false), coalesce(p_email_fallback, true))
  on conflict (profile_id) do update
  set daily_reminder = excluded.daily_reminder,
      email_fallback = excluded.email_fallback,
      updated_at = now()
  returning * into v_row;

  return jsonb_build_object(
    'daily_reminder', v_row.daily_reminder,
    'email_fallback', v_row.email_fallback
  );
end;
$$;

create or replace function public.register_push_subscription(
  p_endpoint text,
  p_p256dh text,
  p_auth text,
  p_user_agent text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_endpoint text := nullif(btrim(coalesce(p_endpoint, '')), '');
  v_p256dh text := nullif(btrim(coalesce(p_p256dh, '')), '');
  v_auth text := nullif(btrim(coalesce(p_auth, '')), '');
begin
  perform private.assert_active_actor();

  if v_endpoint is null or v_endpoint not like 'https://%' or char_length(v_endpoint) > 2048 then
    raise exception 'That push endpoint is not valid.';
  end if;
  if v_p256dh is null or char_length(v_p256dh) > 512 or v_auth is null or char_length(v_auth) > 512 then
    raise exception 'Push subscription keys are not valid.';
  end if;

  insert into public.push_subscriptions (profile_id, endpoint, p256dh, auth, user_agent)
  values (v_uid, v_endpoint, v_p256dh, v_auth, left(coalesce(p_user_agent, ''), 400))
  on conflict (endpoint) do update
  set profile_id = excluded.profile_id,
      p256dh = excluded.p256dh,
      auth = excluded.auth,
      user_agent = excluded.user_agent,
      updated_at = now();

  return jsonb_build_object('endpoint', v_endpoint);
end;
$$;

create or replace function public.remove_push_subscription(p_endpoint text)
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_count integer;
begin
  if auth.uid() is null then
    raise exception 'Sign in to continue.' using errcode = '42501';
  end if;

  delete from public.push_subscriptions
  where profile_id = auth.uid() and endpoint = p_endpoint;

  get diagnostics v_count = row_count;
  return v_count;
end;
$$;
