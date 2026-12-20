-- CR/LR student management: move students between sections (add/remove go
-- through the rep-manage-students Edge Function because they need the Auth
-- admin API). New students added by representatives must use the college
-- register-number range 325506402001–325506402600.

create or replace function private.is_batch_reg_no(p_reg_no text)
returns boolean
language sql
immutable
set search_path = ''
as $$
  select coalesce(p_reg_no, '') ~ '^325506402[0-9]{3}$'
     and substring(p_reg_no from 10 for 3)::integer between 1 and 600;
$$;

create or replace function public.rep_move_student(
  p_student_id uuid,
  p_section_id uuid,
  p_effective_on date default current_date
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_caller_section uuid;
  v_student public.profiles%rowtype;
  v_old_section uuid;
  v_started date;
  v_effective date := coalesce(p_effective_on, current_date);
  v_target_name text;
begin
  perform private.assert_active_actor();
  v_caller_section := private.rep_section_id();
  if v_caller_section is null then
    raise exception 'Only a CR or LR can move students.' using errcode = '42501';
  end if;

  select * into v_student from public.profiles where id = p_student_id for update;
  if not found or v_student.role <> 'student' then
    raise exception 'Student not found.';
  end if;

  select name into v_target_name from public.sections where id = p_section_id;
  if not found then
    raise exception 'Target section not found.';
  end if;
  if v_student.section_id = p_section_id then
    raise exception 'The student is already in that section.';
  end if;
  if v_caller_section <> v_student.section_id and v_caller_section <> p_section_id then
    raise exception 'You can only move students into or out of your own section.' using errcode = '42501';
  end if;
  if v_effective > current_date then
    raise exception 'The effective date cannot be in the future.';
  end if;

  select section_id, started_on into v_old_section, v_started
  from public.section_enrollments
  where profile_id = p_student_id and ended_on is null;

  if found and v_effective < v_started then
    raise exception 'The effective date cannot be before the current enrollment started.';
  end if;

  perform set_config('app.enrollment_effective_on', v_effective::text, true);
  update public.profiles set section_id = p_section_id where id = p_student_id;

  perform private.recompute_attendance_risk(p_student_id);

  insert into public.notifications (profile_id, type, title, body, link, data)
  values (
    p_student_id,
    'general',
    'You were moved to a new section',
    'Your section has been changed to ' || v_target_name || '.',
    '/',
    jsonb_build_object(
      'from_section_id', v_old_section,
      'to_section_id', p_section_id,
      'moved_by', auth.uid()
    )
  );

  return jsonb_build_object(
    'student_id', p_student_id,
    'from_section_id', v_old_section,
    'to_section_id', p_section_id,
    'effective_on', v_effective
  );
end;
$$;

revoke all on function public.rep_move_student(uuid, uuid, date) from public, anon;
grant execute on function public.rep_move_student(uuid, uuid, date) to authenticated;
