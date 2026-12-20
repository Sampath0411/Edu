import { useEffect, useState, useSyncExternalStore, type ComponentType, type ReactNode } from 'react';
import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { useQueryClient } from '@tanstack/react-query';
import {
  Bell,
  CalendarCheck,
  CalendarDays,
  ClipboardCheck,
  Clock,
  Home,
  LayoutDashboard,
  LogOut,
  Moon,
  Settings,
  ShieldCheck,
  Sun,
  Users,
  WifiOff,
  type LucideIcon,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeProvider';
import { useNotifications } from '../hooks/queries';
import { flushPendingMarks } from '../lib/offline';
import { invalidateAttendanceQueries, SYNC_POLL_INTERVAL_MS } from '../lib/sync';
import { formatSessionRemaining } from '../lib/sessionTimer';
import { Logo, cx, IconButton } from './ui';
import { useToast } from './overlays';
import type { Role } from '../types';

export function homePathFor(role: Role | undefined | null): string {
  if (role === 'cr' || role === 'lr') return '/mark';
  if (role === 'admin') return '/admin';
  return '/';
}

export function roleLabel(role: Role | undefined | null): string {
  switch (role) {
    case 'cr':
      return 'Class Representative';
    case 'lr':
      return 'Lady Representative';
    case 'admin':
      return 'Admin';
    case 'student':
      return 'Student';
    default:
      return '';
  }
}

interface NavItem {
  to: string;
  label: string;
  shortLabel: string;
  icon: LucideIcon;
  end?: boolean;
}

function navFor(role: Role): NavItem[] {
  if (role === 'student') {
    return [
      { to: '/', label: 'Home', shortLabel: 'Home', icon: Home, end: true },
      { to: '/attendance', label: 'Attendance', shortLabel: 'Attendance', icon: CalendarCheck },
      { to: '/timetable', label: 'Timetable', shortLabel: 'Timetable', icon: CalendarDays },
      { to: '/notifications', label: 'Alerts', shortLabel: 'Alerts', icon: Bell },
      { to: '/settings', label: 'Settings', shortLabel: 'Settings', icon: Settings },
    ];
  }
  if (role === 'cr' || role === 'lr') {
    return [
      { to: '/mark', label: 'Mark attendance', shortLabel: 'Mark', icon: ClipboardCheck },
      { to: '/section', label: 'My section', shortLabel: 'Section', icon: Users },
      { to: '/reports', label: 'Reports', shortLabel: 'Reports', icon: LayoutDashboard },
      { to: '/notifications', label: 'Alerts', shortLabel: 'Alerts', icon: Bell },
      { to: '/settings', label: 'Settings', shortLabel: 'Settings', icon: Settings },
    ];
  }
  return [
    { to: '/admin', label: 'Admin', shortLabel: 'Admin', icon: ShieldCheck },
    { to: '/reports', label: 'Reports', shortLabel: 'Reports', icon: LayoutDashboard },
    { to: '/notifications', label: 'Alerts', shortLabel: 'Alerts', icon: Bell },
    { to: '/settings', label: 'Settings', shortLabel: 'Settings', icon: Settings },
  ];
}

export function ThemeToggle({ className }: { className?: string }) {
  const { theme, toggleTheme } = useTheme();
  return (
    <IconButton label={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'} onClick={toggleTheme} className={className}>
      {theme === 'dark' ? <Sun aria-hidden className="size-4.5" /> : <Moon aria-hidden className="size-4.5" />}
    </IconButton>
  );
}

// Shared 500ms clock so every countdown re-renders on the same tick without
// setting state synchronously inside an effect.
let clockNow = Date.now();
let clockTimer: number | undefined;
const clockListeners = new Set<() => void>();

function subscribeClock(listener: () => void): () => void {
  clockNow = Date.now();
  clockListeners.add(listener);
  if (clockTimer === undefined) {
    clockTimer = window.setInterval(() => {
      clockNow = Date.now();
      for (const tick of clockListeners) tick();
    }, 500);
  }
  return () => {
    clockListeners.delete(listener);
    if (clockListeners.size === 0 && clockTimer !== undefined) {
      window.clearInterval(clockTimer);
      clockTimer = undefined;
    }
  };
}

function getClockNow(): number {
  return clockNow;
}

/** Live countdown shown in the navbar for students (3-minute session limit). */
export function SessionTimer() {
  const { sessionDeadline } = useAuth();
  const now = useSyncExternalStore(subscribeClock, getClockNow, getClockNow);

  if (sessionDeadline === null) return null;
  const remaining = Math.max(0, sessionDeadline - now);
  const text = formatSessionRemaining(remaining);
  const urgent = remaining <= 30_000;
  return (
    <span
      role="timer"
      aria-label={`Session time remaining ${text}. Students are signed out automatically after 3 minutes.`}
      title="Students are signed out automatically 3 minutes after signing in."
      className={cx(
        'tnum inline-flex h-10 items-center gap-1.5 rounded-full border px-2.5 text-sm font-bold tabular-nums transition-colors',
        urgent ? 'border-danger/50 bg-danger-soft text-danger' : 'border-line bg-surface text-ink-2',
      )}
    >
      <Clock aria-hidden className="size-4 shrink-0" />
      <span className="whitespace-nowrap">{text}</span>
    </span>
  );
}

function NotificationBell() {
  const { data } = useNotifications();
  const unread = (data ?? []).filter((n) => !n.read_at).length;
  return (
    <NavLink
      to="/notifications"
      aria-label={unread > 0 ? `Alerts, ${unread} unread` : 'Alerts'}
      className="relative inline-flex size-10 items-center justify-center rounded-full border border-line bg-surface text-ink-2 transition-colors hover:border-accent hover:text-accent"
    >
      <Bell aria-hidden className="size-[1.1rem]" />
      {unread > 0 ? (
        <span className="tnum absolute -top-1 -right-1 inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-danger px-1 text-[0.6875rem] font-bold text-white dark:text-[#2a0c08]">
          {unread > 9 ? '9+' : unread}
        </span>
      ) : null}
    </NavLink>
  );
}

function useOnline(): boolean {
  const [online, setOnline] = useState<boolean>(() => (typeof navigator === 'undefined' ? true : navigator.onLine));
  useEffect(() => {
    const up = () => setOnline(true);
    const down = () => setOnline(false);
    window.addEventListener('online', up);
    window.addEventListener('offline', down);
    return () => {
      window.removeEventListener('online', up);
      window.removeEventListener('offline', down);
    };
  }, []);
  return online;
}

/** Flushes queued attendance batches when connectivity returns, and retries
 * every 15 s while the tab is visible so a flaky (not fully offline) link
 * still syncs without a manual reload. */
function useOfflineSync() {
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const online = useOnline();

  useEffect(() => {
    if (!online) return;
    let cancelled = false;
    let flushing = false;
    const flush = async () => {
      if (cancelled || flushing) return;
      if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return;
      flushing = true;
      try {
        const result = await flushPendingMarks();
        if (cancelled) return;
        if (result.synced > 0) {
          toast(`Synced ${result.synced} saved attendance ${result.synced === 1 ? 'batch' : 'batches'}.`, 'success');
          await invalidateAttendanceQueries(queryClient);
        }
      } catch {
        // Queue stays intact; the next tick retries.
      } finally {
        flushing = false;
      }
    };
    void flush();
    const interval = window.setInterval(() => void flush(), SYNC_POLL_INTERVAL_MS);
    const onFocus = () => void flush();
    const onVisibility = () => {
      if (document.visibilityState === 'visible') void flush();
    };
    window.addEventListener('focus', onFocus);
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      cancelled = true;
      window.clearInterval(interval);
      window.removeEventListener('focus', onFocus);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [online, queryClient, toast]);

  return online;
}

function SidebarIdentity() {
  const { profile, signOut } = useAuth();
  const [busy, setBusy] = useState(false);
  if (!profile) return null;
  const initials = profile.full_name
    .split(/\s+/)
    .slice(0, 2)
    .map((p) => p[0]?.toUpperCase() ?? '')
    .join('');
  return (
    <div className="border-t border-line p-4">
      <div className="flex items-center gap-3">
        <span aria-hidden className="inline-flex size-10 shrink-0 items-center justify-center rounded-full bg-accent-soft font-display text-sm font-bold text-accent">
          {initials || '?'}
        </span>
        <div className="min-w-0">
          <p className="truncate font-semibold text-ink">{profile.full_name}</p>
          <p className="truncate text-xs text-muted">
            {profile.reg_no} · {roleLabel(profile.role)}
          </p>
        </div>
      </div>
      <button
        type="button"
        disabled={busy}
        onClick={async () => {
          setBusy(true);
          try {
            await signOut();
          } finally {
            setBusy(false);
          }
        }}
        className="mt-3 inline-flex min-h-10 w-full items-center justify-center gap-2 rounded-xl border border-line px-3 text-sm font-semibold text-ink-2 transition-colors hover:border-danger hover:text-danger disabled:opacity-60"
      >
        <LogOut aria-hidden className="size-4" />
        {busy ? 'Signing out…' : 'Sign out'}
      </button>
    </div>
  );
}

export function AppShell() {
  const { profile } = useAuth();
  const location = useLocation();
  const online = useOfflineSync();
  const items = profile ? navFor(profile.role) : [];
  const [scrolled, setScrolled] = useState(false);

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 12);
    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, []);

  useEffect(() => {
    window.scrollTo({ top: 0, behavior: 'auto' });
  }, [location.pathname]);

  return (
    <div className="min-h-dvh lg:grid lg:grid-cols-[16.5rem_minmax(0,1fr)]">
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[100] focus:rounded-lg focus:bg-accent focus:px-4 focus:py-2 focus:text-accent-ink">
        Skip to content
      </a>

      {/* Desktop sidebar */}
      <aside className="sticky top-0 hidden h-dvh flex-col border-r border-line bg-surface/70 backdrop-blur lg:flex">
        <div className="px-5 pt-6 pb-5">
          <Logo />
          <p className="mt-2 text-sm text-muted">Know where you stand, every class.</p>
        </div>
        <nav aria-label="Primary" className="flex-1 space-y-1 overflow-y-auto px-3 py-2">
          {items.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={({ isActive }) =>
                cx(
                  'flex min-h-11 items-center gap-3 rounded-xl px-3 text-[0.9375rem] font-semibold transition-colors',
                  isActive ? 'bg-accent-soft text-accent' : 'text-ink-2 hover:bg-surface-2 hover:text-ink',
                )
              }
            >
              <item.icon aria-hidden className="size-[1.15rem]" />
              {item.label}
            </NavLink>
          ))}
        </nav>
        <SidebarIdentity />
      </aside>

      <div className="flex min-h-dvh min-w-0 flex-col">
        {/* Mobile / top bar */}
        <header className="sticky top-0 z-30 border-b border-line bg-bg/85 backdrop-blur-md lg:border-b-0 lg:bg-transparent lg:backdrop-blur-none">
          <div className="mx-auto flex h-16 w-full max-w-5xl items-center justify-between gap-2 px-4 lg:justify-end lg:px-8">
            <NavLink
              to={homePathFor(profile?.role)}
              className="inline-flex min-w-0 items-center lg:hidden"
              aria-label="Student Attendance home"
            >
              <Logo compact={scrolled} wordmarkClassName={scrolled ? undefined : 'max-[470px]:hidden'} />
            </NavLink>
            <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">
              <SessionTimer />
              <NotificationBell />
              <ThemeToggle />
            </div>
          </div>
        </header>

        {!online ? (
          <div role="status" className="mx-auto flex w-full max-w-5xl items-center gap-2 px-4 pt-3 text-sm font-medium text-warning lg:px-8">
            <WifiOff aria-hidden className="size-4" />
            You're offline. Saved attendance will sync when you're back online.
          </div>
        ) : null}

        <main id="main" className="mx-auto w-full max-w-5xl flex-1 px-4 pt-4 pb-36 sm:px-6 lg:px-8 lg:pt-6 lg:pb-12">
          <Outlet />
        </main>

        {/* Mobile bottom navigation: floating curved pill bar */}
        <div className="pointer-events-none fixed inset-x-0 bottom-0 z-40 px-3 pb-[max(0.7rem,env(safe-area-inset-bottom))] lg:hidden">
          <nav
            aria-label="Primary"
            className="pointer-events-auto mx-auto max-w-md rounded-[2rem] border border-line bg-surface/95 p-1.5 shadow-[0_18px_44px_-16px_rgba(0,0,0,0.45)] backdrop-blur-xl"
          >
            <ul className="flex items-stretch justify-between gap-0.5">
              {items.map((item) => {
                const active =
                  item.to === '/'
                    ? location.pathname === '/'
                    : location.pathname === item.to || location.pathname.startsWith(`${item.to}/`);
                return (
                  <li
                    key={item.to}
                    className={cx(
                      'min-w-0 transition-all duration-200',
                      active ? 'flex-[2.1]' : 'flex-1',
                    )}
                  >
                    <NavLink
                      to={item.to}
                      end={item.end}
                      aria-label={item.label}
                      className="flex min-h-[3.6rem] items-center justify-center rounded-[1.6rem] px-1 py-1.5"
                    >
                      <span
                        className={cx(
                          'inline-flex h-8 items-center justify-center gap-1.5 rounded-full transition-all duration-200',
                          active
                            ? 'bg-accent px-3 text-accent-ink shadow-soft'
                            : 'min-w-12 bg-transparent text-muted hover:bg-surface-2 hover:text-ink',
                        )}
                      >
                        <item.icon aria-hidden className="size-[1.15rem] shrink-0" strokeWidth={active ? 2.4 : 2} />
                        {active ? (
                          <span className="truncate text-[0.65rem] font-bold leading-none">
                            {item.shortLabel}
                          </span>
                        ) : null}
                      </span>
                    </NavLink>
                  </li>
                );
              })}
            </ul>
          </nav>
        </div>
      </div>
    </div>
  );
}

/** Compact page heading used on every screen. */
export function PageHeading({
  title,
  subtitle,
  action,
  eyebrow,
}: {
  title: string;
  subtitle?: ReactNode;
  action?: ReactNode;
  eyebrow?: string;
}) {
  return (
    <div className="mb-5 flex flex-wrap items-end justify-between gap-x-4 gap-y-3">
      <div className="min-w-0">
        {eyebrow ? <p className="mb-1 text-xs font-bold tracking-[0.14em] text-accent uppercase">{eyebrow}</p> : null}
        <h1 className="text-[1.75rem] leading-tight sm:text-3xl">{title}</h1>
        {subtitle ? <p className="mt-1.5 max-w-2xl text-[0.9375rem] text-muted">{subtitle}</p> : null}
      </div>
      {action ? <div className="flex shrink-0 flex-wrap items-center gap-2">{action}</div> : null}
    </div>
  );
}

export type PageComponent = ComponentType;
