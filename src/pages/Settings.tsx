import { useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  BellRing,
  Check,
  Fingerprint,
  KeyRound,
  Laptop,
  LogOut,
  Mail,
  MonitorSmartphone,
  Moon,
  Palette,
  Plus,
  ShieldCheck,
  Smartphone,
  Sparkles,
  Sun,
  Trash2,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useTheme, type ThemePreference } from '../context/ThemeProvider';
import { roleLabel } from '../components/layout';
import {
  Badge,
  Button,
  Card,
  ErrorState,
  Field,
  Input,
  Notice,
  PasswordInput,
  SegmentedControl,
  Skeleton,
  Switch,
  cx,
} from '../components/ui';
import { ConfirmDialog, Modal, useToast } from '../components/overlays';
import { StudentIdCard } from '../components/StudentIdCard';
import { queryKeys, useNotificationPreferences, useSection } from '../hooks/queries';
import { errorMessage, updateNotificationPreferences } from '../lib/api';
import { STATIC_QUERY_STALE_TIME_MS } from '../lib/sync';
import {
  currentPushSubscription,
  disablePush,
  enablePush,
  pushPermission,
  pushSubscriptionMatchesKey,
  pushSupport,
  type PushSupport,
} from '../lib/push';
import { passkeysSupported, registerPasskey } from '../lib/passkeys';
import {
  clearStoredQuickLogin,
  enrollQuickLogin,
  readStoredQuickLogin,
  revokeQuickLogin,
  type StoredQuickLogin,
} from '../lib/quickLogin';
import { supabase } from '../lib/supabase';
import { formatTimestamp, timeAgo } from '../lib/dates';
import { checkPassword, passwordStrength, validateNewPassword } from '../lib/validation';
import type { NotificationPreference, Passkey, TrustedDevice } from '../types';

type PushState = 'loading' | 'on' | 'off' | PushSupport;

const pushCopy: Record<PushSupport, { title: string; detail: string }> = {
  supported: {
    title: 'Push notifications',
    detail: 'Get alerts on this device even when the app is closed.',
  },
  'needs-install': {
    title: 'Push notifications',
    detail: 'On iPhone and iPad, add Student Attendance to your Home Screen first, then turn on notifications here.',
  },
  unsupported: {
    title: 'Push notifications',
    detail: 'This browser does not support Web Push. Email fallback can still reach you.',
  },
  'not-configured': {
    title: 'Push notifications',
    detail: 'Push is not configured for this website yet. Email fallback can still reach you.',
  },
};

function passwordProblem(password: string): string | null {
  const invalid = validateNewPassword(password);
  if (invalid) return invalid;
  if (password.toLowerCase().includes('attendance@2026') || password.toLowerCase() === 'password') {
    return 'Choose a password that is not easy to guess.';
  }
  return null;
}

function GroupLabel({
  title,
  description,
  action,
  id,
}: {
  title: string;
  description?: string;
  action?: ReactNode;
  id?: string;
}) {
  return (
    <div className="mb-2 flex flex-col gap-2 px-1 sm:flex-row sm:items-end sm:justify-between sm:gap-3">
      <div className="min-w-0">
        <h2 id={id} className="text-xs leading-4 font-semibold text-muted">
          {title}
        </h2>
        {description ? <p className="mt-0.5 text-xs leading-5 text-muted">{description}</p> : null}
      </div>
      {action ? <div className="shrink-0">{action}</div> : null}
    </div>
  );
}

export default function SettingsPage() {
  const { profile, settings, changePassword, signOut } = useAuth();
  const { preference, setPreference } = useTheme();
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const sectionQuery = useSection(profile?.section_id ?? null);

  // --- Push notifications ---------------------------------------------------
  const [pushState, setPushState] = useState<PushState>('loading');
  const [pushBusy, setPushBusy] = useState(false);
  const support = useMemo(() => pushSupport(), []);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      if (support !== 'supported') {
        if (!cancelled) setPushState(support);
        return;
      }
      const sub = await currentPushSubscription();
      const permission = pushPermission();
      if (cancelled) return;
      setPushState(sub && permission === 'granted' && pushSubscriptionMatchesKey(sub) ? 'on' : 'off');
    })();
    return () => {
      cancelled = true;
    };
  }, [support]);

  async function togglePush(next: boolean) {
    setPushBusy(true);
    try {
      if (next) {
        await enablePush();
        setPushState('on');
        toast('Push notifications are on for this device.', 'success');
      } else {
        await disablePush();
        setPushState('off');
        toast('Push notifications are off for this device.', 'success');
      }
    } catch (error) {
      toast(errorMessage(error, 'Could not change push notifications.'), 'error');
      // Re-read the actual browser state so the switch never lies.
      try {
        const sub = await currentPushSubscription();
        setPushState(sub && pushPermission() === 'granted' && pushSubscriptionMatchesKey(sub) ? 'on' : 'off');
      } catch {
        // keep previous state
      }
    } finally {
      setPushBusy(false);
    }
  }

  // --- Notification preferences --------------------------------------------
  const prefsQuery = useNotificationPreferences();
  const prefs = prefsQuery.data ?? null;
  const prefsMutation = useMutation({
    mutationFn: (next: { dailyReminder: boolean; emailFallback: boolean }) =>
      updateNotificationPreferences(next.dailyReminder, next.emailFallback),
    onSuccess: (data) => {
      queryClient.setQueryData<NotificationPreference>(queryKeys.preferences, (prev) => ({
        profile_id: prev?.profile_id ?? profile?.id ?? '',
        daily_reminder: data?.daily_reminder ?? false,
        email_fallback: data?.email_fallback ?? true,
      }));
    },
    onError: (error) => {
      toast(errorMessage(error, 'Could not save your notification settings.'), 'error');
      void queryClient.invalidateQueries({ queryKey: queryKeys.preferences });
    },
  });

  function savePrefs(dailyReminder: boolean, emailFallback: boolean) {
    if (!prefs) return;
    prefsMutation.mutate({ dailyReminder, emailFallback });
  }

  // --- Passkeys -------------------------------------------------------------
  const passkeysQuery = useQuery({
    queryKey: ['passkeys'],
    refetchInterval: false,
    staleTime: STATIC_QUERY_STALE_TIME_MS,
    queryFn: async () => {
      const { data, error } = await supabase.from('passkeys').select('*').order('created_at', { ascending: false });
      if (error) throw new Error(error.message);
      return (data ?? []) as Passkey[];
    },
  });
  const [passkeyModalOpen, setPasskeyModalOpen] = useState(false);
  const [passkeyLabel, setPasskeyLabel] = useState('');
  const [passkeyError, setPasskeyError] = useState<string | null>(null);
  const [passkeyBusy, setPasskeyBusy] = useState(false);
  const [passkeyToDelete, setPasskeyToDelete] = useState<Passkey | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);

  async function handleAddPasskey() {
    setPasskeyError(null);
    setPasskeyBusy(true);
    try {
      await registerPasskey(passkeyLabel.trim() || 'This device');
      setPasskeyModalOpen(false);
      setPasskeyLabel('');
      toast('Passkey added. You can now sign in with it on this device.', 'success');
      await queryClient.invalidateQueries({ queryKey: ['passkeys'] });
    } catch (error) {
      setPasskeyError(errorMessage(error, 'Could not create the passkey.'));
    } finally {
      setPasskeyBusy(false);
    }
  }

  async function handleDeletePasskey() {
    if (!passkeyToDelete) return;
    setDeleteBusy(true);
    try {
      const { error } = await supabase.from('passkeys').delete().eq('id', passkeyToDelete.id);
      if (error) throw new Error(error.message);
      toast('Passkey removed.', 'success');
      setPasskeyToDelete(null);
      await queryClient.invalidateQueries({ queryKey: ['passkeys'] });
    } catch (error) {
      toast(errorMessage(error, 'Could not remove the passkey.'), 'error');
    } finally {
      setDeleteBusy(false);
    }
  }

  // --- Trusted devices ------------------------------------------------------
  const devicesQuery = useQuery({
    queryKey: ['trusted-devices'],
    refetchInterval: false,
    staleTime: STATIC_QUERY_STALE_TIME_MS,
    queryFn: async () => {
      const { data, error } = await supabase
        .from('trusted_devices')
        .select('*')
        .order('last_seen', { ascending: false });
      if (error) throw new Error(error.message);
      return (data ?? []) as TrustedDevice[];
    },
  });
  const [deviceToRemove, setDeviceToRemove] = useState<TrustedDevice | null>(null);
  const [deviceBusy, setDeviceBusy] = useState(false);
  const [quickStored, setQuickStored] = useState<StoredQuickLogin | null>(() => readStoredQuickLogin());
  const [quickBusy, setQuickBusy] = useState(false);
  const quickIsOn = Boolean(profile && quickStored && quickStored.regNo === profile.reg_no);

  async function handleQuickToggle(next: boolean) {
    if (!profile) return;
    setQuickBusy(true);
    try {
      if (next) {
        const ok = await enrollQuickLogin(profile);
        setQuickStored(readStoredQuickLogin());
        toast(
          ok ? 'Quick sign-in is on for this device.' : 'Could not turn on quick sign-in on this device.',
          ok ? 'success' : 'error',
        );
      } else {
        await revokeQuickLogin();
        setQuickStored(null);
        toast('Quick sign-in is off for this device.', 'success');
      }
    } finally {
      setQuickBusy(false);
    }
  }

  async function handleRemoveDevice() {
    if (!deviceToRemove) return;
    setDeviceBusy(true);
    try {
      const { error } = await supabase.from('trusted_devices').delete().eq('id', deviceToRemove.id);
      if (error) throw new Error(error.message);
      // Removing this browser's recognised device also revokes its quick sign-in on the server and locally.
      const storedQuick = readStoredQuickLogin() ?? quickStored;
      const matchingQuickDevice =
        storedQuick?.deviceRef && storedQuick.deviceRef === deviceToRemove.visitor_hash.slice(0, 12);
      if (matchingQuickDevice) {
        await revokeQuickLogin();
        clearStoredQuickLogin();
        setQuickStored(null);
      }
      toast('Device removed from your list.', 'success');
      setDeviceToRemove(null);
      await queryClient.invalidateQueries({ queryKey: ['trusted-devices'] });
    } catch (error) {
      toast(errorMessage(error, 'Could not remove the device.'), 'error');
    } finally {
      setDeviceBusy(false);
    }
  }

  // --- Password change ------------------------------------------------------
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [passwordBusy, setPasswordBusy] = useState(false);
  const checks = useMemo(() => checkPassword(newPassword), [newPassword]);
  const strength = useMemo(() => passwordStrength(newPassword), [newPassword]);
  const strengthColors = ['bg-danger', 'bg-danger', 'bg-warning', 'bg-accent', 'bg-safe'];

  async function handlePasswordChange(event: FormEvent) {
    event.preventDefault();
    setPasswordError(null);
    if (!currentPassword) {
      setPasswordError('Enter your current password.');
      return;
    }
    const invalid = passwordProblem(newPassword);
    if (invalid) {
      setPasswordError(invalid);
      return;
    }
    if (newPassword === currentPassword) {
      setPasswordError('Choose a new password that is different from your current one.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setPasswordError('The two passwords do not match.');
      return;
    }
    setPasswordBusy(true);
    try {
      await changePassword(currentPassword, newPassword);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      toast('Password updated.', 'success');
    } catch (error) {
      setPasswordError(errorMessage(error, 'Could not change your password.'));
    } finally {
      setPasswordBusy(false);
    }
  }

  const [signingOut, setSigningOut] = useState(false);

  if (!profile) return null;

  const deviceRef = (device: TrustedDevice) => device.visitor_hash.slice(0, 12);
  const pushIsOn = pushState === 'on';
  const passkeysAvailable = passkeysSupported();

  return (
    <div className="space-y-6">
      <header>
        <h1 className="text-2xl leading-[30px] font-bold tracking-[-0.25px]">Settings</h1>
        <p className="mt-1 text-sm text-muted">Notifications, security and appearance for your account on this device.</p>
      </header>

      {/* Profile — students get their real personal QR combined with identity */}
      {profile.role === 'student' ? (
        <StudentIdCard key={profile.id} profile={profile} />
      ) : (
        <section aria-label="Profile">
          <GroupLabel title="Profile" />
          <div className="card flex flex-wrap items-center gap-4 p-4">
            <span
              aria-hidden
              className="inline-flex size-12 shrink-0 items-center justify-center rounded-full bg-accent-soft font-display text-base font-bold text-accent"
            >
              {profile.full_name
                .split(/\s+/)
                .slice(0, 2)
                .map((p) => p[0]?.toUpperCase() ?? '')
                .join('') || '?'}
            </span>
            <div className="min-w-0 flex-1">
              <p className="text-lg leading-6 font-semibold text-ink">{profile.full_name}</p>
              <p className="mt-0.5 text-sm text-muted">
                <span className="font-mono text-[13px]">{profile.reg_no}</span> · {roleLabel(profile.role)}
                {profile.role !== 'admin' && sectionQuery.data ? ` · ${sectionQuery.data.name}` : ''}
              </p>
            </div>
            <div className="flex flex-wrap gap-2">
              {profile.role === 'cr' || profile.role === 'lr' ? <Badge tone="accent">Representative</Badge> : null}
              <Badge tone="outline">{settings.timezone}</Badge>
            </div>
          </div>
        </section>
      )}

      {/* Appearance */}
      <section aria-labelledby="appearance-heading">
        <GroupLabel id="appearance-heading" title="Appearance" />
        <Card className="flex flex-wrap items-center justify-between gap-4 p-4">
          <div className="flex items-center gap-3">
            <span className="inline-flex size-10 items-center justify-center rounded-xl bg-surface-2 text-ink-2">
              <Palette aria-hidden className="size-5" />
            </span>
            <div>
              <p className="font-semibold text-ink">Theme</p>
              <p className="text-sm text-muted">Warm paper, calm ink, or liquid glass.</p>
            </div>
          </div>
          <SegmentedControl<ThemePreference>
            label="Theme"
            value={preference}
            onChange={setPreference}
            options={[
              { value: 'light', label: 'Light', icon: Sun },
              { value: 'dark', label: 'Dark', icon: Moon },
              { value: 'system', label: 'System', icon: Laptop },
              { value: 'liquid-glass', label: 'Liquid glass', icon: Sparkles },
            ]}
          />
        </Card>
      </section>

      {/* Notifications */}
      <section aria-labelledby="notifications-heading">
        <GroupLabel
          id="notifications-heading"
          title="Notifications"
          description="Alerts are always saved in the app. Choose how else we reach you."
        />
        <div className="space-y-3">
          <Card className="px-4 py-2">
            <div className="flex items-start justify-between gap-4 py-3">
              <div className="flex min-w-0 items-start gap-3">
                <span
                  className={cx(
                    'mt-0.5 inline-flex size-10 shrink-0 items-center justify-center rounded-xl',
                    pushIsOn ? 'bg-accent-soft text-accent' : 'bg-surface-2 text-muted',
                  )}
                >
                  <BellRing aria-hidden className="size-5" />
                </span>
                <div className="min-w-0">
                  <p className="font-semibold text-ink">{pushCopy[support].title}</p>
                  <p className="mt-0.5 text-sm text-muted">{pushCopy[support].detail}</p>
                  {pushState === 'loading' ? (
                    <Skeleton className="mt-2 h-4 w-36" />
                  ) : support === 'supported' ? (
                    <p className="mt-1.5 text-xs font-semibold text-muted">
                      {pushState === 'on'
                        ? 'On for this device'
                        : pushPermission() === 'denied'
                          ? 'Blocked in your browser settings'
                          : pushState === 'off'
                            ? 'Off for this device'
                            : ''}
                    </p>
                  ) : null}
                </div>
              </div>
              {support === 'supported' ? (
                <Button
                  variant={pushIsOn ? 'secondary' : 'primary'}
                  size="sm"
                  className="shrink-0"
                  loading={pushBusy}
                  disabled={pushState === 'loading'}
                  onClick={() => void togglePush(!pushIsOn)}
                >
                  {pushIsOn ? 'Turn off' : 'Turn on'}
                </Button>
              ) : (
                <Badge tone="neutral">Unavailable</Badge>
              )}
            </div>
            {support === 'supported' && pushPermission() === 'denied' && pushState !== 'on' ? (
              <p className="pb-3 text-sm text-warning">
                Notifications are blocked for this site. Allow them in your browser’s site settings, then try again.
              </p>
            ) : null}
          </Card>

          <Card className="divide-y divide-line px-4">
            {prefsQuery.isLoading ? (
              <div className="space-y-3 py-4">
                <Skeleton className="h-5 w-48" />
                <Skeleton className="h-4 w-72" />
              </div>
            ) : prefsQuery.isError ? (
              <div className="py-4">
                <ErrorState
                  message="Your notification preferences could not be loaded."
                  onRetry={() => void prefsQuery.refetch()}
                />
              </div>
            ) : !prefs ? (
              <div className="space-y-3 py-4">
                <Skeleton className="h-5 w-48" />
                <Skeleton className="h-4 w-72" />
              </div>
            ) : (
              <>
                <Switch
                  label="Daily reminder"
                  description={`A gentle nudge at ${settings.daily_reminder_time} (${settings.timezone}) if you have a low-attendance subject. Delivered in the app and by push.`}
                  checked={prefs.daily_reminder}
                  disabled={prefsMutation.isPending || prefsQuery.isFetching}
                  onChange={(next) => savePrefs(next, prefs.email_fallback)}
                />
                <Switch
                  label="Email fallback"
                  description={
                    profile.contact_email ? (
                      <>
                        If push cannot be delivered, send important alerts to{' '}
                        <span className="font-semibold text-ink-2">{profile.contact_email}</span>. Your admin can change
                        this address.
                      </>
                    ) : (
                      'No email address is on file yet. Ask your admin to add one so email fallback can reach you.'
                    )
                  }
                  checked={prefs.email_fallback}
                  disabled={prefsMutation.isPending || prefsQuery.isFetching}
                  onChange={(next) => savePrefs(prefs.daily_reminder, next)}
                />
              </>
            )}
          </Card>
          <p className="flex items-start gap-2 px-1 text-sm text-muted">
            <Mail aria-hidden className="mt-0.5 size-4 shrink-0 text-accent" />
            Warning and at-risk alerts, dispute decisions and new-device notices are the only emails we send — and only
            when push is unavailable.
          </p>
        </div>
      </section>

      {/* Passkeys */}
      <section aria-label="Passkeys">
        <GroupLabel
          title="Passkeys"
          description="Sign in with your fingerprint, face, or screen lock instead of a password."
          action={
            passkeysAvailable ? (
              <Button
                variant="secondary"
                size="sm"
                icon={Plus}
                onClick={() => {
                  setPasskeyError(null);
                  setPasskeyLabel('This device');
                  setPasskeyModalOpen(true);
                }}
              >
                Add passkey
              </Button>
            ) : undefined
          }
        />
        <Card>
          {!passkeysAvailable ? (
            <p className="px-5 py-4 text-sm text-muted">
              This browser or device does not support passkeys. You can still sign in with your register number and
              password.
            </p>
          ) : passkeysQuery.isLoading ? (
            <div className="space-y-2 p-5">
              <Skeleton className="h-5 w-44" />
              <Skeleton className="h-4 w-64" />
            </div>
          ) : passkeysQuery.isError ? (
            <p className="px-5 py-4 text-sm text-danger" role="alert">
              Your passkeys could not be loaded. Reload the page to try again.
            </p>
          ) : (passkeysQuery.data ?? []).length === 0 ? (
            <div className="flex flex-col items-start gap-3 px-5 py-5 sm:flex-row sm:items-center">
              <span className="inline-flex size-11 shrink-0 items-center justify-center rounded-2xl bg-accent-soft text-accent">
                <Fingerprint aria-hidden className="size-5.5" />
              </span>
              <div className="min-w-0 flex-1">
                <p className="font-semibold text-ink">No passkeys yet</p>
                <p className="mt-0.5 text-sm text-muted">
                  Add this device to sign in faster next time. You will need your password sign-in again if you remove it.
                </p>
              </div>
            </div>
          ) : (
            <ul className="divide-y divide-line">
              {(passkeysQuery.data ?? []).map((passkey) => (
                <li key={passkey.id} className="flex items-center gap-3.5 px-4 py-3.5 sm:px-5">
                  <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-surface-2 text-ink-2">
                    <KeyRound aria-hidden className="size-5" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-semibold text-ink">{passkey.device_label || 'Passkey'}</p>
                    <p className="mt-0.5 text-xs text-muted">
                      Added {formatTimestamp(passkey.created_at, settings.timezone)}
                      {passkey.last_used_at ? ` · last used ${timeAgo(passkey.last_used_at)}` : ' · not used yet'}
                    </p>
                  </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    icon={Trash2}
                    onClick={() => setPasskeyToDelete(passkey)}
                    aria-label={`Remove passkey ${passkey.device_label || ''}`}
                  >
                    Remove
                  </Button>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </section>

      {/* Quick sign-in */}
      <section aria-label="Quick sign-in">
        <GroupLabel
          title="Quick sign-in"
          description="One tap on the sign-in screen using a device token bound to this browser's fingerprint."
        />
        <Card className="px-4 py-2">
          <div className="flex items-start justify-between gap-4 py-3">
            <div className="flex min-w-0 items-start gap-3">
              <span
                className={cx(
                  'mt-0.5 inline-flex size-10 shrink-0 items-center justify-center rounded-xl',
                  quickIsOn ? 'bg-accent-soft text-accent' : 'bg-surface-2 text-muted',
                )}
              >
                <Fingerprint aria-hidden className="size-5" />
              </span>
              <div className="min-w-0">
                <p className="font-semibold text-ink">Remember this device</p>
                <p className="mt-0.5 text-sm text-muted">
                  {quickIsOn
                    ? 'On for this device — your name and register number appear on the sign-in screen for one-tap access.'
                    : 'Off — sign in with your password or a passkey.'}
                </p>
              </div>
            </div>
            <Button
              variant={quickIsOn ? 'secondary' : 'primary'}
              size="sm"
              className="shrink-0"
              loading={quickBusy}
              onClick={() => void handleQuickToggle(!quickIsOn)}
            >
              {quickIsOn ? 'Turn off' : 'Turn on'}
            </Button>
          </div>
          <p className="border-t border-line py-3 text-xs text-muted">
            FingerprintJS produces a browser visitor id that is HMAC-hashed on the server — the raw fingerprint is never
            stored. The random device token stays in this browser only, expires after 30 days, and can be revoked here or
            by removing this browser under Recognised devices.
          </p>
        </Card>
      </section>

      {/* Trusted devices */}
      <section aria-label="Recognised devices">
        <GroupLabel
          title="Recognised devices"
          description="Browsers you have signed in from. We store only a one-way hash — never a raw device fingerprint."
        />
        <Card>
          {devicesQuery.isLoading ? (
            <div className="space-y-2 p-5">
              <Skeleton className="h-5 w-44" />
              <Skeleton className="h-4 w-64" />
            </div>
          ) : devicesQuery.isError ? (
            <p className="px-5 py-4 text-sm text-danger" role="alert">
              Your recognised devices could not be loaded.
            </p>
          ) : (devicesQuery.data ?? []).length === 0 ? (
            <p className="px-5 py-4 text-sm text-muted">
              No device records yet. They appear the next time you sign in.
            </p>
          ) : (
            <ul className="divide-y divide-line">
              {(devicesQuery.data ?? []).map((device) => (
                <li key={device.id} className="flex items-center gap-3.5 px-4 py-3.5 sm:px-5">
                  <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-surface-2 text-ink-2">
                    <MonitorSmartphone aria-hidden className="size-5" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="flex flex-wrap items-center gap-2 font-semibold text-ink">
                      Device <span className="font-mono text-sm font-semibold tracking-wide text-ink-2">{deviceRef(device)}</span>
                    </p>
                    <p className="mt-0.5 truncate text-xs text-muted" title={device.user_agent ?? undefined}>
                      {device.user_agent ? device.user_agent.slice(0, 70) : 'Unknown browser'} · last seen {timeAgo(device.last_seen)}
                    </p>
                  </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    icon={Trash2}
                    onClick={() => setDeviceToRemove(device)}
                    aria-label={`Remove device ${deviceRef(device)}`}
                  >
                    Remove
                  </Button>
                </li>
              ))}
            </ul>
          )}
          <p className="border-t border-line px-5 py-3 text-xs text-muted">
            If you see a device you don’t recognise, remove it here, change your password below, and tell your admin.
            Recognised devices are only used to flag unusual sign-ins for review — they never block you.
          </p>
        </Card>
      </section>

      {/* Password */}
      <section aria-labelledby="password-heading">
        <GroupLabel
          id="password-heading"
          title="Password"
          description="Use at least 12 characters with upper and lower case letters, a number and a symbol."
        />
        <Card className="p-4">
          <form onSubmit={handlePasswordChange} noValidate className="mx-auto max-w-md space-y-4">
            <div className="flex items-center gap-3">
              <span className="inline-flex size-10 items-center justify-center rounded-xl bg-surface-2 text-ink-2">
                <ShieldCheck aria-hidden className="size-5" />
              </span>
              <p className="font-semibold text-ink">Change password</p>
            </div>
            {passwordError ? (
              <Notice tone="danger" role="alert">
                {passwordError}
              </Notice>
            ) : null}
            <Field label="Current password" htmlFor="settings-current-password" hint="Required to confirm it is you.">
              <PasswordInput
                id="settings-current-password"
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
                autoComplete="current-password"
                maxLength={128}
              />
            </Field>
            <Field label="New password" htmlFor="settings-new-password">
              <PasswordInput
                id="settings-new-password"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                autoComplete="new-password"
                maxLength={128}
              />
            </Field>
            {newPassword ? (
              <div aria-live="polite">
                <div className="mb-2 flex items-center justify-between gap-3">
                  <span className="text-xs font-semibold text-muted">Password strength</span>
                  <span className={cx('text-xs font-bold', strength.score >= 3 ? 'text-safe' : 'text-warning')}>
                    {strength.label}
                  </span>
                </div>
                <div className="grid grid-cols-4 gap-1.5" aria-hidden>
                  {[0, 1, 2, 3].map((i) => (
                    <span
                      key={i}
                      className={cx('h-1.5 rounded-full', i < strength.score ? strengthColors[strength.score] : 'bg-surface-2')}
                    />
                  ))}
                </div>
                <p className="mt-2 flex items-center gap-1.5 text-xs text-muted">
                  {checks.minLength && checks.lower && checks.upper && checks.digit && checks.symbol ? (
                    <>
                      <Check aria-hidden className="size-3.5 text-safe" /> Meets every requirement
                    </>
                  ) : (
                    'Still needs: 12+ characters, upper and lower case, a number and a symbol.'
                  )}
                </p>
              </div>
            ) : null}
            <Field label="Confirm new password" htmlFor="settings-confirm-password">
              <PasswordInput
                id="settings-confirm-password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                autoComplete="new-password"
                maxLength={128}
                aria-invalid={confirmPassword.length > 0 && confirmPassword !== newPassword ? true : undefined}
              />
            </Field>
            {confirmPassword.length > 0 && confirmPassword !== newPassword ? (
              <p className="error-text -mt-2">The two passwords do not match.</p>
            ) : null}
            <Button
              type="submit"
              loading={passwordBusy}
              disabled={
                !currentPassword ||
                !newPassword ||
                !confirmPassword ||
                newPassword === currentPassword ||
                newPassword !== confirmPassword
              }
              icon={KeyRound}
            >
              Update password
            </Button>
          </form>
        </Card>
      </section>

      {/* Sign out */}
      <section aria-labelledby="session-heading">
        <GroupLabel
          id="session-heading"
          title="Session"
          description="Signed in on this device. Only one device can be signed in to an account at a time; signing in on another device signs this one out."
        />
        <Card className="flex flex-wrap items-center justify-between gap-4 p-4">
          <div className="flex items-center gap-3">
            <span className="inline-flex size-10 items-center justify-center rounded-xl bg-surface-2 text-ink-2">
              <Smartphone aria-hidden className="size-5" />
            </span>
            <div>
              <p className="font-mono text-[13px] font-medium text-ink">{profile.reg_no}</p>
              <p className="text-sm text-muted">Signing out also turns off push notifications for this browser.</p>
            </div>
          </div>
          <Button
            variant="danger"
            icon={LogOut}
            loading={signingOut}
            onClick={async () => {
              setSigningOut(true);
              try {
                await signOut();
              } finally {
                setSigningOut(false);
              }
            }}
          >
            Sign out
          </Button>
        </Card>
      </section>

      {/* Add passkey modal */}
      <Modal
        open={passkeyModalOpen}
        onClose={() => {
          if (!passkeyBusy) setPasskeyModalOpen(false);
        }}
        title="Add a passkey"
        description="Your device will ask for your fingerprint, face, or screen lock. Nothing leaves your device."
        size="sm"
        footer={
          <>
            <Button variant="ghost" onClick={() => setPasskeyModalOpen(false)} disabled={passkeyBusy}>
              Cancel
            </Button>
            <Button icon={Fingerprint} loading={passkeyBusy} onClick={() => void handleAddPasskey()}>
              Create passkey
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          {passkeyError ? (
            <Notice tone="danger" role="alert">
              {passkeyError}
            </Notice>
          ) : null}
          <Field label="Name this passkey" htmlFor="passkey-label" hint="For example “My phone” or “Library laptop”.">
            <Input
              id="passkey-label"
              value={passkeyLabel}
              onChange={(e) => setPasskeyLabel(e.target.value)}
              maxLength={60}
              placeholder="This device"
              autoComplete="off"
            />
          </Field>
          <p className="text-sm text-muted">
            Passkeys work on this website’s address only. If you sign in from a different domain, add a new passkey there.
          </p>
        </div>
      </Modal>

      <ConfirmDialog
        open={Boolean(passkeyToDelete)}
        onClose={() => {
          if (!deleteBusy) setPasskeyToDelete(null);
        }}
        onConfirm={() => void handleDeletePasskey()}
        title="Remove this passkey?"
        description={passkeyToDelete ? `You will no longer be able to use “${passkeyToDelete.device_label || 'Passkey'}” to sign in.` : undefined}
        confirmLabel="Remove passkey"
        tone="danger"
        loading={deleteBusy}
      />

      <ConfirmDialog
        open={Boolean(deviceToRemove)}
        onClose={() => {
          if (!deviceBusy) setDeviceToRemove(null);
        }}
        onConfirm={() => void handleRemoveDevice()}
        title="Remove this device?"
        description="It will be treated as a new device if you sign in from it again. This does not sign the device out."
        confirmLabel="Remove device"
        tone="danger"
        loading={deviceBusy}
      />
    </div>
  );
}
