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
import { DEFAULT_SETTINGS, completePasswordChange, errorMessage, fetchSettings } from '../lib/api';
import { signInWithPasskey as passkeySignIn } from '../lib/passkeys';
import { disablePush, syncPushSubscription } from '../lib/push';
import { sendDeviceSignal } from '../lib/device';
import { enrollQuickLogin, quickSignIn, readStoredQuickLogin } from '../lib/quickLogin';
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
  changePassword: (newPassword: string) => Promise<void>;
  refreshProfile: () => Promise<void>;
  refreshSettings: () => Promise<void>;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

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
  const [settings, setSettings] = useState<AppSettings>(DEFAULT_SETTINGS);
  const [booting, setBooting] = useState(() => isSupabaseConfigured);
  const [signingIn, setSigningIn] = useState(false);
  const [profileError, setProfileError] = useState<string | null>(null);
  const [profileLoading, setProfileLoading] = useState(false);
  const activeUserRef = useRef<string | null>(null);
  const pendingProfileRef = useRef<{ userId: string; promise: Promise<Profile | null> } | null>(null);
  const deviceSignalSentFor = useRef<string | null>(null);
  const explicitSignInRef = useRef(false);
  const quickEnrollSettled = useRef<string | null>(null);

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
          setProfileError(
            /failed to fetch|network/i.test(error.message)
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
        setProfile(data as Profile);
        return data as Profile;
      } catch {
        if (activeUserRef.current === userId) {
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
    if (!isSupabaseConfigured) return;
    try {
      setSettings(await fetchSettings());
    } catch {
      // Keep last known settings; defaults are safe.
    }
  }, []);

  const refreshProfile = useCallback(async () => {
    const { data } = await supabase.auth.getUser();
    if (data.user) await loadProfile(data.user.id);
  }, [loadProfile]);

  // Initial session check.
  useEffect(() => {
    if (!isSupabaseConfigured) return;
    let cancelled = false;
    (async () => {
      try {
        const { data } = await supabase.auth.getSession();
        if (cancelled) return;
        activeUserRef.current = data.session?.user.id ?? null;
        setSession(data.session);
        if (data.session?.user) {
          await Promise.all([loadProfile(data.session.user.id), refreshSettings()]);
        }
      } catch {
        if (!cancelled) setProfileError('Could not reach the server. Check your connection and reload.');
      } finally {
        if (!cancelled) setBooting(false);
      }
    })();

    const { data: sub } = supabase.auth.onAuthStateChange((event, nextSession) => {
      activeUserRef.current = nextSession?.user.id ?? null;
      setSession(nextSession);
      if (event === 'SIGNED_OUT' || !nextSession) {
        pendingProfileRef.current = null;
        setProfileLoading(false);
        setProfile(null);
        setProfileError(null);
        deviceSignalSentFor.current = null;
        quickEnrollSettled.current = null;
        explicitSignInRef.current = false;
      } else if (event === 'SIGNED_IN' && nextSession.user) {
        // Defer DB work out of the callback (Supabase warns about awaiting inside it).
        setTimeout(() => {
          void loadProfile(nextSession.user.id);
          void refreshSettings();
        }, 0);
      }
    });

    return () => {
      cancelled = true;
      sub.subscription.unsubscribe();
    };
  }, [loadProfile, refreshSettings]);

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

  const signInWithPassword = useCallback(
    async (regNoInput: string, password: string) => {
      if (!isSupabaseConfigured) throw new Error('Supabase is not configured for this build.');
      const regNo = formatRegNo(regNoInput);
      if (!regNo) throw new Error('Enter your register number.');
      if (!password) throw new Error('Enter your password.');
      setSigningIn(true);
      explicitSignInRef.current = true;
      quickEnrollSettled.current = null;
      try {
        const { data, error } = await supabase.auth.signInWithPassword({ email: loginEmail(regNo), password });
        if (error) throw new Error(friendlyAuthError(error));
        if (data.session?.user) {
          await Promise.all([loadProfile(data.session.user.id), refreshSettings()]);
        }
      } finally {
        setSigningIn(false);
      }
    },
    [loadProfile, refreshSettings],
  );

  const signInWithPasskey = useCallback(
    async (regNoInput: string) => {
      if (!isSupabaseConfigured) throw new Error('Supabase is not configured for this build.');
      const regNo = formatRegNo(regNoInput);
      setSigningIn(true);
      explicitSignInRef.current = true;
      quickEnrollSettled.current = null;
      try {
        await passkeySignIn(regNo);
        const { data } = await supabase.auth.getUser();
        if (data.user) await Promise.all([loadProfile(data.user.id), refreshSettings()]);
      } catch (error) {
        throw new Error(friendlyAuthError(error), { cause: error });
      } finally {
        setSigningIn(false);
      }
    },
    [loadProfile, refreshSettings],
  );

  const signInWithQuickLogin = useCallback(async () => {
    if (!isSupabaseConfigured) throw new Error('Supabase is not configured for this build.');
    setSigningIn(true);
    explicitSignInRef.current = false;
    quickEnrollSettled.current = null;
    try {
      await quickSignIn();
      const { data } = await supabase.auth.getUser();
      if (data.user) await Promise.all([loadProfile(data.user.id), refreshSettings()]);
    } catch (error) {
      throw new Error(friendlyAuthError(error), { cause: error });
    } finally {
      setSigningIn(false);
    }
  }, [loadProfile, refreshSettings]);

  const changePassword = useCallback(
    async (newPassword: string) => {
      const invalid = validateNewPassword(newPassword);
      if (invalid) throw new Error(invalid);
      const { error } = await supabase.auth.updateUser({ password: newPassword });
      if (error) throw new Error(friendlyAuthError(error));
      try {
        await completePasswordChange();
      } catch (error) {
        throw new Error(errorMessage(error, 'Password changed, but your profile could not be updated. Reload the page.'), {
          cause: error,
        });
      }
      await refreshProfile();
      queryClient.clear();
    },
    [queryClient, refreshProfile],
  );

  const signOut = useCallback(async () => {
    try {
      await disablePush();
    } catch {
      // best effort
    }
    try {
      await supabase.auth.signOut();
    } catch {
      // Even if the server cannot be reached, clear the local session below.
    }
    queryClient.clear();
    activeUserRef.current = null;
    pendingProfileRef.current = null;
    quickEnrollSettled.current = null;
    explicitSignInRef.current = false;
    setProfileLoading(false);
    setProfile(null);
    setSession(null);
  }, [queryClient]);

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
