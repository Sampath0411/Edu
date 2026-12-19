-- WebAuthn challenge helpers for the passkeys Edge Function.
-- The private schema is not exposed through PostgREST, so the service role gets
-- two narrow security-definer functions instead of direct table access.

create or replace function public.passkey_challenge_create(
  p_profile uuid,
  p_challenge text,
  p_kind text,
  p_ttl_seconds integer default 300
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_id uuid;
  v_ttl integer := least(greatest(coalesce(p_ttl_seconds, 300), 60), 900);
begin
  if p_kind not in ('registration', 'authentication') then
    raise exception 'Invalid challenge kind.';
  end if;
  if p_challenge is null or char_length(p_challenge) < 16 then
    raise exception 'Invalid challenge.';
  end if;

  delete from private.webauthn_challenges where expires_at < now() - interval '1 day';

  insert into private.webauthn_challenges (profile_id, challenge, kind, expires_at)
  values (p_profile, p_challenge, p_kind, now() + make_interval(secs => v_ttl))
  returning id into v_id;

  return v_id;
end;
$$;

create or replace function public.passkey_challenge_consume(
  p_id uuid,
  p_kind text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_row private.webauthn_challenges%rowtype;
begin
  update private.webauthn_challenges
  set consumed_at = now()
  where id = p_id
    and kind = p_kind
    and consumed_at is null
    and expires_at > now()
  returning * into v_row;

  if not found then
    return jsonb_build_object('ok', false);
  end if;

  return jsonb_build_object(
    'ok', true,
    'profile_id', v_row.profile_id,
    'challenge', v_row.challenge
  );
end;
$$;

revoke all on function public.passkey_challenge_create(uuid, text, text, integer) from public, anon, authenticated;
revoke all on function public.passkey_challenge_consume(uuid, text) from public, anon, authenticated;
grant execute on function public.passkey_challenge_create(uuid, text, text, integer) to service_role;
grant execute on function public.passkey_challenge_consume(uuid, text) to service_role;
