-- Admin tools, calendar helpers, audit log and notification delivery controls.
-- Every mutation is admin-checked inside a security-definer RPC or Edge
-- Function; tables added here are not directly writable by authenticated users.

-- ---------------------------------------------------------------------------
-- Admin action audit log
-- ---------------------------------------------------------------------------

create table public.admin_action_log (
  id bigint generated always as identity primary key,
  actor_id uuid references public.profiles (id) on delete set null,
  actor_reg_no text,
  actor_name text,
  action text not null check (char_length(btrim(action)) between 1 and 80),
  summary text not null check (char_length(btrim(summary)) between 1 and 400),
  target_type text,
  target_id text,
  section_id uuid references public.sections (id) on delete set null,
  details jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);

create index admin_action_log_created_idx on public.admin_action_log (created_at desc);
create index admin_action_log_actor_idx on public.admin_action_log (actor_id, created_at desc);
create index admin_action_log_section_idx on public.admin_action_log (section_id, created_at desc);

alter table public.admin_action_log enable row level security;
revoke all on public.admin_action_log from public, anon, authenticated;
grant select, insert on public.admin_action_log to service_role;
grant usage, select on sequence public.admin_action_log_id_seq to service_role;

create or replace function private.log_admin_action(
  p_action text,
  p_summary text,
  p_target_type text default null,
  p_target_id text default null,
  p_section_id uuid default null,
  p_details jsonb default '{}'::jsonb
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_actor uuid := auth.uid();
begin
  insert into public.admin_action_log
    (actor_id, actor_reg_no, actor_name, action, summary, target_type, target_id, section_id, details)
  select
    v_actor,
    p.reg_no,
    p.full_name,
    left(btrim(coalesce(p_action, '')), 80),
    left(btrim(coalesce(p_summary, '')), 400),
    nullif(btrim(coalesce(p_target_type, '')), ''),
    nullif(btrim(coalesce(p_target_id, '')), ''),
    p_section_id,
    coalesce(p_details, '{}'::jsonb)
  from public.profiles p
  where p.id = v_actor;
end;
$$;

revoke all on function private.log_admin_action(text, text, text, text, uuid, jsonb) from public, anon, authenticated;

-- ---------------------------------------------------------------------------
-- Calendar: personal ranges and admin holiday management
-- ---------------------------------------------------------------------------

create or replace function public.get_my_calendar(p_from date, p_to date)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_rows jsonb;
begin
  perform private.assert_active_actor();
  if p_from is null or p_to is null then
    raise exception 'Choose a date range.';
  end if;
  if p_to < p_from then
    raise exception 'The end date must be on or after the start date.';
  end if;
  if p_to - p_from > 370 then
    raise exception 'Date ranges can cover at most one year.';
  end if;

  select coalesce(jsonb_agg(jsonb_build_object(
    'id', cs.id,
    'date', cs.date,
    'period_no', cs.period_no,
    'start_time', cs.start_time,
    'end_time', cs.end_time,
    'room', cs.room,
    'status', cs.status,
    'is_substitute', cs.is_substitute,
    'subject_id', cs.subject_id,
    'section_id', cs.section_id,
    'subject_name', sub.name,
    'subject_code', sub.code,
    'attendance_status', ar.status,
    'record_id', ar.id
  ) order by cs.date, cs.period_no), '[]'::jsonb)
  into v_rows
  from public.class_sessions cs
  left join public.subjects sub
    on sub.id = cs.subject_id and sub.section_id = cs.section_id
  left join public.attendance_records ar
    on ar.session_id = cs.id and ar.student_id = v_uid
  where cs.date between p_from and p_to
    and (
      ar.id is not null
      or private.is_enrolled_on(v_uid, cs.section_id, cs.date)
    );

  return v_rows;
end;
$$;

revoke all on function public.get_my_calendar(date, date) from public, anon;
grant execute on function public.get_my_calendar(date, date) to authenticated;

create or replace function public.admin_upsert_holiday(
  p_holiday_id uuid default null,
  p_section_id uuid default null,
  p_date date default null,
  p_title text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_title text := btrim(coalesce(p_title, ''));
  v_existing public.holidays%rowtype;
  v_holiday_id uuid;
  v_created boolean := false;
  v_scope text;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can manage holidays.' using errcode = '42501';
  end if;
  if p_date is null then
    raise exception 'Choose a holiday date.';
  end if;
  if char_length(v_title) < 1 or char_length(v_title) > 120 then
    raise exception 'Holiday title must be 1-120 characters.';
  end if;
  if p_section_id is not null and not exists (select 1 from public.sections where id = p_section_id) then
    raise exception 'That section does not exist.';
  end if;

  if p_holiday_id is not null then
    select * into v_existing from public.holidays where id = p_holiday_id for update;
    if not found then
      raise exception 'Holiday not found.';
    end if;
    if exists (
      select 1 from public.holidays
      where id <> p_holiday_id
        and date = p_date
        and section_id is not distinct from p_section_id
    ) then
      raise exception 'A holiday already exists for that date and scope.';
    end if;
    update public.holidays
    set date = p_date,
        title = v_title,
        section_id = p_section_id
    where id = p_holiday_id;
    v_holiday_id := p_holiday_id;
  else
    select * into v_existing from public.holidays
    where date = p_date and section_id is not distinct from p_section_id
    for update;
    if found then
      update public.holidays set title = v_title where id = v_existing.id;
      v_holiday_id := v_existing.id;
    else
      insert into public.holidays (section_id, date, title, created_by)
      values (p_section_id, p_date, v_title, v_uid)
      returning id into v_holiday_id;
      v_created := true;
    end if;
  end if;

  v_scope := case when p_section_id is null then 'global' else 'section' end;
  perform private.log_admin_action(
    case when v_created then 'holiday.create' else 'holiday.update' end,
    case when v_created
      then format('Added %s holiday "%s" on %s', v_scope, v_title, p_date)
      else format('Updated %s holiday "%s" on %s', v_scope, v_title, p_date)
    end,
    'holiday',
    v_holiday_id::text,
    p_section_id,
    jsonb_build_object('date', p_date, 'title', v_title, 'section_id', p_section_id, 'created', v_created)
  );

  return jsonb_build_object(
    'id', v_holiday_id,
    'section_id', p_section_id,
    'date', p_date,
    'title', v_title,
    'created', v_created
  );
end;
$$;

revoke all on function public.admin_upsert_holiday(uuid, uuid, date, text) from public, anon;
grant execute on function public.admin_upsert_holiday(uuid, uuid, date, text) to authenticated;

create or replace function public.admin_delete_holidays(p_holiday_ids uuid[])
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_ids uuid[];
  v_deleted jsonb := '[]'::jsonb;
  v_count integer := 0;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can delete holidays.' using errcode = '42501';
  end if;
  select coalesce(array_agg(distinct x), '{}'::uuid[]) into v_ids
  from unnest(coalesce(p_holiday_ids, '{}'::uuid[])) x;
  if coalesce(array_length(v_ids, 1), 0) = 0 then
    raise exception 'Choose at least one holiday.';
  end if;
  if array_length(v_ids, 1) > 500 then
    raise exception 'You can delete at most 500 holidays at once.';
  end if;

  with removed as (
    delete from public.holidays where id = any(v_ids)
    returning id, section_id, date, title
  )
  select
    count(*),
    coalesce(jsonb_agg(jsonb_build_object(
      'id', id, 'section_id', section_id, 'date', date, 'title', title
    ) order by date, title), '[]'::jsonb)
  into v_count, v_deleted
  from removed;

  if v_count > 0 then
    perform private.log_admin_action(
      'holiday.delete',
      format('Deleted %s holiday%s', v_count, case when v_count = 1 then '' else 's' end),
      'holiday',
      null,
      null,
      jsonb_build_object('deleted', v_deleted)
    );
  end if;

  return jsonb_build_object('deleted', v_count, 'holidays', v_deleted);
end;
$$;

revoke all on function public.admin_delete_holidays(uuid[]) from public, anon;
grant execute on function public.admin_delete_holidays(uuid[]) to authenticated;

create or replace function public.admin_import_holidays(p_rows jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_count integer;
  v_idx integer;
  v_row jsonb;
  v_title text;
  v_date_text text;
  v_date date;
  v_section_text text;
  v_section uuid;
  v_existing_id uuid;
  v_imported integer := 0;
  v_updated integer := 0;
  v_skipped integer := 0;
  v_errors jsonb := '[]'::jsonb;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can import holidays.' using errcode = '42501';
  end if;
  if p_rows is null or jsonb_typeof(p_rows) <> 'array' then
    raise exception 'Import rows must be a JSON array.';
  end if;
  v_count := jsonb_array_length(p_rows);
  if v_count = 0 then
    raise exception 'Add at least one holiday row to import.';
  end if;
  if v_count > 1000 then
    raise exception 'You can import at most 1000 holidays at once.';
  end if;

  for v_idx in 0 .. v_count - 1 loop
    v_row := p_rows -> v_idx;
    begin
      if jsonb_typeof(v_row) <> 'object' then
        raise exception 'Row must be an object.';
      end if;
      v_title := btrim(coalesce(v_row ->> 'title', ''));
      if char_length(v_title) < 1 or char_length(v_title) > 120 then
        raise exception 'Title must be 1-120 characters.';
      end if;
      v_date_text := btrim(coalesce(v_row ->> 'date', ''));
      if v_date_text !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$' then
        raise exception 'Date must be YYYY-MM-DD.';
      end if;
      v_date := v_date_text::date;
      v_section_text := nullif(btrim(coalesce(v_row ->> 'section_id', '')), '');
      if v_section_text is null then
        v_section := null;
      else
        if v_section_text !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
          raise exception 'Section is invalid.';
        end if;
        v_section := v_section_text::uuid;
        if not exists (select 1 from public.sections where id = v_section) then
          raise exception 'Section not found.';
        end if;
      end if;

      v_existing_id := null;
      select id into v_existing_id from public.holidays
      where date = v_date and section_id is not distinct from v_section
      for update;
      if v_existing_id is not null then
        update public.holidays set title = v_title where id = v_existing_id;
        v_updated := v_updated + 1;
      else
        insert into public.holidays (section_id, date, title, created_by)
        values (v_section, v_date, v_title, auth.uid());
        v_imported := v_imported + 1;
      end if;
    exception when others then
      v_skipped := v_skipped + 1;
      v_errors := v_errors || jsonb_build_array(jsonb_build_object(
        'row', v_idx + 1,
        'date', coalesce(v_row ->> 'date', ''),
        'title', coalesce(v_row ->> 'title', ''),
        'error', SQLERRM
      ));
    end;
  end loop;

  perform private.log_admin_action(
    'holiday.import',
    format('Imported %s and updated %s holiday%s (%s skipped)', v_imported, v_updated, case when v_imported + v_updated = 1 then '' else 's' end, v_skipped),
    'holiday',
    null,
    null,
    jsonb_build_object('imported', v_imported, 'updated', v_updated, 'skipped', v_skipped)
  );

  return jsonb_build_object(
    'imported', v_imported,
    'updated', v_updated,
    'skipped', v_skipped,
    'errors', v_errors
  );
end;
$$;

revoke all on function public.admin_import_holidays(jsonb) from public, anon;
grant execute on function public.admin_import_holidays(jsonb) to authenticated;

-- ---------------------------------------------------------------------------
-- Bulk student move
-- ---------------------------------------------------------------------------

create or replace function public.admin_move_students_bulk(
  p_student_ids uuid[],
  p_section_id uuid,
  p_effective_on date default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_ids uuid[];
  v_effective date := coalesce(p_effective_on, current_date);
  v_section_name text;
  v_id uuid;
  v_item jsonb;
  v_moved jsonb := '[]'::jsonb;
  v_failed jsonb := '[]'::jsonb;
  v_reg text;
  v_name text;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can move students between sections.' using errcode = '42501';
  end if;
  if p_section_id is null or not exists (select 1 from public.sections where id = p_section_id) then
    raise exception 'Target section not found.';
  end if;
  select name into v_section_name from public.sections where id = p_section_id;

  select coalesce(array_agg(distinct x), '{}'::uuid[]) into v_ids
  from unnest(coalesce(p_student_ids, '{}'::uuid[])) x;
  if coalesce(array_length(v_ids, 1), 0) = 0 then
    raise exception 'Choose at least one student to move.';
  end if;
  if array_length(v_ids, 1) > 200 then
    raise exception 'You can move at most 200 students at once.';
  end if;

  foreach v_id in array v_ids loop
    begin
      v_item := public.admin_move_student(v_id, p_section_id, v_effective);
      v_moved := v_moved || jsonb_build_array(v_item);
    exception when others then
      select reg_no, full_name into v_reg, v_name from public.profiles where id = v_id;
      v_failed := v_failed || jsonb_build_array(jsonb_build_object(
        'student_id', v_id,
        'reg_no', coalesce(v_reg, ''),
        'full_name', coalesce(v_name, ''),
        'error', SQLERRM
      ));
    end;
  end loop;

  perform private.log_admin_action(
    'students.move_bulk',
    format('Moved %s of %s student%s to %s', jsonb_array_length(v_moved), array_length(v_ids, 1), case when array_length(v_ids, 1) = 1 then '' else 's' end, coalesce(v_section_name, 'section')),
    'section',
    p_section_id::text,
    p_section_id,
    jsonb_build_object('effective_on', v_effective, 'moved', v_moved, 'failed', v_failed)
  );

  return jsonb_build_object(
    'moved', v_moved,
    'failed', v_failed,
    'target_section', jsonb_build_object('id', p_section_id, 'name', v_section_name),
    'effective_on', v_effective
  );
end;
$$;

revoke all on function public.admin_move_students_bulk(uuid[], uuid, date) from public, anon;
grant execute on function public.admin_move_students_bulk(uuid[], uuid, date) to authenticated;

-- ---------------------------------------------------------------------------
-- Unified audit log viewer
-- ---------------------------------------------------------------------------

create or replace function public.admin_list_audit_log(
  p_kind text default 'all',
  p_section_id uuid default null,
  p_from date default null,
  p_to date default null,
  p_search text default null,
  p_limit integer default 50,
  p_offset integer default 0
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_tz text := coalesce(nullif((select value #>> '{}' from public.settings where key = 'timezone'), ''), 'Asia/Kolkata');
  v_kind text := lower(btrim(coalesce(p_kind, 'all')));
  v_search text := nullif(btrim(coalesce(p_search, '')), '');
  v_limit integer := least(greatest(coalesce(p_limit, 50), 1), 500);
  v_offset integer := greatest(coalesce(p_offset, 0), 0);
  v_total bigint := 0;
  v_rows jsonb := '[]'::jsonb;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can view the audit log.' using errcode = '42501';
  end if;
  if v_kind not in ('all', 'attendance', 'session', 'admin') then
    raise exception 'Choose a valid audit log type.';
  end if;

  with events as (
    select
      'attendance'::text as kind,
      a.id as source_id,
      a.changed_at as occurred_at,
      a.changed_by as actor_id,
      actor.reg_no as actor_reg_no,
      actor.full_name as actor_name,
      cs.section_id,
      s.name as section_name,
      a.student_id,
      sp.reg_no as student_reg_no,
      sp.full_name as student_name,
      sub.name as subject_name,
      sub.code as subject_code,
      cs.date as session_date,
      cs.period_no,
      a.old_status::text as old_status,
      a.new_status::text as new_status,
      a.reason,
      jsonb_build_object('record_id', a.record_id, 'session_id', a.session_id) as details
    from public.attendance_audit_log a
    left join public.class_sessions cs on cs.id = a.session_id
    left join public.sections s on s.id = cs.section_id
    left join public.profiles actor on actor.id = a.changed_by
    left join public.profiles sp on sp.id = a.student_id
    left join public.subjects sub on sub.id = cs.subject_id and sub.section_id = cs.section_id
    union all
    select
      'session',
      sa.id,
      sa.changed_at,
      sa.changed_by,
      actor.reg_no,
      actor.full_name,
      cs.section_id,
      s.name,
      null::uuid,
      null::text,
      null::text,
      sub.name,
      sub.code,
      cs.date,
      cs.period_no,
      sa.old_status::text,
      sa.new_status::text,
      sa.reason,
      jsonb_build_object(
        'session_id', sa.session_id,
        'old_is_substitute', sa.old_is_substitute,
        'new_is_substitute', sa.new_is_substitute
      )
    from public.session_audit_log sa
    left join public.class_sessions cs on cs.id = sa.session_id
    left join public.sections s on s.id = cs.section_id
    left join public.profiles actor on actor.id = sa.changed_by
    left join public.subjects sub on sub.id = cs.subject_id and sub.section_id = cs.section_id
    union all
    select
      'admin',
      al.id,
      al.created_at,
      al.actor_id,
      coalesce(al.actor_reg_no, actor.reg_no),
      coalesce(al.actor_name, actor.full_name),
      al.section_id,
      s.name,
      null::uuid,
      null::text,
      null::text,
      null::text,
      null::text,
      null::date,
      null::smallint,
      null::text,
      al.action,
      al.summary,
      coalesce(al.details, '{}'::jsonb) || jsonb_build_object('target_type', al.target_type, 'target_id', al.target_id)
    from public.admin_action_log al
    left join public.sections s on s.id = al.section_id
    left join public.profiles actor on actor.id = al.actor_id
  ),
  filtered as (
    select e.*
    from events e
    where (v_kind = 'all' or e.kind = v_kind)
      and (p_section_id is null or e.section_id = p_section_id)
      and (p_from is null or (e.occurred_at at time zone v_tz)::date >= p_from)
      and (p_to is null or (e.occurred_at at time zone v_tz)::date <= p_to)
      and (
        v_search is null
        or concat_ws(
          ' ',
          e.actor_reg_no, e.actor_name, e.student_reg_no, e.student_name,
          e.subject_name, e.subject_code, e.old_status, e.new_status,
          e.reason, e.kind, e.details::text
        ) ilike '%' || v_search || '%'
      )
  ),
  paged as (
    select * from filtered
    order by occurred_at desc, source_id desc
    limit v_limit offset v_offset
  )
  select
    (select count(*) from filtered),
    coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', paged.kind || ':' || paged.source_id,
        'source_id', paged.source_id,
        'kind', paged.kind,
        'occurred_at', paged.occurred_at,
        'actor_id', paged.actor_id,
        'actor_reg_no', paged.actor_reg_no,
        'actor_name', paged.actor_name,
        'section_id', paged.section_id,
        'section_name', paged.section_name,
        'student_id', paged.student_id,
        'student_reg_no', paged.student_reg_no,
        'student_name', paged.student_name,
        'subject_name', paged.subject_name,
        'subject_code', paged.subject_code,
        'session_date', paged.session_date,
        'period_no', paged.period_no,
        'old_status', paged.old_status,
        'new_status', paged.new_status,
        'reason', paged.reason,
        'details', paged.details
      ) order by paged.occurred_at desc, paged.source_id desc)
      from paged
    ), '[]'::jsonb)
  into v_total, v_rows;

  return jsonb_build_object(
    'total', v_total,
    'rows', v_rows,
    'limit', v_limit,
    'offset', v_offset
  );
end;
$$;

revoke all on function public.admin_list_audit_log(text, uuid, date, date, text, integer, integer) from public, anon;
grant execute on function public.admin_list_audit_log(text, uuid, date, date, text, integer, integer) to authenticated;

-- ---------------------------------------------------------------------------
-- Notification delivery history and retry
-- ---------------------------------------------------------------------------

create or replace function public.admin_list_notification_deliveries(
  p_status text default null,
  p_channel text default null,
  p_from date default null,
  p_to date default null,
  p_search text default null,
  p_limit integer default 50,
  p_offset integer default 0
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_tz text := coalesce(nullif((select value #>> '{}' from public.settings where key = 'timezone'), ''), 'Asia/Kolkata');
  v_status text := nullif(lower(btrim(coalesce(p_status, ''))), '');
  v_channel text := nullif(lower(btrim(coalesce(p_channel, ''))), '');
  v_search text := nullif(btrim(coalesce(p_search, '')), '');
  v_limit integer := least(greatest(coalesce(p_limit, 50), 1), 200);
  v_offset integer := greatest(coalesce(p_offset, 0), 0);
  v_total bigint := 0;
  v_rows jsonb := '[]'::jsonb;
  v_counts jsonb := '{}'::jsonb;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can view notification deliveries.' using errcode = '42501';
  end if;
  if v_status is not null and v_status not in ('pending', 'sent', 'failed', 'skipped') then
    raise exception 'Choose a valid delivery status.';
  end if;
  if v_channel is not null and v_channel not in ('push', 'email') then
    raise exception 'Choose a valid delivery channel.';
  end if;

  select jsonb_build_object(
    'pending', count(*) filter (where status = 'pending'),
    'sent', count(*) filter (where status = 'sent'),
    'failed', count(*) filter (where status = 'failed'),
    'skipped', count(*) filter (where status = 'skipped')
  )
  into v_counts
  from public.notification_deliveries;

  with filtered as (
    select
      d.id,
      d.notification_id,
      d.channel::text as channel,
      d.status::text as status,
      d.attempted_at,
      d.error,
      d.attempts,
      d.locked_until,
      n.type::text as notification_type,
      n.title,
      n.body,
      n.link,
      n.created_at as notification_created_at,
      p.id as profile_id,
      p.reg_no,
      p.full_name,
      p.contact_email,
      s.name as section_name
    from public.notification_deliveries d
    join public.notifications n on n.id = d.notification_id
    join public.profiles p on p.id = n.profile_id
    left join public.sections s on s.id = p.section_id
    where (v_status is null or d.status::text = v_status)
      and (v_channel is null or d.channel::text = v_channel)
      and (p_from is null or (d.attempted_at at time zone v_tz)::date >= p_from)
      and (p_to is null or (d.attempted_at at time zone v_tz)::date <= p_to)
      and (
        v_search is null
        or concat_ws(' ', p.reg_no, p.full_name, p.contact_email, n.title, n.body, n.type, d.error, d.channel::text) ilike '%' || v_search || '%'
      )
  ),
  paged as (
    select * from filtered
    order by attempted_at desc, id desc
    limit v_limit offset v_offset
  )
  select
    (select count(*) from filtered),
    coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', paged.id,
        'notification_id', paged.notification_id,
        'channel', paged.channel,
        'status', paged.status,
        'attempted_at', paged.attempted_at,
        'error', paged.error,
        'attempts', paged.attempts,
        'locked_until', paged.locked_until,
        'notification_type', paged.notification_type,
        'title', paged.title,
        'body', paged.body,
        'link', paged.link,
        'notification_created_at', paged.notification_created_at,
        'profile_id', paged.profile_id,
        'reg_no', paged.reg_no,
        'full_name', paged.full_name,
        'contact_email', paged.contact_email,
        'section_name', paged.section_name
      ) order by paged.attempted_at desc, paged.id desc)
      from paged
    ), '[]'::jsonb)
  into v_total, v_rows;

  return jsonb_build_object(
    'total', v_total,
    'rows', v_rows,
    'counts', v_counts,
    'limit', v_limit,
    'offset', v_offset
  );
end;
$$;

revoke all on function public.admin_list_notification_deliveries(text, text, date, date, text, integer, integer) from public, anon;
grant execute on function public.admin_list_notification_deliveries(text, text, date, date, text, integer, integer) to authenticated;

create or replace function public.admin_retry_notification_deliveries(p_delivery_ids bigint[])
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_ids bigint[];
  v_retried integer := 0;
  v_retried_ids bigint[] := '{}'::bigint[];
  v_skipped integer := 0;
begin
  perform private.assert_active_actor();
  if not private.is_admin() then
    raise exception 'Only the admin can retry notification deliveries.' using errcode = '42501';
  end if;
  select coalesce(array_agg(distinct x), '{}'::bigint[]) into v_ids
  from unnest(coalesce(p_delivery_ids, '{}'::bigint[])) x;
  if coalesce(array_length(v_ids, 1), 0) = 0 then
    raise exception 'Choose at least one delivery to retry.';
  end if;
  if array_length(v_ids, 1) > 100 then
    raise exception 'You can retry at most 100 deliveries at once.';
  end if;

  with updated as (
    update public.notification_deliveries
    set status = 'pending',
        error = null,
        locked_until = null,
        attempts = 0
    where id = any(v_ids)
      and status in ('failed', 'skipped')
    returning id
  )
  select
    count(*),
    coalesce(array_agg(id order by id), '{}'::bigint[])
  into v_retried, v_retried_ids
  from updated;

  v_skipped := coalesce(array_length(v_ids, 1), 0) - v_retried;

  if v_retried > 0 then
    perform private.log_admin_action(
      'delivery.retry',
      format('Retried %s notification deliver%s', v_retried, case when v_retried = 1 then 'y' else 'ies' end),
      'notification_delivery',
      null,
      null,
      jsonb_build_object('delivery_ids', to_jsonb(v_retried_ids), 'skipped', v_skipped)
    );
  end if;

  return jsonb_build_object(
    'retried', v_retried,
    'skipped', v_skipped,
    'retried_ids', to_jsonb(v_retried_ids)
  );
end;
$$;

revoke all on function public.admin_retry_notification_deliveries(bigint[]) from public, anon;
grant execute on function public.admin_retry_notification_deliveries(bigint[]) to authenticated;
