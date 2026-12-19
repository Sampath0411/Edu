-- Function privileges: RPCs are callable by signed-in users only.

do $$
declare
  f record;
begin
  for f in
    select p.oid::regprocedure as signature
    from pg_proc p
    join pg_namespace n on n.oid = p.pronamespace
    where n.nspname = 'private'
  loop
    execute format('revoke all on function %s from public, anon', f.signature);
  end loop;
end;
$$;

revoke all on function public.hook_password_verification_attempt(jsonb) from public, anon, authenticated;
revoke all on function public.configure_dispatch(text, text) from public, anon, authenticated;
grant execute on function public.configure_dispatch(text, text) to service_role;

revoke all on function public.complete_password_change() from public, anon;
revoke all on function public.get_my_attendance() from public, anon;
revoke all on function public.save_attendance_batch(uuid, jsonb, jsonb, text) from public, anon;
revoke all on function public.set_session_state(uuid, jsonb, public.session_status, text) from public, anon;
revoke all on function public.update_attendance_record(uuid, public.attendance_status, text) from public, anon;
revoke all on function public.submit_dispute(uuid, text) from public, anon;
revoke all on function public.resolve_dispute(uuid, boolean) from public, anon;
revoke all on function public.mark_notifications_read(uuid[]) from public, anon;
revoke all on function public.update_notification_preferences(boolean, boolean) from public, anon;
revoke all on function public.register_push_subscription(text, text, text, text) from public, anon;
revoke all on function public.remove_push_subscription(text) from public, anon;
revoke all on function public.get_section_overview(uuid) from public, anon;
revoke all on function public.get_section_report(uuid, date, date) from public, anon;
revoke all on function public.get_suspicious_activity(integer) from public, anon;
revoke all on function public.admin_create_section(text, integer, text) from public, anon;
revoke all on function public.admin_move_student(uuid, uuid, date) from public, anon;
revoke all on function public.admin_update_settings(integer, integer, boolean, text) from public, anon;

grant execute on function public.complete_password_change() to authenticated;
grant execute on function public.get_my_attendance() to authenticated;
grant execute on function public.save_attendance_batch(uuid, jsonb, jsonb, text) to authenticated;
grant execute on function public.set_session_state(uuid, jsonb, public.session_status, text) to authenticated;
grant execute on function public.update_attendance_record(uuid, public.attendance_status, text) to authenticated;
grant execute on function public.submit_dispute(uuid, text) to authenticated;
grant execute on function public.resolve_dispute(uuid, boolean) to authenticated;
grant execute on function public.mark_notifications_read(uuid[]) to authenticated;
grant execute on function public.update_notification_preferences(boolean, boolean) to authenticated;
grant execute on function public.register_push_subscription(text, text, text, text) to authenticated;
grant execute on function public.remove_push_subscription(text) to authenticated;
grant execute on function public.get_section_overview(uuid) to authenticated;
grant execute on function public.get_section_report(uuid, date, date) to authenticated;
grant execute on function public.get_suspicious_activity(integer) to authenticated;
grant execute on function public.admin_create_section(text, integer, text) to authenticated;
grant execute on function public.admin_move_student(uuid, uuid, date) to authenticated;
grant execute on function public.admin_update_settings(integer, integer, boolean, text) to authenticated;
