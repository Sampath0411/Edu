import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertTriangle,
  BookOpen,
  CalendarRange,
  FileSpreadsheet,
  FileText,
  Search,
  Users,
} from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { PageHeading } from '../../components/layout';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  Notice,
  RiskPill,
  SectionTitle,
  Select,
  SkeletonCard,
  cx,
  riskSoftClass,
  riskTextClass,
} from '../../components/ui';
import { useToast } from '../../components/overlays';
import { useSection, useSectionReport, useSections } from '../../hooks/queries';
import { errorMessage } from '../../lib/api';
import { attendancePercentRounded, formatPercent, riskState } from '../../lib/attendance';
import CountUp from '../../components/reactbits/CountUp';
import SpotlightCard from '../../components/reactbits/SpotlightCard';
import { addDays, formatDate, isValidIsoDate, todayIn } from '../../lib/dates';
import { exportReportExcel, exportReportPdf } from '../../lib/exports';
import type { Thresholds } from '../../lib/attendance';

type Preset = '7d' | '30d' | 'month' | 'last-month' | 'custom';

function isoOf(year: number, monthIndex: number, day: number): string {
  return `${year}-${String(monthIndex + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

function presetRange(preset: Exclude<Preset, 'custom'>, today: string): { from: string; to: string } {
  const year = Number(today.slice(0, 4));
  const monthIndex = Number(today.slice(5, 7)) - 1;
  switch (preset) {
    case '7d':
      return { from: addDays(today, -6), to: today };
    case '30d':
      return { from: addDays(today, -29), to: today };
    case 'month':
      return { from: isoOf(year, monthIndex, 1), to: today };
    case 'last-month': {
      const prev = new Date(Date.UTC(year, monthIndex - 1, 1));
      const py = prev.getUTCFullYear();
      const pm = prev.getUTCMonth();
      const lastDay = new Date(Date.UTC(py, pm + 1, 0)).getUTCDate();
      return { from: isoOf(py, pm, 1), to: isoOf(py, pm, lastDay) };
    }
  }
}

const PRESET_LABELS: Record<Exclude<Preset, 'custom'>, string> = {
  '7d': 'Last 7 days',
  '30d': 'Last 30 days',
  month: 'This month',
  'last-month': 'Last month',
};

function rangeDays(from: string, to: string): number {
  return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000);
}

function PercentCell({ attended, total, thresholds }: { attended: number; total: number; thresholds: Thresholds }) {
  if (total <= 0) {
    return <span className="text-muted" aria-label="No classes held">—</span>;
  }
  const percent = attendancePercentRounded(attended, total);
  const state = riskState(attended, total, thresholds);
  return (
    <span className="inline-flex flex-col items-center gap-1">
      <span
        className={cx(
          'tnum inline-flex min-w-[4.25rem] items-center justify-center rounded-lg px-2 py-1 text-sm font-bold',
          riskSoftClass(state),
          riskTextClass(state),
        )}
      >
        {formatPercent(percent)}
      </span>
      <span className="tnum text-[0.6875rem] text-muted">
        {attended}/{total}
      </span>
    </span>
  );
}

export default function ReportsPage() {
  const { profile, settings } = useAuth();
  const { toast } = useToast();
  const isAdmin = profile?.role === 'admin';
  const today = todayIn(settings.timezone);

  const sectionsQuery = useSections();
  const [adminSectionId, setAdminSectionId] = useState<string>('');
  const sectionId = isAdmin ? (adminSectionId || sectionsQuery.data?.[0]?.id || null) : (profile?.section_id ?? null);
  const sectionQuery = useSection(sectionId);

  const [preset, setPreset] = useState<Preset>('30d');
  const initial = presetRange('30d', today);
  const [from, setFrom] = useState(initial.from);
  const [to, setTo] = useState(initial.to);
  const [search, setSearch] = useState('');
  const [exporting, setExporting] = useState<'excel' | 'pdf' | null>(null);

  const rangeError = useMemo(() => {
    if (!isValidIsoDate(from) || !isValidIsoDate(to)) return 'Choose a valid start and end date.';
    if (from > to) return 'The start date must be on or before the end date.';
    if (rangeDays(from, to) + 1 > 366) return 'Reports can cover at most one year (366 days) at a time.';
    if (to > today) return 'The end date cannot be in the future.';
    return null;
  }, [from, to, today]);

  const reportQuery = useSectionReport(sectionId, from, to, !rangeError && Boolean(sectionId));
  const report = reportQuery.data ?? null;

  const dangerThreshold = report?.threshold ?? settings.attendance_threshold;
  const warningThreshold = report?.warning_threshold ?? settings.warning_threshold;
  const thresholds: Thresholds = useMemo(
    () => ({ danger: dangerThreshold, warning: warningThreshold }),
    [dangerThreshold, warningThreshold],
  );

  function choosePreset(next: Exclude<Preset, 'custom'>) {
    setPreset(next);
    const range = presetRange(next, today);
    setFrom(range.from);
    setTo(range.to);
  }

  const matrixByKey = useMemo(() => {
    const map = new Map<string, { attended: number; total: number }>();
    for (const cell of report?.matrix ?? []) map.set(`${cell.student_id}:${cell.subject_id}`, cell);
    return map;
  }, [report]);

  const visibleStudents = useMemo(() => {
    const list = report?.students ?? [];
    const q = search.trim().toLowerCase();
    if (!q) return list;
    return list.filter((s) => s.full_name.toLowerCase().includes(q) || s.reg_no.toLowerCase().includes(q));
  }, [report, search]);

  const totals = useMemo(() => {
    const students = report?.students ?? [];
    const subjects = report?.subjects ?? [];
    let attended = 0;
    let total = 0;
    let atRisk = 0;
    let onWatch = 0;
    for (const student of students) {
      attended += student.attended;
      total += student.total;
      const state = riskState(student.attended, student.total, thresholds);
      if (state === 'danger') atRisk += 1;
      else if (state === 'warning') onWatch += 1;
    }
    const heldClasses = subjects.reduce((sum, s) => sum + s.held_classes, 0);
    const percent = attendancePercentRounded(attended, total);
    const overallState = riskState(attended, total, thresholds);
    return { attended, total, atRisk, onWatch, heldClasses, percent, overallState };
  }, [report, thresholds]);

  async function handleExport(kind: 'excel' | 'pdf') {
    if (!report || !sectionQuery.data) return;
    setExporting(kind);
    try {
      const meta = {
        sectionName: sectionQuery.data.name,
        from: report.from,
        to: report.to,
        threshold: report.threshold,
        warningThreshold: report.warning_threshold,
        generatedBy: profile?.full_name,
      };
      if (kind === 'excel') await exportReportExcel(report, meta);
      else await exportReportPdf(report, meta);
      toast(kind === 'excel' ? 'Excel report downloaded.' : 'PDF report downloaded.', 'success');
    } catch (error) {
      toast(errorMessage(error, 'Could not create the export. Please try again.'), 'error');
    } finally {
      setExporting(null);
    }
  }

  const rangeLabel = `${formatDate(from, 'medium')} – ${formatDate(to, 'medium')}`;
  const activePreset = preset !== 'custom' ? preset : null;

  // Admin with no sections yet -------------------------------------------------
  if (isAdmin && sectionsQuery.isError) {
    return (
      <div>
        <PageHeading eyebrow="Reports" title="Attendance reports" />
        <ErrorState message="Sections could not be loaded." onRetry={() => void sectionsQuery.refetch()} />
      </div>
    );
  }

  if (isAdmin && sectionsQuery.isSuccess && (sectionsQuery.data ?? []).length === 0) {
    return (
      <div>
        <PageHeading eyebrow="Reports" title="Attendance reports" />
        <Card>
          <EmptyState
            icon={CalendarRange}
            title="No sections to report on yet"
            description="Create a section and import students from the Admin page, then come back here to generate reports."
            action={
              <Link
                to="/admin"
                className="inline-flex min-h-11 items-center rounded-xl bg-accent px-4 text-sm font-semibold text-accent-ink hover:bg-accent-hover"
              >
                Go to Admin
              </Link>
            }
          />
        </Card>
      </div>
    );
  }

  if (!isAdmin && profile && !profile.section_id) {
    return (
      <div>
        <PageHeading eyebrow="Reports" title="Attendance reports" />
        <Card className="p-6">
          <Notice tone="warning">
            Your account is not attached to a section yet. Ask the admin to assign you before viewing reports.
          </Notice>
        </Card>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <PageHeading
        eyebrow="Reports"
        title="Attendance reports"
        subtitle="Per-student and per-subject percentages for any date range, ready to share with faculty."
        action={
          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant="secondary"
              size="sm"
              icon={FileSpreadsheet}
              loading={exporting === 'excel'}
              disabled={!report || !sectionQuery.data || Boolean(exporting) || Boolean(rangeError)}
              onClick={() => void handleExport('excel')}
            >
              Excel
            </Button>
            <Button
              variant="secondary"
              size="sm"
              icon={FileText}
              loading={exporting === 'pdf'}
              disabled={!report || !sectionQuery.data || Boolean(exporting) || Boolean(rangeError)}
              onClick={() => void handleExport('pdf')}
            >
              PDF
            </Button>
          </div>
        }
      />

      {/* Filters */}
      <Card className="space-y-4 p-4 sm:p-5">
        {isAdmin ? (
          <Field label="Section" htmlFor="report-section" className="sm:max-w-sm">
            <Select
              id="report-section"
              value={sectionId ?? ''}
              onChange={(e) => setAdminSectionId(e.target.value)}
              disabled={sectionsQuery.isLoading}
            >
              {sectionsQuery.isLoading ? <option value="">Loading sections…</option> : null}
              {(sectionsQuery.data ?? []).map((section) => (
                <option key={section.id} value={section.id}>
                  {section.name} · Year {section.year} · {section.department}
                </option>
              ))}
            </Select>
          </Field>
        ) : null}

        <div>
          <p className="label">Date range</p>
          <div className="flex flex-wrap gap-2">
            {(Object.keys(PRESET_LABELS) as Exclude<Preset, 'custom'>[]).map((key) => {
              const active = activePreset === key;
              return (
                <button
                  key={key}
                  type="button"
                  aria-pressed={active}
                  onClick={() => choosePreset(key)}
                  className={cx(
                    'inline-flex min-h-10 items-center rounded-xl border px-3.5 text-sm font-semibold transition-colors',
                    active
                      ? 'border-accent bg-accent-soft text-accent'
                      : 'border-line bg-surface text-ink-2 hover:border-line-strong',
                  )}
                >
                  {PRESET_LABELS[key]}
                </button>
              );
            })}
            {preset === 'custom' ? <Badge tone="accent">Custom range</Badge> : null}
          </div>
        </div>

        <div className="grid gap-4 sm:grid-cols-2 sm:max-w-lg">
          <Field label="From" htmlFor="report-from">
            <Input
              id="report-from"
              type="date"
              value={from}
              max={today}
              onChange={(e) => {
                setFrom(e.target.value);
                setPreset('custom');
              }}
              aria-invalid={Boolean(rangeError) || undefined}
            />
          </Field>
          <Field label="To" htmlFor="report-to">
            <Input
              id="report-to"
              type="date"
              value={to}
              max={today}
              onChange={(e) => {
                setTo(e.target.value);
                setPreset('custom');
              }}
              aria-invalid={Boolean(rangeError) || undefined}
            />
          </Field>
        </div>
        {rangeError ? (
          <p className="error-text" role="alert">
            {rangeError}
          </p>
        ) : null}
      </Card>

      {sectionQuery.isError ? (
        <ErrorState
          message="Section details could not be loaded, so the export is disabled. Try again before exporting."
          onRetry={() => void sectionQuery.refetch()}
        />
      ) : null}

      {rangeError ? null : reportQuery.isLoading ? (
        <div className="space-y-4">
          <div className="grid gap-3 grid-cols-2 lg:grid-cols-4">
            {[0, 1, 2, 3].map((i) => (
              <SkeletonCard key={i} lines={1} />
            ))}
          </div>
          <SkeletonCard lines={6} />
        </div>
      ) : reportQuery.isError ? (
        <ErrorState message="The report could not be generated." onRetry={() => void reportQuery.refetch()} />
      ) : !report ? null : (
        <>
          {/* Summary */}
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
            <SpotlightCard className="p-3.5" spotlightSize={220} intensity={0.15}>
              <p className="text-xs leading-4 font-semibold text-muted">Section average</p>
              <p className={cx('tnum mt-1 font-display text-2xl leading-[30px] font-bold', riskTextClass(totals.overallState))}>
                {totals.percent === null ? (
                  formatPercent(null)
                ) : (
                  <CountUp to={totals.percent} suffix="%" decimals={Number.isInteger(totals.percent) ? 0 : 1} duration={1.2} />
                )}
              </p>
              <div className="mt-2">
                <RiskPill state={totals.overallState} percent={totals.percent} size="sm" />
              </div>
            </SpotlightCard>
            <SpotlightCard className="p-3.5" spotlightSize={220} intensity={0.15}>
              <p className="text-xs leading-4 font-semibold text-muted">Classes held</p>
              <p className="tnum mt-1 font-display text-2xl leading-[30px] font-bold text-ink">
                <CountUp to={totals.heldClasses} duration={1.1} />
              </p>
              <p className="mt-1.5 text-xs text-muted">across {report.subjects.length} subjects</p>
            </SpotlightCard>
            <SpotlightCard className="p-3.5" spotlightSize={220} intensity={0.15}>
              <p className="text-xs leading-4 font-semibold text-muted">Students</p>
              <p className="tnum mt-1 font-display text-2xl leading-[30px] font-bold text-ink">
                <CountUp to={report.students.length} duration={1.1} />
              </p>
              <p className="mt-1.5 text-xs text-muted">{totals.attended} of {totals.total} marks counted</p>
            </SpotlightCard>
            <SpotlightCard className="p-3.5" spotlightSize={220} intensity={0.15}>
              <p className="text-xs leading-4 font-semibold text-muted">Below {report.warning_threshold}%</p>
              <p
                className={cx(
                  'tnum mt-1 font-display text-2xl leading-[30px] font-bold',
                  totals.atRisk + totals.onWatch > 0 ? 'text-danger' : 'text-safe',
                )}
              >
                <CountUp to={totals.atRisk + totals.onWatch} duration={1.1} />
              </p>
              <p className="mt-1.5 text-xs text-muted">
                {totals.atRisk} at risk (&lt;{report.threshold}%) · {totals.onWatch} on warning
              </p>
            </SpotlightCard>
          </div>

          <p className="flex flex-wrap items-center gap-x-4 gap-y-1 px-1 text-sm text-muted">
            <span className="inline-flex items-center gap-1.5">
              <CalendarRange aria-hidden className="size-4" /> {rangeLabel}
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span aria-hidden className="size-2 rounded-full bg-safe" /> Safe ≥{report.warning_threshold}%
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span aria-hidden className="size-2 rounded-full bg-warning" /> Warning {report.threshold}% to just below {report.warning_threshold}%
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span aria-hidden className="size-2 rounded-full bg-danger" /> At risk &lt;{report.threshold}%
            </span>
            <span>Only held classes in this range are counted; OD and medical {settings.excused_counts_present ? 'count as present' : 'do not count as present'}.</span>
          </p>

          {/* Subject averages */}
          <section aria-labelledby="subjects-heading">
            <SectionTitle id="subjects-heading" title="Subjects" subtitle="How the whole section is doing in each subject." />
            {report.subjects.length === 0 ? (
              <Card>
                <EmptyState icon={BookOpen} title="No subjects yet" description="Add subjects to this section to see per-subject averages." />
              </Card>
            ) : (
              <ul className="grid gap-3.5 sm:grid-cols-2">
                {report.subjects.map((subject) => {
                  const average = subject.average_percentage;
                  const state = riskState(Math.round(average * 10), 1000, thresholds);
                  return (
                    <Card as="li" key={subject.subject_id} className="p-4 sm:p-5">
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <Badge tone="outline">{subject.code}</Badge>
                          <h3 className="mt-2 text-[1.05rem] leading-snug font-semibold">{subject.name}</h3>
                        </div>
                        {subject.total_marks > 0 ? (
                          <span className={cx('tnum shrink-0 font-display text-2xl leading-none font-bold', riskTextClass(state))}>
                            {formatPercent(average)}
                          </span>
                        ) : (
                          <span className="text-xs font-medium text-muted">No data</span>
                        )}
                      </div>
                      <div className="mt-4 h-2 w-full overflow-hidden rounded-full bg-surface-2" aria-hidden>
                        <div
                          className={cx(
                            'h-full rounded-full',
                            state === 'safe' && 'bg-safe',
                            state === 'warning' && 'bg-warning',
                            state === 'danger' && 'bg-danger',
                            state === 'neutral' && 'bg-neutral',
                          )}
                          style={{ width: `${Math.max(0, Math.min(100, average))}%` }}
                        />
                      </div>
                      <p className="tnum mt-3 text-sm text-muted">
                        <strong className="text-ink">{subject.held_classes}</strong> held ·{' '}
                        <strong className="text-ink">{subject.attended_marks}</strong> of {subject.total_marks} marks attended
                      </p>
                    </Card>
                  );
                })}
              </ul>
            )}
          </section>

          {/* Matrix */}
          <section aria-labelledby="matrix-heading">
            <SectionTitle
              id="matrix-heading"
              title="Student matrix"
              subtitle="Each cell shows attended/held and the percentage. Scroll sideways to see every subject."
              action={
                <div className="relative w-44 sm:w-60">
                  <Search aria-hidden className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted" />
                  <label htmlFor="report-search" className="sr-only">
                    Search students
                  </label>
                  <Input
                    id="report-search"
                    value={search}
                    onChange={(e) => setSearch(e.target.value)}
                    placeholder="Search students"
                    className="pl-9"
                    autoComplete="off"
                  />
                </div>
              }
            />
            <Card className="overflow-hidden">
              {report.students.length === 0 ? (
                <EmptyState
                  icon={Users}
                  title="No students in this section"
                  description="Import students from the Admin page to see their attendance here."
                />
              ) : report.subjects.length === 0 ? (
                <EmptyState icon={BookOpen} title="No subjects yet" description="Add subjects to this section to build the report." />
              ) : visibleStudents.length === 0 ? (
                <EmptyState icon={Search} title="No students match" description={`Nobody matches “${search.trim()}”.`} />
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full min-w-max border-collapse text-sm">
                    <caption className="sr-only">
                      Attendance by student and subject for {rangeLabel}
                    </caption>
                    <thead>
                      <tr className="border-b border-line bg-bg-tint/50">
                        <th
                          scope="col"
                          className="sticky left-0 z-10 bg-bg-tint px-4 py-3 text-left text-xs font-semibold text-muted"
                        >
                          Student
                        </th>
                        {report.subjects.map((subject) => (
                          <th key={subject.subject_id} scope="col" className="px-3 py-3 text-center align-bottom" title={subject.name}>
                            <span className="block text-sm font-bold text-ink">{subject.code}</span>
                            <span className="mt-0.5 block text-[0.6875rem] font-medium text-muted">{subject.held_classes} held</span>
                          </th>
                        ))}
                        <th scope="col" className="border-l border-line bg-bg-tint/70 px-4 py-3 text-center align-bottom">
                          <span className="block text-sm font-bold text-ink">Overall</span>
                          <span className="mt-0.5 block text-[0.6875rem] font-medium text-muted">all subjects</span>
                        </th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-line">
                      {visibleStudents.map((student) => (
                        <tr key={student.student_id} className="hover:bg-surface-2/40">
                          <th
                            scope="row"
                            className="sticky left-0 z-10 max-w-56 bg-surface px-4 py-3 text-left font-normal"
                          >
                            <span className="block truncate font-semibold text-ink">{student.full_name}</span>
                            <span className="mt-0.5 block font-mono text-xs text-muted">{student.reg_no}</span>
                          </th>
                          {report.subjects.map((subject) => {
                            const cell = matrixByKey.get(`${student.student_id}:${subject.subject_id}`);
                            return (
                              <td key={subject.subject_id} className="px-3 py-3 text-center">
                                <PercentCell
                                  attended={cell?.attended ?? 0}
                                  total={cell?.total ?? 0}
                                  thresholds={thresholds}
                                />
                              </td>
                            );
                          })}
                          <td className="border-l border-line bg-bg-tint/30 px-4 py-3 text-center">
                            <PercentCell attended={student.attended} total={student.total} thresholds={thresholds} />
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </Card>
            {report.students.length > 0 && report.subjects.length > 0 ? (
              <p className="mt-3 flex items-start gap-2 px-1 text-xs text-muted">
                <AlertTriangle aria-hidden className="mt-0.5 size-3.5 shrink-0 text-warning" />
                Percentages use exact counts, not rounded values. A student at {report.threshold}% is in the warning band until
                they reach {report.warning_threshold}%. Export to Excel or PDF to share this report.
              </p>
            ) : null}
          </section>
        </>
      )}
    </div>
  );
}
