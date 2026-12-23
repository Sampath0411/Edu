import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, BellRing, BookOpen, CheckCircle2, Coffee, Fingerprint, MapPin, Clock } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { roleLabel } from '../../components/layout';
import { useToast } from '../../components/overlays';
import { Button, Card, EmptyState, ErrorState, Notice, Skeleton, SkeletonCard, cx, riskSoftClass, riskTextClass } from '../../components/ui';
import CountUp from '../../components/reactbits/CountUp';
import SpotlightCard from '../../components/reactbits/SpotlightCard';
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

const riskLabel: Record<RiskState, string> = {
  safe: 'Safe',
  warning: 'Warning',
  danger: 'At risk',
  neutral: 'No data',
};

function AttendanceRing({ percent, state }: { percent: number | null; state: RiskState }) {
  const value = percent === null ? 0 : Math.max(0, Math.min(100, percent));
  const radius = 50;
  const circumference = 2 * Math.PI * radius;
  const strokeClass =
    state === 'safe' ? 'stroke-safe' : state === 'warning' ? 'stroke-warning' : state === 'danger' ? 'stroke-danger' : 'stroke-neutral';
  return (
    <div className="relative flex size-[104px] shrink-0 items-center justify-center" role="img" aria-label={`Overall attendance ${formatPercent(percent)}`}>
      <svg className="size-[104px] -rotate-90" viewBox="0 0 120 120" fill="none" aria-hidden>
        <circle cx="60" cy="60" r={radius} strokeWidth="10" className="stroke-surface-2" />
        <circle
          cx="60"
          cy="60"
          r={radius}
          strokeWidth="10"
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={circumference * (1 - value / 100)}
          className={cx('transition-[stroke-dashoffset] duration-500', strokeClass)}
        />
      </svg>
      <span className="tnum absolute font-display text-2xl leading-[30px] font-bold text-ink">
        {percent === null ? formatPercent(null) : <CountUp to={value} suffix="%" decimals={Number.isInteger(value) ? 0 : 1} duration={1} />}
      </span>
    </div>
  );
}

function StatusBadge({ state, label }: { state: RiskState; label?: string }) {
  return (
    <span className={cx('inline-flex shrink-0 items-center rounded-md px-2 py-1 text-xs leading-4 font-semibold', riskSoftClass(state), riskTextClass(state))}>
      {label ?? riskLabel[state]}
    </span>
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
  const [storedQuickRegNo, setStoredQuickRegNo] = useState<string | null>(() => readStoredQuickLogin()?.regNo ?? null);
  const [quickBusy, setQuickBusy] = useState(false);
  const [quickError, setQuickError] = useState<string | null>(null);
  const quickOn = Boolean(quickRegNo && storedQuickRegNo === quickRegNo);

  useEffect(() => {
    if (!quickRegNo) return;
    const sync = () => setStoredQuickRegNo(readStoredQuickLogin()?.regNo ?? null);
    // Enrollment can finish just after this screen mounts; re-check once, then on focus.
    const timer = window.setTimeout(sync, 1500);
    window.addEventListener('focus', sync);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener('focus', sync);
    };
  }, [quickRegNo]);

  async function handleEnableQuick() {
    if (!profile) return;
    setQuickError(null);
    setQuickBusy(true);
    try {
      const ok = await enrollQuickLogin(profile);
      if (!ok) throw new Error('Could not turn on fingerprint sign-in on this browser. Please try again.');
      setStoredQuickRegNo(readStoredQuickLogin()?.regNo ?? profile.reg_no);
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

  const todayQueriesError =
    timetableQuery.isError || subjectsQuery.isError || holidaysQuery.isError || todaySessionsQuery.isError;
  const todayQueriesLoading =
    timetableQuery.isLoading || subjectsQuery.isLoading || holidaysQuery.isLoading || todaySessionsQuery.isLoading;

  function retryTodayQueries() {
    if (timetableQuery.isError) void timetableQuery.refetch();
    if (subjectsQuery.isError) void subjectsQuery.refetch();
    if (holidaysQuery.isError) void holidaysQuery.refetch();
    if (todaySessionsQuery.isError) void todaySessionsQuery.refetch();
  }

  const header = (
    <header className="flex items-start justify-between gap-3">
      <div className="min-w-0">
        <p className="text-xs leading-4 font-semibold text-muted">
          <span className="font-mono">{profile?.reg_no ?? ''}</span> · {roleLabel(profile?.role)}
        </p>
        <h1 className="mt-0.5 truncate text-2xl leading-[30px] font-bold tracking-[-0.25px]">{profile?.full_name ?? `${greeting}, ${firstName}`}</h1>
      </div>
      <span className="mt-0.5 shrink-0 font-mono text-xs text-muted">{formatDate(today, 'short')}</span>
    </header>
  );

  if (attendanceQuery.isLoading) {
    return (
      <div className="space-y-6">
        {header}
        <SkeletonCard lines={4} />
        <Skeleton className="h-16 w-full" />
        <SkeletonCard lines={3} />
      </div>
    );
  }

  if (attendanceQuery.isError) {
    return (
      <div className="space-y-6">
        {header}
        <ErrorState message="Your attendance could not be loaded." onRetry={() => void attendanceQuery.refetch()} />
      </div>
    );
  }

  const att = attendanceQuery.data;
  const danger = thresholds.danger;
  const saferState: RiskState = summary.state;

  const consequence =
    saferState === 'safe'
      ? `You can miss ${summary.canSkip} ${summary.canSkip === 1 ? 'class' : 'classes'} and stay at ${danger}% or above.`
      : saferState === 'neutral'
        ? 'Your first marked class will show what you can skip or need to attend.'
        : saferState === 'warning'
          ? `Attend the next ${summary.toSafe} ${summary.toSafe === 1 ? 'class' : 'classes'} to reach the safe band (${thresholds.warning}%).`
          : `Attend the next ${summary.mustAttend} ${summary.mustAttend === 1 ? 'class' : 'classes'} to climb back to ${danger}% or above.`;

  return (
    <div className="space-y-6">
      {header}

      {/* Primary attendance summary */}
      <section aria-labelledby="overall-heading">
        <SpotlightCard className="flex flex-col gap-3 p-4" spotlightSize={300} intensity={0.16}>
          <div className="flex items-center gap-4">
            <AttendanceRing percent={summary.percent} state={saferState} />
            <div className="min-w-0 flex-1">
              <div className="flex items-center justify-between gap-2">
                <p id="overall-heading" className="text-xs leading-4 font-semibold text-muted">Overall attendance</p>
                <StatusBadge state={saferState} />
              </div>
              <p className="tnum mt-1.5 text-lg leading-6 font-semibold text-ink">
                <CountUp to={summary.attended} duration={1} /> / <CountUp to={summary.total} duration={1} /> classes
              </p>
              <p className="tnum mt-0.5 text-xs leading-4 font-medium text-muted">{danger}% required · {summary.missed} missed</p>
            </div>
          </div>
          <p className="rounded-xl bg-bg-tint px-3 py-2 text-sm leading-5 text-ink-2">{consequence}</p>
          {att && !att.excused_counts_present ? (
            <p className="text-xs text-muted">OD and medical leave do not count as present right now.</p>
          ) : null}
        </SpotlightCard>
      </section>

      {notificationsQuery.isError ? (
        <Notice tone="warning" className="flex flex-wrap items-center justify-between gap-2">
          <span>Alerts could not be loaded right now.</span>
          <Button variant="secondary" size="sm" onClick={() => void notificationsQuery.refetch()}>
            Try again
          </Button>
        </Notice>
      ) : unreadAlert ? (
        <Link
          to="/notifications"
          className="flex items-start gap-3 rounded-2xl border border-line bg-surface px-4 py-3 transition-colors hover:border-accent"
        >
          <span className={cx('mt-0.5 inline-flex size-8 shrink-0 items-center justify-center rounded-full', riskSoftClass(unreadAlert.type === 'attendance_danger' ? 'danger' : 'warning'))}>
            <BellRing aria-hidden className={cx('size-4', riskTextClass(unreadAlert.type === 'attendance_danger' ? 'danger' : 'warning'))} />
          </span>
          <span className="min-w-0 flex-1">
            <span className="block text-sm font-semibold text-ink">{unreadAlert.title}</span>
            <span className="mt-0.5 line-clamp-2 block text-sm text-muted">{unreadAlert.body}</span>
          </span>
          <ArrowRight aria-hidden className="mt-1 size-4 shrink-0 text-muted" />
        </Link>
      ) : null}

      {/* Fingerprint sign-in prompt: only shown when quick sign-in is not set up yet. */}
      {quickRegNo && !quickOn ? (
        <section aria-label="Fingerprint sign-in" className="rounded-2xl border border-line bg-surface px-4 py-3">
          <div className="flex items-center justify-between gap-3">
            <div className="flex min-w-0 items-center gap-3">
              <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-full bg-accent-soft text-accent">
                <Fingerprint aria-hidden className="size-5" />
              </span>
              <div className="min-w-0">
                <h2 className="font-display text-base leading-[22px] font-semibold">Enable fingerprint</h2>
                <p className="text-sm leading-5 text-muted">Skip password on next sign-in</p>
              </div>
            </div>
            <Button type="button" size="sm" loading={quickBusy} onClick={() => void handleEnableQuick()} className="min-h-10 shrink-0 px-3">
              Set up
            </Button>
          </div>
          {quickError ? (
            <div className="mt-3">
              <Notice tone="danger">{quickError}</Notice>
            </div>
          ) : null}
        </section>
      ) : null}

      {/* Today */}
      <section aria-labelledby="today-heading" className="flex flex-col gap-3">
        <div className="flex items-baseline justify-between gap-3">
          <div className="min-w-0">
            <h2 id="today-heading" className="text-xl leading-[26px] font-semibold">Today&apos;s classes</h2>
            <p className="mt-0.5 text-xs text-muted">{holiday ? holiday.title : formatDate(today, 'weekday')}</p>
          </div>
          <Link to="/timetable" className="inline-flex min-h-9 shrink-0 items-center gap-1 rounded-lg px-1 text-sm font-semibold text-accent hover:underline">
            Timetable <ArrowRight aria-hidden className="size-4" />
          </Link>
        </div>
        <Card className="overflow-hidden">
          {todayQueriesError ? (
            <ErrorState
              className="rounded-none border-0 shadow-none"
              message="Today’s classes could not be loaded."
              onRetry={retryTodayQueries}
            />
          ) : todayQueriesLoading ? (
            <div className="space-y-3 p-4" aria-hidden>
              <Skeleton className="h-4 w-40" />
              <Skeleton className="h-4 w-56" />
            </div>
          ) : holiday ? (
            <EmptyState icon={Coffee} title={`Holiday — ${holiday.title}`} description="No classes today. Enjoy the break." />
          ) : todaySlots.length === 0 ? (
            <EmptyState icon={Coffee} title="No classes scheduled today" description="Check the timetable for the rest of the week." />
          ) : (
            <ul className="divide-y divide-line">
              {todaySlots.map(({ slot, subject, session }) => {
                const cancelled = session?.status === 'cancelled' || session?.status === 'holiday';
                const held = session?.status === 'held';
                return (
                  <li key={slot.id} className={cx('flex items-center justify-between gap-3 px-4 py-3', !held && !cancelled && 'bg-bg-tint')}>
                    <div className="min-w-0">
                      <p className={cx('text-base leading-[22px] font-semibold text-ink', cancelled && 'text-muted line-through')}>
                        {subject ? subject.name : 'Class'}
                      </p>
                      <p className="tnum mt-0.5 flex flex-wrap items-center gap-x-2 text-sm leading-5 text-muted">
                        <span>Period {slot.period_no}</span>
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
                      <span className="inline-flex shrink-0 items-center gap-1 rounded-md bg-safe-soft px-2 py-1 text-xs leading-4 font-semibold text-safe">
                        <CheckCircle2 aria-hidden className="size-3.5" /> Held
                      </span>
                    ) : cancelled ? (
                      <span className="inline-flex shrink-0 items-center rounded-md bg-surface-2 px-2 py-1 text-xs leading-4 font-semibold text-muted">
                        Cancelled
                      </span>
                    ) : (
                      <span className="inline-flex shrink-0 items-center rounded-md bg-accent-soft px-2 py-1 text-xs leading-4 font-semibold text-accent">
                        Upcoming
                      </span>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
        </Card>
      </section>

      {/* Subjects */}
      <section aria-labelledby="subjects-heading" className="flex flex-col gap-3">
        <div className="flex items-baseline justify-between gap-3">
          <div className="min-w-0">
            <h2 id="subjects-heading" className="text-xl leading-[26px] font-semibold">Subject snapshot</h2>
            <p className="mt-0.5 text-xs text-muted">Where every subject stands this term</p>
          </div>
          <Link to="/attendance" className="inline-flex min-h-9 shrink-0 items-center gap-1 rounded-lg px-1 text-sm font-semibold text-accent hover:underline">
            View all <ArrowRight aria-hidden className="size-4" />
          </Link>
        </div>
        {att && att.subjects.length === 0 ? (
          <Card>
            <EmptyState icon={BookOpen} title="No subjects yet" description="Your section's subjects will appear here once they are set up." />
          </Card>
        ) : (
          <Card className="overflow-hidden">
            <ul className="divide-y divide-line">
              {(att?.subjects ?? []).map((subject) => {
                const percent = attendancePercentRounded(subject.attended, subject.total);
                const state = riskState(subject.attended, subject.total, thresholds);
                const sub = summarise(subject.attended, subject.total, thresholds);
                return (
                  <li key={subject.subject_id} className="flex items-center justify-between gap-3 px-4 py-3">
                    <div className="min-w-0">
                      <p className="text-base leading-[22px] font-semibold text-ink">
                        {subject.name}
                        {!subject.is_current ? <span className="ml-2 text-xs font-medium text-muted">Previous section</span> : null}
                      </p>
                      <p className="tnum mt-0.5 text-sm leading-5 text-muted">
                        {subject.attended} / {subject.total} classes ·{' '}
                        {state === 'safe'
                          ? `Can skip ${sub.canSkip}`
                          : state === 'warning'
                            ? `Attend next ${sub.toSafe} for ${thresholds.warning}%`
                            : state === 'danger'
                              ? `Attend next ${sub.mustAttend} for ${danger}%`
                              : 'No held classes yet'}
                      </p>
                    </div>
                    <div className="flex shrink-0 items-center gap-2">
                      {state !== 'neutral' ? (
                        <span className={cx('tnum font-display text-base font-semibold', riskTextClass(state))}>{formatPercent(percent)}</span>
                      ) : null}
                      <StatusBadge state={state} />
                    </div>
                  </li>
                );
              })}
            </ul>
          </Card>
        )}
        {att && att.overall.total > 0 ? (
          <p className="flex items-start gap-2 px-1 text-sm text-muted">
            <CheckCircle2 aria-hidden className="mt-0.5 size-4 shrink-0 text-accent" />
            {statusHeadline(summary, danger, thresholds.warning)}.
          </p>
        ) : null}
      </section>
    </div>
  );
}
