import { useEffect, useMemo, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Ban,
  CalendarDays,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Clock,
  CloudOff,
  MapPin,
  RotateCcw,
  Save,
  Search,
  Users,
} from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { PageHeading } from '../../components/layout';
import {
  Badge,
  Button,
  Card,
  ErrorState,
  Field,
  IconButton,
  Input,
  Notice,
  RiskPill,
  SectionTitle,
  Select,
  Skeleton,
  SkeletonCard,
  Switch,
  Textarea,
  cx,
} from '../../components/ui';
import { Modal, useToast } from '../../components/overlays';
import {
  useHolidays,
  useSectionOverview,
  useSectionRecords,
  useSectionRoster,
  useSectionSessions,
  useSectionSubjects,
  useTimetable,
} from '../../hooks/queries';
import { supabase } from '../../lib/supabase';
import { errorMessage, saveAttendanceBatch, setSessionState } from '../../lib/api';
import { listPendingMarks, queuePendingMark, sameQueuedSession } from '../../lib/offline';
import { invalidateAttendanceQueries } from '../../lib/sync';
import {
  attendancePercentRounded,
  riskState,
  type AttendanceStatus,
  type SessionStatus,
} from '../../lib/attendance';
import { addDays, formatDate, formatTimeRange, isoDayOfWeek, relativeDayLabel, toTimeInput, todayIn } from '../../lib/dates';
import { validateTimeRange } from '../../lib/validation';
import type { AttendanceRowInput, SessionInput, Subject, TimetableSlot } from '../../types';

type Selection = { kind: 'slot'; slotId: string } | { kind: 'custom' };

interface CustomForm {
  subjectId: string;
  periodNo: string;
  startTime: string;
  endTime: string;
  room: string;
  isSubstitute: boolean;
}

interface EnrollmentRow {
  profile_id: string;
  section_id: string;
  started_on: string;
  ended_on: string | null;
}

const STATUS_OPTIONS: { value: AttendanceStatus; label: string; short: string; active: string }[] = [
  { value: 'present', label: 'Present', short: 'P', active: 'bg-safe-soft text-safe' },
  { value: 'absent', label: 'Absent', short: 'A', active: 'bg-danger-soft text-danger' },
  { value: 'od', label: 'OD', short: 'OD', active: 'bg-warning-soft text-warning' },
  { value: 'medical', label: 'Medical', short: 'Med', active: 'bg-accent-soft text-accent' },
];

function isNetworkError(error: unknown): boolean {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) return true;
  const message = errorMessage(error, '');
  return /failed to fetch|networkerror|network request failed|load failed|fetch failed|internet connection/i.test(message);
}

/** Four-way mark picker for one student. */
function MarkPicker({
  studentName,
  value,
  onChange,
  disabled,
}: {
  studentName: string;
  value: AttendanceStatus;
  onChange: (next: AttendanceStatus) => void;
  disabled?: boolean;
}) {
  return (
    <div
      role="group"
      aria-label={`Attendance for ${studentName}`}
      className="inline-grid w-full grid-cols-4 gap-1 rounded-xl border border-line bg-surface-2 p-1 sm:w-auto"
    >
      {STATUS_OPTIONS.map((option) => {
        const active = option.value === value;
        return (
          <button
            key={option.value}
            type="button"
            aria-pressed={active}
            disabled={disabled}
            onClick={() => onChange(option.value)}
            title={option.label}
            aria-label={`${option.label} for ${studentName}`}
            className={cx(
              'inline-flex min-h-11 min-w-0 items-center justify-center rounded-lg px-1.5 text-sm font-semibold whitespace-nowrap transition-colors duration-100 disabled:opacity-60 sm:min-w-[4.25rem] sm:px-2.5',
              active ? option.active : 'text-muted hover:bg-surface hover:text-ink',
            )}
          >
            {option.label}
          </button>
        );
      })}
    </div>
  );
}

export default function MarkAttendancePage() {
  const { profile, settings } = useAuth();
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const sectionId = profile?.section_id ?? null;
  const today = todayIn(settings.timezone);

  const [date, setDate] = useState(today);
  const [selection, setSelection] = useState<Selection>({ kind: 'slot', slotId: '' });
  const [custom, setCustom] = useState<CustomForm>({
    subjectId: '',
    periodNo: '1',
    startTime: '',
    endTime: '',
    room: '',
    isSubstitute: false,
  });
  const [marks, setMarks] = useState<Record<string, AttendanceStatus>>({});
  const [queuedBaseline, setQueuedBaseline] = useState<Record<string, AttendanceStatus> | null>(null);
  const [search, setSearch] = useState('');
  const [reasonNote, setReasonNote] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [confirmingSave, setConfirmingSave] = useState<{ changedCount: number } | null>(null);
  const [reloadPrompt, setReloadPrompt] = useState(false);

  const loadedKeyRef = useRef<string | null>(null);
  const editedRef = useRef(false);
  const suppressInitRef = useRef(false);

  // Queries ------------------------------------------------------------------
  const subjectsQuery = useSectionSubjects(sectionId, true);
  const timetableQuery = useTimetable(sectionId);
  const rosterQuery = useSectionRoster(sectionId, Boolean(sectionId), true);
  const holidaysQuery = useHolidays();
  const sessionsQuery = useSectionSessions(sectionId, date, date);
  const recordsQuery = useSectionRecords(sectionId, date, date);
  const overviewQuery = useSectionOverview(sectionId, Boolean(sectionId));
  const enrollmentsQuery = useQuery({
    queryKey: ['enrollments', sectionId] as const,
    enabled: Boolean(sectionId),
    queryFn: async () => {
      const { data, error } = await supabase
        .from('section_enrollments')
        .select('profile_id, section_id, started_on, ended_on')
        .eq('section_id', sectionId as string);
      if (error) throw new Error(error.message);
      return (data ?? []) as EnrollmentRow[];
    },
  });
  const pendingQuery = useQuery({
    queryKey: ['pending-marks', profile?.id ?? 'anonymous'] as const,
    queryFn: async () => {
      const all = await listPendingMarks();
      return all.filter((item) => item.markedBy === profile?.id);
    },
    refetchInterval: 15_000,
  });

  const subjects = useMemo(
    () => [...(subjectsQuery.data ?? [])].sort((a, b) => a.code.localeCompare(b.code)),
    [subjectsQuery.data],
  );
  const subjectById = useMemo(() => new Map(subjects.map((s) => [s.id, s])), [subjects]);
  // Sessions can reference archived subjects that are missing from the active list.
  const sessionSubjectCodes = useMemo(() => {
    const map = new Map<string, string>();
    for (const session of sessionsQuery.data ?? []) {
      if (!map.has(session.subject_id)) map.set(session.subject_id, 'Archived subject');
    }
    return map;
  }, [sessionsQuery.data]);

  const dow = isoDayOfWeek(date);
  const slotsForDay = useMemo(
    () =>
      (timetableQuery.data ?? [])
        .filter((slot) => slot.day_of_week === dow)
        .sort((a, b) => a.period_no - b.period_no),
    [timetableQuery.data, dow],
  );

  const existingPeriods = useMemo(() => new Set((sessionsQuery.data ?? []).map((s) => s.period_no)), [sessionsQuery.data]);
  const suggestedPeriod = useMemo(() => {
    let next = 1;
    while (existingPeriods.has(next) && next < 12) next += 1;
    return String(next);
  }, [existingPeriods]);

  // The chosen slot might disappear when the date (or timetable) changes, and
  // the custom form needs sensible defaults before it is touched. Both are
  // derived during render rather than synced with effects.
  const selectedSlot: TimetableSlot | null =
    selection.kind === 'slot'
      ? (slotsForDay.find((slot) => slot.id === selection.slotId) ?? slotsForDay[0] ?? null)
      : null;
  const effectiveSelection: Selection = selectedSlot
    ? { kind: 'slot', slotId: selectedSlot.id }
    : { kind: 'custom' };

  const customEffective = useMemo<CustomForm>(() => {
    const hasValidSubject = Boolean(custom.subjectId && subjectById.has(custom.subjectId));
    return {
      ...custom,
      subjectId: hasValidSubject ? custom.subjectId : (subjects[0]?.id ?? ''),
      periodNo: hasValidSubject ? custom.periodNo : suggestedPeriod,
    };
  }, [custom, subjectById, subjects, suggestedPeriod]);

  const holiday = useMemo(
    () =>
      (holidaysQuery.data ?? []).find((h) => h.date === date && (h.section_id === null || h.section_id === sectionId)) ??
      null,
    [holidaysQuery.data, date, sectionId],
  );

  // Roster enrolled on the chosen date (falls back to the current roster). -----
  const rosterForDate = useMemo(() => {
    const roster = rosterQuery.data ?? [];
    const enrollments = enrollmentsQuery.data;
    if (!enrollments) return roster;
    const enrolledIds = new Set(
      enrollments.filter((e) => e.started_on <= date && (!e.ended_on || e.ended_on >= date)).map((e) => e.profile_id),
    );
    return roster.filter((student) => enrolledIds.has(student.id));
  }, [rosterQuery.data, enrollmentsQuery.data, date]);

  // Session payload for the current selection. --------------------------------
  const customSubject: Subject | null = customEffective.subjectId ? (subjectById.get(customEffective.subjectId) ?? null) : null;

  const sessionInput: SessionInput | null = useMemo(() => {
    if (effectiveSelection.kind === 'slot') {
      if (!selectedSlot) return null;
      return {
        subject_id: selectedSlot.subject_id,
        slot_id: selectedSlot.id,
        date,
        period_no: selectedSlot.period_no,
        start_time: toTimeInput(selectedSlot.start_time),
        end_time: toTimeInput(selectedSlot.end_time),
        room: selectedSlot.room,
        is_substitute: false,
      };
    }
    const period = Number(customEffective.periodNo);
    if (!customSubject) return null;
    if (!Number.isInteger(period) || period < 1 || period > 12) return null;
    return {
      subject_id: customSubject.id,
      slot_id: null,
      date,
      period_no: period,
      start_time: customEffective.startTime ? customEffective.startTime : null,
      end_time: customEffective.endTime ? customEffective.endTime : null,
      room: customEffective.room.trim() ? customEffective.room.trim().slice(0, 40) : null,
      is_substitute: customEffective.isSubstitute,
    };
  }, [effectiveSelection.kind, selectedSlot, customSubject, date, customEffective]);

  const customError = useMemo(() => {
    if (effectiveSelection.kind !== 'custom') return null;
    if (!customSubject) return 'Choose the subject that was taught.';
    const period = Number(customEffective.periodNo);
    if (!Number.isInteger(period) || period < 1 || period > 12) return 'Period must be a whole number from 1 to 12.';
    const timeError = validateTimeRange(customEffective.startTime, customEffective.endTime);
    if (timeError) return timeError;
    return null;
  }, [effectiveSelection.kind, customSubject, customEffective]);

  const existingSession = useMemo(() => {
    if (!sessionInput) return null;
    return (sessionsQuery.data ?? []).find((s) => s.period_no === sessionInput.period_no) ?? null;
  }, [sessionsQuery.data, sessionInput]);

  const existingHeld = existingSession?.status === 'held';

  const recordByStudent = useMemo(() => {
    const map = new Map<string, AttendanceStatus>();
    if (!existingSession) return map;
    for (const record of recordsQuery.data ?? []) {
      if (record.session_id === existingSession.id) map.set(record.student_id, record.status);
    }
    return map;
  }, [recordsQuery.data, existingSession]);

  const selectionPeriod = sessionInput?.period_no ?? null;
  const pendingForCurrent = useMemo(() => {
    if (!sectionId || !sessionInput || !profile) return null;
    return (
      (pendingQuery.data ?? []).find((item) =>
        sameQueuedSession(item, sectionId, sessionInput, profile.id),
      ) ?? null
    );
  }, [pendingQuery.data, sectionId, sessionInput, profile]);

  const sessionsSignature = useMemo(
    () =>
      (sessionsQuery.data ?? [])
        .map((s) => `${s.id}:${s.period_no}:${s.status}:${s.subject_id}`)
        .sort()
        .join(';'),
    [sessionsQuery.data],
  );
  const recordsSignature = useMemo(
    () =>
      existingSession
        ? (recordsQuery.data ?? [])
            .filter((record) => record.session_id === existingSession.id)
            .map((record) => `${record.student_id}:${record.status}`)
            .sort()
            .join(',')
        : '',
    [recordsQuery.data, existingSession],
  );
  const rosterSignature = useMemo(() => rosterForDate.map((student) => student.id).join(','), [rosterForDate]);
  const pendingSignature = pendingForCurrent
    ? `${pendingForCurrent.id ?? ''}:${pendingForCurrent.reason ?? ''}:${pendingForCurrent.records
        .map((record) => `${record.student_id}:${record.status}`)
        .sort()
        .join(',')}`
    : 'none';
  const loadKey = [
    sectionId ?? '',
    date,
    effectiveSelection.kind,
    selectionPeriod ?? 'none',
    effectiveSelection.kind === 'slot'
      ? effectiveSelection.slotId
      : `${customEffective.subjectId}:${customEffective.periodNo}:${customEffective.startTime}:${customEffective.endTime}:${customEffective.room}:${customEffective.isSubstitute}`,
    existingSession?.id ?? 'new',
    existingSession?.status ?? 'none',
    sessionsSignature,
    recordsSignature,
    rosterSignature,
    pendingSignature,
  ].join('|');

  // Every query the editor depends on must have settled before marks are
  // initialized; otherwise an empty early records response would look like
  // "all present" and could overwrite real saved attendance.
  const dataReady =
    subjectsQuery.isSuccess &&
    timetableQuery.isSuccess &&
    rosterQuery.isSuccess &&
    sessionsQuery.isSuccess &&
    recordsQuery.isSuccess &&
    enrollmentsQuery.isSuccess;

  function initializeMarksFromData(key: string) {
    if (!sessionInput || rosterForDate.length === 0) return;
    const next: Record<string, AttendanceStatus> = {};
    const baseline: Record<string, AttendanceStatus> = {};
    if (pendingForCurrent) {
      const queuedByStudent = new Map(pendingForCurrent.records.map((record) => [record.student_id, record.status]));
      for (const student of rosterForDate) {
        const status = queuedByStudent.get(student.id) ?? 'present';
        next[student.id] = status;
        baseline[student.id] = status;
      }
    } else {
      for (const student of rosterForDate) {
        next[student.id] = existingHeld ? (recordByStudent.get(student.id) ?? 'present') : 'present';
      }
    }
    setMarks(next);
    setQueuedBaseline(pendingForCurrent ? baseline : null);
    setReasonNote(pendingForCurrent ? (pendingForCurrent.reason ?? '') : '');
    setFormError(null);
    setReloadPrompt(false);
    editedRef.current = false;
    loadedKeyRef.current = key;
  }

  // Load marks from the server whenever the chosen class or its data changes.
  // If the user has unsaved edits while fresh data arrives, ask before
  // replacing them.
  useEffect(() => {
    if (!dataReady) return;
    if (!sessionInput || rosterForDate.length === 0) {
      loadedKeyRef.current = null;
      return;
    }
    if (loadedKeyRef.current === loadKey) return;
    if (suppressInitRef.current) {
      // Our own save is refreshing sessions/records; the marks on screen are
      // already what was saved, so do not re-initialize them mid-refresh.
      loadedKeyRef.current = loadKey;
      return;
    }
    if (loadedKeyRef.current !== null && editedRef.current) {
      setReloadPrompt(true);
      return;
    }
    initializeMarksFromData(loadKey);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [dataReady, loadKey]);

  // Baseline = what the server currently has (or all-present for a new class).
  const baselineFor = (studentId: string): AttendanceStatus => {
    if (queuedBaseline) return queuedBaseline[studentId] ?? 'present';
    if (existingHeld) return recordByStudent.get(studentId) ?? 'present';
    return 'present';
  };

  // Summary counts -------------------------------------------------------------
  const counts = useMemo(() => {
    let present = 0;
    let absent = 0;
    let excused = 0;
    let od = 0;
    let medical = 0;
    for (const student of rosterForDate) {
      const status = marks[student.id] ?? 'present';
      if (status === 'present') present += 1;
      else if (status === 'absent') absent += 1;
      else {
        excused += 1;
        if (status === 'od') od += 1;
        else medical += 1;
      }
    }
    return { present, absent, excused, od, medical };
  }, [marks, rosterForDate]);

  const dirty = useMemo(
    () => rosterForDate.some((student) => (marks[student.id] ?? 'present') !== baselineFor(student.id)),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [marks, rosterForDate, queuedBaseline, existingHeld, recordByStudent],
  );
  const hasAnyRecord = recordByStudent.size > 0;
  const missingRecordsOnHeld = existingHeld && !hasAnyRecord;
  const canSave =
    Boolean(sectionId) &&
    Boolean(sessionInput) &&
    !customError &&
    rosterForDate.length > 0 &&
    (dirty || !existingHeld || !hasAnyRecord);

  const overviewByStudent = useMemo(
    () => new Map((overviewQuery.data?.students ?? []).map((s) => [s.student_id, s])),
    [overviewQuery.data],
  );
  const thresholds = {
    danger: overviewQuery.data?.threshold ?? settings.attendance_threshold,
    warning: overviewQuery.data?.warning_threshold ?? settings.warning_threshold,
  };

  const visibleRoster = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return rosterForDate;
    return rosterForDate.filter(
      (student) => student.full_name.toLowerCase().includes(q) || student.reg_no.toLowerCase().includes(q),
    );
  }, [rosterForDate, search]);

  const subjectLabel = (subjectId: string | null | undefined): string => {
    if (!subjectId) return 'Class';
    const subject = subjectById.get(subjectId);
    if (subject) return `${subject.name} · ${subject.code}`;
    return sessionSubjectCodes.get(subjectId) ?? 'Archived subject';
  };

  // State change dialog (cancel / holiday / reopen) ----------------------------
  const [stateDialog, setStateDialog] = useState<{
    status: SessionStatus;
    title: string;
    description: string;
    confirmLabel: string;
  } | null>(null);
  const [stateReason, setStateReason] = useState('');
  const [stateError, setStateError] = useState<string | null>(null);
  const [stateBusy, setStateBusy] = useState(false);

  function openStateDialog(status: SessionStatus) {
    setStateReason('');
    setStateError(null);
    if (status === 'cancelled') {
      setStateDialog({
        status,
        title: 'Cancel this class?',
        description:
          'A cancelled class is not counted as held, so it never lowers anyone’s attendance. Students see it as cancelled in their history.',
        confirmLabel: 'Cancel class',
      });
    } else if (status === 'holiday') {
      setStateDialog({
        status,
        title: 'Mark this class as a holiday?',
        description: 'Use this when the class was called off for a holiday. It is not counted as held.',
        confirmLabel: 'Mark holiday',
      });
    } else {
      setStateDialog({
        status,
        title: 'Reopen this class?',
        description: 'The class will count as held again. You can then mark attendance as usual.',
        confirmLabel: 'Reopen class',
      });
    }
  }

  async function submitStateChange() {
    if (!sectionId || !sessionInput || !stateDialog) return;
    if (stateReason.trim().length < 3) {
      setStateError('Give a short reason (at least 3 characters).');
      return;
    }
    setStateBusy(true);
    setStateError(null);
    try {
      await setSessionState(sectionId, sessionInput, stateDialog.status, stateReason.trim());
      toast(
        stateDialog.status === 'cancelled'
          ? 'Class cancelled. It no longer counts toward attendance.'
          : stateDialog.status === 'holiday'
            ? 'Class marked as a holiday.'
            : 'Class reopened. You can mark attendance now.',
        'success',
      );
      setStateDialog(null);
      editedRef.current = false;
      setQueuedBaseline(null);
      await invalidateAttendanceQueries(queryClient);
    } catch (error) {
      if (isNetworkError(error)) {
        setStateError('You appear to be offline. Connect to the internet and try again.');
      } else {
        setStateError(errorMessage(error, 'Could not update this class.'));
      }
    } finally {
      setStateBusy(false);
    }
  }

  // Save ----------------------------------------------------------------------
  function handleSave() {
    if (!sectionId || !profile || !sessionInput || !canSave) return;
    if (customError) {
      setFormError(customError);
      return;
    }
    if (existingHeld && dirty && hasAnyRecord) {
      const changedCount = rosterForDate.filter(
        (student) => (marks[student.id] ?? 'present') !== baselineFor(student.id),
      ).length;
      setConfirmingSave({ changedCount });
      return;
    }
    void performSave();
  }

  async function performSave() {
    if (!sectionId || !profile || !sessionInput || !canSave) return;
    if (customError) {
      setFormError(customError);
      return;
    }
    setFormError(null);
    const records: AttendanceRowInput[] = rosterForDate.map((student) => ({
      student_id: student.id,
      status: marks[student.id] ?? 'present',
    }));
    const reason = existingHeld && dirty ? reasonNote.trim() || null : null;

    const queueForLater = async () => {
      suppressInitRef.current = true;
      try {
        await queuePendingMark({ sectionId, session: sessionInput, records, reason, markedBy: profile.id });
        const snapshot: Record<string, AttendanceStatus> = {};
        for (const r of records) snapshot[r.student_id] = r.status;
        setQueuedBaseline(snapshot);
        editedRef.current = false;
        await queryClient.invalidateQueries({ queryKey: ['pending-marks'] });
        toast('Saved on this device. It will sync automatically when you are back online.', 'info');
      } catch (queueError) {
        setFormError(errorMessage(queueError, 'Could not save the attendance on this device.'));
      } finally {
        suppressInitRef.current = false;
      }
    };

    if (typeof navigator !== 'undefined' && navigator.onLine === false) {
      setSaving(true);
      try {
        await queueForLater();
      } finally {
        setSaving(false);
      }
      return;
    }

    setSaving(true);
    suppressInitRef.current = true;
    try {
      const result = await saveAttendanceBatch(sectionId, sessionInput, records, reason);
      toast(
        result.changed_records > 0 || !existingHeld
          ? `Attendance saved for ${formatDate(date, 'short')}, period ${sessionInput.period_no}.`
          : 'No changes to save.',
        'success',
      );
      editedRef.current = false;
      setQueuedBaseline(null);
      setReasonNote('');
      await invalidateAttendanceQueries(queryClient);
    } catch (error) {
      if (isNetworkError(error)) {
        await queueForLater();
      } else {
        setFormError(errorMessage(error, 'Could not save attendance.'));
      }
    } finally {
      suppressInitRef.current = false;
      setSaving(false);
    }
  }

  function setAllVisible(status: AttendanceStatus) {
    editedRef.current = true;
    setMarks((prev) => {
      const next = { ...prev };
      for (const student of visibleRoster) next[student.id] = status;
      return next;
    });
  }

  // No section yet -------------------------------------------------------------
  if (profile && profile.section_id === null) {
    return (
      <div>
        <PageHeading eyebrow="Representative" title="Mark attendance" />
        <Card>
          <div className="p-6">
            <Notice tone="warning">
              Your representative account is not attached to a section yet. Ask the admin to assign you to your section
              before marking attendance.
            </Notice>
          </div>
        </Card>
      </div>
    );
  }

  const loading =
    !dataReady ||
    subjectsQuery.isLoading ||
    timetableQuery.isLoading ||
    rosterQuery.isLoading ||
    enrollmentsQuery.isLoading ||
    sessionsQuery.isLoading ||
    recordsQuery.isLoading;

  if (
    subjectsQuery.isError ||
    timetableQuery.isError ||
    rosterQuery.isError ||
    enrollmentsQuery.isError ||
    sessionsQuery.isError ||
    recordsQuery.isError
  ) {
    return (
      <div>
        <PageHeading eyebrow="Representative" title="Mark attendance" />
        <ErrorState
          message="Your section could not be loaded."
          onRetry={() => {
            void subjectsQuery.refetch();
            void rosterQuery.refetch();
            void timetableQuery.refetch();
            void enrollmentsQuery.refetch();
            void sessionsQuery.refetch();
            void recordsQuery.refetch();
          }}
        />
      </div>
    );
  }

  const sessionStatus = existingSession?.status ?? null;
  const pendingCount = pendingQuery.data?.length ?? 0;
  const closed = sessionStatus === 'cancelled' || sessionStatus === 'holiday';
  const headingSubjectId = sessionInput?.subject_id ?? null;

  return (
    <div className="space-y-6">
      <PageHeading
        eyebrow="Representative"
        title="Mark attendance"
        subtitle="Pick the class, adjust anyone who was absent, then save. Only held classes count."
      />

      {pendingCount > 0 ? (
        <Notice tone="warning">
          <span className="inline-flex items-start gap-2">
            <CloudOff aria-hidden className="mt-0.5 size-4 shrink-0" />
            <span>
              {pendingCount} attendance {pendingCount === 1 ? 'batch is' : 'batches are'} saved on this device and waiting to
              sync. Keep the app open — they will be sent automatically when you are back online.
            </span>
          </span>
        </Notice>
      ) : null}

      {/* Date chooser */}
      <Card className="flex flex-wrap items-center gap-3 p-3.5 sm:p-4">
        <div className="flex items-center gap-1.5">
          <IconButton label="Previous day" onClick={() => setDate((d) => addDays(d, -1))}>
            <ChevronLeft aria-hidden className="size-4.5" />
          </IconButton>
          <div className="min-w-0 px-1">
            <p className="font-display text-lg leading-tight font-bold text-ink">{relativeDayLabel(date, today)}</p>
            <p className="text-sm text-muted">{formatDate(date, 'weekday')}</p>
          </div>
          <IconButton label="Next day" onClick={() => setDate((d) => addDays(d, 1))} disabled={date >= today}>
            <ChevronRight aria-hidden className="size-4.5" />
          </IconButton>
        </div>
        <div className="ml-auto flex flex-wrap items-center gap-2">
          <label htmlFor="mark-date" className="sr-only">
            Choose a date
          </label>
          <Input
            id="mark-date"
            type="date"
            value={date}
            max={today}
            onChange={(e) => {
              if (e.target.value) setDate(e.target.value);
            }}
            className="w-auto min-w-40"
          />
          {date !== today ? (
            <Button variant="secondary" size="sm" icon={RotateCcw} onClick={() => setDate(today)}>
              Today
            </Button>
          ) : null}
        </div>
      </Card>

      {holiday ? (
        <Notice tone="warning">
          <span className="inline-flex items-start gap-2">
            <CalendarDays aria-hidden className="mt-0.5 size-4 shrink-0" />
            <span>
              <strong>{holiday.title}</strong> is marked as a holiday on {formatDate(date, 'medium')}. You can still mark a
              class if one was actually held.
            </span>
          </span>
        </Notice>
      ) : null}

      {loading ? (
        <div className="space-y-4">
          <Skeleton className="h-20 w-full rounded-2xl" />
          <SkeletonCard lines={5} />
        </div>
      ) : (
        <>
          {/* Class chooser */}
          <section aria-labelledby="class-picker-heading">
            <SectionTitle title="Which class?" subtitle={`Timetable periods for ${formatDate(date, 'weekday')}.`} />
            <div
              id="class-picker-heading"
              className="scrollbar-none -mx-4 flex gap-2.5 overflow-x-auto px-4 pb-1 sm:mx-0 sm:flex-wrap sm:px-0"
            >
              {slotsForDay.map((slot) => {
                const active = effectiveSelection.kind === 'slot' && effectiveSelection.slotId === slot.id;
                const subject = subjectById.get(slot.subject_id);
                const existing = (sessionsQuery.data ?? []).find((s) => s.period_no === slot.period_no);
                const state = existing?.status;
                return (
                  <button
                    key={slot.id}
                    type="button"
                    aria-pressed={active}
                    onClick={() => setSelection({ kind: 'slot', slotId: slot.id })}
                    className={cx(
                      'min-w-[10.5rem] shrink-0 rounded-xl border px-3.5 py-3 text-left transition-colors duration-100',
                      active ? 'border-accent bg-accent-soft' : 'border-line bg-surface hover:border-line-strong',
                    )}
                  >
                    <span className="flex items-center justify-between gap-2">
                      <span className={cx('tnum text-xs font-semibold', active ? 'text-accent' : 'text-muted')}>
                        Period {slot.period_no}
                      </span>
                      {state === 'held' ? (
                        <span className="inline-flex items-center gap-1 text-[0.6875rem] font-bold text-safe">
                          <CheckCircle2 aria-hidden className="size-3.5" /> Saved
                        </span>
                      ) : state === 'cancelled' || state === 'holiday' ? (
                        <span className="text-[0.6875rem] font-bold text-warning">
                          {state === 'holiday' ? 'Holiday' : 'Cancelled'}
                        </span>
                      ) : null}
                    </span>
                    <span className="mt-1 block truncate text-[0.9375rem] font-semibold text-ink">
                      {subject?.name ?? 'Archived subject'}
                    </span>
                    <span className="mt-0.5 flex items-center gap-2 text-xs text-muted">
                      <span className="tnum">{formatTimeRange(slot.start_time, slot.end_time)}</span>
                      {slot.room ? (
                        <span className="inline-flex items-center gap-0.5">
                          <MapPin aria-hidden className="size-3" /> {slot.room}
                        </span>
                      ) : null}
                    </span>
                  </button>
                );
              })}
              <button
                type="button"
                aria-pressed={effectiveSelection.kind === 'custom'}
                onClick={() => setSelection({ kind: 'custom' })}
                className={cx(
                  'min-w-[9rem] shrink-0 rounded-xl border border-dashed px-3.5 py-3 text-left transition-colors duration-100',
                  effectiveSelection.kind === 'custom'
                    ? 'border-accent bg-accent-soft'
                    : 'border-line-strong bg-surface hover:border-accent',
                )}
              >
                <span
                  className={cx(
                    'text-xs font-semibold',
                    effectiveSelection.kind === 'custom' ? 'text-accent' : 'text-muted',
                  )}
                >
                  Not on timetable
                </span>
                <span className="mt-1 block text-[0.9375rem] font-semibold text-ink">Extra / substitute class</span>
                <span className="mt-0.5 block text-xs text-muted">Pick subject &amp; period</span>
              </button>
            </div>
            {slotsForDay.length === 0 ? (
              <p className="mt-2 px-1 text-sm text-muted">
                No timetable periods on {formatDate(date, 'weekday')}. Use “Extra / substitute class” if a class was held.
              </p>
            ) : null}

            {effectiveSelection.kind === 'custom' ? (
              <Card className="mt-4 p-5">
                <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
                  <Field label="Subject" htmlFor="custom-subject" className="sm:col-span-2">
                    <Select
                      id="custom-subject"
                      value={customEffective.subjectId}
                      onChange={(e) =>
                        setCustom((prev) => {
                          const wasValid = Boolean(prev.subjectId && subjectById.has(prev.subjectId));
                          return {
                            ...prev,
                            subjectId: e.target.value,
                            periodNo: wasValid ? prev.periodNo : suggestedPeriod,
                          };
                        })
                      }
                    >
                      {subjects.length === 0 ? <option value="">No active subjects</option> : null}
                      {subjects.map((subject) => (
                        <option key={subject.id} value={subject.id}>
                          {subject.code} — {subject.name}
                        </option>
                      ))}
                    </Select>
                  </Field>
                  <Field label="Period" htmlFor="custom-period">
                    <Select
                      id="custom-period"
                      value={customEffective.periodNo}
                      onChange={(e) =>
                        setCustom((prev) => {
                          const wasValid = Boolean(prev.subjectId && subjectById.has(prev.subjectId));
                          return {
                            ...prev,
                            subjectId: wasValid ? prev.subjectId : (subjects[0]?.id ?? ''),
                            periodNo: e.target.value,
                          };
                        })
                      }
                    >
                      {Array.from({ length: 12 }, (_, i) => i + 1).map((n) => (
                        <option key={n} value={String(n)}>
                          Period {n}
                        </option>
                      ))}
                    </Select>
                  </Field>
                  <Field label="Room (optional)" htmlFor="custom-room">
                    <Input
                      id="custom-room"
                      value={customEffective.room}
                      onChange={(e) => setCustom((prev) => ({ ...prev, room: e.target.value }))}
                      maxLength={40}
                      placeholder="e.g. B-204"
                      autoComplete="off"
                    />
                  </Field>
                  <Field label="Start time (optional)" htmlFor="custom-start">
                    <Input
                      id="custom-start"
                      type="time"
                      value={customEffective.startTime}
                      onChange={(e) => setCustom((prev) => ({ ...prev, startTime: e.target.value }))}
                    />
                  </Field>
                  <Field label="End time (optional)" htmlFor="custom-end">
                    <Input
                      id="custom-end"
                      type="time"
                      value={customEffective.endTime}
                      onChange={(e) => setCustom((prev) => ({ ...prev, endTime: e.target.value }))}
                    />
                  </Field>
                  <div className="flex items-end pb-1 sm:col-span-2">
                    <Switch
                      label="Substitute class"
                      description="Tick if this class replaced another period or teacher."
                      checked={customEffective.isSubstitute}
                      onChange={(next) => setCustom((prev) => ({ ...prev, isSubstitute: next }))}
                    />
                  </div>
                </div>
                {customError ? (
                  <p className="error-text" role="alert">
                    {customError}
                  </p>
                ) : null}
              </Card>
            ) : null}
          </section>

          {/* Editor */}
          {!sessionInput ? (
            <Card>
              <div className="flex flex-col items-center gap-2 px-5 py-10 text-center">
                <Users aria-hidden className="size-8 text-muted" />
                <p className="font-display text-lg font-semibold text-ink">Choose a class to start</p>
                <p className="max-w-sm text-sm text-muted">Pick a timetable period above, or add an extra class.</p>
              </div>
            </Card>
          ) : rosterForDate.length === 0 ? (
            <Card>
              <div className="flex flex-col items-center gap-2 px-5 py-10 text-center">
                <Users aria-hidden className="size-8 text-muted" />
                <p className="font-display text-lg font-semibold text-ink">No students enrolled on this date</p>
                <p className="max-w-sm text-sm text-muted">
                  Nobody was enrolled in your section on {formatDate(date, 'medium')}. Pick another date or ask the admin to
                  check the roster.
                </p>
              </div>
            </Card>
          ) : (
            <section aria-labelledby="roster-heading" className="space-y-4">
              {!closed ? (
                <div aria-label="Live attendance totals" className="grid grid-cols-4 gap-2">
                  <div className="flex flex-col items-center rounded-xl bg-safe-soft px-2 py-2 text-safe">
                    <span className="tnum text-base leading-[22px] font-semibold">{counts.present}</span>
                    <span className="text-xs leading-4 font-medium">Present</span>
                  </div>
                  <div className="flex flex-col items-center rounded-xl bg-danger-soft px-2 py-2 text-danger">
                    <span className="tnum text-base leading-[22px] font-semibold">{counts.absent}</span>
                    <span className="text-xs leading-4 font-medium">Absent</span>
                  </div>
                  <div className="flex flex-col items-center rounded-xl bg-warning-soft px-2 py-2 text-warning">
                    <span className="tnum text-base leading-[22px] font-semibold">{counts.od}</span>
                    <span className="text-xs leading-4 font-medium">OD</span>
                  </div>
                  <div className="flex flex-col items-center rounded-xl bg-accent-soft px-2 py-2 text-accent">
                    <span className="tnum text-base leading-[22px] font-semibold">{counts.medical}</span>
                    <span className="text-xs leading-4 font-medium">Medical</span>
                  </div>
                </div>
              ) : null}
              <Card className="overflow-hidden">
                <div className="border-b border-line px-4 py-3.5 sm:px-5">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-muted">
                        Period {sessionInput.period_no} · {formatDate(date, 'weekday')}
                      </p>
                      <h2 id="roster-heading" className="mt-0.5 text-lg leading-6 font-semibold">
                        {subjectLabel(headingSubjectId)}
                      </h2>
                      <p className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-muted">
                        {sessionInput.start_time && sessionInput.end_time ? (
                          <span className="inline-flex items-center gap-1">
                            <Clock aria-hidden className="size-3.5" />
                            {formatTimeRange(sessionInput.start_time, sessionInput.end_time)}
                          </span>
                        ) : null}
                        {sessionInput.room ? (
                          <span className="inline-flex items-center gap-1">
                            <MapPin aria-hidden className="size-3.5" /> {sessionInput.room}
                          </span>
                        ) : null}
                        {sessionInput.is_substitute ? <Badge tone="accent">Substitute</Badge> : null}
                      </p>
                    </div>
                    <div className="flex shrink-0 flex-wrap items-center gap-2">
                      {sessionStatus === 'held' ? (
                        <Badge tone="safe" dot>
                          {missingRecordsOnHeld ? 'Held · not marked' : 'Held · saved'}
                        </Badge>
                      ) : sessionStatus === 'cancelled' ? (
                        <Badge tone="warning" dot>
                          Cancelled
                        </Badge>
                      ) : sessionStatus === 'holiday' ? (
                        <Badge tone="warning" dot>
                          Holiday
                        </Badge>
                      ) : (
                        <Badge tone="accent" dot>
                          Not marked yet
                        </Badge>
                      )}
                    </div>
                  </div>

                  {existingSession && existingSession.subject_id !== sessionInput.subject_id ? (
                    <Notice tone="warning" className="mt-3">
                      Period {sessionInput.period_no} already has a session for {subjectLabel(existingSession.subject_id)}.
                      Saving will replace it with {subjectLabel(sessionInput.subject_id)}.
                    </Notice>
                  ) : null}
                </div>

                {closed ? (
                  <div className="bg-warning-soft/50 px-4 py-4 sm:px-5">
                    <div className="flex flex-wrap items-start justify-between gap-3">
                      <div className="flex min-w-0 items-start gap-2.5">
                        <Ban aria-hidden className="mt-0.5 size-4.5 shrink-0 text-warning" />
                        <div className="text-sm text-ink">
                          <p className="font-semibold">
                            This class is marked as {sessionStatus === 'holiday' ? 'a holiday' : 'cancelled'}.
                          </p>
                          <p className="mt-0.5 text-ink-2">
                            It is not counted as held, so nobody’s attendance is affected. Reopen it if the class actually
                            happened.
                          </p>
                        </div>
                      </div>
                      <Button variant="secondary" size="sm" icon={RotateCcw} onClick={() => openStateDialog('held')}>
                        Reopen class
                      </Button>
                    </div>
                  </div>
                ) : (
                  <>
                    {queuedBaseline ? (
                      <Notice tone="warning" className="m-4">
                        This batch is saved on this device and waiting to sync. It will be sent automatically when you are
                        back online.
                      </Notice>
                    ) : null}
                    {formError ? (
                      <Notice tone="danger" role="alert" className="m-4">
                        {formError}
                      </Notice>
                    ) : null}
                    {missingRecordsOnHeld ? (
                      <Notice tone="accent" className="m-4">
                        This class is held but has no marks yet. Everyone starts as present — change anyone who was absent,
                        then save.
                      </Notice>
                    ) : null}

                    {/* Tools */}
                    <div className="flex flex-col gap-3 border-b border-line px-4 py-3.5 sm:px-5">
                      <div className="flex flex-wrap items-center gap-2">
                        <div className="relative min-w-[12rem] flex-1">
                          <Search
                            aria-hidden
                            className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted"
                          />
                          <label htmlFor="roster-search" className="sr-only">
                            Search students
                          </label>
                          <Input
                            id="roster-search"
                            value={search}
                            onChange={(e) => setSearch(e.target.value)}
                            placeholder="Search name or register number"
                            className="min-h-12 rounded-full pl-10"
                            autoComplete="off"
                          />
                        </div>
                        <div className="flex flex-wrap items-center gap-2">
                          <Button
                            variant="soft"
                            size="sm"
                            onClick={() => setAllVisible('present')}
                            disabled={visibleRoster.length === 0 || saving}
                          >
                            Mark all present
                          </Button>
                          <Button
                            variant="secondary"
                            size="sm"
                            onClick={() => setAllVisible('absent')}
                            disabled={visibleRoster.length === 0 || saving}
                          >
                            All absent
                          </Button>
                        </div>
                      </div>
                      <div className="tnum flex flex-wrap items-center gap-x-4 gap-y-1 text-sm">
                        <span className="font-semibold text-safe">{counts.present} present</span>
                        <span className="font-semibold text-danger">{counts.absent} absent</span>
                        <span className="font-semibold text-warning">{counts.od} OD</span>
                        <span className="font-semibold text-accent">{counts.medical} medical</span>
                        <span className="text-muted">
                          {rosterForDate.length} students
                          {search.trim() ? ` · showing ${visibleRoster.length}` : ''}
                        </span>
                      </div>
                      {search.trim() ? (
                        <p className="text-xs text-muted">
                          “All present” and “All absent” only change the {visibleRoster.length} students shown. Saving still
                          records everyone.
                        </p>
                      ) : null}
                    </div>

                    {visibleRoster.length === 0 ? (
                      <div className="px-5 py-8 text-center text-sm text-muted">
                        No student matches “{search.trim()}”.
                      </div>
                    ) : (
                      <ul className="divide-y divide-line">
                        {visibleRoster.map((student) => {
                          const status = marks[student.id] ?? 'present';
                          const base = baselineFor(student.id);
                          const changed = status !== base;
                          const ov = overviewByStudent.get(student.id);
                          const percent = ov ? attendancePercentRounded(ov.attended, ov.total) : null;
                          const state = ov ? riskState(ov.attended, ov.total, thresholds) : 'neutral';
                          const rowNumber = rosterForDate.findIndex((s) => s.id === student.id) + 1;
                          return (
                            <li
                              key={student.id}
                              className={cx(
                                'flex flex-col gap-2.5 px-4 py-3 sm:flex-row sm:items-center sm:gap-4 sm:px-5',
                                changed && 'bg-accent-soft/25',
                                student.id === profile?.id && !changed && 'bg-bg-tint',
                              )}
                            >
                              <div className="flex min-w-0 flex-1 items-center gap-3">
                                <span className="tnum hidden w-6 shrink-0 text-right font-mono text-xs font-medium text-muted sm:block">
                                  {rowNumber}
                                </span>
                                <div className="min-w-0 flex-1">
                                  <p className="flex flex-wrap items-center gap-x-2 gap-y-0.5 text-base leading-[22px] font-semibold text-ink">
                                    <span className="min-w-0 break-words">{student.full_name}</span>
                                    {student.role !== 'student' ? (
                                      <Badge tone="accent">{student.role === 'lr' ? 'LR' : 'CR'}{student.id === profile?.id ? ' · You' : ''}</Badge>
                                    ) : student.id === profile?.id ? (
                                      <Badge tone="accent">You</Badge>
                                    ) : null}
                                    {changed ? (
                                      <span className="text-xs font-semibold text-accent">Changed</span>
                                    ) : null}
                                  </p>
                                  <div className="mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted">
                                    <span className="font-mono">{student.reg_no}</span>
                                    {ov && ov.total > 0 ? (
                                      <RiskPill state={state} percent={percent} showLabel={false} size="sm" />
                                    ) : (
                                      <span>No classes held yet</span>
                                    )}
                                  </div>
                                </div>
                              </div>
                              <MarkPicker
                                studentName={student.full_name}
                                value={status}
                                disabled={saving}
                                onChange={(next) => {
                                  editedRef.current = true;
                                  setMarks((prev) => ({ ...prev, [student.id]: next }));
                                }}
                              />
                            </li>
                          );
                        })}
                      </ul>
                    )}
                  </>
                )}
              </Card>

              {!closed ? (
                <>
                  {existingHeld && dirty && !queuedBaseline ? (
                    <Card className="p-4 sm:p-5">
                      <Field
                        label="Reason for changing saved attendance (optional)"
                        htmlFor="reason-note"
                        hint="Goes into the audit log so everyone can see why a saved mark changed."
                      >
                        <Input
                          id="reason-note"
                          value={reasonNote}
                          onChange={(e) => {
                            editedRef.current = true;
                            setReasonNote(e.target.value);
                          }}
                          maxLength={300}
                          placeholder="e.g. Roll number skipped by mistake"
                          autoComplete="off"
                        />
                      </Field>
                    </Card>
                  ) : null}

                  <div className="sticky bottom-[calc(4.5rem+env(safe-area-inset-bottom))] z-20 lg:bottom-4">
                    <Card className={cx('flex flex-wrap items-center justify-between gap-3 p-3.5 shadow-lift sm:px-5', dirty && 'border-warning')}>
                      <div className="flex min-w-0 items-start gap-2 text-sm">
                        {dirty ? <span aria-hidden className="mt-1.5 size-2 shrink-0 rounded-full bg-warning" /> : null}
                        <div>
                          <p className="font-semibold text-ink">
                            {dirty
                              ? 'Unsaved changes'
                              : existingHeld && !missingRecordsOnHeld
                                ? 'All changes saved'
                                : `${counts.present}/${rosterForDate.length} present`}
                          </p>
                          <p className="text-xs text-muted">
                            {dirty
                              ? `${counts.present}/${rosterForDate.length} present · Save to update percentages and alerts.`
                              : existingHeld && !missingRecordsOnHeld
                                ? 'Change a mark to enable saving.'
                                : 'Everyone is marked present. Save to record this class.'}
                          </p>
                        </div>
                      </div>
                      <div className="flex flex-wrap items-center gap-2">
                        <Button
                          variant="ghost"
                          size="sm"
                          icon={Ban}
                          onClick={() => openStateDialog('cancelled')}
                          disabled={saving}
                        >
                          Cancel class
                        </Button>
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => openStateDialog('holiday')}
                          disabled={saving}
                        >
                          Holiday
                        </Button>
                        <Button icon={Save} loading={saving} disabled={!canSave} onClick={() => void handleSave()}>
                          {existingHeld && !missingRecordsOnHeld ? 'Save changes' : 'Save attendance'}
                        </Button>
                      </div>
                    </Card>
                  </div>
                </>
              ) : null}
            </section>
          )}
        </>
      )}

      {/* Cancel / holiday / reopen dialog */}
      <Modal
        open={Boolean(stateDialog)}
        onClose={() => {
          if (!stateBusy) setStateDialog(null);
        }}
        title={stateDialog?.title ?? ''}
        description={stateDialog?.description}
        size="sm"
        footer={
          <>
            <Button variant="ghost" onClick={() => setStateDialog(null)} disabled={stateBusy}>
              Never mind
            </Button>
            <Button
              variant={stateDialog?.status === 'cancelled' || stateDialog?.status === 'holiday' ? 'danger' : 'primary'}
              loading={stateBusy}
              onClick={() => void submitStateChange()}
            >
              {stateDialog?.confirmLabel ?? 'Confirm'}
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          {stateError ? (
            <Notice tone="danger" role="alert">
              {stateError}
            </Notice>
          ) : null}
          <Field label="Reason" htmlFor="state-reason" hint="Required. Saved in the audit log.">
            <Textarea
              id="state-reason"
              value={stateReason}
              onChange={(e) => setStateReason(e.target.value)}
              rows={3}
              maxLength={300}
              placeholder={
                stateDialog?.status === 'held'
                  ? 'e.g. Class was held after all'
                  : stateDialog?.status === 'holiday'
                    ? 'e.g. Public holiday declared by the college'
                    : 'e.g. Faculty on duty leave'
              }
            />
          </Field>
        </div>
      </Modal>

      {/* Confirm overwriting saved attendance */}
      <Modal
        open={Boolean(confirmingSave)}
        onClose={() => {
          if (!saving) setConfirmingSave(null);
        }}
        title="Update saved attendance?"
        description="This class already has saved attendance. The changes below will replace the saved marks."
        size="sm"
        footer={
          <>
            <Button variant="ghost" onClick={() => setConfirmingSave(null)} disabled={saving}>
              Never mind
            </Button>
            <Button
              loading={saving}
              onClick={() => {
                setConfirmingSave(null);
                void performSave();
              }}
            >
              Save changes
            </Button>
          </>
        }
      >
        <Notice tone="warning">
          {confirmingSave?.changedCount ?? 0} student {confirmingSave?.changedCount === 1 ? 'mark' : 'marks'} will be
          changed. Students’ attendance percentages and alerts update straight away.
        </Notice>
      </Modal>

      {/* Fresh server data arrived while editing */}
      <Modal
        open={reloadPrompt}
        onClose={() => {
          loadedKeyRef.current = loadKey;
          setReloadPrompt(false);
        }}
        title="Attendance changed elsewhere"
        description="This class was updated on the server while you were editing. Load the latest saved marks or keep your current edits."
        size="sm"
        footer={
          <>
            <Button
              variant="ghost"
              onClick={() => {
                loadedKeyRef.current = loadKey;
                setReloadPrompt(false);
              }}
            >
              Keep editing
            </Button>
            <Button
              onClick={() => {
                initializeMarksFromData(loadKey);
              }}
            >
              Load latest
            </Button>
          </>
        }
      >
        <Notice tone="accent">
          Loading the latest marks discards the changes you have not saved yet.
        </Notice>
      </Modal>
    </div>
  );
}
