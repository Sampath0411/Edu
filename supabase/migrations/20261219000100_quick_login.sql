-- Fingerprint-bound quick sign-in ("Continue as … on this device").
--
-- After a successful password or passkey sign-in the browser can enrol a
-- long-lived random device token. The server stores only its SHA-256 hash and
-- binds it to the HMAC of the FingerprintJS visitor id (the same hash used for
-- trusted_devices). Signing in with the token requires both the token and a
-- matching device hash, and the user can revoke it from Settings. The token
-- never bypasses RLS: it only mints a normal Supabase session.

create table private.quick_login_devices (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid not null references public.profiles (id) on delete cascade,
  token_hash text not null unique check (token_hash ~ '^[0-9a-f]{64}$'),
  visitor_hash text not null check (visitor_hash ~ '^[0-9a-f]{64}$'),
  user_agent text check (user_agent is null or char_length(user_agent) <= 400),
  created_at timestamptz not null default now(),
  last_used_at timestamptz,
  expires_at timestamptz not null,
  revoked_at timestamptz
);

create index quick_login_devices_profile_idx on private.quick_login_devices (profile_id);
create index quick_login_devices_visitor_idx on private.quick_login_devices (profile_id, visitor_hash);

alter table private.quick_login_devices enable row level security;
revoke all on private.quick_login_devices from public, anon, authenticated;
grant select, insert, update, delete on private.quick_login_devices to service_role;

-- ---------------------------------------------------------------------------
-- Service-role RPCs (called by the quick-login Edge Function only)
-- ---------------------------------------------------------------------------

create or replace function public.quick_login_create(
  p_profile uuid,
  p_token_hash text,
  p_visitor_hash text,
  p_user_agent text,
  p_ttl_days integer default 30
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_expires timestamptz;
  v_ttl integer := least(greatest(coalesce(p_ttl_days, 30), 1), 90);
begin
  if p_token_hash is null or p_token_hash !~ '^[0-9a-f]{64}$' then
    raise exception 'Invalid quick-login token.';
  end if;
  if p_visitor_hash is null or p_visitor_hash !~ '^[0-9a-f]{64}$' then
    raise exception 'Invalid device hash.';
  end if;
  if not exists (select 1 from public.profiles where id = p_profile) then
    raise exception 'Profile not found.';
  end if;

  -- One active quick-login token per profile + browser.
  update private.quick_login_devices
  set revoked_at = now()
  where profile_id = p_profile
    and visitor_hash = p_visitor_hash
    and revoked_at is null;

  -- Housekeeping: tokens that expired or were revoked more than 30 days ago.
  delete from private.quick_login_devices
  where (expires_at < now() - interval '30 days')
     or (revoked_at is not null and revoked_at < now() - interval '30 days');

  v_expires := now() + make_interval(days => v_ttl);
  insert into private.quick_login_devices (profile_id, token_hash, visitor_hash, user_agent, expires_at)
  values (p_profile, p_token_hash, p_visitor_hash, left(coalesce(p_user_agent, ''), 400), v_expires);

  return jsonb_build_object('expires_at', v_expires);
end;
$$;

create or replace function public.quick_login_lookup(
  p_token_hash text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_row private.quick_login_devices%rowtype;
  v_profile public.profiles%rowtype;
begin
  if p_token_hash is null or p_token_hash !~ '^[0-9a-f]{64}$' then
    return jsonb_build_object('ok', false);
  end if;

  select * into v_row
  from private.quick_login_devices
  where token_hash = p_token_hash
    and revoked_at is null
    and expires_at > now()
  limit 1;
  if not found then
    return jsonb_build_object('ok', false);
  end if;

  select * into v_profile from public.profiles where id = v_row.profile_id;
  if not found then
    return jsonb_build_object('ok', false);
  end if;

  update private.quick_login_devices
  set last_used_at = now()
  where id = v_row.id;

  return jsonb_build_object(
    'ok', true,
    'profile_id', v_profile.id,
    'reg_no', v_profile.reg_no,
    'full_name', v_profile.full_name,
    'role', v_profile.role,
    'section_id', v_profile.section_id,
    'must_change_password', v_profile.must_change_password,
    'visitor_hash', v_row.visitor_hash,
    'expires_at', v_row.expires_at
  );
end;
$$;

create or replace function public.quick_login_revoke(
  p_profile uuid,
  p_token_hash text default null
)
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_count integer;
begin
  update private.quick_login_devices
  set revoked_at = now()
  where profile_id = p_profile
    and revoked_at is null
    and (p_token_hash is null or token_hash = p_token_hash);
  get diagnostics v_count = row_count;
  return v_count;
end;
$$;

revoke all on function public.quick_login_create(uuid, text, text, text, integer) from public, anon, authenticated;
revoke all on function public.quick_login_lookup(text) from public, anon, authenticated;
revoke all on function public.quick_login_revoke(uuid, text) from public, anon, authenticated;
grant execute on function public.quick_login_create(uuid, text, text, text, integer) to service_role;
grant execute on function public.quick_login_lookup(text) to service_role;
grant execute on function public.quick_login_revoke(uuid, text) to service_role;

-- Removing a recognised device in Settings also disables quick sign-in for it.
create or replace function private.revoke_quick_login_for_trusted_device()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  update private.quick_login_devices
  set revoked_at = now()
  where profile_id = old.profile_id
    and visitor_hash = old.visitor_hash
    and revoked_at is null;
  return old;
end;
$$;

revoke all on function private.revoke_quick_login_for_trusted_device() from public, anon, authenticated;

drop trigger if exists trusted_devices_revoke_quick_login on public.trusted_devices;
create trigger trusted_devices_revoke_quick_login
  after delete on public.trusted_devices
  for each row execute function private.revoke_quick_login_for_trusted_device();
