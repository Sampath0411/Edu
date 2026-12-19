// Student sessions last 3 minutes after sign-in. The deadline is stored per
// account in localStorage so a reload cannot extend it, and it is cleared on
// sign-out or expiry. Only students are subject to this limit.

export const STUDENT_SESSION_MS = 3 * 60 * 1000;
const DEADLINE_PREFIX = 'student-attendance-session-deadline:';
const EXPIRED_KEY = 'student-attendance-session-expired';

function storageAvailable(kind: 'local' | 'session'): boolean {
  return typeof window !== 'undefined' && typeof window[kind === 'local' ? 'localStorage' : 'sessionStorage'] !== 'undefined';
}

export function readSessionDeadline(userId: string): number | null {
  if (!storageAvailable('local')) return null;
  try {
    const raw = window.localStorage.getItem(DEADLINE_PREFIX + userId);
    if (!raw) return null;
    const value = Number(raw);
    return Number.isFinite(value) && value > 0 ? value : null;
  } catch {
    return null;
  }
}

export function writeSessionDeadline(userId: string, deadline: number): void {
  if (!storageAvailable('local')) return;
  try {
    window.localStorage.setItem(DEADLINE_PREFIX + userId, String(deadline));
  } catch {
    // Storage blocked: the in-memory deadline still signs the user out.
  }
}

export function clearSessionDeadline(userId: string): void {
  if (!storageAvailable('local')) return;
  try {
    window.localStorage.removeItem(DEADLINE_PREFIX + userId);
  } catch {
    // ignore
  }
}

/** Remove deadlines for every account - used when a fresh sign-in starts. */
export function clearAllSessionDeadlines(): void {
  if (!storageAvailable('local')) return;
  try {
    const keys: string[] = [];
    for (let i = 0; i < window.localStorage.length; i += 1) {
      const key = window.localStorage.key(i);
      if (key?.startsWith(DEADLINE_PREFIX)) keys.push(key);
    }
    for (const key of keys) window.localStorage.removeItem(key);
  } catch {
    // ignore
  }
}

export function markSessionExpired(): void {
  if (!storageAvailable('session')) return;
  try {
    window.sessionStorage.setItem(EXPIRED_KEY, '1');
  } catch {
    // ignore
  }
}

/** Returns true once if the last visit ended because the 3-minute timer ran out. */
export function consumeSessionExpired(): boolean {
  if (!storageAvailable('session')) return false;
  try {
    const expired = window.sessionStorage.getItem(EXPIRED_KEY) === '1';
    if (expired) window.sessionStorage.removeItem(EXPIRED_KEY);
    return expired;
  } catch {
    return false;
  }
}

/** mm:ss countdown, rounded up so a fresh 3-minute session starts at 3:00. */
export function formatSessionRemaining(ms: number): string {
  const totalSeconds = Math.max(0, Math.ceil(ms / 1000));
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${minutes}:${String(seconds).padStart(2, '0')}`;
}
