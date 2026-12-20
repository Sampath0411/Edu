import { useMemo, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  CalendarDays,
  Check,
  CheckCircle2,
  Clock,
  Info,
  Mail,
  Megaphone,
  MessageSquareWarning,
  MoreVertical,
  MonitorSmartphone,
  Search,
  ShieldCheck,
  UserPlus,
  Users,
  X,
} from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { PageHeading } from '../../components/layout';
import {
  Badge,
  Button,
  Card,
  CopyButton,
  EmptyState,
  ErrorState,
  Field,
  Input,
  Notice,
  RiskPill,
  SectionTitle,
  SegmentedControl,
  Select,
  SkeletonCard,
  cx,
} from '../../components/ui';
import { ConfirmDialog, Modal, useToast } from '../../components/overlays';
import {
  queryKeys,
  useRepDisputes,
  useSection,
  useSectionOverview,
  useSections,
  useSuspiciousActivity,
  type RepDisputeRow,
} from '../../hooks/queries';
import {
  errorMessage,
  repAddStudent,
  repMoveStudent,
  repRemoveStudent,
  resolveDispute,
} from '../../lib/api';
import { BATCH_REG_NO_HINT, validateRepStudentRegNo } from '../../lib/studentCodes';
import { validateEmail, validateImportRow } from '../../lib/validation';
import type { OverviewStudent, RepAddStudentResult } from '../../types';
import { attendancePercentRounded, riskState, type RiskState } from '../../lib/attendance';
import { formatDate, formatTimestamp, timeAgo } from '../../lib/dates';
import { SectionNotices } from './SectionNotices';
import { SectionTimetable } from './SectionTimetable';

type RosterFilter = 'all' | 'watch' | 'safe';
type SectionTab = 'overview' | 'timetable' | 'notices';

const SECTION_TABS: { value: SectionTab; label: string; icon: typeof Users }[] = [
  { value: 'overview', label: 'Overview', icon: Users },
  { value: 'timetable', label: 'Timetable', icon: CalendarDays },
  { value: 'notices', label: 'Notices', icon: Megaphone },
];

export default function RepSectionPage() {
  const { profile, settings } = useAuth();
  const sectionId = profile?.section_id ?? null;
  const queryClient = useQueryClient();
  const { toast } = useToast();

  const sectionQuery = useSection(sectionId);
  const sectionsQuery = useSections();
  const overviewQuery = useSectionOverview(sectionId, Boolean(sectionId));
  const disputesQuery = useRepDisputes(Boolean(sectionId));
  const suspiciousQuery = useSuspiciousActivity(Boolean(sectionId));

  const [filter, setFilter] = useState<RosterFilter>('all');
  const [search, setSearch] = useState('');
  const [decision, setDecision] = useState<{ dispute: RepDisputeRow; approve: boolean } | null>(null);

  // --- Roster management (CR / LR: add, move, remove students) --------------
  const [addOpen, setAddOpen] = useState(false);
  const [addRegNo, setAddRegNo] = useState('');
  const [addFullName, setAddFullName] = useState('');
  const [addEmail, setAddEmail] = useState('');
  const [addError, setAddError] = useState<string | null>(null);
  const [addedResult, setAddedResult] = useState<RepAddStudentResult | null>(null);
  const [manageStudent, setManageStudent] = useState<OverviewStudent | null>(null);
  const [moveTarget, setMoveTarget] = useState('');
  const [removeStudent, setRemoveStudent] = useState<OverviewStudent | null>(null);

  async function refreshRoster() {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['overview'] }),
      queryClient.invalidateQueries({ queryKey: ['report'] }),
      queryClient.invalidateQueries({ queryKey: ['profiles'] }),
      queryClient.invalidateQueries({ queryKey: ['sections'] }),
      queryClient.invalidateQueries({ queryKey: ['records'] }),
      queryClient.invalidateQueries({ queryKey: ['notifications'] }),
    ]);
  }

  const addMutation = useMutation({
    mutationFn: repAddStudent,
    onSuccess: async (data) => {
      setAddOpen(false);
      setAddRegNo('');
      setAddFullName('');
      setAddEmail('');
      setAddError(null);
      setAddedResult(data);
      toast(`${data.student.full_name} was added to your section.`, 'success');
      await refreshRoster();
    },
    onError: (error) => {
      setAddError(errorMessage(error, 'Could not add the student.'));
    },
  });

  const moveMutation = useMutation({
    mutationFn: ({ studentId, targetSectionId }: { studentId: string; targetSectionId: string }) =>
      repMoveStudent(studentId, targetSectionId),
    onSuccess: async (_data, variables) => {
      const sectionName = (sectionsQuery.data ?? []).find((s) => s.id === variables.targetSectionId)?.name ?? 'the new section';
      const student = manageStudent;
      setManageStudent(null);
      setMoveTarget('');
      toast(`${student?.full_name ?? 'Student'} was moved to ${sectionName}.`, 'success');
      await refreshRoster();
    },
    onError: (error) => {
      toast(errorMessage(error, 'Could not move the student.'), 'error');
    },
  });

  const removeMutation = useMutation({
    mutationFn: (student: OverviewStudent) => repRemoveStudent(student.student_id),
    onSuccess: async (data) => {
      setRemoveStudent(null);
      setManageStudent(null);
      toast(`${data.full_name} was removed from your section.`, 'success');
      await refreshRoster();
    },
    onError: (error) => {
      toast(errorMessage(error, 'Could not remove the student.'), 'error');
    },
  });

  function openAddStudent() {
    setAddError(null);
    setAddOpen(true);
  }

  function submitAddStudent(event: FormEvent) {
    event.preventDefault();
    const regProblem = validateRepStudentRegNo(addRegNo);
    if (regProblem) {
      setAddError(regProblem);
      return;
    }
    const rowProblem = validateImportRow({ reg_no: addRegNo, full_name: addFullName, contact_email: addEmail });
    if (rowProblem) {
      setAddError(rowProblem);
      return;
    }
    const emailProblem = validateEmail(addEmail);
    if (emailProblem) {
      setAddError(emailProblem);
      return;
    }
    setAddError(null);
    addMutation.mutate({ regNo: addRegNo, fullName: addFullName, contactEmail: addEmail.trim() || null });
  }
  const [searchParams, setSearchParams] = useSearchParams();
  const tabParam = searchParams.get('tab');
  const tab: SectionTab = tabParam === 'timetable' || tabParam === 'notices' ? tabParam : 'overview';

  function selectTab(next: SectionTab) {
    setSearchParams(next === 'overview' ? {} : { tab: next }, { replace: true });
    window.scrollTo({ top: 0, behavior: 'auto' });
  }

  const resolveMutation = useMutation({
    mutationFn: ({ id, approve }: { id: string; approve: boolean }) => resolveDispute(id, approve),
    onSuccess: async (_data, variables) => {
      toast(variables.approve ? 'Dispute approved — the student is now marked present.' : 'Dispute rejected. The student has been notified.', 'success');
      setDecision(null);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.disputes('section') }),
        queryClient.invalidateQueries({ queryKey: queryKeys.disputes('mine') }),
        queryClient.invalidateQueries({ queryKey: ['overview'] }),
        queryClient.invalidateQueries({ queryKey: ['records'] }),
        queryClient.invalidateQueries({ queryKey: ['report'] }),
        queryClient.invalidateQueries({ queryKey: ['sessions'] }),
        queryClient.invalidateQueries({ queryKey: ['notifications'] }),
      ]);
    },
    onError: (error) => {
      toast(errorMessage(error, 'Could not resolve the dispute.'), 'error');
      setDecision(null);
    },
  });

  const dangerThreshold = overviewQuery.data?.threshold ?? settings.attendance_threshold;
  const warningThreshold = overviewQuery.data?.warning_threshold ?? settings.warning_threshold;
  const thresholds = useMemo(() => ({ danger: dangerThreshold, warning: warningThreshold }), [dangerThreshold, warningThreshold]);

  const students = useMemo(
    () =>
      (overviewQuery.data?.students ?? []).map((student) => {
        const percent = attendancePercentRounded(student.attended, student.total);
        const state = riskState(student.attended, student.total, thresholds);
        return { ...student, percent, state };
      }),
    [overviewQuery.data, thresholds],
  );

  const counts = useMemo(() => {
    const base: Record<RiskState, number> = { safe: 0, warning: 0, danger: 0, neutral: 0 };
    for (const s of students) base[s.state] += 1;
    return base;
  }, [students]);

  const visibleStudents = useMemo(() => {
    const q = search.trim().toLowerCase();
    return students.filter((student) => {
      if (filter === 'watch' && student.state !== 'warning' && student.state !== 'danger') return false;
      if (filter === 'safe' && student.state !== 'safe') return false;
      if (!q) return true;
      return student.full_name.toLowerCase().includes(q) || student.reg_no.toLowerCase().includes(q);
    });
  }, [students, filter, search]);

  const pendingDisputes = useMemo(
    () => (disputesQuery.data ?? []).filter((d) => d.status === 'pending'),
    [disputesQuery.data],
  );
  const resolvedDisputes = useMemo(
    () => (disputesQuery.data ?? []).filter((d) => d.status !== 'pending'),
    [disputesQuery.data],
  );

  if (!sectionId) {
    return (
      <div>
        <PageHeading eyebrow="Representative" title="My section" />
        <Card className="p-6">
          <Notice tone="warning">
            Your representative account is not attached to a section yet. Ask the admin to assign you before viewing your
            section.
          </Notice>
        </Card>
      </div>
    );
  }

  function DisputeCard({ dispute }: { dispute: RepDisputeRow }) {
    const record = dispute.attendance_records;
    const session = record?.class_sessions ?? null;
    const student = record?.profiles ?? null;
    const subject = session?.subjects?.name ?? 'Class';
    return (
      <Card as="li" className="p-4 sm:p-5">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div className="min-w-0">
            <p className="font-semibold text-ink">
              {student?.full_name ?? 'Student'}
              {student?.reg_no ? <span className="ml-2 font-mono text-xs font-medium text-muted">{student.reg_no}</span> : null}
            </p>
            <p className="mt-0.5 text-sm text-muted">
              {subject}
              {session ? ` · ${formatDate(session.date, 'medium')}, period ${session.period_no}` : ''}
            </p>
          </div>
          {dispute.status === 'pending' ? (
            <Badge tone="warning" dot>
              Needs review
            </Badge>
          ) : dispute.status === 'approved' ? (
            <Badge tone="safe" dot>
              Approved
            </Badge>
          ) : (
            <Badge tone="danger" dot>
              Rejected
            </Badge>
          )}
        </div>
        <p className="mt-2.5 rounded-xl bg-surface-2 px-3.5 py-2.5 text-sm leading-relaxed text-ink-2">“{dispute.message}”</p>
        <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
          <p className="text-xs text-muted">
            Sent {formatTimestamp(dispute.created_at, settings.timezone)}
            {dispute.resolved_at ? ` · reviewed ${formatTimestamp(dispute.resolved_at, settings.timezone)}` : ''}
          </p>
          {dispute.status === 'pending' ? (
            <div className="flex items-center gap-2">
              <Button
                variant="secondary"
                size="sm"
                icon={X}
                disabled={resolveMutation.isPending}
                onClick={() => setDecision({ dispute, approve: false })}
              >
                Reject
              </Button>
              <Button
                size="sm"
                icon={Check}
                disabled={resolveMutation.isPending}
                onClick={() => setDecision({ dispute, approve: true })}
              >
                Approve
              </Button>
            </div>
          ) : null}
        </div>
      </Card>
    );
  }

  const suspicious = suspiciousQuery.data;
  const otherSections = (sectionsQuery.data ?? []).filter((section) => section.id !== sectionId);

  return (
    <div className="space-y-8">
      <PageHeading
        eyebrow="Representative"
        title={sectionQuery.data ? sectionQuery.data.name : 'My section'}
        subtitle={
          sectionQuery.data
            ? `Year ${sectionQuery.data.year} · ${sectionQuery.data.department}. Students, timetable and notices for your section.`
            : 'Students, timetable and notices for your section.'
        }
      />

      <div
        role="tablist"
        aria-label="My section tools"
        className="scrollbar-none -mx-4 flex gap-2 overflow-x-auto px-4 pb-1 sm:mx-0 sm:px-0"
      >
        {SECTION_TABS.map((item) => {
          const active = tab === item.value;
          const Icon = item.icon;
          return (
            <button
              key={item.value}
              type="button"
              role="tab"
              id={`section-tab-${item.value}`}
              aria-selected={active}
              aria-controls={`section-panel-${item.value}`}
              onClick={() => selectTab(item.value)}
              className={cx(
                'inline-flex min-h-11 shrink-0 items-center gap-2 rounded-xl border px-4 text-sm font-semibold transition-colors',
                active
                  ? 'border-accent bg-accent text-accent-ink shadow-soft'
                  : 'border-line bg-surface text-ink-2 hover:border-line-strong',
              )}
            >
              <Icon aria-hidden className="size-4" />
              {item.label}
            </button>
          );
        })}
      </div>

      {tab === 'overview' ? (
        <div
          role="tabpanel"
          id="section-panel-overview"
          aria-labelledby="section-tab-overview"
          className="space-y-8"
        >
      {/* Stats */}
      {overviewQuery.isLoading ? (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {[0, 1, 2, 3].map((i) => (
            <SkeletonCard key={i} lines={1} />
          ))}
        </div>
      ) : overviewQuery.isError ? (
        <ErrorState message="Your section overview could not be loaded." onRetry={() => void overviewQuery.refetch()} />
      ) : (
        <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
          {[
            { label: 'Students', value: students.length, hint: 'Enrolled now', tone: 'text-ink' },
            { label: 'Safe', value: counts.safe, hint: `${thresholds.warning}% and above`, tone: 'text-safe' },
            { label: 'Warning', value: counts.warning, hint: `${thresholds.danger}% to below ${thresholds.warning}%`, tone: 'text-warning' },
            { label: 'At risk', value: counts.danger, hint: `Below ${thresholds.danger}%`, tone: 'text-danger' },
          ].map((stat) => (
            <Card key={stat.label} className="p-4 sm:p-5">
              <p className="text-xs font-bold tracking-[0.12em] text-muted uppercase">{stat.label}</p>
              <p className={cx('tnum mt-1 font-display text-4xl leading-none font-bold', stat.tone)}>{stat.value}</p>
              <p className="mt-2 text-xs text-muted">{stat.hint}</p>
            </Card>
          ))}
        </div>
      )}

      {/* Disputes needing review */}
      <section aria-labelledby="disputes-heading">
        <SectionTitle
          title="Attendance disputes"
          subtitle={
            pendingDisputes.length > 0
              ? `${pendingDisputes.length} waiting for a CR or LR to review.`
              : 'Students can ask you to review an absence they believe is wrong.'
          }
        />
        {disputesQuery.isLoading ? (
          <SkeletonCard lines={3} />
        ) : disputesQuery.isError ? (
          <ErrorState message="Disputes could not be loaded." onRetry={() => void disputesQuery.refetch()} />
        ) : pendingDisputes.length === 0 && resolvedDisputes.length === 0 ? (
          <Card>
            <EmptyState
              icon={ShieldCheck}
              title="No disputes"
              description="When a student disputes an absence, it will appear here for you or the other representative to review."
            />
          </Card>
        ) : (
          <div className="space-y-5">
            {pendingDisputes.length > 0 ? (
              <ul className="space-y-3">
                {pendingDisputes.map((dispute) => (
                  <DisputeCard key={dispute.id} dispute={dispute} />
                ))}
              </ul>
            ) : (
              <p className="flex items-center gap-2 px-1 text-sm text-safe">
                <CheckCircle2 aria-hidden className="size-4" /> Nothing waiting for review.
              </p>
            )}
            {resolvedDisputes.length > 0 ? (
              <details className="group">
                <summary className="cursor-pointer list-none px-1 text-sm font-semibold text-accent hover:underline">
                  Show {resolvedDisputes.length} earlier {resolvedDisputes.length === 1 ? 'decision' : 'decisions'}
                </summary>
                <ul className="mt-3 space-y-3">
                  {resolvedDisputes.slice(0, 25).map((dispute) => (
                    <DisputeCard key={dispute.id} dispute={dispute} />
                  ))}
                </ul>
              </details>
            ) : null}
          </div>
        )}
      </section>

      {/* Roster */}
      <section aria-labelledby="roster-overview-heading">
        <SectionTitle
          title="Students"
          subtitle={`Overall attendance across every held class. Add students in the ${BATCH_REG_NO_HINT} range, move them between sections, or remove them.`}
          action={
            <Button type="button" size="sm" icon={UserPlus} onClick={openAddStudent}>
              Add student
            </Button>
          }
        />
        {overviewQuery.isLoading ? (
          <SkeletonCard lines={5} />
        ) : overviewQuery.isError ? null : (
          <Card>
            <div className="flex flex-col gap-3 border-b border-line px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between sm:px-5">
              <SegmentedControl<RosterFilter>
                label="Filter students"
                value={filter}
                onChange={setFilter}
                options={[
                  { value: 'all', label: `All (${students.length})` },
                  { value: 'watch', label: `Watch (${counts.warning + counts.danger})` },
                  { value: 'safe', label: `Safe (${counts.safe})` },
                ]}
              />
              <div className="relative sm:w-64">
                <Search aria-hidden className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted" />
                <label htmlFor="section-search" className="sr-only">
                  Search students
                </label>
                <Input
                  id="section-search"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search students"
                  className="pl-9"
                  autoComplete="off"
                />
              </div>
            </div>
            {visibleStudents.length === 0 ? (
              <EmptyState
                icon={Users}
                title={students.length === 0 ? 'No students yet' : 'No students match'}
                description={
                  students.length === 0
                    ? 'Once the admin imports students into your section, they will appear here.'
                    : 'Try a different filter or clear the search.'
                }
              />
            ) : (
              <ul className="divide-y divide-line">
                {visibleStudents.map((student) => (
                  <li key={student.student_id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3.5 sm:px-5">
                    <div className="min-w-0 flex-1 basis-48">
                      <p className="truncate font-semibold text-ink">{student.full_name}</p>
                      <p className="mt-0.5 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs text-muted">
                        <span className="font-mono">{student.reg_no}</span>
                        {student.contact_email ? (
                          <span className="inline-flex items-center gap-1">
                            <Mail aria-hidden className="size-3" /> {student.contact_email}
                          </span>
                        ) : (
                          <span>No email on file</span>
                        )}
                      </p>
                    </div>
                    <div className="tnum shrink-0 text-right text-sm text-muted">
                      <span className="font-semibold text-ink">{student.attended}</span>/{student.total} attended
                      <span className="ml-2 text-xs">({student.missed} missed)</span>
                    </div>
                    <div className="shrink-0">
                      {student.state === 'neutral' ? (
                        <span className="text-xs font-medium text-muted">No classes yet</span>
                      ) : (
                        <RiskPill state={student.state} percent={student.percent} size="sm" />
                      )}
                    </div>
                    <button
                      type="button"
                      aria-label={`Manage ${student.full_name}`}
                      onClick={() => {
                        setMoveTarget('');
                        setManageStudent(overviewQuery.data?.students.find((s) => s.student_id === student.student_id) ?? null);
                      }}
                      className="inline-flex size-9 shrink-0 items-center justify-center rounded-xl border border-line text-muted transition-colors hover:border-accent hover:text-accent"
                    >
                      <MoreVertical aria-hidden className="size-4" />
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </Card>
        )}
      </section>

      {/* Shared-device review signals */}
      <section aria-labelledby="signals-heading">
        <SectionTitle
          title="Shared-device signals"
          subtitle="For a quiet conversation — never for punishing anyone. Shared lab or library computers look like this too."
        />
        <Card>
          {suspiciousQuery.isLoading ? (
            <div className="space-y-2 p-5">
              <div className="skeleton h-5 w-52" />
              <div className="skeleton h-4 w-72" />
            </div>
          ) : suspiciousQuery.isError ? (
            <p className="px-5 py-4 text-sm text-muted">
              Device signals are not available right now. You can still view attendance above.
            </p>
          ) : !suspicious || suspicious.devices.length === 0 ? (
            <EmptyState
              icon={MonitorSmartphone}
              title="No shared-device signals"
              description={`In the last ${suspicious?.window_days ?? settings.suspicious_window_days} days, no hashed device was used by more than one student account.`}
            />
          ) : (
            <>
              <ul className="divide-y divide-line">
                {suspicious.devices.map((device) => (
                  <li key={device.device_ref} className="px-4 py-4 sm:px-5">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <p className="flex items-center gap-2 font-semibold text-ink">
                        <MonitorSmartphone aria-hidden className="size-4.5 text-muted" />
                        Device <span className="font-mono text-sm tracking-wide text-ink-2">{device.device_ref}</span>
                      </p>
                      <Badge tone="warning">
                        {device.total_accounts} accounts
                      </Badge>
                    </div>
                    <p className="mt-1 flex items-center gap-1.5 text-xs text-muted">
                      <Clock aria-hidden className="size-3.5" /> Last seen {timeAgo(device.last_seen)} · within{' '}
                      {suspicious.window_days} days
                    </p>
                    <ul className="mt-2.5 flex flex-wrap gap-2">
                      {device.accounts.map((account) => (
                        <li
                          key={account.profile_id}
                          className="rounded-xl border border-line bg-surface-2 px-3 py-1.5 text-xs text-ink-2"
                        >
                          <span className="font-semibold text-ink">{account.full_name}</span>{' '}
                          <span className="font-mono">{account.reg_no}</span>
                          {account.section_name ? <span className="text-muted"> · {account.section_name}</span> : null}
                        </li>
                      ))}
                    </ul>
                  </li>
                ))}
              </ul>
              <div className="flex items-start gap-2.5 border-t border-line px-4 py-3.5 text-xs text-muted sm:px-5">
                <Info aria-hidden className="mt-0.5 size-4 shrink-0 text-accent" />
                <p>
                  This is a hashed, one-way device signal stored to help spot accounts being shared. It never blocks sign-in.
                  Two students using the same college computer can trigger it, so check before assuming anything.
                </p>
              </div>
            </>
          )}
        </Card>
      </section>
        </div>
      ) : tab === 'timetable' ? (
        <div role="tabpanel" id="section-panel-timetable" aria-labelledby="section-tab-timetable">
          <SectionTimetable sectionId={sectionId} />
        </div>
      ) : (
        <div role="tabpanel" id="section-panel-notices" aria-labelledby="section-tab-notices">
          <SectionNotices sectionId={sectionId} />
        </div>
      )}

      <ConfirmDialog
        open={Boolean(decision)}
        onClose={() => {
          if (!resolveMutation.isPending) setDecision(null);
        }}
        onConfirm={() => {
          if (!decision) return;
          resolveMutation.mutate({ id: decision.dispute.id, approve: decision.approve });
        }}
        title={decision?.approve ? 'Approve this dispute?' : 'Reject this dispute?'}
        description={
          decision?.approve
            ? 'The class will be marked present for this student. Their attendance percentage updates immediately, and they will be notified.'
            : 'The absence stays. The student will be notified and can talk to you if they have more details.'
        }
        confirmLabel={decision?.approve ? 'Approve & mark present' : 'Reject dispute'}
        tone={decision?.approve ? 'primary' : 'danger'}
        loading={resolveMutation.isPending}
      >
        {decision ? (
          <div className="flex items-start gap-2.5 rounded-xl bg-surface-2 px-3.5 py-3 text-sm text-ink-2">
            <MessageSquareWarning aria-hidden className="mt-0.5 size-4 shrink-0 text-muted" />
            <span>
              <span className="block font-semibold text-ink">
                {decision.dispute.attendance_records?.profiles?.full_name ?? 'Student'}
              </span>
              “{decision.dispute.message}”
            </span>
          </div>
        ) : null}
        {decision?.approve === false ? null : decision ? (
          <p className="mt-3 text-xs text-muted">Either CR or LR can approve. Disputes can only be resolved once.</p>
        ) : null}
      </ConfirmDialog>

      {/* Add student */}
      <Modal
        open={addOpen}
        onClose={() => {
          if (!addMutation.isPending) setAddOpen(false);
        }}
        title="Add a student"
        description="Create an account for a student in your section. They will be asked to choose a new password on first sign-in."
        size="sm"
        footer={
          <>
            <Button variant="ghost" onClick={() => setAddOpen(false)} disabled={addMutation.isPending}>
              Cancel
            </Button>
            <Button type="submit" form="add-student-form" icon={UserPlus} loading={addMutation.isPending}>
              Add student
            </Button>
          </>
        }
      >
        <form id="add-student-form" className="space-y-4" onSubmit={submitAddStudent}>
          <Field
            label="Register number"
            htmlFor="add-student-reg"
            hint={`Must be between ${BATCH_REG_NO_HINT} (12 digits).`}
          >
            <Input
              id="add-student-reg"
              value={addRegNo}
              onChange={(e) => setAddRegNo(e.target.value.toUpperCase())}
              placeholder="325506402001"
              inputMode="numeric"
              maxLength={12}
              autoComplete="off"
              required
            />
          </Field>
          <Field label="Full name" htmlFor="add-student-name">
            <Input
              id="add-student-name"
              value={addFullName}
              onChange={(e) => setAddFullName(e.target.value)}
              placeholder="Student's full name"
              autoComplete="off"
              required
            />
          </Field>
          <Field label="Contact email" htmlFor="add-student-email" hint="Optional. Used for important fallback alerts.">
            <Input
              id="add-student-email"
              type="email"
              value={addEmail}
              onChange={(e) => setAddEmail(e.target.value)}
              placeholder="name@example.com"
              autoComplete="off"
            />
          </Field>
          {addError ? <Notice tone="danger">{addError}</Notice> : null}
        </form>
      </Modal>

      {/* Temporary credentials after adding a student */}
      <Modal
        open={Boolean(addedResult)}
        onClose={() => setAddedResult(null)}
        title="Student added"
        description="Share these temporary credentials with the student. They must change the password at first sign-in."
        size="sm"
        footer={<Button onClick={() => setAddedResult(null)}>Done</Button>}
      >
        {addedResult ? (
          <div className="space-y-4">
            <div className="rounded-2xl border border-line bg-surface-2 p-4">
              <p className="font-semibold text-ink">{addedResult.student.full_name}</p>
              <p className="mt-0.5 font-mono text-sm text-muted">{addedResult.student.reg_no}</p>
            </div>
            <div>
              <p className="text-xs font-bold tracking-[0.12em] text-muted uppercase">Temporary password</p>
              <div className="mt-1.5 flex items-center justify-between gap-3 rounded-xl border border-line bg-surface px-3.5 py-2.5">
                <code className="break-all font-mono text-sm font-semibold text-ink">{addedResult.temp_password}</code>
                <CopyButton text={addedResult.temp_password} label="Copy password" />
              </div>
            </div>
            <Notice>This password is shown only once. If it is lost, ask the admin to reset the student&apos;s password.</Notice>
          </div>
        ) : null}
      </Modal>

      {/* Manage one student (move or remove) */}
      <Modal
        open={Boolean(manageStudent)}
        onClose={() => {
          if (!moveMutation.isPending && !removeMutation.isPending) setManageStudent(null);
        }}
        title={manageStudent ? manageStudent.full_name : 'Manage student'}
        description={manageStudent ? `${manageStudent.reg_no} · currently in ${sectionQuery.data?.name ?? 'your section'}` : undefined}
        size="sm"
        footer={
          <Button variant="ghost" onClick={() => setManageStudent(null)} disabled={moveMutation.isPending}>
            Close
          </Button>
        }
      >
        {manageStudent ? (
          <div className="space-y-5">
            <div className="space-y-3">
              <Field label="Move to another section" htmlFor="move-student-section" hint="Their attendance history stays with them.">
                <Select
                  id="move-student-section"
                  value={moveTarget}
                  onChange={(e) => setMoveTarget(e.target.value)}
                  disabled={sectionsQuery.isLoading || otherSections.length === 0}
                >
                  <option value="">{otherSections.length === 0 ? 'No other sections available' : 'Choose a section…'}</option>
                  {otherSections.map((section) => (
                    <option key={section.id} value={section.id}>
                      {section.name} · Year {section.year} · {section.department}
                    </option>
                  ))}
                </Select>
              </Field>
              <Button
                type="button"
                className="w-full"
                disabled={!moveTarget || moveMutation.isPending}
                loading={moveMutation.isPending}
                onClick={() => moveMutation.mutate({ studentId: manageStudent.student_id, targetSectionId: moveTarget })}
              >
                Move student
              </Button>
            </div>
            <div className="rounded-2xl border border-danger/30 bg-danger-soft/50 p-4">
              <p className="font-semibold text-ink">Remove from section</p>
              <p className="mt-0.5 text-sm text-muted">
                Deletes this student&apos;s account and attendance history. Use this only when the student has left the class
                or was added by mistake.
              </p>
              <Button
                type="button"
                variant="danger"
                size="sm"
                className="mt-3"
                onClick={() => setRemoveStudent(manageStudent)}
              >
                Remove student
              </Button>
            </div>
          </div>
        ) : null}
      </Modal>

      <ConfirmDialog
        open={Boolean(removeStudent)}
        onClose={() => {
          if (!removeMutation.isPending) setRemoveStudent(null);
        }}
        onConfirm={() => {
          if (removeStudent) removeMutation.mutate(removeStudent);
        }}
        title={removeStudent ? `Remove ${removeStudent.full_name}?` : 'Remove student?'}
        description="This permanently deletes the student's account, login and attendance history. This cannot be undone."
        confirmLabel="Remove student"
        tone="danger"
        loading={removeMutation.isPending}
      >
        {removeStudent ? (
          <p className="text-sm text-muted">
            <span className="font-mono font-semibold text-ink">{removeStudent.reg_no}</span> will no longer be able to sign in or
            appear in your section.
          </p>
        ) : null}
      </ConfirmDialog>

    </div>
  );
}
