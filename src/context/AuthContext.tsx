// Single source of truth for the signed-in user. Supabase Auth owns the
// session; the profile row (loaded under RLS) decides role, section and whether
// the user must change their temporary password before anything else works.

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import { useQueryClient } from '@tanstack/react-query';
import type { Session, User } from '@supabase/supabase-js';
import { supabase, loginEmail, formatRegNo, isSupabaseConfigured } from '../lib/supabase';
import {
  DEFAULT_SETTINGS,
  checkActiveSession,
  claimActiveSession,
  completePasswordChange,
  fetchSettings,
  releaseActiveSession,
} from '../lib/api';
import { signInWithPasskey as passkeySignIn } from '../lib/passkeys';
import { disablePush, syncPushSubscription } from '../lib/push';
import { sendDeviceSignal } from '../lib/device';
import { clearStoredQuickLogin, enrollQuickLogin, quickSignIn, readStoredQuickLogin, revokeQuickLogin } from '../lib/quickLogin';
import { markSessionReplaced, sessionIdFromSession } from '../lib/sessionGuard';
import { clearOtherReadCacheUsers, clearReadCacheForUser, clearReadCaches } from '../lib/offline';
import { setReadCacheUser } from '../hooks/queries';
import {
  STUDENT_SESSION_MS,
  clearAllSessionDeadlines,
  clearSessionDeadline,
  markSessionExpired,
  readSessionDeadline,
  writeSessionDeadline,
} from '../lib/sessionTimer';
import { validateNewPassword } from '../lib/validation';
import type { AppSettings, Profile } from '../types';

interface AuthContextValue {
  session: Session | null;
  user: User | null;
  profile: Profile | null;
  settings: AppSettings;
  /** True until the first session check finishes. */
  booting: boolean;
  /** True while a sign-in attempt is in flight. */
  signingIn: boolean;
  /** Set when a session exists but the profile could not be loaded. */
  profileError: string | null;
  /** True while the signed-in user's profile is being fetched after sign-in. */
  profileLoading: boolean;
  mustChangePassword: boolean;
  signInWithPassword: (regNo: string, password: string) => Promise<void>;
  signInWithPasskey: (regNo: string) => Promise<void>;
  /** Fingerprint-bound one-tap sign-in using a token remembered on this device. */
  signInWithQuickLogin: () => Promise<void>;
  /** Confirms the current password before replacing it with a new one. */
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>;
  /** Epoch ms when the signed-in student will be signed out automatically. */
  sessionDeadline: number | null;
  refreshProfile: () => Promise<void>;
  refreshSettings: () => Promise<void>;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

const PROFILE_CACHE_KEY = 'student-attendance-profile-cache';
const SETTINGS_CACHE_KEY = 'student-attendance-settings-cache';
const PENDING_PASSWORD_CHANGE_KEY = 'student-attendance-pending-password-change';

interface CachedProfile {
  userId: string;
  profile: Profile;
  savedAt: number;
}

function readCachedProfile(userId: string): Profile | null {
  if (typeof window === 'undefined') return null;
  try {
    const raw = window.localStorage.getItem(PROFILE_CACHE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<CachedProfile>;
    if (
      !parsed ||
      parsed.userId !== userId ||
      !parsed.profile ||
      parsed.profile.id !== userId ||
      typeof parsed.profile.reg_no !== 'string' ||
      typeof parsed.profile.role !== 'string'
    ) {
      return null;
    }
    return parsed.profile as Profile;
  } catch {
    return null;
  }
}

function writeCachedProfile(profile: Profile): void {
  if (typeof window === 'undefined') return;
  try {
    const entry: CachedProfile = { userId: profile.id, profile, savedAt: Date.now() };
    window.localStorage.setItem(PROFILE_CACHE_KEY, JSON.stringify(entry));
  } catch {
    // Storage full or blocked: offline boot falls back to loading from server.
  }
}

function readCachedSettings(): AppSettings {
  if (typeof window === 'undefined') return DEFAULT_SETTINGS;
  try {
    const raw = window.localStorage.getItem(SETTINGS_CACHE_KEY);
    if (!raw) return DEFAULT_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<AppSettings> | null;
    if (!parsed || typeof parsed !== 'object') return DEFAULT_SETTINGS;
    return { ...DEFAULT_SETTINGS, ...parsed };
  } catch {
    return DEFAULT_SETTINGS;
  }
}

function writeCachedSettings(settings: AppSettings): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(SETTINGS_CACHE_KEY, JSON.stringify(settings));
  } catch {
    // ignore storage failure
  }
}

function clearAuthCaches(): void {
  void clearReadCaches();
  setReadCacheUser(null);
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.removeItem(PROFILE_CACHE_KEY);
    window.localStorage.removeItem(SETTINGS_CACHE_KEY);
  } catch {
    // ignore
  }
}

function readPendingPasswordChange(): string | null {
  if (typeof window === 'undefined') return null;
  try {
    return window.localStorage.getItem(PENDING_PASSWORD_CHANGE_KEY);
  } catch {
    return null;
  }
}

function writePendingPasswordChange(userId: string): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(PENDING_PASSWORD_CHANGE_KEY, userId);
  } catch {
    // ignore
  }
}

function clearPendingPasswordChange(): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.removeItem(PENDING_PASSWORD_CHANGE_KEY);
  } catch {
    // ignore
  }
}

function isNetworkFailure(error: unknown): boolean {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) return true;
  const message = error instanceof Error ? error.message : String(error ?? '');
  return /failed to fetch|networkerror|network request failed|load failed|fetch failed|internet connection|timeout|timed out|offline/i.test(
    message,
  );
}

function wait(ms: number): Promise<void> {
  return new Promise<void>((resolve) => window.setTimeout(resolve, ms));
}

function friendlyAuthError(error: unknown): string {
  const raw = (error instanceof Error ? error.message : String(error ?? '')).trim();
  if (!raw) return 'Sign-in failed. Please try again.';
  if (/invalid login credentials|invalid_credentials/i.test(raw)) return 'Incorrect register number or password.';
  if (/too many|locked|try again in/i.test(raw)) return raw;
  if (/email not confirmed|not confirmed/i.test(raw)) return 'Your account is not active yet. Ask your admin to check it.';
  if (/rate limit|too many requests/i.test(raw)) return 'Too many attempts right now. Wait a minute and try again.';
  if (/failed to fetch|network|fetch failed/i.test(raw)) return 'Could not reach the server. Check your connection and try again.';
  return raw;
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [session, setSession] = useState<Session | null>(null);
  const [profile, setProfile] = useState<Profile | null>(null);
  const [settings, setSettings] = useState<AppSettings>(() => readCachedSettings());
  const [settingsReady, setSettingsReady] = useState(false);
  const [booting, setBooting] = useState(() => isSupabaseConfigured);
  const [signingIn, setSigningIn] = useState(false);
  const [profileError, setProfileError] = useState<string | null>(null);
  const [profileLoading, setProfileLoading] = useState(false);
  const [sessionDeadline, setSessionDeadline] = useState<number | null>(null);
  const activeUserRef = useRef<string | null>(null);
  const pendingProfileRef = useRef<{ userId: string; promise: Promise<Profile | null> } | null>(null);
  const deviceSignalSentFor = useRef<string | null>(null);
  const explicitSignInRef = useRef(false);
  const quickEnrollSettled = useRef<string | null>(null);
  const expiringRef = useRef(false);
  const replacingRef = useRef(false);
  const claimedRef = useRef(false);

  const clearSessionState = useCallback(() => {
    pendingProfileRef.current = null;
    setProfileLoading(false);
    setProfile(null);
    setProfileError(null);
    setSession(null);
    setSessionDeadline(null);
    deviceSignalSentFor.current = null;
    quickEnrollSettled.current = null;
    explicitSignInRef.current = false;
    expiringRef.current = false;
    claimedRef.current = false;
  }, []);

  const loadProfile = useCallback((userId: string): Promise<Profile | null> => {
    // The auth listener and the sign-in call can both ask for the profile at
    // once. Share the in-flight request instead of racing two updates.
    if (pendingProfileRef.current?.userId === userId) return pendingProfileRef.current.promise;
    setProfileLoading(true);
    const promise = (async (): Promise<Profile | null> => {
      try {
        const { data, error } = await supabase.from('profiles').select('*').eq('id', userId).maybeSingle();
        if (activeUserRef.current !== userId) return null; // signed out or switched user mid-request
        if (error) {
          const network = isNetworkFailure(error) || /failed to fetch|network/i.test(error.message);
          if (network) {
            const cached = readCachedProfile(userId);
            if (cached) {
              setProfileError(null);
              setReadCacheUser(cached.role === 'admin' ? null : cached.id);
              if (cached.role !== 'admin') void clearOtherReadCacheUsers(cached.id);
              setProfile(cached);
              return cached;
            }
          }
          setProfileError(
            network
              ? 'Could not reach the server to load your profile.'
              : 'Your profile could not be loaded. Ask your admin to check your account.',
          );
          return null;
        }
        if (!data) {
          setProfileError('Your account is signed in but has no profile yet. Ask your admin to finish setting it up.');
          return null;
        }
        setProfileError(null);
        const typed = data as Profile;
        writeCachedProfile(typed);
        setReadCacheUser(typed.role === 'admin' ? null : typed.id);
        if (typed.role !== 'admin') void clearOtherReadCacheUsers(typed.id);
        setProfile(typed);
        return typed;
      } catch (error) {
        if (activeUserRef.current === userId) {
          if (isNetworkFailure(error)) {
            const cached = readCachedProfile(userId);
            if (cached) {
              setProfileError(null);
              setReadCacheUser(cached.role === 'admin' ? null : cached.id);
              if (cached.role !== 'admin') void clearOtherReadCacheUsers(cached.id);
              setProfile(cached);
              return cached;
            }
          }
          setProfileError('Could not reach the server to load your profile. Check your connection and try again.');
        }
        return null;
      } finally {
        if (activeUserRef.current === userId && pendingProfileRef.current?.userId === userId) {
          pendingProfileRef.current = null;
          setProfileLoading(false);
        }
      }
    })();
    pendingProfileRef.current = { userId, promise };
    return promise;
  }, []);

  const refreshSettings = useCallback(async () => {
    if (!isSupabaseConfigured) {
      setSettingsReady(true);
      return;
    }
    try {
      const next = await fetchSettings();
      writeCachedSettings(next);
      setSettings(next);
    } catch {
      // Keep last known (cached) settings; defaults are safe.
    } finally {
      setSettingsReady(true);
    }
  }, []);

  const flushPendingPasswordChange = useCallback(async (userId: string): Promise<boolean> => {
    if (readPendingPasswordChange() !== userId) return false;
    try {
      await completePasswordChange();
      clearPendingPasswordChange();
      return true;
    } catch {
      return false;
    }
  }, []);

  const ensureClaimed = useCallback(async (activeSession: Session | null, force: boolean): Promise<boolean> => {
    const sessionId = sessionIdFromSession(activeSession);
    if (!sessionId) return false;
    return claimActiveSession(sessionId, force);
  }, []);

  const abandonSignIn = useCallback(async () => {
    activeUserRef.current = null;
    claimedRef.current = false;
    try {
      const { data } = await supabase.auth.getSession();
      const sessionId = sessionIdFromSession(data.session);
      if (sessionId) {
        await Promise.race([releaseActiveSession(sessionId).catch(() => undefined), wait(1500)]);
      }
    } catch {
      // ignore
    }
    try {
      await Promise.race([
        supabase.auth.signOut({ scope: 'local' }).catch(() => undefined),
        wait(2500),
      ]);
    } catch {
      // ignore
    }
    clearSessionState();
  }, [clearSessionState]);

  // Another device signed in with this account: drop this device's local
  // session only (never global sign-out, which would kick the new device).
  const handleSessionReplaced = useCallback(async () => {
    if (replacingRef.current) return;
    replacingRef.current = true;
    try {
      const uid = activeUserRef.current;
      if (uid) clearSessionDeadline(uid);
      markSessionReplaced();
      claimedRef.current = false;
      // This browser's quick sign-in belongs to the replaced session: revoke it
      // on the server where possible and always forget it locally.
      const revokePromise = revokeQuickLogin().catch(() => undefined);
      clearStoredQuickLogin();
      try {
        await Promise.race([revokePromise, wait(1500)]);
      } catch {
        // ignore
      }
      try {
        await Promise.race([
          supabase.auth.signOut({ scope: 'local' }).catch(() => undefined),
          wait(4000),
        ]);
      } catch {
        // ignore
      }
      try {
        const { data } = await supabase.auth.getSession();
        if (data.session) await supabase.auth.signOut({ scope: 'local' });
      } catch {
        // ignore
      }
      clearAuthCaches();
      queryClient.clear();
      activeUserRef.current = null;
      clearSessionState();
    } finally {
      replacingRef.current = false;
    }
  }, [clearSessionState, queryClient]);

  const refreshProfile = useCallback(async () => {
    const { data } = await supabase.auth.getUser();
    if (!data.user) return;

    // Offline cold starts can display the cached profile before the single-device
    // claim has reached the server. Retry the claim before refreshing data.
    if (!claimedRef.current) {
      const { data: sessionData } = await supabase.auth.getSession();
      const existing = sessionData.session;
      if (!existing?.user) return;
      try {
        const active = await ensureClaimed(existing, false);
        if (!active) {
          await handleSessionReplaced();
          return;
        }
        claimedRef.current = true;
      } catch (error) {
        if (isNetworkFailure(error)) {
          const cached = readCachedProfile(existing.user.id);
          if (cached) {
            setProfileError(null);
            setReadCacheUser(cached.role === 'admin' ? null : cached.id);
            if (cached.role !== 'admin') void clearOtherReadCacheUsers(cached.id);
            setProfile(cached);
            void refreshSettings();
          } else {
            setProfileError('Could not reach the server to load your profile. Check your connection and try again.');
          }
        } else {
          setProfileError('Could not reach the server to load your profile. Check your connection and try again.');
        }
        return;
      }
    }

    await flushPendingPasswordChange(data.user.id);
    await loadProfile(data.user.id);
  }, [ensureClaimed, flushPendingPasswordChange, handleSessionReplaced, loadProfile, refreshSettings]);

  // Initial session check: an existing session must still be the account's
  // active session before any profile data is loaded, otherwise this device
  // was replaced by a newer sign-in.
  useEffect(() => {
    if (!isSupabaseConfigured) return;
    let cancelled = false;
    (async () => {
      try {
        const { data } = await supabase.auth.getSession();
        if (cancelled) return;
        const existing = data.session;
        activeUserRef.current = existing?.user.id ?? null;
        if (!existing?.user) {
          setSession(null);
          return;
        }
        setSession(existing);
        let active = false;
        try {
          active = await ensureClaimed(existing, false);
          if (active) claimedRef.current = true;
        } catch (error) {
          if (cancelled) return;
          if (isNetworkFailure(error)) {
            const cached = readCachedProfile(existing.user.id);
            if (cached) {
              // Offline cold start: open with the cached profile and retry the
              // single-device claim automatically when the connection returns.
              claimedRef.current = false;
              setProfileError(null);
              setReadCacheUser(cached.role === 'admin' ? null : cached.id);
              if (cached.role !== 'admin') void clearOtherReadCacheUsers(cached.id);
              setProfile(cached);
              setSettingsReady(true);
              return;
            }
          }
          setProfileError('Could not reach the server. Check your connection and reload.');
          return;
        }
        if (cancelled) return;
        if (!active) {
          await handleSessionReplaced();
          return;
        }
        await flushPendingPasswordChange(existing.user.id);
        await Promise.all([loadProfile(existing.user.id), refreshSettings()]);
      } catch {
        if (!cancelled) setProfileError('Could not reach the server. Check your connection and reload.');
      } finally {
        if (!cancelled) setBooting(false);
      }
    })();

    const { data: sub } = supabase.auth.onAuthStateChange((event, nextSession) => {
      const previousUserId = activeUserRef.current;
      if (event === 'SIGNED_OUT' || !nextSession) {
        if (previousUserId) clearSessionDeadline(previousUserId);
        activeUserRef.current = null;
        clearSessionState();
        return;
      }
      // Explicit sign-in helpers claim the active session before loading the
      // profile, so the listener only mirrors the session state.
      activeUserRef.current = nextSession.user.id;
      setSession(nextSession);
    });

    return () => {
      cancelled = true;
      sub.subscription.unsubscribe();
    };
  }, [clearSessionState, ensureClaimed, flushPendingPasswordChange, handleSessionReplaced, loadProfile, refreshSettings]);

  // Keep the admin-controlled student timeout in step across open tabs. Polling
  // is light (settings is a small table) and refreshes immediately on focus.
  useEffect(() => {
    if (!session?.user || !profile) return;
    const refresh = () => void refreshSettings();
    const interval = window.setInterval(refresh, 15_000);
    window.addEventListener('focus', refresh);
    const onVisibility = () => {
      if (document.visibilityState === 'visible') refresh();
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      window.clearInterval(interval);
      window.removeEventListener('focus', refresh);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [session?.user, profile, refreshSettings]);

  // Students get a 3-minute deadline only while the admin toggle is on. The
  // deadline is persisted per account so a reload cannot extend it; turning
  // the toggle off clears it, and turning it back on starts a fresh 3 minutes.
  useEffect(() => {
    let cancelled = false;
    const apply = () => {
      if (cancelled) return;
      if (!profile || !session?.user || profile.id !== session.user.id || !settingsReady) {
        setSessionDeadline(null);
        return;
      }
      if (profile.role !== 'student') {
        setSessionDeadline(null);
        return;
      }
      if (!settings.student_session_timeout_enabled) {
        clearSessionDeadline(profile.id);
        setSessionDeadline(null);
        return;
      }
      let deadline = readSessionDeadline(profile.id);
      if (deadline === null) {
        deadline = Date.now() + STUDENT_SESSION_MS;
        writeSessionDeadline(profile.id, deadline);
      }
      setSessionDeadline(deadline);
    };
    // Apply asynchronously so the effect never triggers a synchronous
    // cascading render while still reconciling the persisted deadline.
    const timer = window.setTimeout(apply, 0);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [profile, session?.user, settingsReady, settings.student_session_timeout_enabled]);

  // Once signed in with a usable profile: re-attach push to this account and
  // (once per browser session) send the hashed device signal.
  useEffect(() => {
    if (!session || !profile || profile.must_change_password) return;
    void syncPushSubscription();

    if (deviceSignalSentFor.current !== profile.id) {
      deviceSignalSentFor.current = profile.id;
      void sendDeviceSignal().then((isNew) => {
        if (isNew) void queryClient.invalidateQueries({ queryKey: ['notifications'] });
      });
    }
  }, [session, profile, queryClient]);

  // Fingerprint-bound quick sign-in: after an explicit password/passkey sign-in
  // (and after the forced password change), issue a fresh device token. On a
  // plain reload keep the existing token instead of rotating it.
  useEffect(() => {
    if (!session || !profile || profile.must_change_password) return;
    if (quickEnrollSettled.current === profile.id) return;
    const explicit = explicitSignInRef.current;
    explicitSignInRef.current = false;
    const stored = readStoredQuickLogin();
    quickEnrollSettled.current = profile.id;
    if (!explicit && stored && stored.regNo === profile.reg_no) return;
    void enrollQuickLogin(profile).catch(() => undefined);
  }, [session, profile]);

  // Single-device enforcement: poll the lightweight RPC and also re-check when
  // the tab regains focus/visibility. If another device signed in, sign out
  // locally and show the explanation on the login page. Network errors are
  // ignored so a flaky connection never signs anyone out.
  useEffect(() => {
    if (!session?.user || !profile) return;
    const sessionId = sessionIdFromSession(session);
    if (!sessionId) return;
    let stopped = false;
    let checking = false;
    const verify = async () => {
      if (stopped || checking || replacingRef.current) return;
      checking = true;
      try {
        const active = await checkActiveSession(sessionId);
        if (!stopped && active === false) {
          // Guard against a local session rotation (e.g. password re-auth)
          // that happened before React re-rendered this effect.
          const { data } = await supabase.auth.getSession().catch(() => ({ data: { session: null } }));
          const latestSessionId = sessionIdFromSession(data.session);
          if (latestSessionId && latestSessionId !== sessionId) return;
          stopped = true;
          await handleSessionReplaced();
        }
      } catch {
        // Keep the session on a network hiccup; try again next tick.
      } finally {
        checking = false;
      }
    };
    const interval = window.setInterval(() => void verify(), 4000);
    const onFocus = () => void verify();
    const onVisibility = () => {
      if (document.visibilityState === 'visible') void verify();
    };
    window.addEventListener('focus', onFocus);
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      stopped = true;
      window.clearInterval(interval);
      window.removeEventListener('focus', onFocus);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [session, profile, handleSessionReplaced]);

  // Offline cold start recovery: when the profile was opened from cache before
  // the server claim succeeded, retry the claim on reconnect/focus and once the
  // session set is known to be active, refresh profile and settings.
  useEffect(() => {
    if (!session?.user || !profile || claimedRef.current) return;
    let cancelled = false;
    let checking = false;
    const retry = async () => {
      if (cancelled || checking || claimedRef.current || replacingRef.current) return;
      checking = true;
      try {
        const active = await ensureClaimed(session, false);
        if (cancelled) return;
        if (!active) {
          await handleSessionReplaced();
          return;
        }
        claimedRef.current = true;
        await flushPendingPasswordChange(session.user.id);
        await Promise.all([loadProfile(session.user.id), refreshSettings()]);
      } catch {
        // Still offline or server unavailable; the next tick retries.
      } finally {
        checking = false;
      }
    };
    const onOnline = () => void retry();
    const onVisibility = () => {
      if (document.visibilityState === 'visible') void retry();
    };
    const interval = window.setInterval(() => void retry(), 8000);
    window.addEventListener('online', onOnline);
    window.addEventListener('focus', onOnline);
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      cancelled = true;
      window.clearInterval(interval);
      window.removeEventListener('online', onOnline);
      window.removeEventListener('focus', onOnline);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [session, profile, ensureClaimed, flushPendingPasswordChange, handleSessionReplaced, loadProfile, refreshSettings]);

  // If the password was changed but complete_password_change() failed mid-way
  // (network drop), keep retrying it automatically instead of trapping the user
  // on the change-password screen with a password that no longer matches.
  useEffect(() => {
    if (!session?.user || !profile?.must_change_password) return;
    const userId = session.user.id;
    if (readPendingPasswordChange() !== userId) return;
    let cancelled = false;
    let retrying = false;
    const retry = async () => {
      if (cancelled || retrying) return;
      retrying = true;
      try {
        await completePasswordChange();
        if (cancelled) return;
        clearPendingPasswordChange();
        await refreshProfile();
        queryClient.clear();
      } catch {
        // Keep the pending flag; next tick or reconnect retries.
      } finally {
        retrying = false;
      }
    };
    void retry();
    const interval = window.setInterval(() => void retry(), 5000);
    const onOnline = () => void retry();
    window.addEventListener('online', onOnline);
    return () => {
      cancelled = true;
      window.clearInterval(interval);
      window.removeEventListener('online', onOnline);
    };
  }, [session?.user, profile?.must_change_password, queryClient, refreshProfile]);

  const signInWithPassword = useCallback(
    async (regNoInput: string, password: string) => {
      if (!isSupabaseConfigured) throw new Error('Supabase is not configured for this build.');
      const regNo = formatRegNo(regNoInput);
      if (!regNo) throw new Error('Enter your register number.');
      if (!password) throw new Error('Enter your password.');
      clearAllSessionDeadlines();
      expiringRef.current = false;
      setSigningIn(true);
      explicitSignInRef.current = true;
      quickEnrollSettled.current = null;
      let obtained = false;
      try {
        const { data, error } = await supabase.auth.signInWithPassword({ email: loginEmail(regNo), password });
        if (error) throw new Error(friendlyAuthError(error));
        if (!data.session?.user) throw new Error('Sign-in failed. Please try again.');
        obtained = true;
        const active = await ensureClaimed(data.session, true);
        if (!active) throw new Error('Could not start your session on this device. Please try again.');
        claimedRef.current = true;
        await Promise.all([loadProfile(data.session.user.id), refreshSettings()]);
      } catch (error) {
        if (obtained) await abandonSignIn();
        throw error;
      } finally {
        setSigningIn(false);
      }
    },
    [abandonSignIn, ensureClaimed, loadProfile, refreshSettings],
  );

  const signInWithPasskey = useCallback(
    async (regNoInput: string) => {
      if (!isSupabaseConfigured) throw new Error('Supabase is not configured for this build.');
      const regNo = formatRegNo(regNoInput);
      clearAllSessionDeadlines();
      expiringRef.current = false;
      setSigningIn(true);
      explicitSignInRef.current = true;
      quickEnrollSettled.current = null;
      let obtained = false;
      try {
        await passkeySignIn(regNo);
        obtained = true;
        const { data } = await supabase.auth.getSession();
        const activeSession = data.session;
        if (!activeSession?.user) throw new Error('Sign-in failed. Please try again.');
        const active = await ensureClaimed(activeSession, true);
        if (!active) throw new Error('Could not start your session on this device. Please try again.');
        claimedRef.current = true;
        await Promise.all([loadProfile(activeSession.user.id), refreshSettings()]);
      } catch (error) {
        if (obtained) await abandonSignIn();
        throw new Error(friendlyAuthError(error), { cause: error });
      } finally {
        setSigningIn(false);
      }
    },
    [abandonSignIn, ensureClaimed, loadProfile, refreshSettings],
  );

  const signInWithQuickLogin = useCallback(async () => {
    if (!isSupabaseConfigured) throw new Error('Supabase is not configured for this build.');
    clearAllSessionDeadlines();
    expiringRef.current = false;
    setSigningIn(true);
    explicitSignInRef.current = false;
    quickEnrollSettled.current = null;
    let obtained = false;
    try {
      await quickSignIn();
      obtained = true;
      const { data } = await supabase.auth.getSession();
      const activeSession = data.session;
      if (!activeSession?.user) throw new Error('Quick sign-in failed. Sign in with your password instead.');
      const active = await ensureClaimed(activeSession, true);
      if (!active) throw new Error('Could not start your session on this device. Please try again.');
      claimedRef.current = true;
      await Promise.all([loadProfile(activeSession.user.id), refreshSettings()]);
    } catch (error) {
      if (obtained) await abandonSignIn();
      throw new Error(friendlyAuthError(error), { cause: error });
    } finally {
      setSigningIn(false);
    }
  }, [abandonSignIn, ensureClaimed, loadProfile, refreshSettings]);

  const changePassword = useCallback(
    async (currentPassword: string, newPassword: string) => {
      if (!currentPassword) throw new Error('Enter your current password.');
      const invalid = validateNewPassword(newPassword);
      if (invalid) throw new Error(invalid);
      if (currentPassword === newPassword) {
        throw new Error('Choose a new password that is different from your current one.');
      }
      const targetUserId = profile?.id ?? session?.user.id ?? null;
      const email = profile?.reg_no ? loginEmail(profile.reg_no) : session?.user.email;
      if (!email) throw new Error('Your account could not be verified. Sign out and sign in again.');

      // A previous attempt already changed the password but failed to update the
      // profile flag. The old password no longer works, so finish that update
      // idempotently instead of asking for the current password again.
      if (targetUserId && readPendingPasswordChange() === targetUserId) {
        try {
          await completePasswordChange();
          clearPendingPasswordChange();
          await refreshProfile();
          queryClient.clear();
          return;
        } catch (error) {
          throw new Error(
            'Your password was already changed, but your account update could not be saved yet. We will keep retrying automatically — check your connection.',
            { cause: error },
          );
        }
      }

      // Re-authenticate with the current password before accepting a new one.
      // This works even when the hosted "require current password" setting is off.
      const { data: verifyData, error: verifyError } = await supabase.auth.signInWithPassword({
        email,
        password: currentPassword,
      });
      if (verifyError) {
        if (/invalid login credentials|invalid_credentials/i.test(verifyError.message)) {
          throw new Error('Current password is incorrect.');
        }
        throw new Error(friendlyAuthError(verifyError));
      }
      if (verifyData.session) {
        // Re-authentication gives this browser a fresh auth session; claim it
        // as the active device session before calling any protected RPC.
        activeUserRef.current = verifyData.session.user.id;
        setSession(verifyData.session);
        claimedRef.current = false;
        let claimed: boolean;
        try {
          claimed = await ensureClaimed(verifyData.session, true);
        } catch {
          throw new Error('Could not reach the server to verify your current password. Please try again.');
        }
        if (!claimed) throw new Error('Could not verify your session. Please try again.');
        claimedRef.current = true;
      }

      const { error } = await supabase.auth.updateUser({ password: newPassword, current_password: currentPassword });
      if (error) {
        if (/current password|invalid login credentials|invalid_credentials|same_password/i.test(`${error.code ?? ''} ${error.message}`)) {
          throw new Error(
            /same_password/i.test(`${error.code ?? ''} ${error.message}`)
              ? 'Choose a new password that is different from your current one.'
              : 'Current password is incorrect.',
          );
        }
        throw new Error(friendlyAuthError(error));
      }
      const pendingUserId = verifyData.session?.user.id ?? targetUserId;
      if (pendingUserId) writePendingPasswordChange(pendingUserId);
      try {
        await completePasswordChange();
        clearPendingPasswordChange();
      } catch (error) {
        throw new Error(
          'Your password was changed, but we could not finish updating your account. We will keep retrying automatically — keep the app open or reconnect.',
          { cause: error },
        );
      }
      await refreshProfile();
      queryClient.clear();
    },
    [ensureClaimed, profile, queryClient, refreshProfile, session],
  );

  const signOut = useCallback(async () => {
    const uid = activeUserRef.current;
    if (uid) {
      clearSessionDeadline(uid);
      await clearReadCacheForUser(uid).catch(() => undefined);
    }
    setSessionDeadline(null);
    let sessionId: string | null;
    try {
      const { data } = await supabase.auth.getSession();
      sessionId = sessionIdFromSession(data.session);
    } catch {
      sessionId = null;
    }
    // Quick sign-in must not survive an explicit sign-out: forget it locally at
    // once and revoke every token for this browser while the session is valid.
    const revokePromise = revokeQuickLogin().catch(() => undefined);
    clearStoredQuickLogin();
    await Promise.race([revokePromise, wait(2000)]);
    // Keep any pending password-change completion flag: if the password was
    // changed before an interrupted profile update, the next sign-in finishes it.
    // Clean up push while this session is still active, then release only this
    // device's active-session marker and sign out locally (never global, which
    // would also revoke a newer device's session).
    await Promise.race([disablePush().catch(() => undefined), wait(1500)]);
    if (sessionId) {
      await Promise.race([releaseActiveSession(sessionId).catch(() => undefined), wait(1500)]);
    }
    try {
      await Promise.race([
        supabase.auth.signOut({ scope: 'local' }).catch(() => undefined),
        wait(4000),
      ]);
    } catch {
      // Even if the server cannot be reached, clear the local session below.
    }
    try {
      const { data } = await supabase.auth.getSession();
      if (data.session) await supabase.auth.signOut({ scope: 'local' });
    } catch {
      // ignore
    }
    clearAuthCaches();
    queryClient.clear();
    activeUserRef.current = null;
    clearSessionState();
  }, [clearSessionState, queryClient]);

  // Students are signed out automatically 3 minutes after signing in. The
  // deadline survives reloads, and the timer resets only on a fresh sign-in.
  useEffect(() => {
    if (
      !session?.user ||
      !profile ||
      profile.role !== 'student' ||
      profile.id !== session.user.id ||
      sessionDeadline === null
    ) {
      return;
    }
    const userId = profile.id;
    const deadline = sessionDeadline;
    let timerId: number | undefined;
    const tick = () => {
      if (expiringRef.current) return;
      const remaining = deadline - Date.now();
      if (remaining <= 0) {
        expiringRef.current = true;
        clearSessionDeadline(userId);
        setSessionDeadline(null);
        markSessionExpired();
        void signOut();
        return;
      }
      timerId = window.setTimeout(tick, Math.min(remaining, 1000));
    };
    // Schedule asynchronously so even an already-expired reload never calls
    // setState synchronously inside the effect body.
    timerId = window.setTimeout(tick, Math.min(Math.max(deadline - Date.now(), 0), 1000));
    return () => {
      if (timerId !== undefined) window.clearTimeout(timerId);
    };
  }, [session?.user, profile, sessionDeadline, signOut]);

  const mustChangePassword = Boolean(profile?.must_change_password);

  const value = useMemo<AuthContextValue>(
    () => ({
      session,
      user: session?.user ?? null,
      profile,
      settings,
      booting,
      signingIn,
      profileError,
      profileLoading,
      mustChangePassword,
      signInWithPassword,
      signInWithPasskey,
      signInWithQuickLogin,
      changePassword,
      sessionDeadline:
        profile?.role === 'student' && settingsReady && settings.student_session_timeout_enabled
          ? sessionDeadline
          : null,
      refreshProfile,
      refreshSettings,
      signOut,
    }),
    [
      session,
      profile,
      settings,
      booting,
      signingIn,
      profileError,
      profileLoading,
      mustChangePassword,
      signInWithPassword,
      signInWithPasskey,
      signInWithQuickLogin,
      changePassword,
      sessionDeadline,
      settingsReady,
      refreshProfile,
      refreshSettings,
      signOut,
    ],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
