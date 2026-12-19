// Server-side Supabase clients and caller verification.
// Every function runs with verify_jwt=false and authenticates requests here.

import { createClient, type SupabaseClient } from 'npm:@supabase/supabase-js@2.120.1';
import { HttpError } from './http.ts';

export type AppRole = 'student' | 'cr' | 'lr' | 'admin';

export interface CallerProfile {
  id: string;
  reg_no: string;
  full_name: string;
  role: AppRole;
  section_id: string | null;
  must_change_password: boolean;
  contact_email: string | null;
}

function env(name: string): string {
  const value = Deno.env.get(name);
  if (!value) throw new HttpError(500, `Server is missing ${name}.`);
  return value;
}

export function serviceClient(): SupabaseClient {
  return createClient(env('SUPABASE_URL'), env('SUPABASE_SERVICE_ROLE_KEY'), {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
}

export function anonClient(): SupabaseClient {
  const key = Deno.env.get('SUPABASE_ANON_KEY') ?? Deno.env.get('SUPABASE_PUBLISHABLE_KEY') ?? '';
  if (!key) throw new HttpError(500, 'Server is missing SUPABASE_ANON_KEY.');
  return createClient(env('SUPABASE_URL'), key, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
}

function sessionIdFromAccessToken(token: string | null | undefined): string | null {
  if (!token) return null;
  const parts = token.split('.');
  if (parts.length < 2) return null;
  try {
    const normalized = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const pad = normalized.length % 4;
    const binary = atob(pad ? normalized + '='.repeat(4 - pad) : normalized);
    const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
    const payload = JSON.parse(new TextDecoder().decode(bytes)) as { session_id?: unknown };
    return typeof payload.session_id === 'string' && payload.session_id.trim() ? payload.session_id.trim() : null;
  } catch {
    return null;
  }
}

/** Make this auth session the account's single active session (Edge Function logins). */
export async function claimSessionForProfile(
  admin: SupabaseClient,
  profileId: string,
  accessToken: string,
): Promise<void> {
  const sessionId = sessionIdFromAccessToken(accessToken);
  if (!sessionId) throw new HttpError(500, 'Could not start your session. Try signing in with your password.');
  const { data, error } = await admin.rpc('service_claim_active_session', {
    p_profile: profileId,
    p_session_id: sessionId,
  });
  if (error || !data) {
    console.error('session claim failed', error?.message);
    throw new HttpError(500, 'Could not start your session. Try signing in with your password.');
  }
}

function bearer(req: Request): string | null {
  const header = req.headers.get('authorization') ?? req.headers.get('Authorization');
  if (!header) return null;
  const match = /^Bearer\s+(.+)$/i.exec(header.trim());
  return match ? match[1].trim() : null;
}

/** Verify the caller's access token with GoTrue and load their profile with the service role. */
export async function requireCaller(req: Request): Promise<CallerProfile> {
  const token = bearer(req);
  if (!token) throw new HttpError(401, 'Sign in to continue.');

  const auth = anonClient();
  const { data, error } = await auth.auth.getUser(token);
  if (error || !data.user) throw new HttpError(401, 'Your session has expired. Sign in again.');

  const admin = serviceClient();
  const sessionId = sessionIdFromAccessToken(token);
  const { data: active, error: activeError } = await admin.rpc('service_active_session_matches', {
    p_profile: data.user.id,
    p_session_id: sessionId,
  });
  if (activeError) {
    console.error('session check failed', activeError.message);
    throw new HttpError(500, 'Could not verify your session. Please try again.');
  }
  if (!active) {
    throw new HttpError(401, 'This account was signed in on another device. Sign in again to continue.');
  }

  const { data: profile, error: profileError } = await admin
    .from('profiles')
    .select('id, reg_no, full_name, role, section_id, must_change_password, contact_email')
    .eq('id', data.user.id)
    .maybeSingle();

  if (profileError) throw new HttpError(500, 'Could not load your profile.');
  if (!profile) throw new HttpError(403, 'Your account has not been set up yet.');
  if (profile.must_change_password) {
    throw new HttpError(403, 'Change your temporary password before continuing.');
  }
  return profile as CallerProfile;
}

export async function requireAdmin(req: Request): Promise<CallerProfile> {
  const caller = await requireCaller(req);
  if (caller.role !== 'admin') throw new HttpError(403, 'Only the admin can do that.');
  return caller;
}

export async function requireManager(req: Request): Promise<CallerProfile> {
  const caller = await requireCaller(req);
  if (caller.role !== 'admin' && caller.role !== 'cr' && caller.role !== 'lr') {
    throw new HttpError(403, 'Only class representatives and admins can do that.');
  }
  return caller;
}

export function syntheticEmail(regNo: string): string {
  return `${regNo.toLowerCase()}@students.student-attendance.local`;
}
