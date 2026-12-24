import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { BellRing, CheckSquare, RefreshCw, RotateCcw, Search } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../components/overlays';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  SectionTitle,
  Select,
  SkeletonCard,
} from '../../components/ui';
import { adminListNotificationDeliveries, adminRetryNotificationDeliveries, errorMessage } from '../../lib/api';
import { formatTimestamp, todayIn } from '../../lib/dates';
import type { DeliveryChannel, DeliveryStatus, NotificationDelivery } from '../../types';

const PAGE_SIZE = 50;

function statusTone(status: DeliveryStatus): 'safe' | 'danger' | 'warning' | 'neutral' {
  if (status === 'sent') return 'safe';
  if (status === 'failed') return 'danger';
  if (status === 'skipped') return 'warning';
  return 'neutral';
}

export function AdminDeliveriesTab() {
  const { settings } = useAuth();
  const { toast } = useToast();
  const queryClient = useQueryClient();
  const today = todayIn(settings.timezone);

  const [status, setStatus] = useState<DeliveryStatus | ''>('');
  const [channel, setChannel] = useState<DeliveryChannel | ''>('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [searchInput, setSearchInput] = useState('');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [selectedIds, setSelectedIds] = useState<Set<number>>(() => new Set());

  const filters = useMemo(
    () => ({
      status: status || null,
      channel: channel || null,
      from: from || null,
      to: to || null,
      search: search.trim() || null,
      limit: PAGE_SIZE,
      offset: page * PAGE_SIZE,
    }),
    [status, channel, from, to, search, page],
  );

  const deliveriesQuery = useQuery({
    queryKey: ['admin-deliveries', filters],
    queryFn: () => adminListNotificationDeliveries(filters),
  });

  const rows = deliveriesQuery.data?.rows ?? [];
  const total = deliveriesQuery.data?.total ?? 0;
  const counts = deliveriesQuery.data?.counts ?? { pending: 0, sent: 0, failed: 0, skipped: 0 };
  const pageCount = Math.max(1, Math.ceil(total / PAGE_SIZE));

  const retryableVisible = rows.filter((row) => row.status === 'failed' || row.status === 'skipped');
  const selectedRetryable = rows.filter((row) => selectedIds.has(row.id) && (row.status === 'failed' || row.status === 'skipped'));

  const retryMutation = useMutation({
    mutationFn: (ids: number[]) => adminRetryNotificationDeliveries(ids),
    onSuccess: async (result) => {
      setSelectedIds(new Set());
      toast(
        `Queued ${result.retried} ${result.retried === 1 ? 'delivery' : 'deliveries'} for retry${result.skipped ? `, skipped ${result.skipped}` : ''}. The dispatcher will pick them up shortly.`,
        result.retried > 0 ? 'success' : 'info',
      );
      await queryClient.invalidateQueries({ queryKey: ['admin-deliveries'] });
    },
    onError: (error) => toast(errorMessage(error, 'Could not retry the selected deliveries.'), 'error'),
  });

  function toggleSelected(id: number) {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  function toggleAllRetryable() {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      const all = retryableVisible.length > 0 && retryableVisible.every((row) => next.has(row.id));
      if (all) retryableVisible.forEach((row) => next.delete(row.id));
      else retryableVisible.forEach((row) => next.add(row.id));
      return next;
    });
  }

  function retryOne(row: NotificationDelivery) {
    retryMutation.mutate([row.id]);
  }

  return (
    <div className="space-y-4">
      <Card className="p-4 sm:p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <SectionTitle
            title="Notification delivery history"
            subtitle="Push and email delivery attempts with failure reasons. Retrying resets failed or skipped rows to pending so the dispatcher picks them up again."
          />
          <Button
            variant="secondary"
            size="sm"
            icon={RefreshCw}
            loading={deliveriesQuery.isFetching}
            onClick={() => void deliveriesQuery.refetch()}
          >
            Refresh
          </Button>
        </div>

        <div className="mt-4 grid grid-cols-2 gap-2 sm:grid-cols-4">
          {(
            [
              ['pending', 'Pending'],
              ['sent', 'Sent'],
              ['failed', 'Failed'],
              ['skipped', 'Skipped'],
            ] as const
          ).map(([key, label]) => (
            <div key={key} className="rounded-xl border border-line bg-surface-2 px-3 py-2">
              <p className="text-xs font-semibold text-muted">{label}</p>
              <p className="tnum mt-0.5 font-display text-xl font-bold text-ink">{counts[key] ?? 0}</p>
            </div>
          ))}
        </div>

        <form
          className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-[9rem_9rem_9rem_9rem_minmax(0,1fr)_auto]"
          onSubmit={(event) => {
            event.preventDefault();
            setPage(0);
            setSearch(searchInput);
          }}
        >
          <Field label="Status" htmlFor="delivery-status">
            <Select
              id="delivery-status"
              value={status}
              onChange={(event) => {
                setStatus(event.target.value as DeliveryStatus | '');
                setPage(0);
              }}
            >
              <option value="">All statuses</option>
              <option value="pending">Pending</option>
              <option value="sent">Sent</option>
              <option value="failed">Failed</option>
              <option value="skipped">Skipped</option>
            </Select>
          </Field>
          <Field label="Channel" htmlFor="delivery-channel">
            <Select
              id="delivery-channel"
              value={channel}
              onChange={(event) => {
                setChannel(event.target.value as DeliveryChannel | '');
                setPage(0);
              }}
            >
              <option value="">All channels</option>
              <option value="push">Push</option>
              <option value="email">Email</option>
            </Select>
          </Field>
          <Field label="From" htmlFor="delivery-from">
            <Input
              id="delivery-from"
              type="date"
              value={from}
              max={today}
              onChange={(event) => {
                setFrom(event.target.value);
                setPage(0);
              }}
            />
          </Field>
          <Field label="To" htmlFor="delivery-to">
            <Input
              id="delivery-to"
              type="date"
              value={to}
              max={today}
              onChange={(event) => {
                setTo(event.target.value);
                setPage(0);
              }}
            />
          </Field>
          <Field label="Search" htmlFor="delivery-search">
            <div className="relative">
              <Search aria-hidden className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted" />
              <Input
                id="delivery-search"
                value={searchInput}
                onChange={(event) => setSearchInput(event.target.value)}
                placeholder="Student, reg no, title, error…"
                className="pl-9"
                autoComplete="off"
              />
            </div>
          </Field>
          <div className="flex items-end">
            <Button type="submit" size="sm" className="min-h-11 w-full lg:w-auto">
              Apply
            </Button>
          </div>
        </form>
      </Card>

      {rows.length > 0 ? (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-line bg-bg-tint/60 px-3.5 py-2.5">
          <label className="inline-flex cursor-pointer items-center gap-2 text-sm font-medium text-ink-2">
            <input
              type="checkbox"
              checked={retryableVisible.length > 0 && retryableVisible.every((row) => selectedIds.has(row.id))}
              onChange={toggleAllRetryable}
              disabled={retryableVisible.length === 0}
              aria-label="Select all retryable deliveries on this page"
              className="size-4 accent-accent"
            />
            Select retryable on this page ({retryableVisible.length})
          </label>
          <div className="flex flex-wrap items-center gap-2">
            {selectedIds.size > 0 ? <span className="text-xs font-semibold text-muted">{selectedIds.size} selected</span> : null}
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setSelectedIds(new Set())}
              disabled={selectedIds.size === 0 || retryMutation.isPending}
            >
              Clear
            </Button>
            <Button
              size="sm"
              icon={RotateCcw}
              loading={retryMutation.isPending}
              disabled={selectedRetryable.length === 0}
              onClick={() => retryMutation.mutate(selectedRetryable.map((row) => row.id))}
            >
              Retry selected ({selectedRetryable.length})
            </Button>
          </div>
        </div>
      ) : null}

      {deliveriesQuery.isLoading ? (
        <SkeletonCard lines={6} />
      ) : deliveriesQuery.isError ? (
        <ErrorState message="Notification deliveries could not be loaded." onRetry={() => void deliveriesQuery.refetch()} />
      ) : rows.length === 0 ? (
        <Card>
          <EmptyState
            icon={BellRing}
            title="No deliveries match"
            description="Delivery records appear here as notifications are sent by push or email."
          />
        </Card>
      ) : (
        <Card className="overflow-hidden">
          <ul className="divide-y divide-line">
            {rows.map((row) => {
              const retryable = row.status === 'failed' || row.status === 'skipped';
              return (
                <li key={row.id} className="flex flex-wrap items-start gap-3 px-4 py-3.5 sm:px-5">
                  {retryable ? (
                    <input
                      type="checkbox"
                      checked={selectedIds.has(row.id)}
                      onChange={() => toggleSelected(row.id)}
                      aria-label={`Select delivery for ${row.full_name}`}
                      className="mt-1 size-4 shrink-0 accent-accent"
                    />
                  ) : (
                    <span aria-hidden className="mt-1 size-4 shrink-0" />
                  )}
                  <div className="min-w-0 flex-1 basis-64">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <Badge tone={statusTone(row.status)} dot>
                        {row.status}
                      </Badge>
                      <Badge tone="neutral">{row.channel}</Badge>
                      <Badge tone="outline">{row.notification_type}</Badge>
                      <span className="tnum text-xs text-muted">
                        {row.attempts} {row.attempts === 1 ? 'attempt' : 'attempts'}
                      </span>
                    </div>
                    <p className="mt-1.5 font-semibold text-ink">{row.title}</p>
                    <p className="mt-0.5 line-clamp-2 text-sm text-muted">{row.body}</p>
                    <p className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs text-muted">
                      <span className="font-semibold text-ink-2">
                        {row.full_name}
                        {row.reg_no ? <span className="ml-1.5 font-mono">{row.reg_no}</span> : null}
                      </span>
                      {row.section_name ? <span>{row.section_name}</span> : null}
                      {row.contact_email ? <span>{row.contact_email}</span> : null}
                    </p>
                    <p className="tnum mt-1 text-xs text-muted">
                      Last attempt {formatTimestamp(row.attempted_at, settings.timezone)}
                      {row.locked_until ? ` · locked until ${formatTimestamp(row.locked_until, settings.timezone)}` : ''}
                    </p>
                    {row.error ? (
                      <p className="mt-1.5 rounded-lg bg-danger-soft px-2.5 py-1.5 text-xs break-words text-danger">{row.error}</p>
                    ) : null}
                  </div>
                  {retryable ? (
                    <Button
                      variant="secondary"
                      size="sm"
                      icon={CheckSquare}
                      disabled={retryMutation.isPending}
                      onClick={() => retryOne(row)}
                    >
                      Retry
                    </Button>
                  ) : null}
                </li>
              );
            })}
          </ul>
          <div className="flex flex-wrap items-center justify-between gap-2 border-t border-line px-4 py-3">
            <p className="text-xs text-muted">
              Showing {page * PAGE_SIZE + 1}–{Math.min(total, (page + 1) * PAGE_SIZE)} of {total}
            </p>
            <div className="flex items-center gap-2">
              <Button variant="secondary" size="sm" disabled={page === 0} onClick={() => setPage((p) => Math.max(0, p - 1))}>
                Previous
              </Button>
              <span className="tnum text-xs text-muted">
                Page {page + 1} of {pageCount}
              </span>
              <Button variant="secondary" size="sm" disabled={page + 1 >= pageCount} onClick={() => setPage((p) => p + 1)}>
                Next
              </Button>
            </div>
          </div>
        </Card>
      )}
    </div>
  );
}
