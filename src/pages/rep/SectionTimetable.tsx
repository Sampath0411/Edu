import { useMemo, useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { BookOpen, CalendarDays, Clock, MapPin, Pencil, Plus, Trash2, UserRound } from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  Notice,
  SectionTitle,
  Select,
  SkeletonCard,
  cx,
} from '../../components/ui';
import { ConfirmDialog, Modal, useToast } from '../../components/overlays';
import { queryKeys, useSectionSubjects, useTimetable } from '../../hooks/queries';
import { errorMessage, repDeleteTimetableSlot, repSaveSubject, repSaveTimetableSlot } from '../../lib/api';
import { WEEKDAYS, formatTimeRange, toTimeInput } from '../../lib/dates';
import { TIME_RE } from '../../lib/validation';
import type { Subject, TimetableSlot } from '../../types';

interface SubjectDraft {
  id: string | null;
  name: string;
  code: string;
  faculty: string;
}

const EMPTY_SUBJECT: SubjectDraft = { id: null, name: '', code: '', faculty: '' };

interface SlotDraft {
  slotId: string | null;
  subjectId: string;
  dayOfWeek: string;
  periodNo: string;
  startTime: string;
  endTime: string;
  room: string;
}

const EMPTY_SLOT: SlotDraft = {
  slotId: null,
  subjectId: '',
  dayOfWeek: '1',
  periodNo: '1',
  startTime: '09:00',
  endTime: '10:00',
  room: '',
};

const PERIODS = Array.from({ length: 12 }, (_, index) => index + 1);

function slotDay(slot: TimetableSlot): string {
  return WEEKDAYS[slot.day_of_week - 1] ?? `Day ${slot.day_of_week}`;
}

/**
 * Timetable editor for CR/LR accounts. Every mutation goes through a
 * security-definer RPC scoped to the representative's own section.
 */
export function SectionTimetable({ sectionId }: { sectionId: string }) {
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const timetableQuery = useTimetable(sectionId);
  const subjectsQuery = useSectionSubjects(sectionId, false);

  const [subjectDraft, setSubjectDraft] = useState<SubjectDraft | null>(null);
  const [subjectError, setSubjectError] = useState<string | null>(null);
  const [slotDraft, setSlotDraft] = useState<SlotDraft | null>(null);
  const [slotError, setSlotError] = useState<string | null>(null);
  const [slotToDelete, setSlotToDelete] = useState<{ slot: TimetableSlot; subject: Subject | null } | null>(null);

  const subjects = useMemo(() => subjectsQuery.data ?? [], [subjectsQuery.data]);
  const activeSubjects = useMemo(() => subjects.filter((subject) => subject.is_active), [subjects]);
  const subjectMap = useMemo(() => new Map(subjects.map((subject) => [subject.id, subject])), [subjects]);

  const slotsByDay = useMemo(() => {
    const groups: Record<number, { slot: TimetableSlot; subject: Subject | null }[]> = {};
    for (let day = 1; day <= 7; day += 1) groups[day] = [];
    for (const slot of timetableQuery.data ?? []) {
      if (groups[slot.day_of_week]) {
        groups[slot.day_of_week].push({ slot, subject: subjectMap.get(slot.subject_id) ?? null });
      }
    }
    for (let day = 1; day <= 7; day += 1) groups[day].sort((a, b) => a.slot.period_no - b.slot.period_no || a.slot.start_time.localeCompare(b.slot.start_time));
    return groups;
  }, [timetableQuery.data, subjectMap]);

  const daysWithSlots = useMemo(
    () => [1, 2, 3, 4, 5, 6, 7].filter((day) => (slotsByDay[day]?.length ?? 0) > 0),
    [slotsByDay],
  );

  const saveSubjectMutation = useMutation({
    mutationFn: (draft: SubjectDraft) =>
      repSaveSubject(draft.id, draft.name.trim(), draft.code.trim().toUpperCase(), draft.faculty.trim() || null),
    onSuccess: async (saved, draft) => {
      toast(draft.id ? 'Subject updated.' : 'Subject added.', 'success');
      setSubjectDraft(null);
      setSubjectError(null);
      await queryClient.invalidateQueries({ queryKey: queryKeys.subjects(sectionId) });
      // If a slot form is open for a newly added subject, select it automatically.
      setSlotDraft((current) => {
        if (!current || current.subjectId || draft.id) return current;
        return { ...current, subjectId: saved.id };
      });
    },
    onError: (error) => setSubjectError(errorMessage(error, 'Could not save the subject.')),
  });

  const saveSlotMutation = useMutation({
    mutationFn: (draft: SlotDraft) =>
      repSaveTimetableSlot({
        slotId: draft.slotId,
        subjectId: draft.subjectId,
        dayOfWeek: Number(draft.dayOfWeek),
        periodNo: Number(draft.periodNo),
        startTime: draft.startTime,
        endTime: draft.endTime,
        room: draft.room.trim() || null,
      }),
    onSuccess: async (_data, draft) => {
      toast(draft.slotId ? 'Class updated.' : 'Class added to the timetable.', 'success');
      setSlotDraft(null);
      setSlotError(null);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.timetable(sectionId) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.subjects(sectionId) }),
      ]);
    },
    onError: (error) => setSlotError(errorMessage(error, 'Could not save this class.')),
  });

  const deleteSlotMutation = useMutation({
    mutationFn: (slotId: string) => repDeleteTimetableSlot(slotId),
    onSuccess: async () => {
      toast('Class removed from the timetable.', 'success');
      setSlotToDelete(null);
      await queryClient.invalidateQueries({ queryKey: queryKeys.timetable(sectionId) });
    },
    onError: (error) => {
      toast(errorMessage(error, 'Could not remove the class.'), 'error');
      setSlotToDelete(null);
    },
  });

  function openAddSlot(day?: number) {
    if (activeSubjects.length === 0) {
      toast('Add a subject first, then add periods to the timetable.', 'info');
      return;
    }
    setSlotError(null);
    setSlotDraft({
      ...EMPTY_SLOT,
      subjectId: activeSubjects[0].id,
      dayOfWeek: String(day ?? 1),
    });
  }

  function openEditSlot(slot: TimetableSlot) {
    setSlotError(null);
    setSlotDraft({
      slotId: slot.id,
      subjectId: slot.subject_id,
      dayOfWeek: String(slot.day_of_week),
      periodNo: String(slot.period_no),
      startTime: toTimeInput(slot.start_time),
      endTime: toTimeInput(slot.end_time),
      room: slot.room ?? '',
    });
  }

  function submitSlot(event: FormEvent) {
    event.preventDefault();
    if (!slotDraft) return;
    setSlotError(null);
    if (!slotDraft.subjectId) {
      setSlotError('Choose a subject.');
      return;
    }
    if (!TIME_RE.test(slotDraft.startTime) || !TIME_RE.test(slotDraft.endTime)) {
      setSlotError('Enter a valid start and end time.');
      return;
    }
    if (slotDraft.endTime <= slotDraft.startTime) {
      setSlotError('The end time must be after the start time.');
      return;
    }
    if (slotDraft.room.trim().length > 40) {
      setSlotError('Room must be 40 characters or fewer.');
      return;
    }
    saveSlotMutation.mutate(slotDraft);
  }

  function submitSubject(event: FormEvent) {
    event.preventDefault();
    if (!subjectDraft) return;
    setSubjectError(null);
    const name = subjectDraft.name.trim();
    const code = subjectDraft.code.trim().toUpperCase();
    if (name.length < 1 || name.length > 120) {
      setSubjectError('Subject name must be 1-120 characters.');
      return;
    }
    if (!/^[A-Z0-9][A-Z0-9._-]{1,15}$/.test(code)) {
      setSubjectError('Subject code must be 2-16 characters using letters, numbers, dot, underscore or hyphen.');
      return;
    }
    if (subjectDraft.faculty.trim().length > 120) {
      setSubjectError('Faculty name must be 120 characters or fewer.');
      return;
    }
    saveSubjectMutation.mutate(subjectDraft);
  }

  const loading = timetableQuery.isLoading || subjectsQuery.isLoading;
  const loadError = timetableQuery.isError || subjectsQuery.isError;

  return (
    <div className="space-y-8">
      <Notice tone="accent">
        Changes apply to your section&apos;s timetable right away. Past attendance records stay exactly as they are.
      </Notice>

      {loadError ? (
        <ErrorState
          message="Your section timetable could not be loaded."
          onRetry={() => {
            void timetableQuery.refetch();
            void subjectsQuery.refetch();
          }}
        />
      ) : loading ? (
        <div className="space-y-4">
          <SkeletonCard lines={2} />
          <SkeletonCard lines={4} />
        </div>
      ) : (
        <>
          {/* Subjects */}
          <section aria-labelledby="rep-subjects-heading">
            <SectionTitle
              id="rep-subjects-heading"
              title="Subjects"
              subtitle="Courses taught in your section. Add one before scheduling its classes."
              action={
                <Button
                  variant="secondary"
                  size="sm"
                  icon={Plus}
                  onClick={() => {
                    setSubjectError(null);
                    setSubjectDraft({ ...EMPTY_SUBJECT });
                  }}
                >
                  Add subject
                </Button>
              }
            />
            <Card>
              {subjects.length === 0 ? (
                <EmptyState
                  icon={BookOpen}
                  title="No subjects yet"
                  description="Add your first subject, then add its periods to the weekly timetable."
                  action={
                    <Button
                      size="sm"
                      icon={Plus}
                      onClick={() => {
                        setSubjectError(null);
                        setSubjectDraft({ ...EMPTY_SUBJECT });
                      }}
                    >
                      Add subject
                    </Button>
                  }
                />
              ) : (
                <ul className="divide-y divide-line">
                  {subjects.map((subject) => (
                    <li key={subject.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3.5 sm:px-5">
                      <div className="min-w-0 flex-1 basis-52">
                        <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                          <p className="font-semibold text-ink">{subject.name}</p>
                          <Badge tone="outline">{subject.code}</Badge>
                          {!subject.is_active ? <Badge tone="neutral">Inactive</Badge> : null}
                        </div>
                        <p className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-sm text-muted">
                          {subject.faculty_name ? (
                            <span className="inline-flex items-center gap-1">
                              <UserRound aria-hidden className="size-3.5" /> {subject.faculty_name}
                            </span>
                          ) : (
                            <span>No faculty added</span>
                          )}
                        </p>
                      </div>
                      <Button
                        variant="ghost"
                        size="sm"
                        icon={Pencil}
                        aria-label={`Edit subject ${subject.name}`}
                        onClick={() => {
                          setSubjectError(null);
                          setSubjectDraft({
                            id: subject.id,
                            name: subject.name,
                            code: subject.code,
                            faculty: subject.faculty_name ?? '',
                          });
                        }}
                      >
                        Edit
                      </Button>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
          </section>

          {/* Timetable */}
          <section aria-labelledby="rep-timetable-heading">
            <SectionTitle
              id="rep-timetable-heading"
              title="Weekly timetable"
              subtitle="Periods for Monday to Sunday. Changes show up for every student in your section."
              action={
                <Button
                  size="sm"
                  icon={Plus}
                  disabled={activeSubjects.length === 0}
                  onClick={() => openAddSlot()}
                >
                  Add class
                </Button>
              }
            />
            {activeSubjects.length === 0 ? (
              <Notice tone="warning">Add a subject above first, then you can schedule classes.</Notice>
            ) : daysWithSlots.length === 0 ? (
              <Card>
                <EmptyState
                  icon={CalendarDays}
                  title="No classes scheduled yet"
                  description="Add periods to build your section's weekly timetable."
                  action={
                    <Button size="sm" icon={Plus} onClick={() => openAddSlot()}>
                      Add class
                    </Button>
                  }
                />
              </Card>
            ) : (
              <div className="space-y-4">
                {daysWithSlots.map((day) => (
                  <Card key={day} as="section" aria-labelledby={`rep-day-${day}`}>
                    <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line px-4 py-3 sm:px-5">
                      <div>
                        <h3 id={`rep-day-${day}`} className="font-display text-base font-bold text-ink">
                          {WEEKDAYS[day - 1]}
                        </h3>
                        <p className="text-xs text-muted">
                          {(slotsByDay[day] ?? []).length} {(slotsByDay[day] ?? []).length === 1 ? 'class' : 'classes'}
                        </p>
                      </div>
                      <Button variant="secondary" size="sm" icon={Plus} onClick={() => openAddSlot(day)}>
                        Add class
                      </Button>
                    </div>
                    <ul className="divide-y divide-line">
                      {(slotsByDay[day] ?? []).map(({ slot, subject }) => (
                        <li key={slot.id} className="flex flex-wrap items-center gap-x-3.5 gap-y-3 px-4 py-3.5 sm:px-5">
                          <div className="flex w-14 shrink-0 flex-col items-center rounded-xl bg-surface-2 py-1.5">
                            <span className="text-[0.6875rem] font-bold tracking-wide text-muted uppercase">Period</span>
                            <span className="tnum font-display text-lg leading-none font-bold text-ink">{slot.period_no}</span>
                          </div>
                          <div className="min-w-0 flex-1 basis-48">
                            <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                              <p className="font-semibold text-ink">{subject ? subject.name : 'Class'}</p>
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
                              {subject?.faculty_name ? (
                                <span className="inline-flex items-center gap-1">
                                  <UserRound aria-hidden className="size-3.5" /> {subject.faculty_name}
                                </span>
                              ) : null}
                            </p>
                          </div>
                          <div className="flex shrink-0 items-center gap-1">
                            <Button
                              variant="ghost"
                              size="sm"
                              icon={Pencil}
                              aria-label={`Edit ${subject?.name ?? 'class'} on ${slotDay(slot)}, period ${slot.period_no}`}
                              onClick={() => openEditSlot(slot)}
                            >
                              Edit
                            </Button>
                            <Button
                              variant="ghost"
                              size="sm"
                              icon={Trash2}
                              aria-label={`Remove ${subject?.name ?? 'class'} on ${slotDay(slot)}, period ${slot.period_no}`}
                              onClick={() => setSlotToDelete({ slot, subject })}
                            >
                              Remove
                            </Button>
                          </div>
                        </li>
                      ))}
                    </ul>
                  </Card>
                ))}
              </div>
            )}
          </section>
        </>
      )}

      {/* Add / edit subject modal */}
      <Modal
        open={Boolean(subjectDraft)}
        onClose={() => {
          if (!saveSubjectMutation.isPending) setSubjectDraft(null);
        }}
        title={subjectDraft?.id ? 'Edit subject' : 'Add subject'}
        description="This subject is shared by everyone in your section."
        size="md"
        footer={
          <>
            <Button
              variant="ghost"
              onClick={() => setSubjectDraft(null)}
              disabled={saveSubjectMutation.isPending}
            >
              Cancel
            </Button>
            <Button type="submit" form="rep-subject-form" loading={saveSubjectMutation.isPending}>
              {subjectDraft?.id ? 'Save subject' : 'Add subject'}
            </Button>
          </>
        }
      >
        {subjectDraft ? (
          <form id="rep-subject-form" onSubmit={submitSubject} noValidate className="space-y-4">
            {subjectError ? (
              <Notice tone="danger" role="alert">
                {subjectError}
              </Notice>
            ) : null}
            <Field label="Subject name" htmlFor="rep-subject-name">
              <Input
                id="rep-subject-name"
                value={subjectDraft.name}
                onChange={(e) => setSubjectDraft({ ...subjectDraft, name: e.target.value })}
                maxLength={120}
                placeholder="Database Management Systems"
                autoComplete="off"
                required
              />
            </Field>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Subject code" htmlFor="rep-subject-code" hint="2-16 characters, for example CS302.">
                <Input
                  id="rep-subject-code"
                  value={subjectDraft.code}
                  onChange={(e) => setSubjectDraft({ ...subjectDraft, code: e.target.value.toUpperCase() })}
                  maxLength={16}
                  placeholder="CS302"
                  autoComplete="off"
                  className="tracking-wide uppercase"
                  required
                />
              </Field>
              <Field label="Faculty (optional)" htmlFor="rep-subject-faculty">
                <Input
                  id="rep-subject-faculty"
                  value={subjectDraft.faculty}
                  onChange={(e) => setSubjectDraft({ ...subjectDraft, faculty: e.target.value })}
                  maxLength={120}
                  placeholder="Prof. Suresh Babu"
                  autoComplete="off"
                />
              </Field>
            </div>
          </form>
        ) : null}
      </Modal>

      {/* Add / edit class modal */}
      <Modal
        open={Boolean(slotDraft)}
        onClose={() => {
          if (!saveSlotMutation.isPending) setSlotDraft(null);
        }}
        title={slotDraft?.slotId ? 'Edit class' : 'Add class'}
        description="Pick the day, period and subject for this class."
        size="md"
        footer={
          <>
            <Button variant="ghost" onClick={() => setSlotDraft(null)} disabled={saveSlotMutation.isPending}>
              Cancel
            </Button>
            <Button type="submit" form="rep-slot-form" loading={saveSlotMutation.isPending}>
              {slotDraft?.slotId ? 'Save class' : 'Add class'}
            </Button>
          </>
        }
      >
        {slotDraft ? (
          <form id="rep-slot-form" onSubmit={submitSlot} noValidate className="space-y-4">
            {slotError ? (
              <Notice tone="danger" role="alert">
                {slotError}
              </Notice>
            ) : null}
            <Field label="Subject" htmlFor="rep-slot-subject">
              <Select
                id="rep-slot-subject"
                value={slotDraft.subjectId}
                onChange={(e) => setSlotDraft({ ...slotDraft, subjectId: e.target.value })}
              >
                {activeSubjects.length === 0 ? <option value="">No active subjects</option> : null}
                {activeSubjects.map((subject) => (
                  <option key={subject.id} value={subject.id}>
                    {subject.code} - {subject.name}
                  </option>
                ))}
                {slotDraft.subjectId && !activeSubjects.some((subject) => subject.id === slotDraft.subjectId) ? (
                  <option value={slotDraft.subjectId}>
                    {subjectMap.get(slotDraft.subjectId)?.code ?? 'Current'} - {subjectMap.get(slotDraft.subjectId)?.name ?? 'subject'}
                  </option>
                ) : null}
              </Select>
            </Field>
            <div className="grid grid-cols-2 gap-4">
              <Field label="Day" htmlFor="rep-slot-day">
                <Select
                  id="rep-slot-day"
                  value={slotDraft.dayOfWeek}
                  onChange={(e) => setSlotDraft({ ...slotDraft, dayOfWeek: e.target.value })}
                >
                  {WEEKDAYS.map((day, index) => (
                    <option key={day} value={index + 1}>
                      {day}
                    </option>
                  ))}
                </Select>
              </Field>
              <Field label="Period" htmlFor="rep-slot-period">
                <Select
                  id="rep-slot-period"
                  value={slotDraft.periodNo}
                  onChange={(e) => setSlotDraft({ ...slotDraft, periodNo: e.target.value })}
                >
                  {PERIODS.map((period) => (
                    <option key={period} value={period}>
                      Period {period}
                    </option>
                  ))}
                </Select>
              </Field>
            </div>
            <div className="grid grid-cols-2 gap-4">
              <Field label="Starts" htmlFor="rep-slot-start">
                <Input
                  id="rep-slot-start"
                  type="time"
                  value={slotDraft.startTime}
                  onChange={(e) => setSlotDraft({ ...slotDraft, startTime: e.target.value })}
                  required
                />
              </Field>
              <Field label="Ends" htmlFor="rep-slot-end">
                <Input
                  id="rep-slot-end"
                  type="time"
                  value={slotDraft.endTime}
                  onChange={(e) => setSlotDraft({ ...slotDraft, endTime: e.target.value })}
                  required
                />
              </Field>
            </div>
            <Field label="Room (optional)" htmlFor="rep-slot-room">
              <Input
                id="rep-slot-room"
                value={slotDraft.room}
                onChange={(e) => setSlotDraft({ ...slotDraft, room: e.target.value })}
                maxLength={40}
                placeholder="LH-101"
                autoComplete="off"
              />
            </Field>
          </form>
        ) : null}
      </Modal>

      <ConfirmDialog
        open={Boolean(slotToDelete)}
        onClose={() => {
          if (!deleteSlotMutation.isPending) setSlotToDelete(null);
        }}
        onConfirm={() => {
          if (slotToDelete) deleteSlotMutation.mutate(slotToDelete.slot.id);
        }}
        title="Remove this class?"
        description={
          slotToDelete
            ? `${slotToDelete.subject?.name ?? 'Class'} on ${slotDay(slotToDelete.slot)}, period ${slotToDelete.slot.period_no} will be removed from your section timetable.`
            : undefined
        }
        confirmLabel="Remove class"
        tone="danger"
        loading={deleteSlotMutation.isPending}
      >
        {slotToDelete ? (
          <p className={cx('rounded-xl bg-surface-2 px-3.5 py-2.5 text-sm text-ink-2')}>
            {formatTimeRange(slotToDelete.slot.start_time, slotToDelete.slot.end_time)}
            {slotToDelete.slot.room ? ` in ${slotToDelete.slot.room}` : ''}
          </p>
        ) : null}
      </ConfirmDialog>
    </div>
  );
}
