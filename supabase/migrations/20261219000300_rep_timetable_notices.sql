-- CR/LR self-service: manage their own section's timetable and send section notices.
-- Every write goes through a security-definer RPC scoped to private.rep_section_id().

create table public.section_notices (
  id uuid primary key default gen_random_uuid(),
  section_id uuid not null references public.sections (id) on delete cascade,
  author_id uuid references public.profiles (id) on delete set null,
  title text not null check (char_length(btrim(title)) between 3 and 120),
  body text not null check (char_length(btrim(body)) between 3 and 1000),
  created_at timestamptz not null default now()
);

create index section_notices_section_created_idx
  on public.section_notices (section_id, created_at desc);

alter table public.section_notices enable row level security;

create policy section_notices_read on public.section_notices
  for select to authenticated using (
    private.is_admin() or private.is_rep_of(section_id)
  );

revoke all on public.section_notices from anon, authenticated;
grant select on public.section_notices to authenticated;

-- Add or update a subject in the caller's own section.
create or replace function public.rep_save_subject(
  p_subject_id uuid,
  p_name text,
  p_code text,
  p_faculty_name text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_section uuid;
  v_name text := btrim(coalesce(p_name, ''));
  v_code text := upper(btrim(coalesce(p_code, '')));
  v_faculty text := nullif(btrim(coalesce(p_faculty_name, '')), '');
  v_subject_id uuid;
  v_created_at timestamptz;
begin
  perform private.assert_active_actor();
  v_section := private.rep_section_id();

  if v_section is null then
    raise exception 'Only a CR or LR can manage their own section timetable.' using errcode = '42501';
  end if;
  if char_length(v_name) < 1 or char_length(v_name) > 120 then
    raise exception 'Subject name must be 1-120 characters.';
  end if;
  if v_code !~ '^[A-Z0-9][A-Z0-9._-]{1,15}$' then
    raise exception 'Subject code must be 2-16 characters using letters, numbers, dot, underscore or hyphen.';
  end if;
  if v_faculty is not null and char_length(v_faculty) > 120 then
    raise exception 'Faculty name must be 120 characters or fewer.';
  end if;

  begin
    if p_subject_id is null then
      insert into public.subjects (section_id, name, code, faculty_name, is_active)
      values (v_section, v_name, v_code, v_faculty, true)
      returning id, created_at into v_subject_id, v_created_at;
    else
      update public.subjects
         set name = v_name,
             code = v_code,
             faculty_name = v_faculty,
             is_active = true
       where id = p_subject_id and section_id = v_section
      returning id, created_at into v_subject_id, v_created_at;

      if v_subject_id is null then
        raise exception 'Subject not found in your section.' using errcode = '42501';
      end if;
    end if;
  exception
    when unique_violation then
      raise exception 'A subject with code % already exists in your section.', v_code;
  end;

  return jsonb_build_object(
    'id', v_subject_id,
    'section_id', v_section,
    'name', v_name,
    'code', v_code,
    'faculty_name', v_faculty,
    'is_active', true,
    'created_at', v_created_at
  );
end;
$$;

-- Create or edit one timetable period in the caller's own section.
create or replace function public.rep_save_timetable_slot(
  p_slot_id uuid,
  p_subject_id uuid,
  p_day_of_week smallint,
  p_period_no smallint,
  p_start_time time,
  p_end_time time,
  p_room text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_section uuid;
  v_room text := nullif(btrim(coalesce(p_room, '')), '');
  v_slot_id uuid;
  v_subject_code text;
begin
  perform private.assert_active_actor();
  v_section := private.rep_section_id();

  if v_section is null then
    raise exception 'Only a CR or LR can manage their own section timetable.' using errcode = '42501';
  end if;
  if p_day_of_week is null or p_day_of_week < 1 or p_day_of_week > 7 then
    raise exception 'Choose a valid day of the week.';
  end if;
  if p_period_no is null or p_period_no < 1 or p_period_no > 12 then
    raise exception 'Period number must be between 1 and 12.';
  end if;
  if p_start_time is null or p_end_time is null or p_end_time <= p_start_time then
    raise exception 'The end time must be after the start time.';
  end if;
  if v_room is not null and char_length(v_room) > 40 then
    raise exception 'Room must be 40 characters or fewer.';
  end if;

  select code into v_subject_code
  from public.subjects
  where id = p_subject_id and section_id = v_section and is_active;
  if v_subject_code is null then
    raise exception 'Choose an active subject from your section.' using errcode = '42501';
  end if;

  begin
    if p_slot_id is null then
      insert into public.timetable_slots (
        section_id, subject_id, day_of_week, period_no, start_time, end_time, room
      ) values (
        v_section, p_subject_id, p_day_of_week, p_period_no, p_start_time, p_end_time, v_room
      ) returning id into v_slot_id;
    else
      update public.timetable_slots
         set subject_id = p_subject_id,
             day_of_week = p_day_of_week,
             period_no = p_period_no,
             start_time = p_start_time,
             end_time = p_end_time,
             room = v_room
       where id = p_slot_id and section_id = v_section
      returning id into v_slot_id;

      if v_slot_id is null then
        raise exception 'Timetable period not found in your section.' using errcode = '42501';
      end if;
    end if;
  exception
    when unique_violation then
      raise exception 'Period % already has a class on that day. Edit or remove it first.', p_period_no;
  end;

  return jsonb_build_object(
    'slot_id', v_slot_id,
    'section_id', v_section,
    'subject_id', p_subject_id,
    'day_of_week', p_day_of_week,
    'period_no', p_period_no,
    'start_time', p_start_time,
    'end_time', p_end_time,
    'room', v_room
  );
end;
$$;

-- Remove one timetable period from the caller's own section.
create or replace function public.rep_delete_timetable_slot(p_slot_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_section uuid;
begin
  perform private.assert_active_actor();
  v_section := private.rep_section_id();

  if v_section is null then
    raise exception 'Only a CR or LR can manage their own section timetable.' using errcode = '42501';
  end if;

  delete from public.timetable_slots
  where id = p_slot_id and section_id = v_section;

  if not found then
    raise exception 'Timetable period not found in your section.' using errcode = '42501';
  end if;

  return jsonb_build_object('deleted', true, 'slot_id', p_slot_id);
end;
$$;

-- Send a notice to every current student in the caller's section. The notice
-- is stored for the section record and fanned out as one in-app notification
-- per student (push delivery is handled by the normal dispatcher).
create or replace function public.rep_send_notice(p_title text, p_body text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_section uuid;
  v_title text := btrim(coalesce(p_title, ''));
  v_body text := btrim(coalesce(p_body, ''));
  v_notice_id uuid;
  v_created_at timestamptz;
  v_recipients integer := 0;
begin
  perform private.assert_active_actor();
  v_section := private.rep_section_id();

  if v_section is null then
    raise exception 'Only a CR or LR can send notices for their own section.' using errcode = '42501';
  end if;
  if char_length(v_title) < 3 or char_length(v_title) > 120 then
    raise exception 'Notice title must be 3-120 characters.';
  end if;
  if char_length(v_body) < 3 or char_length(v_body) > 1000 then
    raise exception 'Notice message must be 3-1000 characters.';
  end if;

  insert into public.section_notices (section_id, author_id, title, body)
  values (v_section, v_uid, v_title, v_body)
  returning id, created_at into v_notice_id, v_created_at;

  insert into public.notifications (profile_id, type, title, body, link, data)
  select
    p.id,
    'general',
    v_title,
    v_body,
    '/notifications',
    jsonb_build_object(
      'kind', 'section_notice',
      'notice_id', v_notice_id,
      'section_id', v_section,
      'author_id', v_uid
    )
  from public.profiles p
  where p.section_id = v_section
    and p.role = 'student';

  get diagnostics v_recipients = row_count;

  return jsonb_build_object(
    'notice_id', v_notice_id,
    'recipients', v_recipients,
    'created_at', v_created_at
  );
end;
$$;

revoke all on function public.rep_save_subject(uuid, text, text, text) from public, anon;
revoke all on function public.rep_save_timetable_slot(uuid, uuid, smallint, smallint, time, time, text) from public, anon;
revoke all on function public.rep_delete_timetable_slot(uuid) from public, anon;
revoke all on function public.rep_send_notice(text, text) from public, anon;

grant execute on function public.rep_save_subject(uuid, text, text, text) to authenticated;
grant execute on function public.rep_save_timetable_slot(uuid, uuid, smallint, smallint, time, time, text) to authenticated;
grant execute on function public.rep_delete_timetable_slot(uuid) to authenticated;
grant execute on function public.rep_send_notice(text, text) to authenticated;
