-- Supabase Auth "Password Verification Attempt" hook: 5 failures lock an account
-- for 10 minutes, even if the caller bypasses the app and hits Auth directly.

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
