-- One active login per account. The most recent sign-in claims the account;
-- older devices are refused by RLS/RPCs and signed out by the client.
--
-- The Supabase access token carries a `session_id` claim. We record the active
-- session per profile and enforce it in three layers:
--   1. a restrictive RLS policy on every public table,
--   2. private.assert_active_actor() and the few RPCs that skip it,
--   3. Edge Functions through requireCaller() (service_active_session_matches).
-- A new login always succeeds (latest login wins) and replaces the old session.

create table private.active_sessions (
  profile_id uuid primary key references public.profiles (id) on delete cascade,
  session_id uuid not null,
  claimed_at timestamptz not null default now(),
  last_seen_at timestamptz not null default now()
);

alter table private.active_sessions enable row level security;
revoke all on private.active_sessions from public, anon, authenticated;
grant select, insert, update, delete on private.active_sessions to service_role;

create or replace function private.jwt_session_id()
returns uuid
language sql
stable
set search_path = ''
as $$
  select nullif(
    (nullif(current_setting('request.jwt.claims', true), '')::jsonb) ->> 'session_id',
    ''
  )::uuid;
$$;

-- True when this JWT's session is the account's active session. Rows that have
-- never been claimed (e.g. sessions that predate this migration) are allowed
-- until their first claim, then only the matching session is allowed.
create or replace function private.session_is_active()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select case
    when auth.uid() is null then false
    else
      not exists (
        select 1 from private.active_sessions a where a.profile_id = auth.uid()
      )
      or exists (
        select 1 from private.active_sessions a
        where a.profile_id = auth.uid()
          and a.session_id = private.jwt_session_id()
      )
  end;
$$;

revoke all on function private.jwt_session_id() from public, anon, authenticated;
revoke all on function private.session_is_active() from public, anon, authenticated;
grant execute on function private.session_is_active() to authenticated;

-- ---------------------------------------------------------------------------
-- Client RPCs
-- ---------------------------------------------------------------------------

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
begin
  if v_uid is null then
    raise exception 'Sign in to continue.' using errcode = '42501';
  end if;
  if p_session_id is null then
    raise exception 'A session id is required.' using errcode = '22023';
  end if;

  if coalesce(p_force, false) then
    insert into private.active_sessions (profile_id, session_id, claimed_at, last_seen_at)
    values (v_uid, p_session_id, now(), now())
    on conflict (profile_id) do update
      set session_id = excluded.session_id,
          claimed_at = excluded.claimed_at,
          last_seen_at = excluded.last_seen_at;
  else
    insert into private.active_sessions (profile_id, session_id, claimed_at, last_seen_at)
    values (v_uid, p_session_id, now(), now())
    on conflict (profile_id) do nothing;

    update private.active_sessions
       set last_seen_at = now()
     where profile_id = v_uid and session_id = p_session_id;
  end if;

  return exists (
    select 1 from private.active_sessions
    where profile_id = v_uid and session_id = p_session_id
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
  select auth.uid() is not null and exists (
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
  v_count integer := 0;
begin
  if auth.uid() is null or p_session_id is null then
    return false;
  end if;

  delete from private.active_sessions
  where profile_id = auth.uid() and session_id = p_session_id;
  get diagnostics v_count = row_count;
  return v_count > 0;
end;
$$;

-- ---------------------------------------------------------------------------
-- Service-role helpers used by Edge Functions
-- ---------------------------------------------------------------------------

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
    and (
      not exists (select 1 from private.active_sessions a where a.profile_id = p_profile)
      or exists (
        select 1 from private.active_sessions a
        where a.profile_id = p_profile and a.session_id = p_session_id
      )
    );
$$;

create or replace function public.service_claim_active_session(
  p_profile uuid,
  p_session_id uuid
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
begin
  if p_profile is null or p_session_id is null then
    raise exception 'A profile and session id are required.' using errcode = '22023';
  end if;
  if not exists (select 1 from public.profiles where id = p_profile) then
    raise exception 'Profile not found.' using errcode = 'P0002';
  end if;

  insert into private.active_sessions (profile_id, session_id, claimed_at, last_seen_at)
  values (p_profile, p_session_id, now(), now())
  on conflict (profile_id) do update
    set session_id = excluded.session_id,
        claimed_at = excluded.claimed_at,
        last_seen_at = excluded.last_seen_at;

  return true;
end;
$$;

revoke all on function public.claim_active_session(uuid, boolean) from public, anon;
revoke all on function public.check_active_session(uuid) from public, anon;
revoke all on function public.release_active_session(uuid) from public, anon;
grant execute on function public.claim_active_session(uuid, boolean) to authenticated;
grant execute on function public.check_active_session(uuid) to authenticated;
grant execute on function public.release_active_session(uuid) to authenticated;

revoke all on function public.service_active_session_matches(uuid, uuid) from public, anon, authenticated;
revoke all on function public.service_claim_active_session(uuid, uuid) from public, anon, authenticated;
grant execute on function public.service_active_session_matches(uuid, uuid) to service_role;
grant execute on function public.service_claim_active_session(uuid, uuid) to service_role;

-- ---------------------------------------------------------------------------
-- Enforce the active session in security-definer RPCs too
-- ---------------------------------------------------------------------------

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
  if not private.session_is_active() then
    raise exception 'This account was signed in on another device. Sign in again to continue.' using errcode = '42501';
  end if;
  if private.actor_must_change_password() then
    raise exception 'Change your temporary password before continuing.' using errcode = '42501';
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
  if not private.session_is_active() then
    raise exception 'This account was signed in on another device. Sign in again to continue.' using errcode = '42501';
  end if;
  update public.profiles set must_change_password = false where id = auth.uid();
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
  if not private.session_is_active() then
    raise exception 'This account was signed in on another device. Sign in again to continue.' using errcode = '42501';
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
  if not private.session_is_active() then
    raise exception 'This account was signed in on another device. Sign in again to continue.' using errcode = '42501';
  end if;

  delete from public.push_subscriptions
  where profile_id = auth.uid() and endpoint = p_endpoint;

  get diagnostics v_count = row_count;
  return v_count;
end;
$$;

-- ---------------------------------------------------------------------------
-- Restrictive RLS guard on every public table (ANDs with existing policies)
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
  end loop;
end;
$$;
