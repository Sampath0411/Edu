import { createClient } from '@supabase/supabase-js';

const url = (import.meta.env.VITE_SUPABASE_URL ?? '').trim();
const anonKey = (import.meta.env.VITE_SUPABASE_ANON_KEY ?? '').trim();

/** True when the build has Supabase credentials; the app shows a setup screen otherwise. */
export const isSupabaseConfigured = Boolean(url && anonKey);

/** Public VAPID key used to create Web Push subscriptions (base64url, unpadded). */
export const vapidPublicKey = (import.meta.env.VITE_VAPID_PUBLIC_KEY ?? '').trim();

export const supabase = createClient(url || 'http://localhost:54321', anonKey || 'not-configured', {
  auth: {
    persistSession: true,
    autoRefreshToken: true,
    detectSessionInUrl: false,
    flowType: 'pkce',
    storageKey: 'student-attendance-auth',
  },
  global: {
    headers: { 'x-application-name': 'student-attendance' },
  },
});

/** Synthetic login email for a register number (students never see this). */
export function loginEmail(regNo: string): string {
  return `${regNo.trim().toLowerCase()}@students.student-attendance.local`;
}

export function formatRegNo(input: string): string {
  return input.trim().toUpperCase();
}
