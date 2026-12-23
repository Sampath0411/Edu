-- Security hardening from the full audit:
--   1. Fail-closed single-device session checks (no row = no access).
--   2. claim_active_session derives the session id from the JWT and only lets
--      a freshly authenticated token replace another device's session.
--   3. must_change_password is enforced in RLS, not just inside RPCs.
--   4. The session/password guards are applied to every public table,
--      including tables added after the original session migration.
--   5. Representatives can only move students who are currently enrolled in
--      their own section, on today's date.
--   6. can_view_profile honours ended enrollments.
--   7. Push subscription endpoints cannot be taken over by another account.
--   8. Attendance batches, reasons and room names are bounded.
--   9. Password lockout attempts are serialized across concurrent requests.
--  10. Service-role rate limiting for public auth Edge Functions.

-- ---------------------------------------------------------------------------
-- 1. Fail-closed session checks
-- ---------------------------------------------------------------------------

create or replace function private.session_is_active()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select
    auth.uid() is not null
    and private.jwt_session_id() is not null
    and exists (
      select 1 from private.active_sessions a
      where a.profile_id = auth.uid()
        and a.session_id = private.jwt_session_id()
    );
$$;

revoke all on function private.session_is_active() from public, anon, authenticated;
grant execute on function private.session_is_active() to authenticated;

-- True when the token's amr list contains an authentication timestamp within
-- the allowed window. Supabase access tokens carry this claim on every token
-- minted for a sign-in; refreshed tokens keep the original authentication time,
-- so an old device cannot use a refreshed token to force-claim the account.
create or replace function private.jwt_has_recent_auth(p_max_age interval default interval '5 minutes')
returns boolean
language sql
stable
set search_path = ''
as $$
  with claims as (
    select nullif(current_setting('request.jwt.claims', true), '')::jsonb as c
  ),
  amr as (
    select e
    from claims, jsonb_array_elements(coalesce(c -> 'amr', '[]'::jsonb)) e
  ),
  stamps as (
    select case
             when jsonb_typeof(e -> 'timestamp') = 'number' then (e ->> 'timestamp')::double precision
             when jsonb_typeof(e -> 'timestamp') = 'string'
               and (e ->> 'timestamp') ~ '^[0-9]+(\.[0-9]+)?$' then (e ->> 'timestamp')::double precision
             else null
           end as ts
    from amr
  )
  select coalesce(
    max(ts) is not null
      and to_timestamp(max(ts)) <= now() + interval '60 seconds'
      and to_timestamp(max(ts)) >= now() - p_max_age,
    false
  )
  from stamps;
$$;

revoke all on function private.jwt_has_recent_auth(interval) from public, anon, authenticated;

create or replace function public.claim_active_session(
  p_session_id uuid,
  p_force boolean default false
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_sid uuid := private.jwt_session_id();
  v_current uuid;
  v_fresh boolean := private.jwt_has_recent_auth();
begin
  if v_uid is null then
    raise exception 'Sign in to continue.' using errcode = '42501';
  end if;
  if v_sid is null then
    raise exception 'Sign in again to continue.' using errcode = '42501';
  end if;
  if p_session_id is not null and p_session_id <> v_sid then
    raise exception 'That session does not match this sign-in.' using errcode = '42501';
  end if;

  select session_id into v_current
  from private.active_sessions
  where profile_id = v_uid
  for update;

  if v_current = v_sid then
    update private.active_sessions
    set last_seen_at = now()
    where profile_id = v_uid;
    return true;
  end if;

  if v_current is not null then
    if not coalesce(p_force, false) then
      return false;
    end if;
    if not v_fresh then
      raise exception 'Sign in again to continue on this device.' using errcode = '42501';
    end if;
    update private.active_sessions
    set session_id = v_sid,
        claimed_at = now(),
        last_seen_at = now()
    where profile_id = v_uid;
    return true;
  end if;

  -- No active session row. Only a fresh sign-in may establish one, so a
  -- released / cleared account cannot be silently reclaimed by an old token.
  if not v_fresh then
    if coalesce(p_force, false) then
      raise exception 'Sign in again to continue on this device.' using errcode = '42501';
    end if;
    return false;
  end if;

  insert into private.active_sessions (profile_id, session_id, claimed_at, last_seen_at)
  values (v_uid, v_sid, now(), now())
  on conflict (profile_id) do update
    set session_id = excluded.session_id,
        claimed_at = excluded.claimed_at,
        last_seen_at = excluded.last_seen_at
    where private.active_sessions.session_id = excluded.session_id;

  return exists (
    select 1 from private.active_sessions
    where profile_id = v_uid and session_id = v_sid
  );
end;
$$;

create or replace function public.check_active_session(p_session_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select
    auth.uid() is not null
    and p_session_id is not null
    and p_session_id = private.jwt_session_id()
    and exists (
      select 1 from private.active_sessions
      where profile_id = auth.uid() and session_id = p_session_id
    );
$$;

create or replace function public.release_active_session(p_session_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_sid uuid := private.jwt_session_id();
  v_count integer := 0;
begin
  if v_uid is null or v_sid is null then
    return false;
  end if;
  if p_session_id is not null and p_session_id <> v_sid then
    return false;
  end if;

  delete from private.active_sessions
  where profile_id = v_uid and session_id = v_sid;
  get diagnostics v_count = row_count;
  return v_count > 0;
end;
$$;

create or replace function public.service_active_session_matches(
  p_profile uuid,
  p_session_id uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select
    p_profile is not null
    and p_session_id is not null
    and exists (
      select 1 from private.active_sessions a
      where a.profile_id = p_profile and a.session_id = p_session_id
    );
$$;

revoke all on function public.claim_active_session(uuid, boolean) from public, anon;
revoke all on function public.check_active_session(uuid) from public, anon;
revoke all on function public.release_active_session(uuid) from public, anon;
grant execute on function public.claim_active_session(uuid, boolean) to authenticated;
grant execute on function public.check_active_session(uuid) to authenticated;
grant execute on function public.release_active_session(uuid) to authenticated;

revoke all on function public.service_active_session_matches(uuid, uuid) from public, anon, authenticated;
grant execute on function public.service_active_session_matches(uuid, uuid) to service_role;

-- ---------------------------------------------------------------------------
-- 2. RLS guards on every public table: active session + password change
-- ---------------------------------------------------------------------------

do $$
declare
  t record;
begin
  for t in
    select c.relname
    from pg_class c
    join pg_namespace n on n.oid = c.relnamespace
    where n.nspname = 'public'
      and c.relkind = 'r'
      and c.relrowsecurity
  loop
    execute format('drop policy if exists session_guard on public.%I', t.relname);
    execute format(
      'create policy session_guard on public.%I as restrictive for all to authenticated '
      'using (private.session_is_active()) with check (private.session_is_active())',
      t.relname
    );

    execute format('drop policy if exists password_guard on public.%I', t.relname);
    if t.relname = 'profiles' then
      -- A user with a temporary password may read only their own profile row.
      execute
        'create policy password_guard on public.profiles as restrictive for all to authenticated '
        'using (not private.actor_must_change_password() or id = auth.uid()) '
        'with check (not private.actor_must_change_password() or id = auth.uid())';
    else
      execute format(
        'create policy password_guard on public.%I as restrictive for all to authenticated '
        'using (not private.actor_must_change_password()) '
        'with check (not private.actor_must_change_password())',
        t.relname
      );
    end if;
  end loop;
end;
$$;

-- ---------------------------------------------------------------------------
-- 3. can_view_profile: only active enrollments
-- ---------------------------------------------------------------------------

create or replace function private.can_view_profile(p_profile uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select
    p_profile = auth.uid()
    or private.is_admin()
    or exists (
      select 1 from public.section_enrollments e
      where e.profile_id = p_profile
        and e.ended_on is null
        and private.is_rep_of(e.section_id)
    )
    or exists (
      select 1 from public.profiles t
      where t.id = p_profile and t.role in ('cr', 'lr') and private.is_rep_of(t.section_id)
    );
$$;

revoke all on function private.can_view_profile(uuid) from public, anon;
grant execute on function private.can_view_profile(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- 4. rep_move_student: only students currently enrolled in the caller's section
-- ---------------------------------------------------------------------------

create or replace function public.rep_move_student(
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
  v_caller_section uuid;
  v_student public.profiles%rowtype;
  v_old_section uuid;
  v_started date;
  v_effective date := coalesce(p_effective_on, current_date);
  v_target_name text;
begin
  perform private.assert_active_actor();
  v_caller_section := private.rep_section_id();
  if v_caller_section is null then
    raise exception 'Only a CR or LR can move students.' using errcode = '42501';
  end if;

  select * into v_student from public.profiles where id = p_student_id for update;
  if not found or v_student.role <> 'student' then
    raise exception 'Student not found.';
  end if;

  select name into v_target_name from public.sections where id = p_section_id;
  if not found then
    raise exception 'Target section not found.';
  end if;
  if v_student.section_id = p_section_id then
    raise exception 'The student is already in that section.';
  end if;
  if v_student.section_id is distinct from v_caller_section then
    raise exception 'You can only move students out of your own section.' using errcode = '42501';
  end if;
  if not exists (
    select 1 from public.section_enrollments e
    where e.profile_id = p_student_id
      and e.section_id = v_caller_section
      and e.ended_on is null
  ) then
    raise exception 'That student is not currently enrolled in your section.' using errcode = '42501';
  end if;
  if v_effective > current_date then
    raise exception 'The effective date cannot be in the future.';
  end if;
  if v_effective < current_date then
    raise exception 'The effective date cannot be in the past.';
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

  insert into public.notifications (profile_id, type, title, body, link, data)
  values (
    p_student_id,
    'general',
    'You were moved to a new section',
    'Your section has been changed to ' || v_target_name || '.',
    '/',
    jsonb_build_object(
      'from_section_id', v_old_section,
      'to_section_id', p_section_id,
      'moved_by', auth.uid()
    )
  );

  return jsonb_build_object(
    'student_id', p_student_id,
    'from_section_id', v_old_section,
    'to_section_id', p_section_id,
    'effective_on', v_effective
  );
end;
$$;

revoke all on function public.rep_move_student(uuid, uuid, date) from public, anon;
grant execute on function public.rep_move_student(uuid, uuid, date) to authenticated;

-- ---------------------------------------------------------------------------
-- 5. Push subscriptions: endpoint belongs to one account
-- ---------------------------------------------------------------------------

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
  v_owner uuid;
begin
  perform private.assert_active_actor();

  if v_endpoint is null or v_endpoint not like 'https://%' or char_length(v_endpoint) > 2048 then
    raise exception 'That push endpoint is not valid.';
  end if;
  if v_p256dh is null or char_length(v_p256dh) > 512 or v_auth is null or char_length(v_auth) > 512 then
    raise exception 'Push subscription keys are not valid.';
  end if;

  select profile_id into v_owner
  from public.push_subscriptions
  where endpoint = v_endpoint
  for update;

  if found and v_owner <> v_uid then
    raise exception 'That push subscription belongs to another account.' using errcode = '42501';
  end if;

  insert into public.push_subscriptions (profile_id, endpoint, p256dh, auth, user_agent)
  values (v_uid, v_endpoint, v_p256dh, v_auth, left(coalesce(p_user_agent, ''), 400))
  on conflict (endpoint) do update
  set p256dh = excluded.p256dh,
      auth = excluded.auth,
      user_agent = excluded.user_agent,
      updated_at = now()
  where public.push_subscriptions.profile_id = v_uid;

  return jsonb_build_object('endpoint', v_endpoint);
end;
$$;

revoke all on function public.register_push_subscription(text, text, text, text) from public, anon;
grant execute on function public.register_push_subscription(text, text, text, text) to authenticated;

-- ---------------------------------------------------------------------------
-- 6. Bounds on attendance batches
-- ---------------------------------------------------------------------------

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
  if jsonb_array_length(p_records) > 500 then
    raise exception 'Too many attendance records in one batch.';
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

  if char_length(v_reason) > 300 then
    raise exception 'The reason must be 300 characters or fewer.';
  end if;
  if v_room is not null and char_length(v_room) > 80 then
    raise exception 'The room name must be 80 characters or fewer.';
  end if;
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

revoke all on function public.save_attendance_batch(uuid, jsonb, jsonb, text) from public, anon;
grant execute on function public.save_attendance_batch(uuid, jsonb, jsonb, text) to authenticated;

-- ---------------------------------------------------------------------------
-- 7. Password lockout: serialize concurrent verification attempts per user
-- ---------------------------------------------------------------------------

create or replace function public.hook_password_verification_attempt(event jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user uuid := nullif(event ->> 'user_id', '')::uuid;
  v_valid boolean := coalesce((event ->> 'valid')::boolean, false);
  v_attempt private.login_attempts%rowtype;
  v_minutes integer;
  v_max_attempts constant integer := 5;
begin
  if v_user is null then
    return jsonb_build_object('decision', 'continue');
  end if;

  -- Serialize attempts for this user so parallel guesses cannot race the
  -- read-then-insert path and reset the failure streak.
  perform pg_advisory_xact_lock(hashtext('login_attempt:' || v_user::text));

  select * into v_attempt
  from private.login_attempts
  where user_id = v_user
  for update;

  if found and v_attempt.locked_until is not null and v_attempt.locked_until > now() then
    v_minutes := greatest(1, ceil(extract(epoch from (v_attempt.locked_until - now())) / 60.0)::integer);
    return jsonb_build_object(
      'decision', 'reject',
      'message', 'Too many attempts. Try again in ' || v_minutes || ' minute' || case when v_minutes = 1 then '' else 's' end || '.',
      'should_logout_user', false
    );
  end if;

  if v_valid then
    delete from private.login_attempts where user_id = v_user;
    return jsonb_build_object('decision', 'continue');
  end if;

  -- Invalid password while no active lock exists. Start or extend the streak.
  if not found or v_attempt.locked_until is not null then
    insert into private.login_attempts (user_id, failed_count, first_failed_at, locked_until, updated_at)
    values (v_user, 1, now(), null, now())
    on conflict (user_id) do update
    set failed_count = 1, first_failed_at = now(), locked_until = null, updated_at = now();
    return jsonb_build_object('decision', 'continue');
  end if;

  v_attempt.failed_count := v_attempt.failed_count + 1;

  if v_attempt.failed_count >= v_max_attempts then
    update private.login_attempts
    set failed_count = v_attempt.failed_count,
        locked_until = now() + interval '10 minutes',
        updated_at = now()
    where user_id = v_user;

    return jsonb_build_object(
      'decision', 'reject',
      'message', 'Too many attempts. Try again in 10 minutes.',
      'should_logout_user', false
    );
  end if;

  update private.login_attempts
  set failed_count = v_attempt.failed_count, updated_at = now()
  where user_id = v_user;

  return jsonb_build_object('decision', 'continue');
end;
$$;

revoke all on function public.hook_password_verification_attempt(jsonb) from public, anon, authenticated;

do $$
begin
  if exists (select 1 from pg_roles where rolname = 'supabase_auth_admin') then
    grant usage on schema private to supabase_auth_admin;
    grant execute on function public.hook_password_verification_attempt(jsonb) to supabase_auth_admin;
  end if;
end;
$$;

-- ---------------------------------------------------------------------------
-- 8. Service-role rate limiting for public auth Edge Functions
-- ---------------------------------------------------------------------------

create table if not exists private.auth_rate_limits (
  bucket text primary key,
  window_start timestamptz not null default now(),
  hits integer not null default 0
);

alter table private.auth_rate_limits enable row level security;
revoke all on private.auth_rate_limits from public, anon, authenticated;
grant select, insert, update, delete on private.auth_rate_limits to service_role;

create or replace function public.service_auth_rate_limit(
  p_key text,
  p_limit integer default 20,
  p_window_seconds integer default 60
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_key text := left(btrim(coalesce(p_key, '')), 240);
  v_limit integer := least(greatest(coalesce(p_limit, 20), 1), 10000);
  v_window integer := least(greatest(coalesce(p_window_seconds, 60), 1), 86400);
  v_now timestamptz := clock_timestamp();
  v_hits integer;
begin
  if v_key = '' then
    return false;
  end if;

  if random() < 0.02 then
    delete from private.auth_rate_limits where window_start < now() - interval '1 day';
  end if;

  insert into private.auth_rate_limits (bucket, window_start, hits)
  values (v_key, v_now, 1)
  on conflict (bucket) do update
  set hits = case
               when private.auth_rate_limits.window_start < v_now - make_interval(secs => v_window) then 1
               else private.auth_rate_limits.hits + 1
             end,
      window_start = case
                       when private.auth_rate_limits.window_start < v_now - make_interval(secs => v_window) then v_now
                       else private.auth_rate_limits.window_start
                     end
  returning hits into v_hits;

  return v_hits <= v_limit;
end;
$$;

revoke all on function public.service_auth_rate_limit(text, integer, integer) from public, anon, authenticated;
grant execute on function public.service_auth_rate_limit(text, integer, integer) to service_role;
