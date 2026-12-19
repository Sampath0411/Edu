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
  mustChangePassword: boolean;
  signInWithPassword: (regNo: string, password: string) => Promise<void>;
  signInWithPasskey: (regNo: string) => Promise<void>;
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
  const loadToken = useRef(0);
  const deviceSignalSentFor = useRef<string | null>(null);

  const loadProfile = useCallback(async (userId: string): Promise<Profile | null> => {
    const token = ++loadToken.current;
    const { data, error } = await supabase.from('profiles').select('*').eq('id', userId).maybeSingle();
    if (token !== loadToken.current) return null; // a newer load started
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
      setSession(nextSession);
      if (event === 'SIGNED_OUT' || !nextSession) {
        loadToken.current += 1;
        setProfile(null);
        setProfileError(null);
        deviceSignalSentFor.current = null;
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

  const signInWithPassword = useCallback(
    async (regNoInput: string, password: string) => {
      if (!isSupabaseConfigured) throw new Error('Supabase is not configured for this build.');
      const regNo = formatRegNo(regNoInput);
      if (!regNo) throw new Error('Enter your register number.');
      if (!password) throw new Error('Enter your password.');
      setSigningIn(true);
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
      if (!regNo) throw new Error('Enter your register number first.');
      setSigningIn(true);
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
    await supabase.auth.signOut();
    queryClient.clear();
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
      mustChangePassword,
      signInWithPassword,
      signInWithPasskey,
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
      mustChangePassword,
      signInWithPassword,
      signInWithPasskey,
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
