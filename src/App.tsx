import { Suspense, lazy, useEffect, useState } from 'react';
import { Navigate, Route, Routes } from 'react-router-dom';
import { useRegisterSW } from 'virtual:pwa-register/react';
import { LogOut, RefreshCw, RotateCw, ShieldAlert, WifiOff, X } from 'lucide-react';
import { useAuth } from './context/AuthContext';
import { AppShell, homePathFor } from './components/layout';
import { Button, Card, Logo, Notice, Spinner } from './components/ui';
import { isSupabaseConfigured } from './lib/supabase';

const LoginPage = lazy(() => import('./pages/Login'));
const ChangePasswordPage = lazy(() => import('./pages/ChangePassword'));
const StudentHomePage = lazy(() => import('./pages/student/Home'));
const StudentAttendancePage = lazy(() => import('./pages/student/Attendance'));
const StudentTimetablePage = lazy(() => import('./pages/student/Timetable'));
const MarkAttendancePage = lazy(() => import('./pages/rep/Mark'));
const RepSectionPage = lazy(() => import('./pages/rep/Section'));
const ReportsPage = lazy(() => import('./pages/reports/Reports'));
const NotificationsPage = lazy(() => import('./pages/Notifications'));
const SettingsPage = lazy(() => import('./pages/Settings'));
const AdminPage = lazy(() => import('./pages/admin/Admin'));

// ---------------------------------------------------------------------------
// Boot / fallback screens
// ---------------------------------------------------------------------------

function BootSplash({ label = 'Loading…' }: { label?: string }) {
  return (
    <div className="flex min-h-dvh flex-col items-center justify-center gap-5 px-4">
      <Logo />
      <Spinner label={label} />
      <span className="sr-only">{label}</span>
    </div>
  );
}

function SetupScreen() {
  return (
    <div className="flex min-h-dvh flex-col items-center justify-center px-4 py-10">
      <div className="w-full max-w-xl">
        <div className="mb-6 flex flex-col items-center text-center">
          <Logo />
          <h1 className="mt-5 text-2xl sm:text-3xl">Connect your Supabase project</h1>
          <p className="mt-2 max-w-md text-[0.9375rem] text-muted">
            This build has no Supabase URL or anon key yet, so sign-in and attendance data are unavailable. Add them to a
            local <code className="font-mono text-sm">.env</code> file and restart the dev server.
          </p>
        </div>

        <Card className="space-y-5 p-6 sm:p-7">
          <div>
            <p className="label">1. Copy the example file</p>
            <pre className="mt-1 overflow-x-auto rounded-xl bg-surface-2 px-3.5 py-3 font-mono text-xs leading-relaxed text-ink">
              {'Copy-Item .env.example .env'}
            </pre>
          </div>
          <div>
            <p className="label">2. Fill in your project values</p>
            <pre className="mt-1 overflow-x-auto rounded-xl bg-surface-2 px-3.5 py-3 font-mono text-xs leading-relaxed text-ink">
              {'VITE_SUPABASE_URL=https://<project-ref>.supabase.co\nVITE_SUPABASE_ANON_KEY=<anon public key>\nVITE_VAPID_PUBLIC_KEY=<optional, for Web Push>'}
            </pre>
            <p className="mt-2 text-xs text-muted">
              Find both values in Supabase → Project Settings → API. Use the <strong>anon public</strong> key, never the
              service role key.
            </p>
          </div>
          <div>
            <p className="label">3. Apply the database, deploy functions, restart</p>
            <pre className="mt-1 overflow-x-auto rounded-xl bg-surface-2 px-3.5 py-3 font-mono text-xs leading-relaxed text-ink">
              {'supabase db push\nsupabase functions deploy\nnpm run dev'}
            </pre>
          </div>
          <Notice tone="accent">
            The full walkthrough — migrations, Edge Function secrets, the first admin account, passkeys and push
            notifications — is in <code className="font-mono text-xs">README.md</code>.
          </Notice>
        </Card>

        <div className="mt-5 flex items-start gap-2.5 rounded-2xl border border-line bg-surface/60 px-4 py-3 text-sm text-muted">
          <WifiOff aria-hidden className="mt-0.5 size-4.5 shrink-0 text-accent" />
          <p>Without a Supabase project this screen is all the app can show — nothing is stored or sent anywhere.</p>
        </div>
      </div>
    </div>
  );
}

function ProfileProblem({
  message,
  onRetry,
  onSignOut,
}: {
  message: string | null;
  onRetry: () => Promise<void>;
  onSignOut: () => Promise<void>;
}) {
  const [busy, setBusy] = useState<'retry' | 'out' | null>(null);
  return (
    <div className="flex min-h-dvh flex-col items-center justify-center px-4 py-10">
      <Card className="w-full max-w-md p-6 sm:p-7">
        <span className="mb-3 inline-flex size-11 items-center justify-center rounded-2xl bg-danger-soft text-danger">
          <ShieldAlert aria-hidden className="size-5.5" />
        </span>
        <h1 className="text-2xl">We couldn't open your account</h1>
        <p className="mt-2 text-[0.9375rem] text-muted">
          {message ?? 'Your profile could not be loaded. This is usually a temporary connection problem.'}
        </p>
        <div className="mt-5 flex flex-col gap-2 sm:flex-row">
          <Button
            icon={RefreshCw}
            loading={busy === 'retry'}
            disabled={busy !== null}
            onClick={async () => {
              setBusy('retry');
              try {
                await onRetry();
              } finally {
                setBusy(null);
              }
            }}
          >
            Try again
          </Button>
          <Button
            variant="secondary"
            icon={LogOut}
            loading={busy === 'out'}
            disabled={busy !== null}
            onClick={async () => {
              setBusy('out');
              try {
                await onSignOut();
              } finally {
                setBusy(null);
              }
            }}
          >
            Sign out
          </Button>
        </div>
      </Card>
    </div>
  );
}

function RouteFallback() {
  return (
    <div className="flex min-h-[50vh] items-center justify-center">
      <Spinner label="Loading page" />
    </div>
  );
}

// ---------------------------------------------------------------------------
// PWA update / offline-ready prompt
// ---------------------------------------------------------------------------

function PwaPrompt() {
  const [offlineHidden, setOfflineHidden] = useState(false);
  const {
    offlineReady: [offlineReady, setOfflineReady],
    needRefresh: [needRefresh, setNeedRefresh],
    updateServiceWorker,
  } = useRegisterSW({
    onRegisteredSW(_swUrl, registration) {
      if (!registration) return;
      // Check for a new deploy every 60 minutes while the app stays open.
      window.setInterval(() => {
        registration.update().catch(() => undefined);
      }, 60 * 60 * 1000);
    },
    onRegisterError(error) {
      console.warn('Service worker registration failed', error);
    },
  });

  useEffect(() => {
    if (!offlineReady) return;
    const timer = window.setTimeout(() => setOfflineReady(false), 6000);
    return () => window.clearTimeout(timer);
  }, [offlineReady, setOfflineReady]);

  if (needRefresh) {
    return (
      <div
        role="status"
        aria-live="polite"
        className="fixed inset-x-3 bottom-20 z-[70] mx-auto flex max-w-md items-center gap-3 rounded-2xl border border-line bg-surface px-4 py-3 shadow-lift sm:inset-x-auto sm:right-5 sm:bottom-5"
      >
        <span aria-hidden className="inline-flex size-9 shrink-0 items-center justify-center rounded-xl bg-accent-soft text-accent">
          <RotateCw className="size-4.5" />
        </span>
        <p className="min-w-0 flex-1 text-sm font-medium text-ink">A new version of Student Attendance is ready.</p>
        <Button size="sm" onClick={() => void updateServiceWorker(true)}>
          Update
        </Button>
        <button
          type="button"
          aria-label="Dismiss update"
          onClick={() => setNeedRefresh(false)}
          className="rounded-full p-1.5 text-muted hover:text-ink"
        >
          <X aria-hidden className="size-4" />
        </button>
      </div>
    );
  }

  if (offlineReady && !offlineHidden) {
    return (
      <div
        role="status"
        aria-live="polite"
        className="fixed inset-x-3 bottom-20 z-[70] mx-auto flex max-w-md items-center gap-3 rounded-2xl border border-line bg-surface px-4 py-3 shadow-lift sm:inset-x-auto sm:right-5 sm:bottom-5"
      >
        <span aria-hidden className="inline-flex size-9 shrink-0 items-center justify-center rounded-xl bg-safe-soft text-safe">
          <WifiOff className="size-4.5" />
        </span>
        <p className="min-w-0 flex-1 text-sm font-medium text-ink">Ready to open offline. Marking will sync when you reconnect.</p>
        <button
          type="button"
          aria-label="Dismiss"
          onClick={() => {
            setOfflineHidden(true);
            setOfflineReady(false);
          }}
          className="rounded-full p-1.5 text-muted hover:text-ink"
        >
          <X aria-hidden className="size-4" />
        </button>
      </div>
    );
  }

  return null;
}

// ---------------------------------------------------------------------------
// Routing
// ---------------------------------------------------------------------------

function AppRoutes() {
  const { booting, session, profile, profileError, mustChangePassword, refreshProfile, signOut } = useAuth();

  if (!isSupabaseConfigured) return <SetupScreen />;
  if (booting) return <BootSplash label="Opening Student Attendance" />;

  if (!session) {
    return (
      <Suspense fallback={<BootSplash />}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="*" element={<Navigate to="/login" replace />} />
        </Routes>
      </Suspense>
    );
  }

  if (!profile) {
    if (!profileError) return <BootSplash label="Opening Student Attendance" />;
    return <ProfileProblem message={profileError} onRetry={refreshProfile} onSignOut={signOut} />;
  }

  if (mustChangePassword) {
    return (
      <Suspense fallback={<BootSplash label="Loading" />}>
        <Routes>
          <Route path="/change-password" element={<ChangePasswordPage />} />
          <Route path="*" element={<Navigate to="/change-password" replace />} />
        </Routes>
      </Suspense>
    );
  }

  const role = profile.role;
  const home = homePathFor(role);
  const isStudent = role === 'student';
  const isRep = role === 'cr' || role === 'lr';
  const isAdmin = role === 'admin';

  return (
    <Suspense fallback={<BootSplash label="Loading" />}>
      <Routes>
        <Route element={<AppShell />}>
          <Route path="/notifications" element={<NotificationsPage />} />
          <Route path="/settings" element={<SettingsPage />} />

          {isStudent ? (
            <>
              <Route index element={<StudentHomePage />} />
              <Route path="/attendance" element={<StudentAttendancePage />} />
              <Route path="/calendar" element={<Navigate to="/attendance" replace />} />
              <Route path="/timetable" element={<StudentTimetablePage />} />
            </>
          ) : null}

          {isRep ? (
            <>
              <Route path="/mark" element={<MarkAttendancePage />} />
              <Route path="/attendance" element={<StudentAttendancePage />} />
              <Route path="/section" element={<RepSectionPage />} />
              <Route path="/reports" element={<ReportsPage />} />
            </>
          ) : null}

          {isAdmin ? (
            <>
              <Route path="/admin" element={<AdminPage />} />
              <Route path="/reports" element={<ReportsPage />} />
            </>
          ) : null}

          <Route path="/login" element={<Navigate to={home} replace />} />
          <Route path="/change-password" element={<Navigate to={home} replace />} />
          <Route path="*" element={<Navigate to={home} replace />} />
        </Route>
      </Routes>
    </Suspense>
  );
}

export default function App() {
  // Fade out the inline startup splash from index.html once React has mounted.
  useEffect(() => {
    window.__appReady?.();
  }, []);

  return (
    <>
      <AppRoutes />
      <Suspense fallback={<RouteFallback />}>
        <PwaPrompt />
      </Suspense>
    </>
  );
}
