import {
  useCallback,
  useEffect,
  useRef,
  useState,
  useSyncExternalStore,
  type ComponentType,
  type ReactNode,
  type TouchEvent,
} from 'react';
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
  RefreshCw,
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
import { flushPendingMarks, getCacheStatus, subscribeCacheStatus } from '../lib/offline';
import { invalidateAttendanceQueries, SYNC_POLL_INTERVAL_MS } from '../lib/sync';
import { formatSessionRemaining } from '../lib/sessionTimer';
import { formatTimestamp } from '../lib/dates';
import { Logo, cx, IconButton } from './ui';
import { useToast } from './overlays';
import type { Role } from '../types';

const PULL_THRESHOLD = 56;
const PULL_MAX = 96;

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
      { to: '/attendance', label: 'My attendance', shortLabel: 'Mine', icon: CalendarCheck },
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
  const isDark = theme === 'dark';
  return (
    <IconButton label={isDark ? 'Switch to light theme' : 'Switch to dark theme'} onClick={toggleTheme} className={className}>
      {isDark ? <Sun aria-hidden className="size-4.5" /> : <Moon aria-hidden className="size-4.5" />}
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
        'tnum inline-flex h-10 items-center gap-1.5 rounded-full px-3 font-mono text-xs font-medium transition-colors',
        urgent ? 'bg-danger-soft text-danger' : 'bg-bg-tint text-muted',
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
      className="relative inline-flex size-10 items-center justify-center rounded-full text-ink-2 transition-colors duration-100 hover:bg-surface-2 hover:text-ink"
    >
      <Bell aria-hidden className="size-5" />
      {unread > 0 ? (
        <span className="tnum absolute -top-0.5 -right-0.5 inline-flex h-4.5 min-w-4.5 items-center justify-center rounded-full bg-danger px-1 text-[0.6875rem] font-bold text-white dark:text-[#2a0c08]">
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
  const { profile } = useAuth();
  const { toast } = useToast();
  const online = useOnline();
  const profileId = profile?.id ?? null;
  const profileRole = profile?.role ?? null;
  const profileSectionId = profile?.section_id ?? null;
  const failureToastRef = useRef<string | null>(null);

  useEffect(() => {
    if (!online || !profileId || (profileRole !== 'cr' && profileRole !== 'lr') || !profileSectionId) return;
    let cancelled = false;
    let flushing = false;
    const flush = async () => {
      if (cancelled || flushing) return;
      if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return;
      flushing = true;
      try {
        const result = await flushPendingMarks({
          userId: profileId,
          role: profileRole,
          sectionId: profileSectionId,
        });
        if (cancelled) return;
        if (result.synced > 0) {
          failureToastRef.current = null;
          toast(`Synced ${result.synced} saved attendance ${result.synced === 1 ? 'batch' : 'batches'}.`, 'success');
        }
        if (result.dropped > 0) {
          const detail = result.droppedErrors[result.droppedErrors.length - 1];
          failureToastRef.current = null;
          toast(
            `${result.dropped} saved attendance ${result.dropped === 1 ? 'batch' : 'batches'} could not be synced and ${result.dropped === 1 ? 'was' : 'were'} removed from this device${detail ? `: ${detail}` : '.'}`,
            'error',
          );
        } else if (result.failed > 0 && result.lastError && failureToastRef.current !== result.lastError) {
          failureToastRef.current = result.lastError;
          toast(`Could not sync saved attendance yet: ${result.lastError}`, 'error');
        }
        if (result.synced > 0 || result.dropped > 0) {
          await invalidateAttendanceQueries(queryClient);
        }
        if (result.synced > 0 || result.dropped > 0) {
          await queryClient.invalidateQueries({ queryKey: ['pending-marks'] });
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
  }, [online, profileId, profileRole, profileSectionId, queryClient, toast]);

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
            <span className="font-mono">{profile.reg_no}</span> · {roleLabel(profile.role)}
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
  const { profile, settings, refreshProfile, refreshSettings } = useAuth();
  const location = useLocation();
  const queryClient = useQueryClient();
  const online = useOfflineSync();
  const cacheStatus = useSyncExternalStore(subscribeCacheStatus, getCacheStatus, getCacheStatus);
  const items = profile ? navFor(profile.role) : [];
  const [scrolled, setScrolled] = useState(false);

  // Swipe-down-to-refresh for the mobile PWA. Only arms when the page is at
  // the very top so it never fights normal scrolling inside a long list.
  const [pullDistance, setPullDistance] = useState(0);
  const [refreshing, setRefreshing] = useState(false);
  const pullRef = useRef(0);
  const touchRef = useRef<{ x: number; y: number } | null>(null);
  const refreshingRef = useRef(false);

  const triggerRefresh = useCallback(async () => {
    if (refreshingRef.current) return;
    refreshingRef.current = true;
    setRefreshing(true);
    pullRef.current = 40;
    setPullDistance(40);
    try {
      await Promise.allSettled([
        queryClient.refetchQueries({ type: 'active' }),
        refreshSettings(),
        refreshProfile(),
      ]);
      // Keep the spinner visible briefly so a fast connection still feels acknowledged.
      await new Promise((resolve) => window.setTimeout(resolve, 350));
    } finally {
      refreshingRef.current = false;
      setRefreshing(false);
      pullRef.current = 0;
      setPullDistance(0);
    }
  }, [queryClient, refreshProfile, refreshSettings]);

  const onTouchStart = useCallback((event: TouchEvent) => {
    if (refreshingRef.current || event.touches.length !== 1 || window.scrollY > 0) {
      touchRef.current = null;
      return;
    }
    const touch = event.touches[0];
    touchRef.current = { x: touch.clientX, y: touch.clientY };
  }, []);

  const onTouchMove = useCallback((event: TouchEvent) => {
    const start = touchRef.current;
    if (!start || refreshingRef.current) return;
    if (window.scrollY > 0) {
      touchRef.current = null;
      pullRef.current = 0;
      setPullDistance(0);
      return;
    }
    const touch = event.touches[0];
    const dy = touch.clientY - start.y;
    const dx = touch.clientX - start.x;
    if (Math.abs(dx) > Math.abs(dy) + 8) {
      touchRef.current = null;
      pullRef.current = 0;
      setPullDistance(0);
      return;
    }
    if (dy <= 0) {
      pullRef.current = 0;
      setPullDistance(0);
      return;
    }
    const next = Math.min(PULL_MAX, dy * 0.5);
    pullRef.current = next;
    setPullDistance(next);
  }, []);

  const finishPull = useCallback(() => {
    touchRef.current = null;
    if (refreshingRef.current) return;
    if (pullRef.current >= PULL_THRESHOLD) {
      void triggerRefresh();
    } else {
      pullRef.current = 0;
      setPullDistance(0);
    }
  }, [triggerRefresh]);

  const cancelPull = useCallback(() => {
    touchRef.current = null;
    if (refreshingRef.current) return;
    pullRef.current = 0;
    setPullDistance(0);
  }, []);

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
    <div
      className="min-h-dvh lg:grid lg:grid-cols-[16.5rem_minmax(0,1fr)]"
      onTouchStart={onTouchStart}
      onTouchMove={onTouchMove}
      onTouchEnd={finishPull}
      onTouchCancel={cancelPull}
    >
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[100] focus:rounded-lg focus:bg-accent focus:px-4 focus:py-2 focus:text-accent-ink">
        Skip to content
      </a>

      {/* Desktop sidebar */}
      <aside className="app-sidebar sticky top-0 hidden h-dvh flex-col border-r border-line bg-surface lg:flex">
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
                  'flex min-h-11 items-center gap-3 rounded-full px-4 text-sm font-semibold transition-colors duration-100',
                  isActive ? 'bg-accent text-accent-ink' : 'text-ink-2 hover:bg-surface-2 hover:text-ink',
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
        <header className="app-topbar sticky top-0 z-30 border-b border-line bg-bg lg:border-b-0 lg:bg-transparent">
          <div className="mx-auto flex h-14 w-full max-w-5xl items-center justify-between gap-2 px-4 lg:justify-end lg:px-8">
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

        {!online || cacheStatus.usingCache ? (
          <div role="status" className="mx-auto flex w-full max-w-5xl items-center gap-2 px-4 pt-3 text-sm font-medium text-warning lg:px-8">
            <WifiOff aria-hidden className="size-4" />
            {cacheStatus.usingCache && cacheStatus.savedAt
              ? `Offline \u2014 showing data saved ${formatTimestamp(new Date(cacheStatus.savedAt).toISOString(), settings.timezone)}`
              : "You're offline. Saved attendance will sync when you're back online."}
          </div>
        ) : null}

        <div
          role="status"
          aria-live="polite"
          aria-hidden={!refreshing && pullDistance === 0}
          className={cx(
            'pointer-events-none flex items-center justify-center gap-2 overflow-hidden text-xs font-medium text-muted transition-[height,opacity] duration-150',
            !refreshing && pullDistance === 0 && 'opacity-0',
          )}
          style={{ height: refreshing ? 40 : pullDistance * 0.45, opacity: refreshing ? 1 : Math.min(1, pullDistance / 40) }}
        >
          <RefreshCw
            aria-hidden
            className={cx('size-4 shrink-0', refreshing && 'animate-spin')}
            style={refreshing ? undefined : { transform: `rotate(${Math.min(180, (pullDistance / PULL_THRESHOLD) * 180)}deg)` }}
          />
          <span>{refreshing ? 'Refreshing…' : pullDistance >= PULL_THRESHOLD ? 'Release to refresh' : 'Pull to refresh'}</span>
        </div>

        <main
          id="main"
          className="mx-auto w-full max-w-5xl flex-1 px-4 pt-3 pb-32 transition-transform duration-150 sm:px-6 lg:px-8 lg:pt-6 lg:pb-12"
          style={{ transform: pullDistance > 0 && !refreshing ? `translateY(${Math.min(28, pullDistance * 0.35)}px)` : undefined }}
        >
          <Outlet />
        </main>

        {/* Mobile bottom navigation: floating curved pill bar */}
        <div className="pointer-events-none fixed inset-x-0 bottom-0 z-40 px-4 pb-[max(0.8rem,env(safe-area-inset-bottom))] lg:hidden">
          <nav
            aria-label="Primary"
            className="app-bottom-nav pointer-events-auto mx-auto max-w-[358px] rounded-full border border-line bg-surface p-1 shadow-[0_14px_34px_-14px_rgba(0,0,0,0.38)]"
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
                      'min-w-0 transition-[flex-grow] duration-200 ease-[cubic-bezier(0.2,0,0,1)]',
                      active ? 'flex-[2.2]' : 'flex-1',
                    )}
                  >
                    <NavLink
                      to={item.to}
                      end={item.end}
                      aria-label={item.label}
                      className="flex min-h-11 items-center justify-center rounded-full px-1 py-1"
                    >
                      <span
                        className={cx(
                          'inline-flex h-10 items-center justify-center gap-1.5 rounded-full transition-colors duration-200',
                          active
                            ? 'w-full bg-accent px-3 text-accent-ink'
                            : 'size-10 bg-transparent text-muted hover:bg-surface-2 hover:text-ink',
                        )}
                      >
                        <item.icon aria-hidden className="size-5 shrink-0" strokeWidth={active ? 2.2 : 1.9} />
                        {active ? (
                          <span className="truncate text-xs leading-none font-semibold">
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
    <div className="mb-6 flex flex-wrap items-end justify-between gap-x-4 gap-y-3">
      <div className="min-w-0">
        {eyebrow ? <p className="mb-1 font-mono text-xs font-medium text-muted">{eyebrow}</p> : null}
        <h1 className="text-2xl leading-[30px] font-bold tracking-[-0.25px]">{title}</h1>
        {subtitle ? <p className="mt-1 max-w-2xl text-sm text-muted">{subtitle}</p> : null}
      </div>
      {action ? <div className="flex shrink-0 flex-wrap items-center gap-2">{action}</div> : null}
    </div>
  );
}

export type PageComponent = ComponentType;
