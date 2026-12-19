import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, BellRing, BookOpen, CalendarDays, CheckCircle2, Clock, Coffee, Fingerprint, MapPin, TrendingUp } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { PageHeading } from '../../components/layout';
import { useToast } from '../../components/overlays';
import { Badge, Button, Card, EmptyState, ErrorState, Notice, RiskPill, SectionTitle, Skeleton, SkeletonCard, cx, riskSoftClass, riskTextClass } from '../../components/ui';
import { useHolidays, useMyAttendance, useNotifications, useSectionSessions, useSectionSubjects, useTimetable } from '../../hooks/queries';
import { errorMessage } from '../../lib/api';
import { enrollQuickLogin, readStoredQuickLogin } from '../../lib/quickLogin';
import {
  attendancePercentRounded,
  formatPercent,
  riskState,
  statusHeadline,
  summarise,
  type RiskState,
} from '../../lib/attendance';
import { formatDate, formatTimeRange, greetingFor, isoDayOfWeek, todayIn } from '../../lib/dates';

function ProgressBar({ state, percent, className }: { state: RiskState; percent: number | null; className?: string }) {
  const width = percent === null ? 0 : Math.max(0, Math.min(100, percent));
  return (
    <div className={cx('h-2 w-full overflow-hidden rounded-full bg-surface-2', className)} role="presentation">
      <div
        className={cx(
          'h-full rounded-full transition-[width] duration-500',
          state === 'safe' && 'bg-safe',
          state === 'warning' && 'bg-warning',
          state === 'danger' && 'bg-danger',
          state === 'neutral' && 'bg-neutral',
        )}
        style={{ width: `${width}%` }}
      />
    </div>
  );
}

export default function StudentHomePage() {
  const { profile, settings } = useAuth();
  const sectionId = profile?.section_id ?? null;
  const today = todayIn(settings.timezone);
  const attendanceQuery = useMyAttendance();
  const timetableQuery = useTimetable(sectionId);
  const subjectsQuery = useSectionSubjects(sectionId);
  const holidaysQuery = useHolidays();
  const todaySessionsQuery = useSectionSessions(sectionId, today, today);
  const notificationsQuery = useNotifications();
  const { toast } = useToast();
  const quickRegNo = profile?.reg_no ?? null;
  const [quickState, setQuickState] = useState<'checking' | 'on' | 'off'>(() =>
    quickRegNo && readStoredQuickLogin()?.regNo === quickRegNo ? 'on' : 'checking',
  );
  const [quickBusy, setQuickBusy] = useState(false);
  const [quickError, setQuickError] = useState<string | null>(null);

  // The quick-login token is issued right after sign-in; wait briefly for it
  // before offering the manual fallback button.
  useEffect(() => {
    if (!quickRegNo) return;
    if (readStoredQuickLogin()?.regNo === quickRegNo) return;
    const started = Date.now();
    const timer = window.setInterval(() => {
      if (readStoredQuickLogin()?.regNo === quickRegNo) {
        setQuickState('on');
        window.clearInterval(timer);
      } else if (Date.now() - started > 6000) {
        setQuickState('off');
        window.clearInterval(timer);
      }
    }, 400);
    return () => window.clearInterval(timer);
  }, [quickRegNo]);

  async function handleEnableQuick() {
    if (!profile) return;
    setQuickError(null);
    setQuickBusy(true);
    try {
      const ok = await enrollQuickLogin(profile);
      if (!ok) throw new Error('Could not turn on fingerprint sign-in on this browser. Please try again.');
      setQuickState('on');
      toast(`Fingerprint sign-in is on. Next time tap Continue as ${profile.reg_no}.`, 'success');
    } catch (err) {
      setQuickError(errorMessage(err, 'Could not turn on fingerprint sign-in. Please try again.'));
    } finally {
      setQuickBusy(false);
    }
  }

  const thresholds = { danger: attendanceQuery.data?.threshold ?? settings.attendance_threshold, warning: attendanceQuery.data?.warning_threshold ?? settings.warning_threshold };

  const summary = useMemo(() => {
    const overall = attendanceQuery.data?.overall;
    return summarise(overall?.attended ?? 0, overall?.total ?? 0, thresholds);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [attendanceQuery.data, thresholds.danger, thresholds.warning]);

  const firstName = profile?.full_name.split(' ')[0] ?? 'there';
  const greeting = greetingFor(settings.timezone);

  const holiday = useMemo(() => {
    return (holidaysQuery.data ?? []).find((h) => h.date === today && (h.section_id === null || h.section_id === sectionId)) ?? null;
  }, [holidaysQuery.data, today, sectionId]);

  const todaySlots = useMemo(() => {
    const dow = isoDayOfWeek(today);
    const subjectMap = new Map((subjectsQuery.data ?? []).map((s) => [s.id, s]));
    const sessionMap = new Map((todaySessionsQuery.data ?? []).map((s) => [s.period_no, s]));
    return (timetableQuery.data ?? [])
      .filter((slot) => slot.day_of_week === dow)
      .map((slot) => ({
        slot,
        subject: subjectMap.get(slot.subject_id) ?? null,
        session: sessionMap.get(slot.period_no) ?? null,
      }));
  }, [timetableQuery.data, subjectsQuery.data, todaySessionsQuery.data, today]);

  const unreadAlert = useMemo(
    () => (notificationsQuery.data ?? []).find((n) => !n.read_at && n.type !== 'daily_reminder') ?? null,
    [notificationsQuery.data],
  );

  if (attendanceQuery.isLoading) {
    return (
      <div>
        <Skeleton className="mb-2 h-4 w-40" />
        <Skeleton className="mb-6 h-9 w-64" />
        <div className="space-y-4">
          <SkeletonCard lines={4} />
          <div className="grid gap-4 sm:grid-cols-2">
            <SkeletonCard lines={2} />
            <SkeletonCard lines={2} />
          </div>
          <SkeletonCard lines={3} />
        </div>
      </div>
    );
  }

  if (attendanceQuery.isError) {
    return (
      <div>
        <PageHeading title={`${greeting}, ${firstName}`} />
        <ErrorState message="Your attendance could not be loaded." onRetry={() => void attendanceQuery.refetch()} />
      </div>
    );
  }

  const att = attendanceQuery.data;
  const danger = thresholds.danger;
  const saferState: RiskState = summary.state;

  return (
    <div className="space-y-8">
      <PageHeading
        eyebrow={formatDate(today, 'long')}
        title={`${greeting}, ${firstName}`}
        subtitle={
          att && att.overall.total > 0
            ? 'Here is where your attendance stands right now.'
            : 'Your attendance will appear here as soon as your first class is marked.'
        }
      />

      {unreadAlert ? (
        <Link
          to="/notifications"
          className="flex items-start gap-3 rounded-2xl border border-line bg-surface px-4 py-3.5 transition-colors hover:border-accent"
        >
          <span className={cx('mt-0.5 inline-flex size-9 shrink-0 items-center justify-center rounded-xl', riskSoftClass(unreadAlert.type === 'attendance_danger' ? 'danger' : 'warning'))}>
            <BellRing aria-hidden className={cx('size-4.5', riskTextClass(unreadAlert.type === 'attendance_danger' ? 'danger' : 'warning'))} />
          </span>
          <span className="min-w-0 flex-1">
            <span className="block font-semibold text-ink">{unreadAlert.title}</span>
            <span className="mt-0.5 line-clamp-2 block text-sm text-muted">{unreadAlert.body}</span>
          </span>
          <ArrowRight aria-hidden className="mt-1 size-4 shrink-0 text-muted" />
        </Link>
      ) : null}

      {/* Fingerprint sign-in status (FingerprintJS quick login) */}
      {quickState !== 'checking' ? (
        <section aria-label="Fingerprint sign-in">
          <Card className="overflow-hidden">
            <div className="flex flex-col gap-4 p-5 sm:flex-row sm:items-center sm:gap-5 sm:p-6">
              <span
                className={cx(
                  'inline-flex size-12 shrink-0 items-center justify-center rounded-2xl',
                  quickState === 'on' ? 'bg-accent-soft text-accent' : 'bg-surface-2 text-muted',
                )}
              >
                <Fingerprint aria-hidden className="size-6" />
              </span>
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2">
                  <h2 className="font-display text-xl leading-tight font-semibold tracking-tight text-ink">
                    {quickState === 'on' ? 'Fingerprint sign-in is on' : 'Sign in faster next time'}
                  </h2>
                  {quickState === 'on' ? (
                    <Badge tone="accent" dot>
                      Ready
                    </Badge>
                  ) : null}
                </div>
                <p className="mt-1 text-sm leading-relaxed text-muted">
                  {quickState === 'on'
                    ? `Next time you sign in, just tap "Continue as ${profile?.reg_no}" on the sign-in screen. No password and no Google prompt - this browser's fingerprint is matched to a private device token.`
                    : `Turn on one-tap fingerprint sign-in for this browser. Next time you just tap "Continue as ${profile?.reg_no ?? ''}" - no password needed.`}
                </p>
              </div>
              {quickState === 'on' ? (
                <Link
                  to="/settings"
                  className="inline-flex min-h-9 shrink-0 items-center gap-1 self-start rounded-lg px-2 text-sm font-semibold text-accent hover:underline sm:self-center"
                >
                  Manage <ArrowRight aria-hidden className="size-4" />
                </Link>
              ) : (
                <Button
                  type="button"
                  icon={Fingerprint}
                  loading={quickBusy}
                  onClick={() => void handleEnableQuick()}
                  className="shrink-0 self-start sm:self-center"
                >
                  Turn on fingerprint sign-in
                </Button>
              )}
            </div>
            {quickError ? (
              <div className="px-5 pb-5 sm:px-6 sm:pb-6">
                <Notice tone="danger">{quickError}</Notice>
              </div>
            ) : null}
          </Card>
        </section>
      ) : null}

      {/* Hero: overall attendance */}
      <section aria-labelledby="overall-heading">
        <Card className="overflow-hidden">
          <div className="grid gap-6 p-5 sm:p-6 md:grid-cols-[minmax(0,1fr)_minmax(0,1.05fr)] md:items-center">
            <div>
              <p id="overall-heading" className="text-xs font-bold tracking-[0.12em] text-muted uppercase">
                Overall attendance
              </p>
              <div className="mt-2 flex flex-wrap items-end gap-x-4 gap-y-2">
                <span className={cx('tnum font-display text-6xl leading-none font-bold tracking-tight sm:text-7xl', riskTextClass(saferState))}>
                  {formatPercent(summary.percent)}
                </span>
                <div className="pb-1.5">
                  <RiskPill state={saferState} percent={summary.percent} />
                </div>
              </div>
              <ProgressBar state={saferState} percent={summary.percent} className="mt-5" />
              <p className="mt-3 text-[0.9375rem] text-ink-2">
                <span className="tnum font-semibold text-ink">{summary.attended}</span> attended out of{' '}
                <span className="tnum font-semibold text-ink">{summary.total}</span> held ·{' '}
                <span className="tnum font-semibold text-ink">{summary.missed}</span> missed
              </p>
              {att && !att.excused_counts_present ? (
                <p className="mt-1 text-sm text-muted">OD and medical leave do not count as present right now.</p>
              ) : (
                <p className="mt-1 text-sm text-muted">OD and medical leave count as present.</p>
              )}
            </div>

            <div className={cx('rounded-2xl p-5', riskSoftClass(saferState))}>
              <div className="flex items-center gap-2">
                {saferState === 'safe' ? (
                  <TrendingUp aria-hidden className={cx('size-5', riskTextClass(saferState))} />
                ) : saferState === 'neutral' ? (
                  <Clock aria-hidden className={cx('size-5', riskTextClass(saferState))} />
                ) : (
                  <CalendarDays aria-hidden className={cx('size-5', riskTextClass(saferState))} />
                )}
                <p className={cx('text-sm font-bold tracking-wide uppercase', riskTextClass(saferState))}>
                  {saferState === 'safe' ? 'You have room to breathe' : saferState === 'neutral' ? 'Not enough data yet' : 'Time to buckle down'}
                </p>
              </div>
              <p className={cx('tnum mt-2 font-display text-4xl leading-none font-bold', riskTextClass(saferState))}>
                {saferState === 'safe'
                  ? summary.canSkip
                  : saferState === 'neutral'
                    ? '—'
                    : saferState === 'warning'
                      ? summary.toSafe
                      : summary.mustAttend}
              </p>
              <p className="mt-2 text-[0.9375rem] leading-snug text-ink-2">
                {saferState === 'safe'
                  ? `${summary.canSkip === 1 ? 'class' : 'classes'} you can still skip and stay at or above ${danger}%.`
                  : saferState === 'neutral'
                    ? 'Once a class is held and marked, you will see how many you can skip or must attend.'
                    : saferState === 'warning'
                      ? `${summary.toSafe === 1 ? 'class' : 'classes'} to attend next to reach the safe band (${thresholds.warning}%).`
                      : `${summary.mustAttend === 1 ? 'class' : 'classes'} you must attend next to climb back to ${danger}% or above.`}
              </p>
              {saferState !== 'neutral' ? (
                <p className="mt-3 border-t border-current/15 pt-3 text-sm font-medium text-ink-2">
                  {statusHeadline(summary, danger, thresholds.warning)}.
                </p>
              ) : null}
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-x-5 gap-y-1.5 border-t border-line bg-bg-tint/50 px-5 py-3 text-xs text-muted sm:px-6">
            <span className="inline-flex items-center gap-1.5">
              <span aria-hidden className="size-2 rounded-full bg-safe" /> Safe: {thresholds.warning}% and above
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span aria-hidden className="size-2 rounded-full bg-warning" /> Warning: {danger}% to just below {thresholds.warning}%
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span aria-hidden className="size-2 rounded-full bg-danger" /> At risk: below {danger}%
            </span>
          </div>
        </Card>
      </section>

      {/* Today */}
      <section aria-labelledby="today-heading">
        <SectionTitle
          title="Today's classes"
          subtitle={holiday ? holiday.title : formatDate(today, 'weekday')}
          action={
            <Link to="/timetable" className="inline-flex min-h-9 items-center gap-1 rounded-lg px-2 text-sm font-semibold text-accent hover:underline">
              Full timetable <ArrowRight aria-hidden className="size-4" />
            </Link>
          }
        />
        <Card>
          {holiday ? (
            <EmptyState icon={Coffee} title={`Holiday — ${holiday.title}`} description="No classes today. Enjoy the break." />
          ) : todaySlots.length === 0 ? (
            <EmptyState icon={Coffee} title="No classes scheduled today" description="Check the timetable for the rest of the week." />
          ) : (
            <ul className="divide-y divide-line">
              {todaySlots.map(({ slot, subject, session }) => {
                const cancelled = session?.status === 'cancelled' || session?.status === 'holiday';
                const held = session?.status === 'held';
                return (
                  <li key={slot.id} className="flex items-center gap-3.5 px-4 py-3.5 sm:px-5">
                    <div className="flex w-14 shrink-0 flex-col items-center rounded-xl bg-surface-2 py-1.5">
                      <span className="text-[0.6875rem] font-bold tracking-wide text-muted uppercase">Period</span>
                      <span className="tnum font-display text-lg leading-none font-bold text-ink">{slot.period_no}</span>
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                        <p className={cx('font-semibold text-ink', cancelled && 'text-muted line-through')}>
                          {subject ? subject.name : 'Class'}
                        </p>
                        {subject ? <Badge tone="outline">{subject.code}</Badge> : null}
                      </div>
                      <p className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-sm text-muted">
                        <span className="inline-flex items-center gap-1">
                          <Clock aria-hidden className="size-3.5" /> {formatTimeRange(slot.start_time, slot.end_time)}
                        </span>
                        {slot.room ? (
                          <span className="inline-flex items-center gap-1">
                            <MapPin aria-hidden className="size-3.5" /> {slot.room}
                          </span>
                        ) : null}
                      </p>
                    </div>
                    {held ? (
                      <Badge tone="neutral">Held</Badge>
                    ) : cancelled ? (
                      <Badge tone="warning">Cancelled</Badge>
                    ) : (
                      <Badge tone="accent" dot>
                        Upcoming
                      </Badge>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
        </Card>
      </section>

      {/* Subjects */}
      <section aria-labelledby="subjects-heading">
        <SectionTitle
          title="By subject"
          subtitle="Where every subject stands this term"
          action={
            <Link to="/attendance" className="inline-flex min-h-9 items-center gap-1 rounded-lg px-2 text-sm font-semibold text-accent hover:underline">
              View history <ArrowRight aria-hidden className="size-4" />
            </Link>
          }
        />
        {att && att.subjects.length === 0 ? (
          <Card>
            <EmptyState icon={BookOpen} title="No subjects yet" description="Your section's subjects will appear here once they are set up." />
          </Card>
        ) : (
          <ul className="grid gap-3.5 sm:grid-cols-2">
            {(att?.subjects ?? []).map((subject) => {
              const percent = attendancePercentRounded(subject.attended, subject.total);
              const state = riskState(subject.attended, subject.total, thresholds);
              const sub = summarise(subject.attended, subject.total, thresholds);
              return (
                <Card as="li" key={subject.subject_id} className="flex flex-col p-4 sm:p-5">
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <Badge tone="outline">{subject.code}</Badge>
                        {!subject.is_current ? <Badge tone="neutral">Previous section</Badge> : null}
                      </div>
                      <h3 className="mt-2 text-[1.05rem] leading-snug font-semibold">{subject.name}</h3>
                    </div>
                    {state === 'neutral' ? (
                      <Badge tone="neutral">No classes yet</Badge>
                    ) : (
                      <span className={cx('tnum shrink-0 font-display text-2xl leading-none font-bold', riskTextClass(state))}>
                        {formatPercent(percent)}
                      </span>
                    )}
                  </div>
                  <ProgressBar state={state} percent={percent} className="mt-4" />
                  <div className="mt-3 flex flex-wrap items-center justify-between gap-2 text-sm">
                    <span className="tnum text-muted">
                      {subject.attended}/{subject.total} attended · {subject.missed} missed
                    </span>
                    {state !== 'neutral' ? (
                      <span className={cx('tnum text-xs font-semibold', riskTextClass(state))}>
                        {state === 'safe'
                          ? `Can skip ${sub.canSkip}`
                          : state === 'warning'
                            ? `Attend ${sub.toSafe} to reach ${thresholds.warning}%`
                            : `Attend ${sub.mustAttend} to reach ${danger}%`}
                      </span>
                    ) : null}
                  </div>
                </Card>
              );
            })}
          </ul>
        )}
        {att && att.overall.total > 0 ? (
          <p className="mt-3 flex items-start gap-2 text-sm text-muted">
            <CheckCircle2 aria-hidden className="mt-0.5 size-4 shrink-0 text-accent" />
            Only held classes are counted. Cancelled classes and holidays never affect your percentage.
          </p>
        ) : null}
      </section>
    </div>
  );
}
