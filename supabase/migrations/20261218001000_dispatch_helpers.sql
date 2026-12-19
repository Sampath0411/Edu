-- Server-side helpers for the notify-dispatch Edge Function.
-- The dispatcher runs as the service role; these functions keep the queue
-- operations atomic and are callable by service_role only.

alter table public.notification_deliveries
  add column if not exists locked_until timestamptz,
  add column if not exists attempts integer not null default 0;

-- Turn every notification that has no delivery row yet into a pending push
-- delivery. Idempotent: conflicting (notification_id, channel) rows are ignored.
create or replace function public.dispatch_enqueue_deliveries(p_limit integer default 100)
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_count integer;
begin
  insert into public.notification_deliveries (notification_id, channel, status)
  select n.id, 'push', 'pending'
  from public.notifications n
  where not exists (
    select 1 from public.notification_deliveries d where d.notification_id = n.id
  )
  order by n.created_at, n.id
  limit least(greatest(coalesce(p_limit, 100), 1), 500)
  on conflict (notification_id, channel) do nothing;

  get diagnostics v_count = row_count;
  return v_count;
end;
$$;

-- Lease up to p_limit pending deliveries for one minute and return everything
-- the dispatcher needs to send them. Expired leases are picked up again.
create or replace function public.dispatch_claim_deliveries(p_limit integer default 25)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_result jsonb;
begin
  with candidates as (
    select d.id
    from public.notification_deliveries d
    where d.status = 'pending'
      and (d.locked_until is null or d.locked_until < now())
    order by d.id
    limit least(greatest(coalesce(p_limit, 25), 1), 100)
    for update skip locked
  ),
  claimed as (
    update public.notification_deliveries d
    set locked_until = now() + interval '60 seconds',
        attempts = d.attempts + 1
    from candidates c
    where d.id = c.id
    returning d.id, d.notification_id, d.channel, d.attempts
  )
  select coalesce(jsonb_agg(
    jsonb_build_object(
      'delivery_id', c.id,
      'channel', c.channel,
      'attempts', c.attempts,
      'notification', jsonb_build_object(
        'id', n.id, 'profile_id', n.profile_id, 'type', n.type, 'title', n.title,
        'body', n.body, 'link', n.link, 'data', n.data, 'created_at', n.created_at
      ),
      'profile', jsonb_build_object(
        'reg_no', p.reg_no, 'full_name', p.full_name,
        'contact_email', p.contact_email, 'section_id', p.section_id
      ),
      'preferences', jsonb_build_object(
        'email_fallback', coalesce(np.email_fallback, true)
      )
    ) order by c.id
  ), '[]'::jsonb)
  into v_result
  from claimed c
  join public.notifications n on n.id = c.notification_id
  join public.profiles p on p.id = n.profile_id
  left join public.notification_preferences np on np.profile_id = n.profile_id;

  return v_result;
end;
$$;

revoke all on function public.dispatch_enqueue_deliveries(integer) from public, anon, authenticated;
revoke all on function public.dispatch_claim_deliveries(integer) from public, anon, authenticated;
grant execute on function public.dispatch_enqueue_deliveries(integer) to service_role;
grant execute on function public.dispatch_claim_deliveries(integer) to service_role;
