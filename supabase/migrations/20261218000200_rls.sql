-- Authorization helpers, row-level security policies and table grants.
-- Reads go through RLS; every mutation goes through a security-definer RPC.

create or replace function private.is_admin()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.profiles
    where id = auth.uid() and role = 'admin'
  );
$$;

create or replace function private.is_rep_of(p_section uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1
    from public.profiles p
    join public.section_reps sr on sr.profile_id = p.id
    where p.id = auth.uid()
      and p.role in ('cr', 'lr')
      and p.section_id = p_section
      and sr.section_id = p_section
  );
$$;

create or replace function private.rep_section_id()
returns uuid
language sql
stable
security definer
set search_path = ''
as $$
  select sr.section_id
  from public.profiles p
  join public.section_reps sr on sr.profile_id = p.id
  where p.id = auth.uid() and p.role in ('cr', 'lr') and p.section_id = sr.section_id
  limit 1;
$$;

create or replace function private.is_enrolled_in(p_section uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.section_enrollments
    where profile_id = auth.uid() and section_id = p_section
  );
$$;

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
      where e.profile_id = p_profile and private.is_rep_of(e.section_id)
    )
    or exists (
      select 1 from public.profiles t
      where t.id = p_profile and t.role in ('cr', 'lr') and private.is_rep_of(t.section_id)
    );
$$;

create or replace function private.can_view_session(p_session uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.class_sessions cs
    where cs.id = p_session
      and (private.is_admin() or private.is_rep_of(cs.section_id))
  );
$$;

create or replace function private.actor_must_change_password()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce(
    (select must_change_password from public.profiles where id = auth.uid()),
    true
  );
$$;

create or replace function private.is_enrolled_on(p_profile uuid, p_section uuid, p_date date)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.section_enrollments e
    where e.profile_id = p_profile
      and e.section_id = p_section
      and p_date between e.started_on and coalesce(e.ended_on, 'infinity'::date)
  );
$$;

revoke all on function private.is_admin() from public, anon;
revoke all on function private.is_rep_of(uuid) from public, anon;
revoke all on function private.rep_section_id() from public, anon;
revoke all on function private.is_enrolled_in(uuid) from public, anon;
revoke all on function private.can_view_profile(uuid) from public, anon;
revoke all on function private.can_view_session(uuid) from public, anon;
revoke all on function private.actor_must_change_password() from public, anon;
revoke all on function private.is_enrolled_on(uuid, uuid, date) from public, anon;

grant execute on function private.is_admin() to authenticated;
grant execute on function private.is_rep_of(uuid) to authenticated;
grant execute on function private.rep_section_id() to authenticated;
grant execute on function private.is_enrolled_in(uuid) to authenticated;
grant execute on function private.can_view_profile(uuid) to authenticated;
grant execute on function private.can_view_session(uuid) to authenticated;
grant execute on function private.actor_must_change_password() to authenticated;
grant execute on function private.is_enrolled_on(uuid, uuid, date) to authenticated;

-- Enable RLS everywhere.
alter table public.sections enable row level security;
alter table public.profiles enable row level security;
alter table public.section_reps enable row level security;
alter table public.section_enrollments enable row level security;
alter table public.subjects enable row level security;
alter table public.timetable_slots enable row level security;
alter table public.holidays enable row level security;
alter table public.class_sessions enable row level security;
alter table public.attendance_records enable row level security;
alter table public.attendance_audit_log enable row level security;
alter table public.session_audit_log enable row level security;
alter table public.disputes enable row level security;
alter table public.passkeys enable row level security;
alter table public.trusted_devices enable row level security;
alter table public.push_subscriptions enable row level security;
alter table public.notifications enable row level security;
alter table public.notification_preferences enable row level security;
alter table public.notification_deliveries enable row level security;
alter table public.attendance_risk_state enable row level security;
alter table public.settings enable row level security;
alter table private.login_attempts enable row level security;
alter table private.webauthn_challenges enable row level security;
alter table private.integration_config enable row level security;

-- Read policies.
create policy sections_read on public.sections
  for select to authenticated using (true);

create policy profiles_read on public.profiles
  for select to authenticated using (private.can_view_profile(id));

create policy section_reps_read on public.section_reps
  for select to authenticated using (
    private.is_admin() or private.is_rep_of(section_id) or profile_id = auth.uid()
  );

create policy section_enrollments_read on public.section_enrollments
  for select to authenticated using (
    profile_id = auth.uid() or private.is_admin() or private.is_rep_of(section_id)
  );

create policy subjects_read on public.subjects
  for select to authenticated using (
    private.is_admin() or private.is_rep_of(section_id) or private.is_enrolled_in(section_id)
  );

create policy timetable_slots_read on public.timetable_slots
  for select to authenticated using (
    private.is_admin() or private.is_rep_of(section_id) or private.is_enrolled_in(section_id)
  );

create policy holidays_read on public.holidays
  for select to authenticated using (
    section_id is null or private.is_admin() or private.is_rep_of(section_id) or private.is_enrolled_in(section_id)
  );

create policy class_sessions_read on public.class_sessions
  for select to authenticated using (
    private.is_admin() or private.is_rep_of(section_id) or private.is_enrolled_in(section_id)
  );

create policy attendance_records_read on public.attendance_records
  for select to authenticated using (
    student_id = auth.uid() or private.can_view_session(session_id)
  );

create policy attendance_audit_read on public.attendance_audit_log
  for select to authenticated using (
    private.is_admin() or private.can_view_session(session_id)
  );

create policy session_audit_read on public.session_audit_log
  for select to authenticated using (
    private.is_admin() or private.can_view_session(session_id)
  );

create policy disputes_read on public.disputes
  for select to authenticated using (
    student_id = auth.uid()
    or private.is_admin()
    or exists (
      select 1
      from public.attendance_records ar
      join public.class_sessions cs on cs.id = ar.session_id
      where ar.id = disputes.record_id and private.is_rep_of(cs.section_id)
    )
  );

create policy passkeys_read on public.passkeys
  for select to authenticated using (profile_id = auth.uid() or private.is_admin());

create policy passkeys_delete on public.passkeys
  for delete to authenticated using (profile_id = auth.uid());

create policy trusted_devices_read on public.trusted_devices
  for select to authenticated using (profile_id = auth.uid() or private.is_admin());

create policy trusted_devices_delete on public.trusted_devices
  for delete to authenticated using (profile_id = auth.uid());

create policy push_subscriptions_read on public.push_subscriptions
  for select to authenticated using (profile_id = auth.uid());

create policy notifications_read on public.notifications
  for select to authenticated using (profile_id = auth.uid());

create policy notification_preferences_read on public.notification_preferences
  for select to authenticated using (profile_id = auth.uid());

create policy settings_read on public.settings
  for select to authenticated using (true);

-- Table privileges: authenticated may only read (plus delete their own passkeys/devices).
revoke all on all tables in schema public from anon, authenticated;

grant select on
  public.sections,
  public.profiles,
  public.section_reps,
  public.section_enrollments,
  public.subjects,
  public.timetable_slots,
  public.holidays,
  public.class_sessions,
  public.attendance_records,
  public.attendance_audit_log,
  public.session_audit_log,
  public.disputes,
  public.passkeys,
  public.trusted_devices,
  public.push_subscriptions,
  public.notifications,
  public.notification_preferences,
  public.settings
to authenticated;

grant delete on public.passkeys, public.trusted_devices to authenticated;

revoke all on private.login_attempts, private.webauthn_challenges, private.integration_config from anon, authenticated;
revoke all on all sequences in schema public from anon, authenticated;
