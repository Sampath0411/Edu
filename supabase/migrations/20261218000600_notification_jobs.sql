-- Notification scheduling helpers. The deployment guide calls configure_dispatch()
-- once after enabling pg_cron and pg_net and deploying the notify-dispatch function.

create or replace function private.enqueue_daily_reminders()
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_tz text := coalesce((select value #>> '{}' from public.settings where key = 'timezone'), 'Asia/Kolkata');
  v_reminder_time text := coalesce((select value #>> '{}' from public.settings where key = 'daily_reminder_time'), '07:00');
  v_local_now timestamp := now() at time zone v_tz;
  v_today date := (now() at time zone v_tz)::date;
  v_student record;
  v_count integer := 0;
  v_classes integer;
  v_list text;
  v_body text;
begin
  if to_char(v_local_now, 'HH24:MI') <> v_reminder_time then
    return 0;
  end if;

  for v_student in
    select p.id, p.section_id
    from public.profiles p
    join public.notification_preferences np on np.profile_id = p.id and np.daily_reminder
    where p.role = 'student' and p.section_id is not null
  loop
    if exists (
      select 1 from public.holidays h
      where h.date = v_today and (h.section_id is null or h.section_id = v_student.section_id)
    ) then
      continue;
    end if;

    select count(*)::integer,
           string_agg(
             coalesce(s.code, s.name) || ' at ' || to_char(ts.start_time, 'HH24:MI'),
             ', ' order by ts.start_time, ts.period_no
           )
    into v_classes, v_list
    from public.timetable_slots ts
    join public.subjects s on s.id = ts.subject_id and s.is_active
    where ts.section_id = v_student.section_id
      and ts.day_of_week = extract(isodow from v_today)::smallint
      and not exists (
        select 1 from public.class_sessions cs
        where cs.section_id = ts.section_id
          and cs.date = v_today
          and cs.period_no = ts.period_no
          and cs.status in ('cancelled', 'holiday')
      );

    if coalesce(v_classes, 0) = 0 then
      continue;
    end if;

    if exists (
      select 1 from public.notifications n
      where n.profile_id = v_student.id
        and n.type = 'daily_reminder'
        and n.data ->> 'reminder_date' = v_today::text
    ) then
      continue;
    end if;

    v_body := 'You have ' || v_classes || ' class' || case when v_classes = 1 then '' else 'es' end
      || ' today: ' || v_list || '.';

    insert into public.notifications (profile_id, type, title, body, link, data)
    values (
      v_student.id,
      'daily_reminder',
      'Today''s classes',
      v_body,
      '/timetable',
      jsonb_build_object('reminder_date', v_today::text, 'class_count', v_classes)
    )
    on conflict do nothing;

    v_count := v_count + 1;
  end loop;

  return v_count;
end;
$$;

create or replace function private.dispatch_notification_http()
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_url text := (select value from private.integration_config where key = 'dispatch_url');
  v_secret text := (select value from private.integration_config where key = 'cron_secret');
begin
  if v_url is null or v_secret is null then
    return;
  end if;

  perform net.http_post(
    url := v_url,
    body := '{}'::jsonb,
    headers := jsonb_build_object(
      'Content-Type', 'application/json',
      'x-cron-secret', v_secret
    ),
    timeout_milliseconds := 5000
  );
end;
$$;

create or replace function public.configure_dispatch(p_edge_url text, p_cron_secret text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_url text := btrim(coalesce(p_edge_url, ''));
  v_secret text := btrim(coalesce(p_cron_secret, ''));
  v_job record;
begin
  if v_url !~ '^https://' or v_url !~ '/functions/v1/notify-dispatch/?$' then
    raise exception 'Edge URL must look like https://<project-ref>.supabase.co/functions/v1/notify-dispatch';
  end if;
  if char_length(v_secret) < 16 then
    raise exception 'The cron secret must be at least 16 characters.';
  end if;

  insert into private.integration_config (key, value, updated_at)
  values ('dispatch_url', v_url, now())
  on conflict (key) do update set value = excluded.value, updated_at = now();

  insert into private.integration_config (key, value, updated_at)
  values ('cron_secret', v_secret, now())
  on conflict (key) do update set value = excluded.value, updated_at = now();

  for v_job in select jobid from cron.job where jobname in ('attendance-dispatch', 'attendance-daily-reminders') loop
    perform cron.unschedule(v_job.jobid);
  end loop;

  perform cron.schedule(
    'attendance-daily-reminders',
    '* * * * *',
    'select private.enqueue_daily_reminders();'
  );
  perform cron.schedule(
    'attendance-dispatch',
    '* * * * *',
    'select private.dispatch_notification_http();'
  );

  return jsonb_build_object('scheduled', true);
end;
$$;
