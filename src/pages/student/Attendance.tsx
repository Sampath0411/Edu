import { useMemo, useState } from 'react';
import { useLocation, useSearchParams } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  BookOpen,
  CalendarClock,
  CalendarDays,
  Clock,
  List,
  History,
  MapPin,
  MessageSquareWarning,
  ShieldQuestion,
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
  Notice,
  RiskPill,
  SectionTitle,
  SegmentedControl,
  SkeletonCard,
  Textarea,
  cx,
  riskTextClass,
} from '../../components/ui';
import { Modal, useToast } from '../../components/overlays';
import {
  queryKeys,
  useHolidays,
  useMyAttendance,
  useMyCalendar,
  useMyDisputes,
  useMyHistory,
  useSectionSubjects,
  useTimetable,
  type HistorySession,
} from '../../hooks/queries';
import { MonthCalendar, monthBounds, type CalendarSessionItem } from '../../components/Calendar';
import { submitDispute, errorMessage } from '../../lib/api';
import {
  attendancePercentRounded,
  formatPercent,
  riskState,
  statusLabel,
  summarise,
  type AttendanceStatus,
} from '../../lib/attendance';
import { formatDate, formatTimeRange, formatTimestamp, todayIn } from '../../lib/dates';

function StatusPill({ status, mutedText }: { status: AttendanceStatus; mutedText?: string }) {
  return (
    <span
      className={cx(
        'inline-flex shrink-0 items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-bold',
        status === 'present' && 'bg-safe-soft text-safe',
        status === 'absent' && 'bg-danger-soft text-danger',
        (status === 'od' || status === 'medical') && 'bg-accent-soft text-accent',
      )}
    >
      <span aria-hidden className="size-1.5 rounded-full bg-current" />
      {statusLabel(status).toLowerCase()}
      {mutedText ? <span className="font-medium opacity-80">· {mutedText}</span> : null}
    </span>
  );
}

function effectiveStatus(session: HistorySession): AttendanceStatus | null {
  if (session.status !== 'held') return null;
  const record = session.attendance_records?.[0];
  return record?.status ?? 'absent';
}

export default function StudentAttendancePage() {
  const { profile, settings } = useAuth();
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const isRep = profile?.role === 'cr' || profile?.role === 'lr';
  const attendanceQuery = useMyAttendance();
  const historyQuery = useMyHistory(profile?.id);
  const disputesQuery = useMyDisputes(true, profile?.id);
  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const initialCalendar = location.pathname === '/calendar' || searchParams.get('view') === 'calendar';
  const [mode, setMode] = useState<'list' | 'calendar'>(initialCalendar ? 'calendar' : 'list');
  const today = todayIn(settings.timezone);
  const [calendarMonth, setCalendarMonth] = useState(() => today.slice(0, 7));
  const calendarBounds = useMemo(() => monthBounds(calendarMonth), [calendarMonth]);
  const calendarQuery = useMyCalendar(calendarBounds.from, calendarBounds.to);
  const holidaysQuery = useHolidays();
  const timetableQuery = useTimetable(profile?.section_id ?? null);
  const subjectsQuery = useSectionSubjects(profile?.section_id ?? null, false);
  const [visibleCount, setVisibleCount] = useState(40);
  const [disputeTarget, setDisputeTarget] = useState<{ recordId: string; label: string } | null>(null);
  const [disputeMessage, setDisputeMessage] = useState('');
  const [disputeError, setDisputeError] = useState<string | null>(null);

  const thresholds = {
    danger: attendanceQuery.data?.threshold ?? settings.attendance_threshold,
    warning: attendanceQuery.data?.warning_threshold ?? settings.warning_threshold,
  };

  const latestDisputeByRecord = useMemo(() => {
    const map = new Map<string, { status: 'pending' | 'approved' | 'rejected'; createdAt: number }>();
    for (const d of disputesQuery.data ?? []) {
      const current = map.get(d.record_id);
      const createdAt = Date.parse(d.created_at);
      if (!current || createdAt >= current.createdAt) {
        map.set(d.record_id, { status: d.status, createdAt });
      }
    }
    return new Map([...map.entries()].map(([recordId, value]) => [recordId, value.status]));
  }, [disputesQuery.data]);

  const disputeMutation = useMutation({
    mutationFn: ({ recordId, message }: { recordId: string; message: string }) => submitDispute(recordId, message),
    onSuccess: async () => {
      toast('Dispute sent to your CR/LR.', 'success');
      setDisputeTarget(null);
      setDisputeMessage('');
      setDisputeError(null);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.disputes('mine') }),
        queryClient.invalidateQueries({ queryKey: queryKeys.notifications }),
      ]);
    },
    onError: (error) => setDisputeError(errorMessage(error, 'Could not send the dispute.')),
  });

  function openDispute(session: HistorySession, recordId: string, subjectName: string) {
    setDisputeError(null);
    setDisputeMessage('');
    setDisputeTarget({ recordId, label: `${subjectName} · ${formatDate(session.date, 'short')}, period ${session.period_no}` });
  }

  const visibleHistoryByDate = useMemo(() => {
    const groups = new Map<string, HistorySession[]>();
    for (const session of (historyQuery.data ?? []).slice(0, visibleCount)) {
      const list = groups.get(session.date) ?? [];
      list.push(session);
      groups.set(session.date, list);
    }
    return [...groups.entries()];
  }, [historyQuery.data, visibleCount]);

  const subjectName = (session: HistorySession) => session.subjects?.name ?? 'Class';

  const loading = attendanceQuery.isLoading || historyQuery.isLoading;

  return (
    <div className="space-y-6">
      <PageHeading
        eyebrow="Your record"
        title={isRep ? 'My attendance' : 'Attendance'}
        subtitle={
          isRep
            ? 'Your own attendance as a student in this section, newest first. You can dispute an absence just like any other student.'
            : 'Every class that was held, newest first. If an absence looks wrong, you can dispute it with your CR or LR.'
        }
      />

      <div className="mb-4">
        <SegmentedControl
          label="Attendance view"
          value={mode}
          onChange={(next) => {
            setMode(next);
            setSearchParams(next === 'calendar' ? { view: 'calendar' } : {}, { replace: true });
          }}
          options={[
            { value: 'list', label: 'List', icon: List },
            { value: 'calendar', label: 'Calendar', icon: CalendarDays },
          ]}
        />
      </div>

      {mode === 'calendar' ? (
        <MonthCalendar
          month={calendarMonth}
          onMonthChange={setCalendarMonth}
          today={today}
          sessions={(calendarQuery.data ?? []) as CalendarSessionItem[]}
          timetable={timetableQuery.data ?? []}
          subjects={subjectsQuery.data ?? []}
          holidays={(holidaysQuery.data ?? []).filter((h) => h.section_id === null || h.section_id === profile?.section_id)}
          loading={calendarQuery.isLoading}
        />
      ) : loading ? (
        <div className="space-y-4">
          <SkeletonCard lines={2} />
          <SkeletonCard lines={4} />
        </div>
      ) : attendanceQuery.isError ? (
        <ErrorState message="Your attendance could not be loaded." onRetry={() => void attendanceQuery.refetch()} />
      ) : (
        <>
          {/* Summary */}
          {attendanceQuery.data ? (
            <Card className="grid gap-0 overflow-hidden sm:grid-cols-3">
              {[
                { label: 'Attended', value: attendanceQuery.data.overall.attended, tone: 'text-safe' },
                { label: 'Missed', value: attendanceQuery.data.overall.missed, tone: 'text-danger' },
                { label: 'Classes held', value: attendanceQuery.data.overall.total, tone: 'text-ink' },
              ].map((item, index) => (
                <div key={item.label} className={cx('px-4 py-3', index > 0 && 'border-t border-line sm:border-t-0 sm:border-l')}>
                  <p className="text-xs leading-4 font-semibold text-muted">{item.label}</p>
                  <p className={cx('tnum mt-0.5 font-display text-2xl leading-[30px] font-bold', item.tone)}>{item.value}</p>
                </div>
              ))}
            </Card>
          ) : null}

          {/* Subjects */}
          <section>
            <SectionTitle title="Subjects" subtitle="Including subjects from a previous section, if you moved." />
            {(attendanceQuery.data?.subjects.length ?? 0) === 0 ? (
              <Card>
                <EmptyState icon={BookOpen} title="No subjects yet" description="Your section's subjects will show up here." />
              </Card>
            ) : (
              <Card className="overflow-hidden">
                <ul className="divide-y divide-line">
                  {(attendanceQuery.data?.subjects ?? []).map((subject) => {
                    const percent = attendancePercentRounded(subject.attended, subject.total);
                    const state = riskState(subject.attended, subject.total, thresholds);
                    const info = summarise(subject.attended, subject.total, thresholds);
                    return (
                      <li key={subject.subject_id} className="flex flex-col gap-1.5 px-4 py-3">
                        <div className="flex items-start justify-between gap-3">
                          <div className="min-w-0">
                            <h3 className="text-base leading-[22px] font-semibold text-ink">
                              {subject.name}
                              {!subject.is_current ? <span className="ml-2 text-xs font-medium text-muted">Previous section</span> : null}
                            </h3>
                            <p className="tnum mt-0.5 text-sm leading-5 text-muted">
                              <span className="font-mono">{subject.code}</span> · {subject.attended} attended · {subject.missed} missed · {subject.total} held
                            </p>
                          </div>
                          <div className="flex shrink-0 items-center gap-2">
                            <span className={cx('tnum font-display text-base font-semibold', riskTextClass(state))}>{formatPercent(percent)}</span>
                            <RiskPill state={state} percent={percent} showLabel={false} size="sm" />
                          </div>
                        </div>
                        {state !== 'neutral' ? (
                          <p className={cx('text-sm font-medium', riskTextClass(state))}>
                            {state === 'safe'
                              ? info.canSkip > 0
                                ? `You can skip ${info.canSkip} more ${info.canSkip === 1 ? 'class' : 'classes'} in this subject.`
                                : `Don't skip the next class in this subject.`
                              : state === 'warning'
                                ? `Attend the next ${info.toSafe} ${info.toSafe === 1 ? 'class' : 'classes'} in this subject to reach the safe band (${thresholds.warning}%).`
                                : `Attend the next ${info.mustAttend} ${info.mustAttend === 1 ? 'class' : 'classes'} to reach ${thresholds.danger}%.`}
                          </p>
                        ) : (
                          <p className="text-sm text-muted">No held classes yet for this subject.</p>
                        )}
                      </li>
                    );
                  })}
                </ul>
              </Card>
            )}
          </section>

          {/* Disputes */}
          <section>
            <SectionTitle title="Your disputes" subtitle="Absences you asked your CR or LR to review." />
            {disputesQuery.isLoading ? (
              <SkeletonCard lines={2} />
            ) : (disputesQuery.data ?? []).length === 0 ? (
              <Card>
                <EmptyState
                  icon={ShieldQuestion}
                  title="No disputes yet"
                  description="If you were present but marked absent, open the class below and tap Dispute."
                />
              </Card>
            ) : (
              <Card className="overflow-hidden">
                <ul className="divide-y divide-line">
                  {(disputesQuery.data ?? []).map((dispute) => {
                    const session = dispute.attendance_records?.class_sessions;
                    const subject = session?.subjects?.name ?? 'Class';
                    return (
                      <li key={dispute.id} className="px-4 py-3">
                        <div className="flex flex-wrap items-start justify-between gap-2">
                          <div className="min-w-0">
                            <p className="text-base leading-[22px] font-semibold text-ink">
                              {subject}
                              {session ? (
                                <span className="text-sm font-normal text-muted">
                                  {' '}
                                  · {formatDate(session.date, 'medium')}, period {session.period_no}
                                </span>
                              ) : null}
                            </p>
                            <p className="mt-0.5 text-xs text-muted">Sent {formatTimestamp(dispute.created_at, settings.timezone)}</p>
                          </div>
                          {dispute.status === 'pending' ? (
                            <Badge tone="warning" dot>
                              Waiting for review
                            </Badge>
                          ) : dispute.status === 'approved' ? (
                            <Badge tone="safe" dot>
                              Approved
                            </Badge>
                          ) : (
                            <Badge tone="danger" dot>
                              Not approved
                            </Badge>
                          )}
                        </div>
                        <p className="mt-2 rounded-xl bg-bg-tint px-3 py-2 text-sm text-ink-2">“{dispute.message}”</p>
                        {dispute.resolved_at ? (
                          <p className="mt-1.5 text-xs text-muted">Reviewed {formatTimestamp(dispute.resolved_at, settings.timezone)}</p>
                        ) : null}
                      </li>
                    );
                  })}
                </ul>
              </Card>
            )}
          </section>

          {/* History */}
          <section>
            <SectionTitle title="Class history" subtitle="Tap an absent class to dispute it." />
            {historyQuery.isError ? (
              <ErrorState message="Your class history could not be loaded." onRetry={() => void historyQuery.refetch()} />
            ) : (historyQuery.data ?? []).length === 0 ? (
              <Card>
                <EmptyState icon={History} title="No classes yet" description="Classes appear here as soon as they are marked." />
              </Card>
            ) : (
              <div className="space-y-5">
                {visibleHistoryByDate.map(([date, sessions]) => (
                  <div key={date}>
                    <h3 className="mb-2 px-1 text-sm font-semibold text-muted">{formatDate(date, 'weekday')}</h3>
                    <Card>
                      <ul className="divide-y divide-line">
                        {sessions.map((session) => {
                          const status = effectiveStatus(session);
                          const record = session.attendance_records?.[0] ?? null;
                          const cancelled = session.status !== 'held';
                          const disputeStatus = record ? latestDisputeByRecord.get(record.id) : undefined;
                          const canDispute =
                            status === 'absent' &&
                            session.status === 'held' &&
                            record &&
                            (!disputeStatus || disputeStatus === 'rejected');
                          return (
                            <li key={session.id} className="flex flex-wrap items-center gap-x-3 gap-y-2 px-4 py-3 sm:px-5">
                              <div className="w-8 shrink-0 text-center">
                                <span className="tnum font-display text-base font-bold text-muted">P{session.period_no}</span>
                              </div>
                              <div className="min-w-0 flex-1">
                                <p className={cx('font-semibold', cancelled ? 'text-muted' : 'text-ink')}>
                                  {subjectName(session)}
                                  {session.subjects ? <span className="ml-2 text-xs font-semibold text-muted">{session.subjects.code}</span> : null}
                                </p>
                                <p className="mt-0.5 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-sm text-muted">
                                  {session.start_time && session.end_time ? (
                                    <span className="inline-flex items-center gap-1">
                                      <Clock aria-hidden className="size-3.5" /> {formatTimeRange(session.start_time, session.end_time)}
                                    </span>
                                  ) : null}
                                  {session.room ? (
                                    <span className="inline-flex items-center gap-1">
                                      <MapPin aria-hidden className="size-3.5" /> {session.room}
                                    </span>
                                  ) : null}
                                </p>
                              </div>
                              <div className="flex shrink-0 flex-wrap items-center gap-2">
                                {cancelled ? (
                                  <Badge tone="neutral">{session.status === 'holiday' ? 'Holiday' : 'Cancelled'}</Badge>
                                ) : status ? (
                                  <>
                                    <StatusPill status={status} mutedText={!record ? 'not marked' : undefined} />
                                    {disputeStatus ? (
                                      <Badge
                                        tone={
                                          disputeStatus === 'pending'
                                            ? 'warning'
                                            : disputeStatus === 'approved'
                                              ? 'safe'
                                              : 'danger'
                                        }
                                      >
                                        {disputeStatus === 'pending'
                                          ? 'Dispute pending'
                                          : disputeStatus === 'approved'
                                            ? 'Dispute approved'
                                            : 'Dispute rejected'}
                                      </Badge>
                                    ) : null}
                                    {canDispute && record ? (
                                      <Button
                                        variant="ghost"
                                        size="sm"
                                        icon={MessageSquareWarning}
                                        onClick={() => openDispute(session, record.id, subjectName(session))}
                                      >
                                        {disputeStatus === 'rejected' ? 'Dispute again' : 'Dispute'}
                                      </Button>
                                    ) : null}
                                  </>
                                ) : null}
                              </div>
                            </li>
                          );
                        })}
                      </ul>
                    </Card>
                  </div>
                ))}
                {visibleCount < (historyQuery.data?.length ?? 0) ? (
                  <div className="flex justify-center">
                    <Button variant="secondary" icon={CalendarClock} onClick={() => setVisibleCount((n) => n + 40)}>
                      Show older classes
                    </Button>
                  </div>
                ) : null}
              </div>
            )}
          </section>
        </>
      )}

      {/* Dispute dialog */}
      <Modal
        open={Boolean(disputeTarget)}
        onClose={() => {
          if (!disputeMutation.isPending) setDisputeTarget(null);
        }}
        title="Dispute this absence"
        description={disputeTarget?.label}
        footer={
          <>
            <Button variant="ghost" onClick={() => setDisputeTarget(null)} disabled={disputeMutation.isPending}>
              Cancel
            </Button>
            <Button
              loading={disputeMutation.isPending}
              disabled={disputeMessage.trim().length < 5}
              onClick={() => {
                if (!disputeTarget) return;
                if (disputeMessage.trim().length < 5) {
                  setDisputeError('Explain briefly why this absence is wrong (at least 5 characters).');
                  return;
                }
                disputeMutation.mutate({ recordId: disputeTarget.recordId, message: disputeMessage.trim() });
              }}
            >
              Send dispute
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <Notice tone="neutral">
            You appeared absent for this class. Your CR/LR will review your note and either mark you present or reject the dispute. You can
            only have one open dispute per class.
          </Notice>
          {disputeError ? <Notice tone="danger">{disputeError}</Notice> : null}
          <Field
            label="What happened?"
            htmlFor="dispute-message"
            hint={`${disputeMessage.length}/1000 characters. Example: I was present in period 2 but my roll number was skipped.`}
          >
            <Textarea
              id="dispute-message"
              value={disputeMessage}
              onChange={(e) => setDisputeMessage(e.target.value)}
              rows={4}
              maxLength={1000}
              placeholder="Explain briefly…"
            />
          </Field>
        </div>
      </Modal>
    </div>
  );
}
