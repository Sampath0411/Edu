import { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  AlertTriangle,
  Bell,
  BellOff,
  BellRing,
  CheckCheck,
  CheckCircle2,
  Clock,
  Info,
  MonitorSmartphone,
  ShieldAlert,
  XCircle,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { PageHeading } from '../components/layout';
import { Badge, Button, Card, EmptyState, ErrorState, Notice, SegmentedControl, SkeletonCard, cx } from '../components/ui';
import { useToast } from '../components/overlays';
import { queryKeys, useNotifications } from '../hooks/queries';
import { errorMessage, markNotificationsRead } from '../lib/api';
import { timeAgo } from '../lib/dates';
import type { Notification, NotificationType } from '../types';

type Filter = 'all' | 'unread';

const TYPE_META: Record<NotificationType, { icon: typeof Bell; tone: string; label: string }> = {
  attendance_warning: { icon: AlertTriangle, tone: 'bg-warning-soft text-warning', label: 'Attendance warning' },
  attendance_danger: { icon: ShieldAlert, tone: 'bg-danger-soft text-danger', label: 'Attendance alert' },
  daily_reminder: { icon: Clock, tone: 'bg-accent-soft text-accent', label: 'Daily reminder' },
  dispute_approved: { icon: CheckCircle2, tone: 'bg-safe-soft text-safe', label: 'Dispute approved' },
  dispute_rejected: { icon: XCircle, tone: 'bg-danger-soft text-danger', label: 'Dispute reviewed' },
  new_device: { icon: MonitorSmartphone, tone: 'bg-accent-soft text-accent', label: 'New device' },
  general: { icon: Info, tone: 'bg-neutral-soft text-neutral', label: 'Notice' },
};

const ALLOWED_LINK_PATHS = ['/', '/notifications', '/settings', '/attendance', '/calendar', '/timetable', '/mark', '/section', '/reports', '/admin'];

/** Old links (e.g. /calendar from earlier builds) are mapped to current routes. */
function resolveLink(link: string | null | undefined): string | null {
  if (!link) return null;
  const trimmed = link.trim();
  if (!trimmed || !trimmed.startsWith('/')) return null;
  if (trimmed.startsWith('//') || trimmed.includes('\\')) return null;
  for (let i = 0; i < trimmed.length; i += 1) {
    if (trimmed.charCodeAt(i) < 32) return null;
  }
  let url: URL;
  try {
    url = new URL(trimmed, window.location.origin);
  } catch {
    return null;
  }
  if (url.origin !== window.location.origin) return null;
  const allowed = ALLOWED_LINK_PATHS.some((prefix) =>
    prefix === '/' ? url.pathname === '/' : url.pathname === prefix || url.pathname.startsWith(`${prefix}/`),
  );
  if (!allowed) return null;
  const pathname = url.pathname === '/calendar' ? '/attendance' : url.pathname;
  return `${pathname}${url.search}${url.hash}`;
}

export default function NotificationsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const { profile } = useAuth();
  const query = useNotifications();
  const [filter, setFilter] = useState<Filter>('all');

  const notifications = useMemo(() => query.data ?? [], [query.data]);
  const unreadCount = notifications.filter((n) => !n.read_at).length;
  const visible = filter === 'unread' ? notifications.filter((n) => !n.read_at) : notifications;

  const markMutation = useMutation({
    mutationFn: (ids: string[] | null) => markNotificationsRead(ids),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.notifications }),
        queryClient.invalidateQueries({ queryKey: queryKeys.myHistory }),
      ]);
    },
    onError: (error) => toast(errorMessage(error, 'Could not update your alerts.'), 'error'),
  });

  async function openNotification(notification: Notification) {
    if (!notification.read_at) {
      // Optimistically mark it read straight away; roll back if the server rejects it.
      queryClient.setQueryData<Notification[]>(queryKeys.notifications, (prev) =>
        (prev ?? []).map((n) => (n.id === notification.id ? { ...n, read_at: new Date().toISOString() } : n)),
      );
      const previousReadAt = notification.read_at;
      markMutation.mutate([notification.id], {
        onError: () => {
          queryClient.setQueryData<Notification[]>(queryKeys.notifications, (prev) =>
            (prev ?? []).map((n) => (n.id === notification.id ? { ...n, read_at: previousReadAt } : n)),
          );
          void queryClient.invalidateQueries({ queryKey: queryKeys.notifications });
        },
      });
    }
    const target = resolveLink(notification.link);
    if (target && target !== '/notifications') navigate(target);
  }

  // CR/LR accounts are students too, so they see the same attendance-alert copy.
  const contextLine =
    profile?.role === 'student' || profile?.role === 'cr' || profile?.role === 'lr'
      ? 'Warnings and alerts arrive here the moment your attendance drops into a new band.'
      : 'Attendance alerts, dispute updates and new-device notices appear here.';

  return (
    <div className="space-y-6">
      <PageHeading
        eyebrow="Inbox"
        title="Alerts"
        subtitle={contextLine}
        action={
          unreadCount > 0 ? (
            <Button
              variant="secondary"
              size="sm"
              icon={CheckCheck}
              loading={markMutation.isPending && markMutation.variables === null}
              onClick={() => markMutation.mutate(null)}
            >
              Mark all read
            </Button>
          ) : undefined
        }
      />

      <div className="flex flex-wrap items-center justify-between gap-3">
        <SegmentedControl<Filter>
          label="Filter alerts"
          value={filter}
          onChange={setFilter}
          options={[
            { value: 'all', label: `All${notifications.length ? ` (${notifications.length})` : ''}` },
            { value: 'unread', label: `Unread${unreadCount ? ` (${unreadCount})` : ''}` },
          ]}
        />
        {markMutation.isSuccess && markMutation.variables !== null ? (
          <span className="text-sm text-muted" role="status">
            Marked as read.
          </span>
        ) : null}
      </div>

      {query.isLoading ? (
        <div className="space-y-3">
          <SkeletonCard lines={2} />
          <SkeletonCard lines={2} />
          <SkeletonCard lines={2} />
        </div>
      ) : query.isError ? (
        <ErrorState message="Your alerts could not be loaded." onRetry={() => void query.refetch()} />
      ) : visible.length === 0 ? (
        <Card>
          {filter === 'unread' && notifications.length > 0 ? (
            <EmptyState
              icon={CheckCircle2}
              title="You're all caught up"
              description="No unread alerts. Switch to All to look back at earlier ones."
              action={
                <Button variant="secondary" size="sm" onClick={() => setFilter('all')}>
                  Show all alerts
                </Button>
              }
            />
          ) : (
            <EmptyState
              icon={BellOff}
              title="No alerts yet"
              description={
                profile?.role === 'student' || profile?.role === 'cr' || profile?.role === 'lr'
                  ? "You'll be notified here if your attendance falls into the warning or at-risk band."
                  : 'When something needs your attention, it will show up here.'
              }
            />
          )}
        </Card>
      ) : (
        <Card>
          <ul className="divide-y divide-line">
            {visible.map((notification) => {
              const meta = TYPE_META[notification.type] ?? TYPE_META.general;
              const Icon = meta.icon;
              const unread = !notification.read_at;
              const link = resolveLink(notification.link);
              const interactive = Boolean(link || unread);
              const deviceRef =
                notification.type === 'new_device' && typeof notification.data?.device_ref === 'string'
                  ? notification.data.device_ref
                  : null;
              return (
                <li key={notification.id}>
                  <button
                    type="button"
                    disabled={!interactive}
                    onClick={() => void openNotification(notification)}
                    className={cx(
                      'flex w-full items-start gap-3.5 px-4 py-4 text-left transition-colors sm:px-5',
                      interactive && 'hover:bg-surface-2/70',
                      unread && 'bg-accent-soft/25',
                    )}
                  >
                    <span className={cx('mt-0.5 inline-flex size-10 shrink-0 items-center justify-center rounded-xl', meta.tone)}>
                      <Icon aria-hidden className="size-5" />
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
                        <span className={cx('text-[0.9375rem] leading-snug', unread ? 'font-bold text-ink' : 'font-semibold text-ink-2')}>
                          {notification.title}
                        </span>
                        {unread ? <span aria-label="Unread" className="size-2 shrink-0 rounded-full bg-accent" /> : null}
                      </span>
                      <span className="mt-1 block text-sm leading-relaxed text-ink-2">{notification.body}</span>
                      <span className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted">
                        <span>{timeAgo(notification.created_at)}</span>
                        <span aria-hidden>·</span>
                        <span>{meta.label}</span>
                        {deviceRef ? (
                          <>
                            <span aria-hidden>·</span>
                            <Badge tone="outline">Device {deviceRef}</Badge>
                          </>
                        ) : null}
                      </span>
                    </span>
                    {link ? (
                      <span className="mt-1 hidden shrink-0 text-xs font-semibold text-accent sm:inline">Open →</span>
                    ) : null}
                  </button>
                </li>
              );
            })}
          </ul>
        </Card>
      )}

      {unreadCount > 0 ? (
        <Notice tone="neutral">
          <span className="inline-flex items-start gap-2">
            <BellRing aria-hidden className="mt-0.5 size-4 shrink-0 text-accent" />
            <span>
              You have {unreadCount} unread {unreadCount === 1 ? 'alert' : 'alerts'}. Turn on push notifications and email
              fallback in Settings so you hear about them even when this tab is closed.
            </span>
          </span>
        </Notice>
      ) : null}
    </div>
  );
}
