-- Admin notices, the student session-timeout toggle, and settings that support
-- the admin console. Bulk student deletion itself happens in the Edge
-- Functions because removing an account requires the Auth admin API.

insert into public.settings (key, value, description)
values (
  'student_session_timeout_enabled',
  'true'::jsonb,
  'Whether student accounts are signed out automatically after 3 minutes'
)
on conflict (key) do nothing;

-- Extend admin_update_settings with the timeout toggle. The old 4-argument
-- signature is replaced by one function whose new argument has a default so
-- existing callers keep working.
drop function if exists public.admin_update_settings(integer, integer, boolean, text);

create or replace function public.admin_update_settings(
  p_attendance_threshold integer,
  p_warning_threshold integer,
  p_excused_counts_present boolean,
  p_timezone text,
  p_student_session_timeout_enabled boolean default true
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_tz text := btrim(coalesce(p_timezone, ''));
  v_timeout boolean := coalesce(p_student_session_timeout_enabled, true);
  v_student uuid;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can change attendance rules.' using errcode = '42501';
  end if;
  if p_attendance_threshold is null or p_attendance_threshold < 1 or p_attendance_threshold > 100 then
    raise exception 'The attendance threshold must be between 1 and 100.';
  end if;
  if p_warning_threshold is null
     or p_warning_threshold < p_attendance_threshold
     or p_warning_threshold > 100 then
    raise exception 'The warning threshold must be at least the attendance threshold and at most 100.';
  end if;
  if not exists (select 1 from pg_timezone_names where name = v_tz) then
    raise exception 'Choose a valid IANA timezone.';
  end if;

  insert into public.settings (key, value, updated_at, updated_by)
  values ('attendance_threshold', to_jsonb(p_attendance_threshold), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  insert into public.settings (key, value, updated_at, updated_by)
  values ('warning_threshold', to_jsonb(p_warning_threshold), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  insert into public.settings (key, value, updated_at, updated_by)
  values ('excused_counts_present', to_jsonb(coalesce(p_excused_counts_present, true)), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  insert into public.settings (key, value, updated_at, updated_by)
  values ('timezone', to_jsonb(v_tz), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  insert into public.settings (key, value, updated_at, updated_by)
  values ('student_session_timeout_enabled', to_jsonb(v_timeout), now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();

  for v_student in
    select id from public.profiles where role in ('student', 'cr', 'lr')
  loop
    perform private.recompute_attendance_risk(v_student);
  end loop;

  return jsonb_build_object(
    'attendance_threshold', p_attendance_threshold,
    'warning_threshold', p_warning_threshold,
    'excused_counts_present', coalesce(p_excused_counts_present, true),
    'timezone', v_tz,
    'student_session_timeout_enabled', v_timeout
  );
end;
$$;

revoke all on function public.admin_update_settings(integer, integer, boolean, text, boolean) from public, anon;
grant execute on function public.admin_update_settings(integer, integer, boolean, text, boolean) to authenticated;

-- Admin notices are shown in the admin console and delivered to every
-- targeted student as an in-app notification (push uses the normal dispatcher).
create table public.admin_notices (
  id uuid primary key default gen_random_uuid(),
  section_id uuid references public.sections (id) on delete cascade,
  author_id uuid references public.profiles (id) on delete set null,
  title text not null check (char_length(btrim(title)) between 3 and 120),
  body text not null check (char_length(btrim(body)) between 3 and 1000),
  created_at timestamptz not null default now()
);

create index admin_notices_created_idx
  on public.admin_notices (created_at desc);

alter table public.admin_notices enable row level security;

create policy admin_notices_read on public.admin_notices
  for select to authenticated using (private.is_admin());

revoke all on public.admin_notices from anon, authenticated;
grant select on public.admin_notices to authenticated;

create or replace function public.admin_send_notice(
  p_title text,
  p_body text,
  p_section_id uuid default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_title text := btrim(coalesce(p_title, ''));
  v_body text := btrim(coalesce(p_body, ''));
  v_notice_id uuid;
  v_created_at timestamptz;
  v_recipients integer := 0;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can send notices.' using errcode = '42501';
  end if;
  if p_section_id is not null and not exists (select 1 from public.sections where id = p_section_id) then
    raise exception 'That section does not exist.';
  end if;
  if char_length(v_title) < 3 or char_length(v_title) > 120 then
    raise exception 'Notice title must be 3-120 characters.';
  end if;
  if char_length(v_body) < 3 or char_length(v_body) > 1000 then
    raise exception 'Notice message must be 3-1000 characters.';
  end if;

  insert into public.admin_notices (section_id, author_id, title, body)
  values (p_section_id, v_uid, v_title, v_body)
  returning id, created_at into v_notice_id, v_created_at;

  insert into public.notifications (profile_id, type, title, body, link, data)
  select
    p.id,
    'general',
    v_title,
    v_body,
    '/notifications',
    jsonb_build_object(
      'kind', 'admin_notice',
      'notice_id', v_notice_id,
      'section_id', p_section_id,
      'author_id', v_uid
    )
  from public.profiles p
  where p.role = 'student'
    and (p_section_id is null or p.section_id = p_section_id);

  get diagnostics v_recipients = row_count;

  return jsonb_build_object(
    'notice_id', v_notice_id,
    'recipients', v_recipients,
    'section_id', p_section_id,
    'created_at', v_created_at
  );
end;
$$;

revoke all on function public.admin_send_notice(text, text, uuid) from public, anon;
grant execute on function public.admin_send_notice(text, text, uuid) to authenticated;
