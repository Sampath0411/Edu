-- Quick sign-in: keep recently enrolled tokens valid instead of revoking them
-- when another token is issued for the same browser. If the browser is closed
-- or navigated away before it can store the new token, the old token it still
-- holds must keep working for the next one-tap sign-in. Active tokens stay
-- capped per profile + browser fingerprint.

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

  -- Housekeeping: tokens that expired or were revoked more than 30 days ago.
  delete from private.quick_login_devices
  where (expires_at < now() - interval '30 days')
     or (revoked_at is not null and revoked_at < now() - interval '30 days');

  v_expires := now() + make_interval(days => v_ttl);
  insert into private.quick_login_devices (profile_id, token_hash, visitor_hash, user_agent, expires_at)
  values (p_profile, p_token_hash, p_visitor_hash, left(coalesce(p_user_agent, ''), 400), v_expires);

  -- Cap active tokens per profile + browser; revoke the oldest beyond 10.
  with ranked as (
    select id, row_number() over (order by created_at desc, id desc) as rn
    from private.quick_login_devices
    where profile_id = p_profile
      and visitor_hash = p_visitor_hash
      and revoked_at is null
  )
  update private.quick_login_devices q
  set revoked_at = now()
  from ranked r
  where q.id = r.id and r.rn > 10;

  return jsonb_build_object('expires_at', v_expires);
end;
$$;

drop function if exists public.quick_login_revoke(uuid, text);

create or replace function public.quick_login_revoke(
  p_profile uuid,
  p_token_hash text default null,
  p_visitor_hash text default null
)
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_count integer;
begin
  if p_visitor_hash is not null and p_visitor_hash !~ '^[0-9a-f]{64}$' then
    raise exception 'Invalid device hash.';
  end if;

  update private.quick_login_devices
  set revoked_at = now()
  where profile_id = p_profile
    and revoked_at is null
    and case
      when p_visitor_hash is not null then visitor_hash = p_visitor_hash
      else (p_token_hash is null or token_hash = p_token_hash)
    end;
  get diagnostics v_count = row_count;
  return v_count;
end;
$$;

revoke all on function public.quick_login_create(uuid, text, text, text, integer) from public, anon, authenticated;
revoke all on function public.quick_login_revoke(uuid, text, text) from public, anon, authenticated;
grant execute on function public.quick_login_create(uuid, text, text, text, integer) to service_role;
grant execute on function public.quick_login_revoke(uuid, text, text) to service_role;
