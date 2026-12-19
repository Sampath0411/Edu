-- Tiny public endpoint for the daily keep-alive workflow (.github/workflows).
-- Running this RPC is a real database query and keeps the free Supabase project
-- from being paused for inactivity. It returns no data and touches no tables.

create or replace function public.keep_alive()
returns integer
language sql
stable
set search_path = ''
as $$
  select 1;
$$;

revoke all on function public.keep_alive() from public;
grant execute on function public.keep_alive() to anon, authenticated, service_role;
