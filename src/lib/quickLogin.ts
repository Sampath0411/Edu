// Fingerprint-bound quick sign-in ("Continue as … on this device").
//
// After a successful password or passkey sign-in the app asks the quick-login
// Edge Function for a random device token. The server stores only the token
// hash, bound to the HMAC of the FingerprintJS visitor id. On a later visit the
// login page can exchange the stored token + matching fingerprint for a normal
// Supabase session with one tap.

import { supabase } from './supabase';
import { getVisitorId } from './device';
import type { Profile } from '../types';

const STORAGE_KEY = 'student-attendance-quick-login';
const FUNCTION_URL = `${(import.meta.env.VITE_SUPABASE_URL ?? '').trim().replace(/\/+$/, '')}/functions/v1/quick-login`;
const ANON_KEY = (import.meta.env.VITE_SUPABASE_ANON_KEY ?? '').trim();

export interface StoredQuickLogin {
  token: string;
  regNo: string;
  fullName: string;
  deviceRef: string;
  expiresAt: string | null;
}

export class QuickLoginError extends Error {
  status: number;
  expired: boolean;
  constructor(message: string, status: number) {
    super(message);
    this.name = 'QuickLoginError';
    this.status = status;
    this.expired = status === 401 || status === 404 || status === 410;
  }
}

export function readStoredQuickLogin(): StoredQuickLogin | null {
  if (typeof window === 'undefined') return null;
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<StoredQuickLogin>;
    if (!parsed || typeof parsed.token !== 'string' || typeof parsed.regNo !== 'string') {
      window.localStorage.removeItem(STORAGE_KEY);
      return null;
    }
    if (parsed.expiresAt && Date.parse(parsed.expiresAt) <= Date.now()) {
      window.localStorage.removeItem(STORAGE_KEY);
      return null;
    }
    return {
      token: parsed.token,
      regNo: parsed.regNo,
      fullName: typeof parsed.fullName === 'string' ? parsed.fullName : '',
      deviceRef: typeof parsed.deviceRef === 'string' ? parsed.deviceRef : '',
      expiresAt: typeof parsed.expiresAt === 'string' ? parsed.expiresAt : null,
    };
  } catch {
    return null;
  }
}

export function clearStoredQuickLogin(): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.removeItem(STORAGE_KEY);
  } catch {
    // storage unavailable
  }
}

function writeStoredQuickLogin(entry: StoredQuickLogin): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(entry));
  } catch {
    // storage full or blocked: quick sign-in simply stays off
  }
}

interface QuickLoginResponse {
  error?: string;
  token?: string;
  expires_at?: string | null;
  device_ref?: string;
  session?: {
    access_token: string;
    refresh_token: string;
    expires_in: number;
    expires_at: number;
    token_type: string;
  };
}

async function postQuickLogin(payload: Record<string, unknown>, accessToken?: string | null): Promise<QuickLoginResponse> {
  if (!FUNCTION_URL.startsWith('http') || !ANON_KEY) {
    throw new QuickLoginError('Quick sign-in is not configured for this build.', 500);
  }
  const headers: Record<string, string> = {
    apikey: ANON_KEY,
    'Content-Type': 'application/json',
  };
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`;

  let response: Response;
  try {
    response = await fetch(FUNCTION_URL, {
      method: 'POST',
      headers,
      body: JSON.stringify(payload),
    });
  } catch {
    throw new QuickLoginError('Could not reach the server. Check your connection and try again.', 0);
  }

  let data: QuickLoginResponse = {};
  try {
    data = (await response.json()) as QuickLoginResponse;
  } catch {
    // non-JSON response
  }
  if (!response.ok) {
    throw new QuickLoginError(data.error || 'Quick sign-in failed. Try your password instead.', response.status);
  }
  return data;
}

let enrollingFor: string | null = null;

/** Issue a fresh quick-login token for this browser and remember it locally. */
export async function enrollQuickLogin(profile: Profile): Promise<boolean> {
  if (enrollingFor === profile.id) return false;
  enrollingFor = profile.id;
  try {
    const visitorId = await getVisitorId();
    if (!visitorId) return false;
    const { data } = await supabase.auth.getSession();
    const accessToken = data.session?.access_token;
    if (!accessToken) return false;
    const result = await postQuickLogin({ action: 'enroll', visitor_id: visitorId }, accessToken);
    if (!result.token) return false;
    writeStoredQuickLogin({
      token: result.token,
      regNo: profile.reg_no,
      fullName: profile.full_name,
      deviceRef: result.device_ref ?? '',
      expiresAt: result.expires_at ?? null,
    });
    return true;
  } catch {
    return false;
  } finally {
    enrollingFor = null;
  }
}

/** One-tap sign-in with the stored device token + current fingerprint. */
export async function quickSignIn(): Promise<void> {
  const stored = readStoredQuickLogin();
  if (!stored) throw new QuickLoginError('Quick sign-in is not set up on this device.', 404);

  const visitorId = await getVisitorId();
  if (!visitorId) {
    throw new QuickLoginError('Could not verify this device. Sign in with your password instead.', 0);
  }

  try {
    const result = await postQuickLogin({ action: 'login', token: stored.token, visitor_id: visitorId });
    if (!result.session) throw new QuickLoginError('Quick sign-in failed. Try your password instead.', 500);
    const { error } = await supabase.auth.setSession({
      access_token: result.session.access_token,
      refresh_token: result.session.refresh_token,
    });
    if (error) throw new QuickLoginError(error.message || 'Quick sign-in failed. Try your password instead.', 500);
  } catch (error) {
    if (error instanceof QuickLoginError && error.expired) clearStoredQuickLogin();
    throw error;
  }
}

/** Revoke this browser's quick-login token on the server and forget it locally. */
export async function revokeQuickLogin(): Promise<void> {
  const stored = readStoredQuickLogin();
  try {
    const [visitorId, sessionResult] = await Promise.all([getVisitorId(), supabase.auth.getSession()]);
    const accessToken = sessionResult.data.session?.access_token;
    if (accessToken) {
      // Revoke every token issued to this browser fingerprint, not just the
      // one currently stored, so turning quick sign-in off really turns it off.
      await postQuickLogin(
        { action: 'revoke', token: stored?.token ?? null, visitor_id: visitorId },
        accessToken,
      );
    }
  } catch {
    // Local removal still disables quick sign-in on this browser.
  } finally {
    clearStoredQuickLogin();
  }
}
