// Single-device sign-in helpers. Supabase access tokens include a `session_id`
// claim; the server records the active session id per profile. Older devices
// see check_active_session() return false and are signed out locally.

const REPLACED_KEY = 'student-attendance-session-replaced';

function decodeBase64Url(value: string): string {
  const normalized = value.replace(/-/g, '+').replace(/_/g, '/');
  const padding = normalized.length % 4;
  const padded = padding === 0 ? normalized : normalized + '='.repeat(4 - padding);
  const binary = atob(padded);
  const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
  return new TextDecoder().decode(bytes);
}

/** Extract the Supabase Auth session id from an access token (JWT payload). */
export function sessionIdFromToken(token: string | null | undefined): string | null {
  if (!token) return null;
  const parts = token.split('.');
  if (parts.length < 2) return null;
  try {
    const payload = JSON.parse(decodeBase64Url(parts[1])) as { session_id?: unknown };
    return typeof payload.session_id === 'string' && payload.session_id.trim() ? payload.session_id.trim() : null;
  } catch {
    return null;
  }
}

export function sessionIdFromSession(session: { access_token?: string | null } | null | undefined): string | null {
  return sessionIdFromToken(session?.access_token ?? null);
}

export function markSessionReplaced(): void {
  if (typeof window === 'undefined') return;
  try {
    window.sessionStorage.setItem(REPLACED_KEY, '1');
  } catch {
    // ignore
  }
}

/** Returns true once if the last visit ended because another device signed in. */
export function consumeSessionReplaced(): boolean {
  if (typeof window === 'undefined') return false;
  try {
    const replaced = window.sessionStorage.getItem(REPLACED_KEY) === '1';
    if (replaced) window.sessionStorage.removeItem(REPLACED_KEY);
    return replaced;
  } catch {
    return false;
  }
}
