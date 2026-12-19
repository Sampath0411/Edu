-- Student Attendance core schema: enums, tables, constraints, indexes and row-level audit triggers.

create schema if not exists private;
revoke all on schema private from public;
grant usage on schema private to authenticated, service_role;

create type public.user_role as enum ('student', 'cr', 'lr', 'admin');
create type public.rep_type as enum ('CR', 'LR');
create type public.session_status as enum ('held', 'cancelled', 'holiday');
create type public.attendance_status as enum ('present', 'absent', 'od', 'medical');
create type public.dispute_status as enum ('pending', 'approved', 'rejected');
create type public.notification_type as enum (
  'attendance_warning',
  'attendance_danger',
  'daily_reminder',
  'dispute_approved',
  'dispute_rejected',
  'new_device',
  'general'
);
create type public.risk_state as enum ('neutral', 'safe', 'warning', 'danger');
create type public.delivery_channel as enum ('push', 'email');
create type public.delivery_status as enum ('pending', 'sent', 'failed', 'skipped');

create table public.sections (
  id uuid primary key default gen_random_uuid(),
  name text not null check (char_length(btrim(name)) between 1 and 80),
  year smallint not null check (year between 1 and 6),
  department text not null check (char_length(btrim(department)) between 1 and 120),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (name, year, department)
);

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  reg_no text not null unique
    check (reg_no = upper(btrim(reg_no)) and reg_no ~ '^[A-Z0-9][A-Z0-9._-]{2,31}$'),
  full_name text not null check (char_length(btrim(full_name)) between 2 and 120),
  role public.user_role not null default 'student',
  section_id uuid references public.sections (id) on delete restrict,
  contact_email text check (
    contact_email is null or contact_email ~* '^[^@\s]+@[^@\s]+\.[^@\s]+$'
  ),
  must_change_password boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check ((role = 'admin' and section_id is null) or (role <> 'admin' and section_id is not null))
);

create index profiles_section_idx on public.profiles (section_id);
create index profiles_role_idx on public.profiles (role);

create table public.section_reps (
  section_id uuid not null references public.sections (id) on delete cascade,
  profile_id uuid not null references public.profiles (id) on delete cascade,
  rep_type public.rep_type not null,
  created_at timestamptz not null default now(),
  primary key (section_id, profile_id),
  unique (profile_id),
  unique (section_id, rep_type)
);

create table public.section_enrollments (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid not null references public.profiles (id) on delete cascade,
  section_id uuid not null references public.sections (id) on delete restrict,
  started_on date not null,
  ended_on date,
  created_at timestamptz not null default now(),
  check (ended_on is null or ended_on >= started_on)
);

create unique index section_enrollments_active_idx
  on public.section_enrollments (profile_id) where ended_on is null;
create index section_enrollments_section_idx
  on public.section_enrollments (section_id, started_on, ended_on);
create index section_enrollments_profile_idx on public.section_enrollments (profile_id, started_on);

create table public.subjects (
  id uuid primary key default gen_random_uuid(),
  section_id uuid not null references public.sections (id) on delete cascade,
  name text not null check (char_length(btrim(name)) between 1 and 120),
  code text not null check (code = upper(btrim(code)) and char_length(code) between 2 and 16),
  faculty_name text check (faculty_name is null or char_length(btrim(faculty_name)) <= 120),
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (section_id, code),
  unique (id, section_id)
);

create index subjects_section_idx on public.subjects (section_id);

create table public.timetable_slots (
  id uuid primary key default gen_random_uuid(),
  section_id uuid not null references public.sections (id) on delete cascade,
  subject_id uuid not null,
  day_of_week smallint not null check (day_of_week between 1 and 7),
  period_no smallint not null check (period_no between 1 and 12),
  start_time time not null,
  end_time time not null,
  room text check (room is null or char_length(btrim(room)) <= 40),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (section_id, day_of_week, period_no),
  check (end_time > start_time),
  foreign key (subject_id, section_id) references public.subjects (id, section_id) on delete cascade
);

create index timetable_slots_subject_idx on public.timetable_slots (subject_id, section_id);
create index timetable_slots_section_day_idx on public.timetable_slots (section_id, day_of_week);

create table public.holidays (
  id uuid primary key default gen_random_uuid(),
  section_id uuid references public.sections (id) on delete cascade,
  date date not null,
  title text not null check (char_length(btrim(title)) between 1 and 120),
  created_by uuid references public.profiles (id) on delete set null,
  created_at timestamptz not null default now()
);

create unique index holidays_global_date_idx on public.holidays (date) where section_id is null;
create unique index holidays_section_date_idx on public.holidays (section_id, date) where section_id is not null;
create index holidays_date_idx on public.holidays (date);

create table public.class_sessions (
  id uuid primary key default gen_random_uuid(),
  section_id uuid not null references public.sections (id) on delete cascade,
  subject_id uuid not null,
  slot_id uuid references public.timetable_slots (id) on delete set null,
  date date not null,
  period_no smallint not null check (period_no between 1 and 12),
  start_time time,
  end_time time,
  room text check (room is null or char_length(btrim(room)) <= 40),
  status public.session_status not null default 'held',
  is_substitute boolean not null default false,
  created_by uuid references public.profiles (id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (section_id, date, period_no),
  check (
    (start_time is null and end_time is null)
    or (start_time is not null and end_time is not null and end_time > start_time)
  ),
  foreign key (subject_id, section_id) references public.subjects (id, section_id) on delete restrict
);

create index class_sessions_section_date_idx on public.class_sessions (section_id, date);
create index class_sessions_subject_date_idx on public.class_sessions (subject_id, date);
create index class_sessions_slot_idx on public.class_sessions (slot_id);
create index class_sessions_created_by_idx on public.class_sessions (created_by);

create table public.attendance_records (
  id uuid primary key default gen_random_uuid(),
  session_id uuid not null references public.class_sessions (id) on delete cascade,
  student_id uuid not null references public.profiles (id) on delete cascade,
  status public.attendance_status not null,
  marked_by uuid references public.profiles (id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (session_id, student_id)
);

create index attendance_records_student_session_idx
  on public.attendance_records (student_id, session_id);
create index attendance_records_student_idx on public.attendance_records (student_id);
create index attendance_records_marked_by_idx on public.attendance_records (marked_by);

create table public.attendance_audit_log (
  id bigint generated always as identity primary key,
  record_id uuid not null references public.attendance_records (id) on delete cascade,
  session_id uuid not null,
  student_id uuid not null,
  old_status public.attendance_status,
  new_status public.attendance_status,
  changed_by uuid references public.profiles (id) on delete set null,
  changed_at timestamptz not null default now(),
  reason text
);

create index attendance_audit_record_idx on public.attendance_audit_log (record_id, changed_at desc);
create index attendance_audit_changed_at_idx on public.attendance_audit_log (changed_at desc);
create index attendance_audit_session_idx on public.attendance_audit_log (session_id);
create index attendance_audit_student_idx on public.attendance_audit_log (student_id, changed_at desc);
create index attendance_audit_changed_by_idx on public.attendance_audit_log (changed_by);

create table public.session_audit_log (
  id bigint generated always as identity primary key,
  session_id uuid not null references public.class_sessions (id) on delete cascade,
  old_status public.session_status,
  new_status public.session_status,
  old_is_substitute boolean,
  new_is_substitute boolean,
  changed_by uuid references public.profiles (id) on delete set null,
  changed_at timestamptz not null default now(),
  reason text
);

create index session_audit_session_idx on public.session_audit_log (session_id, changed_at desc);
create index session_audit_changed_at_idx on public.session_audit_log (changed_at desc);

create table public.disputes (
  id uuid primary key default gen_random_uuid(),
  record_id uuid not null references public.attendance_records (id) on delete cascade,
  student_id uuid not null references public.profiles (id) on delete cascade,
  message text not null check (char_length(btrim(message)) between 5 and 1000),
  status public.dispute_status not null default 'pending',
  resolved_by uuid references public.profiles (id) on delete set null,
  resolved_at timestamptz,
  created_at timestamptz not null default now(),
  check ((status = 'pending' and resolved_at is null) or (status <> 'pending' and resolved_at is not null))
);

create unique index disputes_one_pending_per_record_idx
  on public.disputes (record_id) where status = 'pending';
create index disputes_student_idx on public.disputes (student_id, created_at desc);
create index disputes_status_idx on public.disputes (status, created_at);
create index disputes_resolved_by_idx on public.disputes (resolved_by);

create table public.passkeys (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid not null references public.profiles (id) on delete cascade,
  credential_id text not null unique,
  public_key text not null,
  counter bigint not null default 0 check (counter >= 0),
  transports jsonb not null default '[]'::jsonb,
  device_label text not null default 'This device' check (char_length(btrim(device_label)) between 1 and 60),
  backed_up boolean not null default false,
  created_at timestamptz not null default now(),
  last_used_at timestamptz
);

create index passkeys_profile_idx on public.passkeys (profile_id);

create table public.trusted_devices (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid not null references public.profiles (id) on delete cascade,
  visitor_hash text not null check (visitor_hash ~ '^[0-9a-f]{64}$'),
  user_agent text check (user_agent is null or char_length(user_agent) <= 400),
  first_seen timestamptz not null default now(),
  last_seen timestamptz not null default now(),
  unique (profile_id, visitor_hash)
);

create index trusted_devices_hash_idx on public.trusted_devices (visitor_hash, last_seen desc);
create index trusted_devices_profile_idx on public.trusted_devices (profile_id, last_seen desc);

create table public.push_subscriptions (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid not null references public.profiles (id) on delete cascade,
  endpoint text not null unique,
  p256dh text not null,
  auth text not null,
  user_agent text check (user_agent is null or char_length(user_agent) <= 400),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index push_subscriptions_profile_idx on public.push_subscriptions (profile_id);

create table public.notifications (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid not null references public.profiles (id) on delete cascade,
  type public.notification_type not null,
  title text not null check (char_length(title) between 1 and 160),
  body text not null check (char_length(body) between 1 and 1000),
  link text,
  data jsonb not null default '{}'::jsonb,
  read_at timestamptz,
  created_at timestamptz not null default now()
);

create index notifications_profile_created_idx on public.notifications (profile_id, created_at desc);
create index notifications_unread_idx on public.notifications (profile_id) where read_at is null;
create unique index notifications_daily_reminder_once_idx
  on public.notifications (profile_id, (data ->> 'reminder_date'))
  where type = 'daily_reminder';

create table public.notification_preferences (
  profile_id uuid primary key references public.profiles (id) on delete cascade,
  daily_reminder boolean not null default false,
  email_fallback boolean not null default true,
  updated_at timestamptz not null default now()
);

create table public.notification_deliveries (
  id bigint generated always as identity primary key,
  notification_id uuid not null references public.notifications (id) on delete cascade,
  channel public.delivery_channel not null,
  status public.delivery_status not null default 'pending',
  attempted_at timestamptz not null default now(),
  error text,
  unique (notification_id, channel)
);

create index notification_deliveries_pending_idx on public.notification_deliveries (status, attempted_at);

create table public.attendance_risk_state (
  profile_id uuid primary key references public.profiles (id) on delete cascade,
  state public.risk_state not null default 'neutral',
  updated_at timestamptz not null default now()
);

create table public.settings (
  key text primary key,
  value jsonb not null,
  description text,
  updated_at timestamptz not null default now(),
  updated_by uuid references public.profiles (id) on delete set null
);

insert into public.settings (key, value, description) values
  ('attendance_threshold', '75'::jsonb, 'Minimum attendance percentage required (1-100)'),
  ('warning_threshold', '80'::jsonb, 'Early-warning attendance percentage (must be >= attendance_threshold)'),
  ('excused_counts_present', 'true'::jsonb, 'Whether OD and medical leave count as attended'),
  ('timezone', '"Asia/Kolkata"'::jsonb, 'College timezone (IANA name) used for today, reminders and reports'),
  ('daily_reminder_time', '"07:00"'::jsonb, 'Local time for the optional daily timetable reminder (HH:MM)'),
  ('suspicious_window_days', '30'::jsonb, 'Look-back window for shared-device review');

create table private.login_attempts (
  user_id uuid primary key,
  failed_count integer not null default 0 check (failed_count >= 0),
  first_failed_at timestamptz,
  locked_until timestamptz,
  updated_at timestamptz not null default now()
);

create table private.webauthn_challenges (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid references public.profiles (id) on delete cascade,
  challenge text not null,
  kind text not null check (kind in ('registration', 'authentication')),
  expires_at timestamptz not null,
  consumed_at timestamptz,
  created_at timestamptz not null default now()
);

create index webauthn_challenges_expiry_idx on private.webauthn_challenges (expires_at);
create index webauthn_challenges_profile_idx on private.webauthn_challenges (profile_id);

create table private.integration_config (
  key text primary key,
  value text not null,
  updated_at timestamptz not null default now()
);

-- ---------------------------------------------------------------------------
-- Small trigger helpers
-- ---------------------------------------------------------------------------

create or replace function private.touch_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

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

  if new.role = 'student' and new.section_id is not null then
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
  if new.role <> 'student' then
    return new;
  end if;

  if old.role = 'student' and old.section_id is not distinct from new.section_id then
    return new;
  end if;

  if old.role = 'student' and old.section_id is not null then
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

create trigger profiles_touch_updated_at
before update on public.profiles
for each row execute function private.touch_updated_at();

create trigger profiles_after_insert
after insert on public.profiles
for each row execute function private.handle_new_profile();

create trigger profiles_sync_enrollment
after update of section_id, role on public.profiles
for each row execute function private.sync_student_enrollment();

create trigger sections_touch_updated_at
before update on public.sections
for each row execute function private.touch_updated_at();

create trigger subjects_touch_updated_at
before update on public.subjects
for each row execute function private.touch_updated_at();

create trigger timetable_slots_touch_updated_at
before update on public.timetable_slots
for each row execute function private.touch_updated_at();

create trigger class_sessions_touch_updated_at
before update on public.class_sessions
for each row execute function private.touch_updated_at();

create trigger attendance_records_touch_updated_at
before update on public.attendance_records
for each row execute function private.touch_updated_at();

create trigger push_subscriptions_touch_updated_at
before update on public.push_subscriptions
for each row execute function private.touch_updated_at();

create trigger notification_preferences_touch_updated_at
before update on public.notification_preferences
for each row execute function private.touch_updated_at();

-- ---------------------------------------------------------------------------
-- Audit triggers. They read app.audit_reason / app.actor_id when set by an RPC
-- or seed so every write carries a human-readable reason.
-- ---------------------------------------------------------------------------

create or replace function private.audit_attendance_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_actor uuid := coalesce(auth.uid(), nullif(current_setting('app.actor_id', true), '')::uuid);
  v_reason text := nullif(btrim(current_setting('app.audit_reason', true)), '');
begin
  if tg_op = 'INSERT' then
    insert into public.attendance_audit_log
      (record_id, session_id, student_id, old_status, new_status, changed_by, reason)
    values
      (new.id, new.session_id, new.student_id, null, new.status, v_actor, v_reason);
    return new;
  end if;

  if tg_op = 'UPDATE' and new.status is distinct from old.status then
    insert into public.attendance_audit_log
      (record_id, session_id, student_id, old_status, new_status, changed_by, reason)
    values
      (new.id, new.session_id, new.student_id, old.status, new.status, v_actor,
       coalesce(v_reason, 'Attendance updated'));
    return new;
  end if;

  return coalesce(new, old);
end;
$$;

create or replace function private.audit_session_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_actor uuid := coalesce(auth.uid(), nullif(current_setting('app.actor_id', true), '')::uuid);
  v_reason text := nullif(btrim(current_setting('app.audit_reason', true)), '');
begin
  if tg_op = 'INSERT' then
    insert into public.session_audit_log
      (session_id, old_status, new_status, old_is_substitute, new_is_substitute, changed_by, reason)
    values
      (new.id, null, new.status, null, new.is_substitute, v_actor, v_reason);
    return new;
  end if;

  if tg_op = 'UPDATE' and (
    new.status is distinct from old.status
    or new.is_substitute is distinct from old.is_substitute
  ) then
    insert into public.session_audit_log
      (session_id, old_status, new_status, old_is_substitute, new_is_substitute, changed_by, reason)
    values
      (new.id, old.status, new.status, old.is_substitute, new.is_substitute, v_actor,
       coalesce(v_reason, 'Class updated'));
    return new;
  end if;

  return coalesce(new, old);
end;
$$;

create trigger attendance_records_audit
after insert or update on public.attendance_records
for each row execute function private.audit_attendance_change();

create trigger class_sessions_audit
after insert or update on public.class_sessions
for each row execute function private.audit_session_change();
