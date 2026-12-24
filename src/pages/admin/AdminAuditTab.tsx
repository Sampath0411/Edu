import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Download, RefreshCw, Search, ShieldCheck } from 'lucide-react';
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
import { adminListAuditLog } from '../../lib/api';
import { formatTimestamp } from '../../lib/dates';
import { downloadBlob, safeFilename, toCsv } from '../../lib/exports';
import { todayIn } from '../../lib/dates';
import type { AuditLogEntry, Section } from '../../types';

const PAGE_SIZE = 50;

function kindTone(kind: AuditLogEntry['kind']): 'accent' | 'warning' | 'neutral' {
  if (kind === 'attendance') return 'accent';
  if (kind === 'session') return 'warning';
  return 'neutral';
}

function kindLabel(kind: AuditLogEntry['kind']): string {
  if (kind === 'attendance') return 'Attendance';
  if (kind === 'session') return 'Session';
  return 'Admin';
}

function auditCsvRows(rows: AuditLogEntry[]): (string | number | null)[][] {
  return [
    ['Time', 'Kind', 'Actor reg no', 'Actor', 'Section', 'Student reg no', 'Student', 'Subject', 'Session date', 'Period', 'Old', 'New', 'Reason', 'Details'],
    ...rows.map((row) => [
      row.occurred_at,
      row.kind,
      row.actor_reg_no,
      row.actor_name,
      row.section_name,
      row.student_reg_no,
      row.student_name,
      row.subject_name,
      row.session_date,
      row.period_no,
      row.old_status,
      row.new_status,
      row.reason,
      JSON.stringify(row.details ?? {}),
    ]),
  ];
}

export function AdminAuditTab({ sections }: { sections: Section[] }) {
  const { settings } = useAuth();
  const { toast } = useToast();
  const today = todayIn(settings.timezone);

  const [kind, setKind] = useState<'all' | 'attendance' | 'session' | 'admin'>('all');
  const [sectionId, setSectionId] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [searchInput, setSearchInput] = useState('');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [exporting, setExporting] = useState(false);

  const filters = useMemo(
    () => ({
      kind,
      sectionId: sectionId || null,
      from: from || null,
      to: to || null,
      search: search.trim() || null,
      limit: PAGE_SIZE,
      offset: page * PAGE_SIZE,
    }),
    [kind, sectionId, from, to, search, page],
  );

  const auditQuery = useQuery({
    queryKey: ['admin-audit-log', filters],
    queryFn: () => adminListAuditLog(filters),
  });

  function applyFilters() {
    setPage(0);
    setSearch(searchInput);
  }

  const rows = auditQuery.data?.rows ?? [];
  const total = auditQuery.data?.total ?? 0;
  const pageCount = Math.max(1, Math.ceil(total / PAGE_SIZE));

  async function exportCsv() {
    setExporting(true);
    try {
      const all: AuditLogEntry[] = [];
      let offset = 0;
      const limit = 200;
      // Cap at 10,000 rows so the browser stays responsive.
      while (all.length < 10000) {
        const result = await adminListAuditLog({
          kind: filters.kind,
          sectionId: filters.sectionId,
          from: filters.from,
          to: filters.to,
          search: filters.search,
          limit,
          offset,
        });
        all.push(...result.rows);
        offset += result.rows.length;
        if (result.rows.length < limit || offset >= result.total) break;
      }
      const csv = toCsv(auditCsvRows(all));
      const stamp = todayIn(settings.timezone);
      downloadBlob(new Blob([csv], { type: 'text/csv;charset=utf-8' }), safeFilename(`audit-log-${stamp}`) + '.csv');
      toast(`Exported ${all.length} audit ${all.length === 1 ? 'entry' : 'entries'}.`, 'success');
    } catch (error) {
      toast(error instanceof Error ? error.message : 'Could not export the audit log.', 'error');
    } finally {
      setExporting(false);
    }
  }

  return (
    <div className="space-y-4">
      <Card className="p-4 sm:p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <SectionTitle
            title="Unified audit log"
            subtitle="Attendance changes, session changes and admin actions in one timeline. Admin tools are online-only."
          />
          <div className="flex gap-2">
            <Button variant="secondary" size="sm" icon={RefreshCw} onClick={() => void auditQuery.refetch()} loading={auditQuery.isFetching}>
              Refresh
            </Button>
            <Button size="sm" icon={Download} onClick={() => void exportCsv()} loading={exporting} disabled={total === 0}>
              Export CSV
            </Button>
          </div>
        </div>

        <form
          className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-[9rem_12rem_9rem_9rem_minmax(0,1fr)_auto]"
          onSubmit={(event) => {
            event.preventDefault();
            applyFilters();
          }}
        >
          <Field label="Kind" htmlFor="audit-kind">
            <Select
              id="audit-kind"
              value={kind}
              onChange={(event) => {
                setKind(event.target.value as typeof kind);
                setPage(0);
              }}
            >
              <option value="all">All</option>
              <option value="attendance">Attendance</option>
              <option value="session">Session</option>
              <option value="admin">Admin</option>
            </Select>
          </Field>
          <Field label="Section" htmlFor="audit-section">
            <Select
              id="audit-section"
              value={sectionId}
              onChange={(event) => {
                setSectionId(event.target.value);
                setPage(0);
              }}
            >
              <option value="">All sections</option>
              {sections.map((section) => (
                <option key={section.id} value={section.id}>
                  {section.name}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="From" htmlFor="audit-from">
            <Input
              id="audit-from"
              type="date"
              value={from}
              max={today}
              onChange={(event) => {
                setFrom(event.target.value);
                setPage(0);
              }}
            />
          </Field>
          <Field label="To" htmlFor="audit-to">
            <Input
              id="audit-to"
              type="date"
              value={to}
              max={today}
              onChange={(event) => {
                setTo(event.target.value);
                setPage(0);
              }}
            />
          </Field>
          <Field label="Search" htmlFor="audit-search">
            <div className="relative">
              <Search aria-hidden className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted" />
              <Input
                id="audit-search"
                value={searchInput}
                onChange={(event) => setSearchInput(event.target.value)}
                placeholder="Student, actor, subject, reason…"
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

      {auditQuery.isLoading ? (
        <SkeletonCard lines={6} />
      ) : auditQuery.isError ? (
        <ErrorState message="The audit log could not be loaded." onRetry={() => void auditQuery.refetch()} />
      ) : rows.length === 0 ? (
        <Card>
          <EmptyState icon={ShieldCheck} title="No audit entries match" description="Try a wider date range or clear the filters." />
        </Card>
      ) : (
        <Card className="overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full min-w-[760px] text-left text-sm">
              <thead className="border-b border-line bg-surface-2 text-xs tracking-wide text-muted uppercase">
                <tr>
                  <th className="px-4 py-2.5">When</th>
                  <th className="px-4 py-2.5">Kind</th>
                  <th className="px-4 py-2.5">Actor</th>
                  <th className="px-4 py-2.5">What changed</th>
                  <th className="px-4 py-2.5">Reason / summary</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {rows.map((row) => (
                  <tr key={row.id} className="align-top">
                    <td className="tnum px-4 py-3 text-xs whitespace-nowrap text-muted">
                      {formatTimestamp(row.occurred_at, settings.timezone)}
                    </td>
                    <td className="px-4 py-3">
                      <Badge tone={kindTone(row.kind)}>{kindLabel(row.kind)}</Badge>
                    </td>
                    <td className="px-4 py-3">
                      <p className="font-semibold text-ink">{row.actor_name ?? 'System'}</p>
                      {row.actor_reg_no ? <p className="font-mono text-xs text-muted">{row.actor_reg_no}</p> : null}
                      {row.section_name ? <p className="text-xs text-muted">{row.section_name}</p> : null}
                    </td>
                    <td className="px-4 py-3">
                      {row.kind === 'admin' ? (
                        <p className="text-xs text-muted">Admin action</p>
                      ) : (
                        <>
                          {row.student_name ? (
                            <p className="text-ink">
                              {row.student_name}
                              {row.student_reg_no ? <span className="ml-1.5 font-mono text-xs text-muted">{row.student_reg_no}</span> : null}
                            </p>
                          ) : null}
                          <p className="text-ink-2">
                            {row.subject_name ?? 'Class'}
                            {row.subject_code ? <span className="ml-1.5 font-mono text-xs text-muted">{row.subject_code}</span> : null}
                            {row.session_date ? (
                              <span className="ml-1.5 text-xs text-muted">
                                {row.session_date}
                                {row.period_no ? ` · P${row.period_no}` : ''}
                              </span>
                            ) : null}
                          </p>
                          {row.old_status !== row.new_status ? (
                            <p className="mt-0.5 flex flex-wrap items-center gap-1.5 text-xs">
                              {row.old_status ? <Badge tone="neutral">{row.old_status}</Badge> : <Badge tone="neutral">none</Badge>}
                              <span aria-hidden>→</span>
                              {row.new_status ? <Badge tone="accent">{row.new_status}</Badge> : <Badge tone="neutral">none</Badge>}
                            </p>
                          ) : null}
                        </>
                      )}
                    </td>
                    <td className="max-w-sm px-4 py-3 text-xs break-words text-muted">
                      {row.kind === 'admin' ? (
                        <span className="text-sm text-ink-2">
                          {row.new_status ? <span className="mr-1.5 font-mono text-xs text-muted">{row.new_status}</span> : null}
                          {row.reason}
                        </span>
                      ) : (
                        row.reason || '—'
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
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
