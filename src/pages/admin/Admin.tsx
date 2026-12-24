import { useEffect, useMemo, useRef, useState, type ChangeEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  CheckCircle2,
  Download,
  FileSpreadsheet,
  Info,
  KeyRound,
  Mail,
  MoveRight,
  Plus,
  Search,
  Settings2,
  ShieldCheck,
  Upload,
  UserCog,
  UserMinus,
  UserPlus,
  Users,
  XCircle,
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
  SectionTitle,
  SegmentedControl,
  Select,
  SkeletonCard,
  Switch,
  cx,
} from '../../components/ui';
import { ConfirmDialog, Modal, WarningNote, useToast } from '../../components/overlays';
import {
  queryKeys,
  useSectionReps,
  useSectionRoster,
  useSections,
  type RepWithProfile,
} from '../../hooks/queries';
import {
  DEFAULT_SETTINGS,
  adminCreateSection,
  adminMoveStudent,
  adminMoveStudentsBulk,
  adminRemoveRepsBulk,
  adminRemoveStudentsBulk,
  adminUpdateSettings,
  errorMessage,
  importStudents,
  manageReps,
  resetPassword,
  resetPasswordsBulk,
} from '../../lib/api';
import { todayIn } from '../../lib/dates';
import { downloadBlob, exportCredentialsCsv, toCsv } from '../../lib/exports';
import {
  parseStudentSheet,
  previewImportRows,
  templateRows,
  type PreviewRow,
} from '../../lib/importSheet';
import { validateEmail, validateRegNo } from '../../lib/validation';
import type { ImportResult, Profile, Section, TempCredentials } from '../../types';
import { AdminNoticesTab } from './AdminNoticesTab';
import { AdminCalendarTab } from './AdminCalendarTab';
import { AdminAuditTab } from './AdminAuditTab';
import { AdminDeliveriesTab } from './AdminDeliveriesTab';

type Tab = 'students' | 'import' | 'reps' | 'calendar' | 'notices' | 'audit' | 'deliveries' | 'rules';

const TAB_OPTIONS: { value: Tab; label: string }[] = [
  { value: 'students', label: 'Students' },
  { value: 'import', label: 'Import' },
  { value: 'reps', label: 'Representatives' },
  { value: 'calendar', label: 'Calendar' },
  { value: 'notices', label: 'Notices' },
  { value: 'audit', label: 'Audit log' },
  { value: 'deliveries', label: 'Deliveries' },
  { value: 'rules', label: 'Rules' },
];

const TIMEZONES = [
  'Asia/Kolkata',
  'Asia/Dubai',
  'Asia/Singapore',
  'Asia/Tokyo',
  'Europe/London',
  'Europe/Berlin',
  'America/New_York',
  'America/Chicago',
  'America/Los_Angeles',
  'Australia/Sydney',
  'UTC',
];

const MAX_IMPORT_ROWS = 200;

function loginEmailFor(regNo: string): string {
  return `${regNo.toLowerCase()}@students.student-attendance.local`;
}

function sortSections(sections: Section[]): Section[] {
  return [...sections].sort((a, b) => a.year - b.year || a.name.localeCompare(b.name) || a.department.localeCompare(b.department));
}

// ---------------------------------------------------------------------------
// Create section
// ---------------------------------------------------------------------------

function CreateSectionModal({
  open,
  onClose,
  onCreated,
}: {
  open: boolean;
  onClose: () => void;
  onCreated: (section: { id: string; name: string; year: number; department: string }) => void;
}) {
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const [name, setName] = useState('');
  const [year, setYear] = useState('1');
  const [department, setDepartment] = useState('');
  const [formError, setFormError] = useState<string | null>(null);

  const createMutation = useMutation({
    mutationFn: () => adminCreateSection(name.trim(), Number(year), department.trim()),
    onSuccess: async (section) => {
      toast(`Section “${section.name}” created.`, 'success');
      await queryClient.invalidateQueries({ queryKey: queryKeys.sections });
      onCreated(section);
      setName('');
      setYear('1');
      setDepartment('');
      setFormError(null);
    },
    onError: (error) => setFormError(errorMessage(error, 'Could not create the section.')),
  });

  function submit() {
    const trimmedName = name.trim();
    const trimmedDept = department.trim();
    const yearNumber = Number(year);
    if (trimmedName.length < 1 || trimmedName.length > 80) return setFormError('Section name must be 1 to 80 characters.');
    if (trimmedDept.length < 1 || trimmedDept.length > 120) return setFormError('Enter the department (1 to 120 characters).');
    if (!Number.isInteger(yearNumber) || yearNumber < 1 || yearNumber > 6) return setFormError('Year must be a whole number from 1 to 6.');
    setFormError(null);
    createMutation.mutate();
  }

  return (
    <Modal
      open={open}
      onClose={() => {
        if (!createMutation.isPending) onClose();
      }}
      title="New section"
      description="A section is a class group — for example “CSE-A”. Students and representatives belong to one section at a time."
      footer={
        <>
          <Button variant="ghost" onClick={onClose} disabled={createMutation.isPending}>
            Cancel
          </Button>
          <Button icon={Plus} loading={createMutation.isPending} onClick={submit}>
            Create section
          </Button>
        </>
      }
    >
      <form
        className="space-y-4"
        onSubmit={(event) => {
          event.preventDefault();
          submit();
        }}
      >
        {formError ? (
          <Notice tone="danger" role="alert">
            {formError}
          </Notice>
        ) : null}
        <Field label="Section name" htmlFor="new-section-name" hint="Shown on reports and on every student's home screen.">
          <Input
            id="new-section-name"
            value={name}
            onChange={(event) => setName(event.target.value)}
            placeholder="CSE-A"
            maxLength={80}
            autoComplete="off"
            required
          />
        </Field>
        <div className="grid gap-4 sm:grid-cols-[7.5rem_minmax(0,1fr)]">
          <Field label="Year" htmlFor="new-section-year">
            <Select id="new-section-year" value={year} onChange={(event) => setYear(event.target.value)}>
              {[1, 2, 3, 4, 5, 6].map((value) => (
                <option key={value} value={value}>
                  Year {value}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Department" htmlFor="new-section-department">
            <Input
              id="new-section-department"
              value={department}
              onChange={(event) => setDepartment(event.target.value)}
              placeholder="Computer Science and Engineering"
              maxLength={120}
              autoComplete="off"
              required
            />
          </Field>
        </div>
        <button type="submit" className="hidden" tabIndex={-1} aria-hidden />
      </form>
    </Modal>
  );
}

// ---------------------------------------------------------------------------
// Students tab: roster, reset password, move student
// ---------------------------------------------------------------------------

function StudentsTab({
  section,
  onIssued,
}: {
  section: Section;
  onIssued: (rows: TempCredentials[]) => void;
}) {
  const { settings } = useAuth();
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const rosterQuery = useSectionRoster(section.id, true);
  const sectionsQuery = useSections();
  const [search, setSearch] = useState('');
  const [addOpen, setAddOpen] = useState(false);
  const [addRegNo, setAddRegNo] = useState('');
  const [addFullName, setAddFullName] = useState('');
  const [addEmail, setAddEmail] = useState('');
  const [addError, setAddError] = useState<string | null>(null);
  const [resetTarget, setResetTarget] = useState<Profile | null>(null);
  const [moveTarget, setMoveTarget] = useState<Profile | null>(null);
  const [moveSectionId, setMoveSectionId] = useState('');
  const [moveDate, setMoveDate] = useState(() => todayIn(settings.timezone));
  const [moveError, setMoveError] = useState<string | null>(null);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(() => new Set());
  const [bulkConfirmOpen, setBulkConfirmOpen] = useState(false);
  const [bulkMoveOpen, setBulkMoveOpen] = useState(false);
  const [bulkMoveSectionId, setBulkMoveSectionId] = useState('');
  const [bulkMoveDate, setBulkMoveDate] = useState(() => todayIn(settings.timezone));
  const [bulkMoveError, setBulkMoveError] = useState<string | null>(null);
  const [bulkMoveResult, setBulkMoveResult] = useState<{ moved: number; failed: { full_name: string; error: string }[]; section: string } | null>(null);
  const [bulkResetConfirmOpen, setBulkResetConfirmOpen] = useState(false);
  const [assignRepSeat, setAssignRepSeat] = useState<'CR' | 'LR' | null>(null);
  const [assignRepConfirmOpen, setAssignRepConfirmOpen] = useState(false);
  const selectAllRef = useRef<HTMLInputElement>(null);

  const addMutation = useMutation({
    mutationFn: async () => {
      const regNoError = validateRegNo(addRegNo);
      if (regNoError) throw new Error(regNoError.replace('your register number', 'the register number'));
      const emailError = validateEmail(addEmail);
      if (emailError) throw new Error(emailError);
      const fullName = addFullName.trim().replace(/\s+/g, ' ');
      if (fullName.length < 2) throw new Error('Enter the student’s full name.');
      const result = await importStudents(section.id, [
        {
          reg_no: addRegNo.trim().toUpperCase(),
          full_name: fullName,
          contact_email: addEmail.trim() || null,
        },
      ]);
      if (result.created.length === 0) {
        throw new Error(result.failed[0]?.error ?? 'The student could not be added.');
      }
      return result;
    },
    onSuccess: async (result) => {
      const created = result.created[0];
      setAddOpen(false);
      setAddRegNo('');
      setAddFullName('');
      setAddEmail('');
      setAddError(null);
      onIssued(result.created.map(({ reg_no, full_name, temp_password }) => ({ reg_no, full_name, temp_password })));
      toast(`${created.full_name} added to ${result.section.name}.`, 'success');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['profiles'] }),
        queryClient.invalidateQueries({ queryKey: ['overview'] }),
        queryClient.invalidateQueries({ queryKey: ['report'] }),
      ]);
    },
    onError: (error) => setAddError(errorMessage(error, 'Could not add the student.')),
  });

  function openAddStudent() {
    setAddRegNo('');
    setAddFullName('');
    setAddEmail('');
    setAddError(null);
    setAddOpen(true);
  }

  const resetMutation = useMutation({
    mutationFn: (profileId: string) => resetPassword(profileId),
    onSuccess: async (data) => {
      setResetTarget(null);
      onIssued([{ reg_no: data.reg_no, full_name: data.full_name, temp_password: data.temp_password }]);
      toast(`Password reset for ${data.full_name}.`, 'success');
      await queryClient.invalidateQueries({ queryKey: ['profiles'] });
    },
    onError: (error) => {
      setResetTarget(null);
      toast(errorMessage(error, 'Could not reset the password.'), 'error');
    },
  });

  const moveMutation = useMutation({
    mutationFn: ({ studentId, targetSectionId, effectiveOn }: { studentId: string; targetSectionId: string; effectiveOn: string }) =>
      adminMoveStudent(studentId, targetSectionId, effectiveOn || undefined),
    onSuccess: async (_result, variables) => {
      const target = (sectionsQuery.data ?? []).find((s) => s.id === variables.targetSectionId);
      const student = moveTarget;
      toast(
        `${student?.full_name ?? 'Student'} moved to ${target?.name ?? 'the new section'}. Earlier attendance stays with this section.`,
        'success',
      );
      setMoveTarget(null);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['profiles'] }),
        queryClient.invalidateQueries({ queryKey: ['overview'] }),
        queryClient.invalidateQueries({ queryKey: ['report'] }),
        queryClient.invalidateQueries({ queryKey: ['reps'] }),
        queryClient.invalidateQueries({ queryKey: queryKeys.myAttendance }),
      ]);
    },
    onError: (error) => setMoveError(errorMessage(error, 'Could not move the student.')),
  });

  const bulkRemoveMutation = useMutation({
    mutationFn: (profileIds: string[]) => adminRemoveStudentsBulk(profileIds),
    onSuccess: async (result) => {
      setBulkConfirmOpen(false);
      setSelectedIds(new Set(result.failed.map((item) => item.profile_id)));
      if (result.failed.length > 0) {
        toast(
          `Removed ${result.removed.length} ${result.removed.length === 1 ? 'student' : 'students'}. ${result.failed.length} could not be removed.`,
          result.removed.length > 0 ? 'info' : 'error',
        );
      } else {
        toast(
          `Removed ${result.removed.length} ${result.removed.length === 1 ? 'student' : 'students'}.`,
          'success',
        );
      }
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['profiles'] }),
        queryClient.invalidateQueries({ queryKey: ['overview'] }),
        queryClient.invalidateQueries({ queryKey: ['report'] }),
        queryClient.invalidateQueries({ queryKey: ['reps'] }),
        queryClient.invalidateQueries({ queryKey: ['sections'] }),
      ]);
    },
    onError: (error) => {
      setBulkConfirmOpen(false);
      toast(errorMessage(error, 'Could not remove the selected students.'), 'error');
    },
  });

  const bulkResetMutation = useMutation({
    mutationFn: (profileIds: string[]) => resetPasswordsBulk(profileIds),
    onSuccess: async (result) => {
      setBulkResetConfirmOpen(false);
      const issued = result.results
        .filter((row) => row.temp_password)
        .map((row) => ({
          reg_no: row.reg_no ?? '',
          full_name: row.full_name ?? '',
          temp_password: row.temp_password as string,
        }));
      if (issued.length > 0) onIssued(issued);
      setSelectedIds(new Set(result.results.filter((row) => row.error).map((row) => row.profile_id)));
      if (result.failed > 0) {
        toast(`Reset ${result.reset} ${result.reset === 1 ? 'password' : 'passwords'}. ${result.failed} failed.`, result.reset > 0 ? 'info' : 'error');
      } else {
        toast(`Reset ${result.reset} ${result.reset === 1 ? 'password' : 'passwords'}.`, 'success');
      }
      await queryClient.invalidateQueries({ queryKey: ['profiles'] });
    },
    onError: (error) => {
      setBulkResetConfirmOpen(false);
      toast(errorMessage(error, 'Could not reset the selected passwords.'), 'error');
    },
  });

  const bulkMoveMutation = useMutation({
    mutationFn: ({ studentIds, sectionId, effectiveOn }: { studentIds: string[]; sectionId: string; effectiveOn: string }) =>
      adminMoveStudentsBulk(studentIds, sectionId, effectiveOn),
    onSuccess: async (result) => {
      setBulkMoveError(null);
      setBulkMoveResult({
        moved: result.moved.length,
        failed: result.failed.map((item) => ({ full_name: `${item.full_name} (${item.reg_no})`, error: item.error })),
        section: result.target_section.name,
      });
      setSelectedIds(new Set(result.failed.map((item) => item.student_id)));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['profiles'] }),
        queryClient.invalidateQueries({ queryKey: ['overview'] }),
        queryClient.invalidateQueries({ queryKey: ['report'] }),
        queryClient.invalidateQueries({ queryKey: ['reps'] }),
        queryClient.invalidateQueries({ queryKey: queryKeys.myAttendance }),
      ]);
    },
    onError: (error) => setBulkMoveError(errorMessage(error, 'Could not move the selected students.')),
  });

  const assignRepMutation = useMutation({
    mutationFn: ({ profileId, seat }: { profileId: string; seat: 'CR' | 'LR' }) =>
      manageReps({ action: 'assign', section_id: section.id, rep_type: seat === 'CR' ? 'cr' : 'lr', profile_id: profileId }),
    onSuccess: async (result, variables) => {
      setAssignRepConfirmOpen(false);
      setAssignRepSeat(null);
      toast(
        `${result.full_name ?? result.reg_no} is now the ${variables.seat} of ${section.name}.` +
          (result.replaced_profile_id ? ' The previous representative is now a student.' : ''),
        'success',
      );
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['reps'] }),
        queryClient.invalidateQueries({ queryKey: ['profiles'] }),
        queryClient.invalidateQueries({ queryKey: ['disputes'] }),
      ]);
    },
    onError: (error) => {
      setAssignRepConfirmOpen(false);
      toast(errorMessage(error, 'Could not assign the representative.'), 'error');
    },
  });

  const students = useMemo(() => rosterQuery.data ?? [], [rosterQuery.data]);
  const visible = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return students;
    return students.filter(
      (student) => student.full_name.toLowerCase().includes(q) || student.reg_no.toLowerCase().includes(q) || (student.contact_email ?? '').toLowerCase().includes(q),
    );
  }, [students, search]);

  const allVisibleSelected = visible.length > 0 && visible.every((student) => selectedIds.has(student.id));
  const someVisibleSelected = visible.some((student) => selectedIds.has(student.id));

  useEffect(() => {
    if (selectAllRef.current) {
      selectAllRef.current.indeterminate = someVisibleSelected && !allVisibleSelected;
    }
  }, [someVisibleSelected, allVisibleSelected]);

  // Drop selections that no longer exist after a refresh.
  useEffect(() => {
    const validIds = new Set(students.map((student) => student.id));
    const timer = window.setTimeout(() => {
      setSelectedIds((prev) => {
        const next = new Set([...prev].filter((id) => validIds.has(id)));
        return next.size === prev.size ? prev : next;
      });
    }, 0);
    return () => window.clearTimeout(timer);
  }, [students]);

  function toggleSelected(id: string) {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  function toggleAllVisible() {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (allVisibleSelected) {
        for (const student of visible) next.delete(student.id);
      } else {
        for (const student of visible) next.add(student.id);
      }
      return next;
    });
  }

  const otherSections = (sectionsQuery.data ?? []).filter((s) => s.id !== section.id);
  const today = todayIn(settings.timezone);

  function openMove(student: Profile) {
    setMoveError(null);
    setMoveTarget(student);
    setMoveSectionId(otherSections[0]?.id ?? '');
    setMoveDate(today);
  }

  function submitMove() {
    if (!moveTarget) return;
    if (!moveSectionId) return setMoveError('Choose the section to move this student into.');
    if (!moveSectionId || moveSectionId === section.id) return setMoveError('Choose a different section.');
    if (!moveDate) return setMoveError('Choose the date the move takes effect.');
    if (moveDate > today) return setMoveError('The effective date cannot be in the future.');
    setMoveError(null);
    moveMutation.mutate({ studentId: moveTarget.id, targetSectionId: moveSectionId, effectiveOn: moveDate });
  }

  return (
    <div className="space-y-4">
      <Card>
        <div className="flex flex-col gap-3 border-b border-line px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between sm:px-5">
          <div>
            <h2 className="text-lg font-semibold">Students in {section.name}</h2>
            <p className="mt-0.5 text-sm text-muted">
              {students.length} {students.length === 1 ? 'student' : 'students'} · Year {section.year} · {section.department}
            </p>
          </div>
          <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
            <div className="relative sm:w-64">
              <Search aria-hidden className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted" />
              <label htmlFor="admin-student-search" className="sr-only">
                Search students
              </label>
              <Input
                id="admin-student-search"
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                placeholder="Search name, reg no, email"
                className="min-h-12 rounded-full pl-10"
                autoComplete="off"
              />
            </div>
            <Button icon={UserPlus} size="sm" onClick={openAddStudent}>
              Add student
            </Button>
          </div>
        </div>

        {students.length > 0 && !rosterQuery.isLoading && !rosterQuery.isError ? (
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line bg-bg-tint/60 px-4 py-2.5 sm:px-5">
            <label className="inline-flex cursor-pointer items-center gap-2 text-sm font-medium text-ink-2">
              <input
                ref={selectAllRef}
                type="checkbox"
                checked={allVisibleSelected}
                onChange={toggleAllVisible}
                aria-label="Select all visible students"
                className="size-4 accent-accent"
              />
              Select all{visible.length !== students.length ? ` shown (${visible.length})` : ''}
            </label>
            {selectedIds.size > 0 ? (
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-xs font-semibold text-muted">{selectedIds.size} selected</span>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => setSelectedIds(new Set())}
                  disabled={bulkRemoveMutation.isPending}
                >
                  Clear
                </Button>
                <Button
                  variant="secondary"
                  size="sm"
                  icon={MoveRight}
                  onClick={() => {
                    setBulkMoveError(null);
                    setBulkMoveResult(null);
                    setBulkMoveSectionId(otherSections[0]?.id ?? '');
                    setBulkMoveDate(today);
                    setBulkMoveOpen(true);
                  }}
                  disabled={bulkRemoveMutation.isPending || otherSections.length === 0}
                  title={otherSections.length === 0 ? 'Create another section before moving students.' : 'Move selected students'}
                >
                  Move selected
                </Button>
                <Button
                  variant="secondary"
                  size="sm"
                  icon={KeyRound}
                  onClick={() => setBulkResetConfirmOpen(true)}
                  disabled={bulkResetMutation.isPending}
                >
                  Reset passwords
                </Button>
                {selectedIds.size === 1
                  ? (['CR', 'LR'] as const).map((seat) => (
                      <Button
                        key={seat}
                        variant="secondary"
                        size="sm"
                        icon={UserCog}
                        onClick={() => {
                          setAssignRepSeat(seat);
                          setAssignRepConfirmOpen(true);
                        }}
                        disabled={assignRepMutation.isPending}
                      >
                        Make {seat}
                      </Button>
                    ))
                  : null}
                <Button
                  variant="danger"
                  size="sm"
                  icon={UserMinus}
                  onClick={() => setBulkConfirmOpen(true)}
                  disabled={bulkRemoveMutation.isPending}
                >
                  Remove selected
                </Button>
              </div>
            ) : null}
          </div>
        ) : null}

        {rosterQuery.isLoading ? (
          <div className="space-y-3 p-5">
            {[0, 1, 2, 3].map((i) => (
              <div key={i} className="skeleton h-12 w-full" />
            ))}
          </div>
        ) : rosterQuery.isError ? (
          <div className="p-5">
            <ErrorState message="The student list could not be loaded." onRetry={() => void rosterQuery.refetch()} />
          </div>
        ) : students.length === 0 ? (
          <EmptyState
            icon={Users}
            title="No students in this section yet"
            description="Add one student at a time with their details, or import a whole class from a CSV or Excel sheet. Each one gets their own temporary password."
            action={
              <Button icon={UserPlus} size="sm" onClick={openAddStudent}>
                Add student
              </Button>
            }
          />
        ) : visible.length === 0 ? (
          <EmptyState icon={Search} title="No students match" description={`Nobody in ${section.name} matches “${search.trim()}”.`} />
        ) : (
          <ul className="divide-y divide-line">
            {visible.map((student) => (
              <li key={student.id} className="flex flex-wrap items-center gap-x-4 gap-y-2.5 px-4 py-3.5 sm:px-5">
                <input
                  type="checkbox"
                  checked={selectedIds.has(student.id)}
                  onChange={() => toggleSelected(student.id)}
                  aria-label={`Select ${student.full_name}`}
                  className="size-4 shrink-0 accent-accent"
                />
                <div className="min-w-0 flex-1 basis-52">
                  <p className="flex flex-wrap items-center gap-2 text-base leading-[22px] font-semibold text-ink">
                    <span className="min-w-0 break-words">{student.full_name}</span>
                    {student.must_change_password ? (
                      <Badge tone="warning" className="font-medium">
                        Temp password
                      </Badge>
                    ) : null}
                  </p>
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
                <div className="flex shrink-0 items-center gap-2">
                  <Button variant="secondary" size="sm" icon={KeyRound} onClick={() => setResetTarget(student)}>
                    Reset password
                  </Button>
                  <Button
                    variant="secondary"
                    size="sm"
                    icon={MoveRight}
                    disabled={otherSections.length === 0}
                    title={otherSections.length === 0 ? 'Create another section before moving students.' : 'Move to another section'}
                    onClick={() => openMove(student)}
                  >
                    Move
                  </Button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </Card>

      {otherSections.length === 0 ? (
        <p className="flex items-start gap-2 px-1 text-xs text-muted">
          <Info aria-hidden className="mt-0.5 size-3.5 shrink-0 text-accent" />
          Moving a student needs a second section. Create one above and the Move button will become available. Enrollment
          history is preserved, so attendance already marked stays with {section.name}.
        </p>
      ) : null}

      <ConfirmDialog
        open={Boolean(resetTarget)}
        onClose={() => {
          if (!resetMutation.isPending) setResetTarget(null);
        }}
        onConfirm={() => {
          if (resetTarget) resetMutation.mutate(resetTarget.id);
        }}
        title={resetTarget ? `Reset password for ${resetTarget.full_name}?` : 'Reset password?'}
        description="A new random temporary password is generated. Their existing sessions are signed out and they must choose a new password the next time they sign in."
        confirmLabel="Reset password"
        tone="danger"
        loading={resetMutation.isPending}
      >
        {resetTarget ? (
          <p className="text-sm text-ink-2">
            <span className="font-mono text-xs text-muted">{resetTarget.reg_no}</span> — the new password will be shown
            once, right after the reset. Save it somewhere safe before closing.
          </p>
        ) : null}
      </ConfirmDialog>

      <Modal
        open={Boolean(moveTarget)}
        onClose={() => {
          if (!moveMutation.isPending) setMoveTarget(null);
        }}
        title={moveTarget ? `Move ${moveTarget.full_name}` : 'Move student'}
        description="Past attendance stays with the section where it was marked. The new section applies from the effective date."
        footer={
          <>
            <Button variant="ghost" onClick={() => setMoveTarget(null)} disabled={moveMutation.isPending}>
              Cancel
            </Button>
            <Button icon={MoveRight} loading={moveMutation.isPending} onClick={submitMove} disabled={otherSections.length === 0}>
              Move student
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          {moveError ? (
            <Notice tone="danger" role="alert">
              {moveError}
            </Notice>
          ) : null}
          <div className="rounded-xl bg-surface-2 px-3.5 py-3 text-sm text-ink-2">
            <span className="font-semibold text-ink">{moveTarget?.full_name}</span>{' '}
            <span className="font-mono text-xs text-muted">{moveTarget?.reg_no}</span>
            <span className="mt-0.5 block text-xs text-muted">
              Currently in {section.name} · Year {section.year}
            </span>
          </div>
          <Field label="Move to section" htmlFor="move-target-section">
            <Select
              id="move-target-section"
              value={moveSectionId}
              onChange={(event) => setMoveSectionId(event.target.value)}
              disabled={otherSections.length === 0}
            >
              {otherSections.length === 0 ? <option value="">No other sections yet</option> : null}
              {otherSections.map((target) => (
                <option key={target.id} value={target.id}>
                  {target.name} · Year {target.year} · {target.department}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Effective from" htmlFor="move-effective-date" hint="Defaults to today. Cannot be in the future.">
            <Input
              id="move-effective-date"
              type="date"
              value={moveDate}
              max={today}
              onChange={(event) => setMoveDate(event.target.value)}
            />
          </Field>
        </div>
      </Modal>

      <ConfirmDialog
        open={bulkConfirmOpen}
        onClose={() => {
          if (!bulkRemoveMutation.isPending) setBulkConfirmOpen(false);
        }}
        onConfirm={() => {
          if (selectedIds.size > 0) bulkRemoveMutation.mutate([...selectedIds]);
        }}
        title={`Remove ${selectedIds.size} ${selectedIds.size === 1 ? 'student' : 'students'}?`}
        description="This permanently deletes each selected student's account, login and attendance history. This cannot be undone."
        confirmLabel={`Remove ${selectedIds.size} ${selectedIds.size === 1 ? 'student' : 'students'}`}
        tone="danger"
        loading={bulkRemoveMutation.isPending}
      >
        <div className="space-y-2">
          <p className="text-sm text-muted">
            The following {selectedIds.size === 1 ? 'account' : 'accounts'} will no longer be able to sign in or appear in{' '}
            {section.name}:
          </p>
          <ul className="max-h-40 space-y-1 overflow-y-auto rounded-xl bg-surface-2 px-3.5 py-2.5 text-sm">
            {students
              .filter((student) => selectedIds.has(student.id))
              .slice(0, 12)
              .map((student) => (
                <li key={student.id} className="flex flex-wrap items-baseline gap-x-2">
                  <span className="font-semibold text-ink">{student.full_name}</span>
                  <span className="font-mono text-xs text-muted">{student.reg_no}</span>
                </li>
              ))}
            {selectedIds.size > 12 ? (
              <li className="text-xs text-muted">and {selectedIds.size - 12} more</li>
            ) : null}
          </ul>
        </div>
      </ConfirmDialog>

      <Modal
        open={bulkMoveOpen}
        onClose={() => {
          if (!bulkMoveMutation.isPending) {
            setBulkMoveOpen(false);
            setBulkMoveResult(null);
          }
        }}
        title={`Move ${selectedIds.size} selected ${selectedIds.size === 1 ? 'student' : 'students'}`}
        description="Past attendance stays with the section where it was marked. The new section applies from the effective date."
        footer={
          <>
            <Button
              variant="ghost"
              onClick={() => {
                setBulkMoveOpen(false);
                setBulkMoveResult(null);
              }}
              disabled={bulkMoveMutation.isPending}
            >
              {bulkMoveResult ? 'Close' : 'Cancel'}
            </Button>
            {bulkMoveResult ? null : (
              <Button
                icon={MoveRight}
                loading={bulkMoveMutation.isPending}
                disabled={otherSections.length === 0 || !bulkMoveSectionId}
                onClick={() => {
                  if (!bulkMoveSectionId) return setBulkMoveError('Choose the section to move these students into.');
                  if (bulkMoveSectionId === section.id) return setBulkMoveError('Choose a different section.');
                  if (!bulkMoveDate) return setBulkMoveError('Choose the date the move takes effect.');
                  if (bulkMoveDate > today) return setBulkMoveError('The effective date cannot be in the future.');
                  setBulkMoveError(null);
                  bulkMoveMutation.mutate({
                    studentIds: [...selectedIds],
                    sectionId: bulkMoveSectionId,
                    effectiveOn: bulkMoveDate,
                  });
                }}
              >
                Move {selectedIds.size} {selectedIds.size === 1 ? 'student' : 'students'}
              </Button>
            )}
          </>
        }
      >
        <div className="space-y-4">
          {bulkMoveError ? (
            <Notice tone="danger" role="alert">
              {bulkMoveError}
            </Notice>
          ) : null}
          {bulkMoveResult ? (
            <div className="space-y-2">
              <Notice tone={bulkMoveResult.moved > 0 ? 'accent' : 'danger'}>
                Moved {bulkMoveResult.moved} {bulkMoveResult.moved === 1 ? 'student' : 'students'} to {bulkMoveResult.section}.
                {bulkMoveResult.failed.length > 0 ? ` ${bulkMoveResult.failed.length} could not be moved.` : ''}
              </Notice>
              {bulkMoveResult.failed.length > 0 ? (
                <ul className="max-h-40 space-y-1 overflow-y-auto rounded-xl bg-danger-soft px-3.5 py-2.5 text-sm text-danger">
                  {bulkMoveResult.failed.map((item, index) => (
                    <li key={`${item.full_name}-${index}`}>
                      <span className="font-semibold">{item.full_name}</span>: {item.error}
                    </li>
                  ))}
                </ul>
              ) : null}
            </div>
          ) : (
            <>
              <Field label="Move to section" htmlFor="bulk-move-target-section">
                <Select
                  id="bulk-move-target-section"
                  value={bulkMoveSectionId}
                  onChange={(event) => setBulkMoveSectionId(event.target.value)}
                  disabled={otherSections.length === 0}
                >
                  {otherSections.length === 0 ? <option value="">No other sections yet</option> : null}
                  {otherSections.map((target) => (
                    <option key={target.id} value={target.id}>
                      {target.name} - Year {target.year} - {target.department}
                    </option>
                  ))}
                </Select>
              </Field>
              <Field label="Effective from" htmlFor="bulk-move-effective-date" hint="Defaults to today. Cannot be in the future.">
                <Input
                  id="bulk-move-effective-date"
                  type="date"
                  value={bulkMoveDate}
                  max={today}
                  onChange={(event) => setBulkMoveDate(event.target.value)}
                />
              </Field>
            </>
          )}
        </div>
      </Modal>

      <ConfirmDialog
        open={bulkResetConfirmOpen}
        onClose={() => {
          if (!bulkResetMutation.isPending) setBulkResetConfirmOpen(false);
        }}
        onConfirm={() => {
          if (selectedIds.size > 0) bulkResetMutation.mutate([...selectedIds]);
        }}
        title={`Reset passwords for ${selectedIds.size} selected ${selectedIds.size === 1 ? 'student' : 'students'}?`}
        description="Each gets a new random temporary password. Existing sessions are signed out and everyone must choose a new password on next sign-in. The one-time credential list is shown right after."
        confirmLabel={`Reset ${selectedIds.size} ${selectedIds.size === 1 ? 'password' : 'passwords'}`}
        tone="danger"
        loading={bulkResetMutation.isPending}
      />

      <ConfirmDialog
        open={assignRepConfirmOpen && assignRepSeat !== null}
        onClose={() => {
          if (!assignRepMutation.isPending) {
            setAssignRepConfirmOpen(false);
            setAssignRepSeat(null);
          }
        }}
        onConfirm={() => {
          const studentId = [...selectedIds][0];
          if (studentId && assignRepSeat) assignRepMutation.mutate({ profileId: studentId, seat: assignRepSeat });
        }}
        title={assignRepSeat ? `Make this student the ${assignRepSeat} of ${section.name}?` : 'Assign representative?'}
        description={
          assignRepSeat
            ? `The student becomes the ${assignRepSeat}. If someone already holds that seat, they become a regular student; their attendance and sign-in stay unchanged.`
            : ''
        }
        confirmLabel={assignRepSeat ? `Make ${assignRepSeat}` : 'Assign'}
        tone="primary"
        loading={assignRepMutation.isPending}
      >
        {students
          .filter((student) => selectedIds.has(student.id))
          .slice(0, 1)
          .map((student) => (
            <p key={student.id} className="text-sm text-ink-2">
              <span className="font-semibold text-ink">{student.full_name}</span>{' '}
              <span className="font-mono text-xs text-muted">{student.reg_no}</span>
            </p>
          ))}
      </ConfirmDialog>

      <Modal
        open={addOpen}
        onClose={() => {
          if (!addMutation.isPending) setAddOpen(false);
        }}
        title={`Add student to ${section.name}`}
        description="Create one student account with their details. They will be asked to choose a new password on first sign-in."
        size="sm"
        footer={
          <>
            <Button variant="ghost" onClick={() => setAddOpen(false)} disabled={addMutation.isPending}>
              Cancel
            </Button>
            <Button type="submit" form="admin-add-student-form" icon={UserPlus} loading={addMutation.isPending}>
              Add student
            </Button>
          </>
        }
      >
        <form
          id="admin-add-student-form"
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault();
            if (!addMutation.isPending) addMutation.mutate();
          }}
        >
          <Field
            label="Register number"
            htmlFor="admin-add-student-reg"
            hint="For example 23CS110 or 325506402001. Must be unique."
          >
            <Input
              id="admin-add-student-reg"
              value={addRegNo}
              onChange={(event) => setAddRegNo(event.target.value.toUpperCase())}
              placeholder="23CS110"
              autoComplete="off"
              maxLength={32}
              required
            />
          </Field>
          <Field label="Full name" htmlFor="admin-add-student-name">
            <Input
              id="admin-add-student-name"
              value={addFullName}
              onChange={(event) => setAddFullName(event.target.value)}
              placeholder="Student's full name"
              autoComplete="off"
              required
            />
          </Field>
          <Field label="Contact email" htmlFor="admin-add-student-email" hint="Optional. Used for important fallback alerts.">
            <Input
              id="admin-add-student-email"
              type="email"
              value={addEmail}
              onChange={(event) => setAddEmail(event.target.value)}
              placeholder="name@example.com"
              autoComplete="off"
            />
          </Field>
          {addError ? <Notice tone="danger">{addError}</Notice> : null}
        </form>
      </Modal>
    </div>
  );
}

// ---------------------------------------------------------------------------
// Import tab
// ---------------------------------------------------------------------------

interface ImportOutcome {
  sectionName: string;
  created: TempCredentials[];
  failed: { reg_no: string; full_name: string; error: string }[];
}

function ImportTab({
  section,
  onIssued,
}: {
  section: Section;
  onIssued: (rows: TempCredentials[]) => void;
}) {
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [fileName, setFileName] = useState<string | null>(null);
  const [preview, setPreview] = useState<PreviewRow[]>([]);
  const [truncated, setTruncated] = useState(false);
  const [fileError, setFileError] = useState<string | null>(null);
  const [reading, setReading] = useState(false);
  const [outcome, setOutcome] = useState<ImportOutcome | null>(null);

  const readyRows = useMemo(() => preview.filter((row) => !row.error), [preview]);
  const invalidRows = useMemo(() => preview.filter((row) => row.error), [preview]);

  const importMutation = useMutation({
    mutationFn: async () => {
      if (readyRows.length === 0) throw new Error('There are no valid rows to import.');
      const result: ImportResult = await importStudents(
        section.id,
        readyRows.map((row) => ({
          reg_no: row.reg_no,
          full_name: row.full_name,
          contact_email: row.contact_email || null,
        })),
      );
      return result;
    },
    onSuccess: async (result) => {
      const localFailed = invalidRows.map((row) => ({
        reg_no: row.reg_no || `Row ${row.row}`,
        full_name: row.full_name,
        error: `Row ${row.row}: ${row.error ?? 'Invalid row.'}`,
      }));
      const merged: ImportOutcome = {
        sectionName: result.section.name,
        created: result.created.map(({ reg_no, full_name, temp_password }) => ({ reg_no, full_name, temp_password })),
        failed: [...localFailed, ...result.failed],
      };
      setOutcome(merged);
      setPreview([]);
      setFileName(null);
      setTruncated(false);
      if (fileInputRef.current) fileInputRef.current.value = '';
      if (merged.created.length > 0) onIssued(merged.created);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['profiles'] }),
        queryClient.invalidateQueries({ queryKey: ['overview'] }),
        queryClient.invalidateQueries({ queryKey: ['report'] }),
      ]);
      if (merged.created.length > 0) {
        toast(
          `Imported ${merged.created.length} ${merged.created.length === 1 ? 'student' : 'students'} into ${result.section.name}.` +
            (merged.failed.length > 0 ? ` ${merged.failed.length} skipped.` : ''),
          merged.failed.length > 0 ? 'info' : 'success',
        );
      } else {
        toast('No students were imported. Check the skipped rows below.', 'error');
      }
    },
    onError: (error) => toast(errorMessage(error, 'The import could not be completed.'), 'error'),
  });

  async function handleFile(file: File | undefined) {
    if (!file) return;
    setFileError(null);
    setOutcome(null);
    setReading(true);
    try {
      const parsed = await parseStudentSheet(file, MAX_IMPORT_ROWS);
      if (parsed.rows.length === 0) {
        setPreview([]);
        setTruncated(false);
        setFileName(null);
        setFileError('No student rows were found in that file. The first row can be a header: reg_no, full_name, contact_email.');
        return;
      }
      setPreview(previewImportRows(parsed.rows));
      setTruncated(parsed.truncated);
      setFileName(file.name);
    } catch (error) {
      setPreview([]);
      setTruncated(false);
      setFileName(null);
      setFileError(errorMessage(error, 'That file could not be read. Use a .csv or .xlsx file.'));
    } finally {
      setReading(false);
    }
  }

  function onFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    void handleFile(file);
  }

  function downloadTemplate() {
    const csv = toCsv(templateRows());
    downloadBlob(new Blob([csv], { type: 'text/csv;charset=utf-8' }), 'student-attendance-import-template.csv');
  }

  function clearFile() {
    setPreview([]);
    setFileName(null);
    setTruncated(false);
    setFileError(null);
    if (fileInputRef.current) fileInputRef.current.value = '';
  }

  const canImport = readyRows.length > 0 && !importMutation.isPending && !reading;

  return (
    <div className="space-y-5">
      <Card className="p-4 sm:p-5">
        <SectionTitle
          title={`Import students into ${section.name}`}
          subtitle="Upload a CSV or Excel sheet with register number, full name and an optional contact email. Up to 200 students at a time."
          action={
            <Button variant="secondary" size="sm" icon={Download} onClick={downloadTemplate}>
              Template CSV
            </Button>
          }
        />

        <label
          htmlFor="import-file"
          className={cx(
            'mt-1 flex cursor-pointer flex-col items-center justify-center gap-2 rounded-2xl border-2 border-dashed border-line-strong bg-bg-tint/40 px-4 py-8 text-center transition-colors hover:border-accent hover:bg-accent-soft/40',
            reading && 'pointer-events-none opacity-60',
          )}
        >
          <span aria-hidden className="inline-flex size-12 items-center justify-center rounded-2xl bg-accent-soft text-accent">
            <Upload className="size-5" />
          </span>
          <span className="font-semibold text-ink">{reading ? 'Reading the sheet…' : 'Choose a CSV or Excel file'}</span>
          <span className="max-w-md text-sm text-muted">
            Columns: <code className="font-mono text-xs">reg_no</code>, <code className="font-mono text-xs">full_name</code>,{' '}
            <code className="font-mono text-xs">contact_email</code> (optional). Headers like “Register No”, “Name” and
            “Email” also work.
          </span>
          <input
            ref={fileInputRef}
            id="import-file"
            type="file"
            accept=".csv,.xlsx,text/csv,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            className="sr-only"
            onChange={onFileChange}
          />
        </label>

        {fileError ? (
          <div className="mt-4">
            <Notice tone="danger" role="alert">
              {fileError}
            </Notice>
          </div>
        ) : null}
      </Card>

      {preview.length > 0 ? (
        <Card>
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-line px-4 py-3.5 sm:px-5">
            <div className="min-w-0">
              <p className="flex items-center gap-2 font-semibold text-ink">
                <FileSpreadsheet aria-hidden className="size-4.5 text-accent" />
                <span className="truncate">{fileName}</span>
              </p>
              <p className="mt-0.5 text-sm text-muted">
                {preview.length} {preview.length === 1 ? 'row' : 'rows'} found ·{' '}
                <span className="font-semibold text-safe">{readyRows.length} ready</span>
                {invalidRows.length > 0 ? (
                  <>
                    {' '}
                    · <span className="font-semibold text-danger">{invalidRows.length} need fixing</span>
                  </>
                ) : null}
                {truncated ? ` · only the first ${MAX_IMPORT_ROWS} rows will be imported` : ''}
              </p>
            </div>
            <Button variant="ghost" size="sm" onClick={clearFile} disabled={importMutation.isPending}>
              Remove file
            </Button>
          </div>

          {invalidRows.length > 0 ? (
            <div className="border-b border-line px-4 py-3 sm:px-5">
              <Notice tone="warning">
                Rows with problems are skipped and listed after the import. Fix them in the sheet and import again, or
                import the {readyRows.length} ready {readyRows.length === 1 ? 'row' : 'rows'} now.
              </Notice>
            </div>
          ) : null}

          <div className="max-h-80 overflow-auto">
            <table className="w-full min-w-max border-collapse text-sm">
              <caption className="sr-only">Preview of rows to import</caption>
              <thead className="sticky top-0 z-10 bg-bg-tint">
                <tr className="border-b border-line">
                  <th scope="col" className="px-4 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                    Row
                  </th>
                  <th scope="col" className="px-3 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                    Reg no
                  </th>
                  <th scope="col" className="px-3 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                    Full name
                  </th>
                  <th scope="col" className="px-3 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                    Contact email
                  </th>
                  <th scope="col" className="px-4 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                    Status
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {preview.map((row) => (
                  <tr key={`${row.row}-${row.reg_no}`} className={row.error ? 'bg-danger-soft/40' : undefined}>
                    <td className="tnum px-4 py-2.5 text-muted">{row.row}</td>
                    <td className="px-3 py-2.5 font-mono text-xs font-semibold text-ink">{row.reg_no || '—'}</td>
                    <td className="px-3 py-2.5 text-ink">{row.full_name || '—'}</td>
                    <td className="px-3 py-2.5 text-ink-2">{row.contact_email || <span className="text-muted">—</span>}</td>
                    <td className="px-4 py-2.5">
                      {row.error ? (
                        <span className="flex items-start gap-1.5 text-xs font-medium text-danger">
                          <XCircle aria-hidden className="mt-0.5 size-3.5 shrink-0" />
                          {row.error}
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-safe">
                          <CheckCircle2 aria-hidden className="size-3.5" /> Ready
                        </span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 border-t border-line bg-bg-tint/50 px-4 py-3.5 sm:px-5">
            <p className="flex items-start gap-2 text-xs text-muted sm:max-w-md">
              <KeyRound aria-hidden className="mt-0.5 size-3.5 shrink-0 text-accent" />
              Each new student gets a random temporary password. Passwords are shown once after the import and must be
              changed at first sign-in.
            </p>
            <Button icon={Upload} loading={importMutation.isPending} disabled={!canImport} onClick={() => importMutation.mutate()}>
              Import {readyRows.length} {readyRows.length === 1 ? 'student' : 'students'}
            </Button>
          </div>
        </Card>
      ) : null}

      {outcome ? (
        <Card>
          <div className="border-b border-line px-4 py-3.5 sm:px-5">
            <h2 className="flex items-center gap-2 text-lg font-semibold">
              <ShieldCheck aria-hidden className="size-5 text-accent" />
              Last import into {outcome.sectionName}
            </h2>
            <p className="mt-0.5 text-sm text-muted">
              <span className="font-semibold text-safe">{outcome.created.length} created</span>
              {outcome.failed.length > 0 ? (
                <>
                  {' '}
                  · <span className="font-semibold text-danger">{outcome.failed.length} skipped</span>
                </>
              ) : null}
            </p>
          </div>
          {outcome.failed.length > 0 ? (
            <ul className="divide-y divide-line">
              {outcome.failed.map((row, index) => (
                <li key={`${row.reg_no}-${index}`} className="flex flex-wrap items-baseline gap-x-3 gap-y-0.5 px-4 py-2.5 text-sm sm:px-5">
                  <span className="font-mono text-xs font-semibold text-ink">{row.reg_no}</span>
                  <span className="text-ink-2">{row.full_name || 'Unnamed row'}</span>
                  <span className="text-xs text-danger">{row.error}</span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="px-4 py-3.5 text-sm text-muted sm:px-5">
              Every row was imported. Use the Credentials button at the top of the page to view and download the
              temporary passwords for {outcome.sectionName}.
            </p>
          )}
        </Card>
      ) : null}
    </div>
  );
}

// ---------------------------------------------------------------------------
// Representatives tab
// ---------------------------------------------------------------------------

function RepsTab({
  section,
  onIssued,
}: {
  section: Section;
  onIssued: (rows: TempCredentials[]) => void;
}) {
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const repsQuery = useSectionReps(section.id, true);
  const rosterQuery = useSectionRoster(section.id, true);

  const [repType, setRepType] = useState<'CR' | 'LR'>('CR');
  const [regNo, setRegNo] = useState('');
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [assignSeat, setAssignSeat] = useState<'CR' | 'LR' | null>(null);
  const [assignProfileId, setAssignProfileId] = useState('');
  const [removeTarget, setRemoveTarget] = useState<RepWithProfile | null>(null);
  const [selectedRepIds, setSelectedRepIds] = useState<Set<string>>(() => new Set());
  const [bulkRemoveConfirmOpen, setBulkRemoveConfirmOpen] = useState(false);

  const bulkRemoveRepsMutation = useMutation({
    mutationFn: (profileIds: string[]) => adminRemoveRepsBulk(profileIds),
    onSuccess: async (result) => {
      setBulkRemoveConfirmOpen(false);
      setSelectedRepIds(new Set(result.failed.map((item) => item.profile_id)));
      if (result.failed.length > 0) {
        toast(
          `Removed ${result.removed.length} ${result.removed.length === 1 ? 'representative' : 'representatives'}. ${result.failed.length} failed.`,
          result.removed.length > 0 ? 'info' : 'error',
        );
      } else {
        toast(`Removed ${result.removed.length} ${result.removed.length === 1 ? 'representative' : 'representatives'}.`, 'success');
      }
      await refreshRepData();
    },
    onError: (error) => {
      setBulkRemoveConfirmOpen(false);
      toast(errorMessage(error, 'Could not remove the selected representatives.'), 'error');
    },
  });

  function toggleRepSelected(id: string) {
    setSelectedRepIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  async function refreshRepData() {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['reps'] }),
      queryClient.invalidateQueries({ queryKey: ['profiles'] }),
      queryClient.invalidateQueries({ queryKey: ['disputes'] }),
    ]);
  }

  const createMutation = useMutation({
    mutationFn: () => {
      const regErr = validateRegNo(regNo);
      if (regErr) throw new Error(regErr);
      if (fullName.trim().length < 2 || fullName.trim().length > 120) throw new Error('Full name must be 2–120 characters.');
      const emailErr = validateEmail(email);
      if (emailErr) throw new Error(emailErr);
      return manageReps({
        action: 'create',
        section_id: section.id,
        rep_type: repType === 'CR' ? 'cr' : 'lr',
        reg_no: regNo.trim().toUpperCase(),
        full_name: fullName.trim().replace(/\s+/g, ' '),
        contact_email: email.trim() ? email.trim().toLowerCase() : null,
      });
    },
    onSuccess: async (result) => {
      setFormError(null);
      if (result.temp_password) {
        onIssued([
          {
            reg_no: result.reg_no,
            full_name: result.full_name ?? 'Representative',
            temp_password: result.temp_password,
          },
        ]);
      }
      toast(
        `${result.full_name ?? result.reg_no} is now the ${result.rep_type ?? repType} of ${section.name}.` +
          (result.replaced_profile_id ? ' The previous representative is now a student.' : ''),
        'success',
      );
      setRegNo('');
      setFullName('');
      setEmail('');
      await refreshRepData();
    },
    onError: (error) => setFormError(errorMessage(error, 'Could not add the representative.')),
  });

  const assignMutation = useMutation({
    mutationFn: () => {
      if (!assignSeat) throw new Error('Choose a seat.');
      if (!assignProfileId) throw new Error('Choose a student to promote.');
      return manageReps({
        action: 'assign',
        section_id: section.id,
        rep_type: assignSeat === 'CR' ? 'cr' : 'lr',
        profile_id: assignProfileId,
      });
    },
    onSuccess: async (result, _variables) => {
      toast(
        `${result.full_name ?? result.reg_no} is now the ${result.rep_type ?? assignSeat} of ${section.name}.` +
          (result.replaced_profile_id ? ' The previous representative is now a student.' : ''),
        'success',
      );
      setAssignSeat(null);
      setAssignProfileId('');
      await refreshRepData();
    },
    onError: (error) => {
      toast(errorMessage(error, 'Could not assign the representative.'), 'error');
      setAssignSeat(null);
    },
  });

  const removeMutation = useMutation({
    mutationFn: (profileId: string) => manageReps({ action: 'remove', profile_id: profileId }),
    onSuccess: async (result) => {
      toast(`${result.full_name ?? result.reg_no} is now a student.`, 'success');
      setRemoveTarget(null);
      await refreshRepData();
    },
    onError: (error) => {
      toast(errorMessage(error, 'Could not remove the representative.'), 'error');
      setRemoveTarget(null);
    },
  });

  const reps = repsQuery.data ?? [];
  const repFor = (type: 'CR' | 'LR') => reps.find((rep) => rep.rep_type === type) ?? null;
  const students = (rosterQuery.data ?? []).filter((student) => !reps.some((rep) => rep.profile_id === student.id));
  const assignOptions = students;

  function openAssign(seat: 'CR' | 'LR') {
    setAssignSeat(seat);
    setAssignProfileId(students[0]?.id ?? '');
  }

  return (
    <div className="space-y-5">
      <section aria-labelledby="reps-seats-heading">
        <SectionTitle
          id="reps-seats-heading"
          title="Representative seats"
          subtitle="CR and LR have the same rights: mark attendance, review disputes and see reports for this section only."
        />
        {repsQuery.isLoading ? (
          <SkeletonCard lines={4} />
        ) : repsQuery.isError ? (
          <ErrorState message="Representatives could not be loaded." onRetry={() => void repsQuery.refetch()} />
        ) : (
          <>
          {selectedRepIds.size > 0 ? (
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-line bg-bg-tint/60 px-3.5 py-2.5">
              <span className="text-sm font-semibold text-ink-2">{selectedRepIds.size} selected</span>
              <div className="flex items-center gap-2">
                <Button variant="ghost" size="sm" onClick={() => setSelectedRepIds(new Set())} disabled={bulkRemoveRepsMutation.isPending}>
                  Clear
                </Button>
                <Button
                  variant="danger"
                  size="sm"
                  icon={UserMinus}
                  onClick={() => setBulkRemoveConfirmOpen(true)}
                  disabled={bulkRemoveRepsMutation.isPending}
                >
                  Remove rep role
                </Button>
              </div>
            </div>
          ) : null}
          <div className="grid gap-3.5 sm:grid-cols-2">
            {(['CR', 'LR'] as const).map((seat) => {
              const rep = repFor(seat);
              const profile = rep?.profile ?? null;
              return (
                <Card key={seat} className="flex flex-col p-4 sm:p-5">
                  <div className="flex items-center justify-between gap-3">
                    <span className="inline-flex items-center gap-2">
                      {rep ? (
                        <input
                          type="checkbox"
                          checked={selectedRepIds.has(rep.profile_id)}
                          onChange={() => toggleRepSelected(rep.profile_id)}
                          aria-label={`Select ${profile?.full_name ?? `${seat} representative`}`}
                          className="size-4 accent-accent"
                        />
                      ) : null}
                      <Badge tone={seat === 'CR' ? 'accent' : 'neutral'}>{seat}</Badge>
                      <span className="text-sm font-semibold text-ink">
                        {seat === 'CR' ? 'Class Representative' : 'Lady Representative'}
                      </span>
                    </span>
                    {rep ? <Badge tone="safe" dot>Filled</Badge> : <Badge tone="outline">Open seat</Badge>}
                  </div>

                  {rep && profile ? (
                    <>
                      <p className="mt-3 font-semibold text-ink">{profile.full_name}</p>
                      <p className="mt-0.5 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs text-muted">
                        <span className="font-mono">{profile.reg_no}</span>
                        {profile.contact_email ? (
                          <span className="inline-flex items-center gap-1">
                            <Mail aria-hidden className="size-3" /> {profile.contact_email}
                          </span>
                        ) : (
                          <span>No email on file</span>
                        )}
                      </p>
                      {profile.must_change_password ? (
                        <p className="mt-2">
                          <Badge tone="warning">Has not signed in yet</Badge>
                        </p>
                      ) : null}
                      <div className="mt-4 flex flex-wrap gap-2">
                        <Button variant="secondary" size="sm" icon={UserPlus} onClick={() => openAssign(seat)} disabled={assignOptions.length === 0}>
                          Replace with student
                        </Button>
                        <Button variant="ghost" size="sm" icon={UserMinus} onClick={() => setRemoveTarget(rep)}>
                          Remove
                        </Button>
                      </div>
                    </>
                  ) : rep ? (
                    <>
                      <p className="mt-3 text-sm text-muted">This seat is linked to an account that could not be loaded.</p>
                      <div className="mt-4 flex flex-wrap gap-2">
                        <Button variant="ghost" size="sm" icon={UserMinus} onClick={() => setRemoveTarget(rep)}>
                          Free up seat
                        </Button>
                      </div>
                    </>
                  ) : (
                    <>
                      <p className="mt-3 text-sm text-muted">
                        Nobody holds this seat yet. Create a new account below, or promote a student from {section.name}.
                      </p>
                      <div className="mt-4">
                        {students.length > 0 ? (
                          <Button variant="secondary" size="sm" icon={UserPlus} onClick={() => openAssign(seat)}>
                            Assign a student
                          </Button>
                        ) : null}
                      </div>
                    </>
                  )}
                </Card>
              );
            })}
          </div>
          </>
        )}
      </section>

      <Card className="p-4 sm:p-5">
        <SectionTitle
          title="Create a new representative account"
          subtitle="Creates a fresh account with a random temporary password. The current holder of the chosen seat becomes a student."
        />
        <form
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault();
            createMutation.mutate();
          }}
        >
          {formError ? (
            <Notice tone="danger" role="alert">
              {formError}
            </Notice>
          ) : null}
          <div className="grid gap-4 sm:grid-cols-[11rem_minmax(0,1fr)]">
            <Field label="Seat" htmlFor="rep-seat">
              <Select id="rep-seat" value={repType} onChange={(event) => setRepType(event.target.value as 'CR' | 'LR')}>
                <option value="CR">CR — Class Representative</option>
                <option value="LR">LR — Lady Representative</option>
              </Select>
            </Field>
            <Field label="Register number" htmlFor="rep-reg-no">
              <Input
                id="rep-reg-no"
                value={regNo}
                onChange={(event) => setRegNo(event.target.value)}
                placeholder="22CS045"
                autoComplete="off"
                autoCapitalize="characters"
                spellCheck={false}
                maxLength={32}
              />
            </Field>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Full name" htmlFor="rep-name">
              <Input
                id="rep-name"
                value={fullName}
                onChange={(event) => setFullName(event.target.value)}
                placeholder="Student's full name"
                autoComplete="off"
                maxLength={120}
              />
            </Field>
            <Field label="Contact email (optional)" htmlFor="rep-email" hint="Used only for attendance alerts if push is unavailable.">
              <Input
                id="rep-email"
                type="email"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                placeholder="name@example.com"
                autoComplete="off"
                maxLength={254}
              />
            </Field>
          </div>
          <div className="flex justify-end">
            <Button type="submit" icon={UserCog} loading={createMutation.isPending}>
              Create {repType} account
            </Button>
          </div>
        </form>
      </Card>

      <Modal
        open={assignSeat !== null}
        onClose={() => {
          if (!assignMutation.isPending) setAssignSeat(null);
        }}
        title={assignSeat ? `Assign a ${assignSeat} for ${section.name}` : 'Assign representative'}
        description="Pick a student from this section. They keep their attendance record and sign-in password; their role changes right away."
        footer={
          <>
            <Button variant="ghost" onClick={() => setAssignSeat(null)} disabled={assignMutation.isPending}>
              Cancel
            </Button>
            <Button
              icon={UserPlus}
              loading={assignMutation.isPending}
              disabled={!assignProfileId || assignOptions.length === 0}
              onClick={() => assignMutation.mutate()}
            >
              Make {assignSeat ?? 'rep'}
            </Button>
          </>
        }
      >
        {assignOptions.length === 0 ? (
          <Notice tone="warning">
            There are no students in {section.name} who are not already representatives. Import students first or create a
            new account.
          </Notice>
        ) : (
          <div className="space-y-4">
            {repFor(assignSeat ?? 'CR') ? (
              <WarningNote>
                The current {assignSeat} will be moved back to a student account. Their attendance and sign-in stay
                unchanged.
              </WarningNote>
            ) : null}
            <Field label="Student" htmlFor="assign-rep-student">
              <Select id="assign-rep-student" value={assignProfileId} onChange={(event) => setAssignProfileId(event.target.value)}>
                {assignOptions.map((student) => (
                  <option key={student.id} value={student.id}>
                    {student.reg_no} — {student.full_name}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
        )}
      </Modal>

      <ConfirmDialog
        open={Boolean(removeTarget)}
        onClose={() => {
          if (!removeMutation.isPending) setRemoveTarget(null);
        }}
        onConfirm={() => {
          if (removeTarget) removeMutation.mutate(removeTarget.profile_id);
        }}
        title={removeTarget ? `Remove ${removeTarget.profile?.full_name ?? 'this representative'}?` : 'Remove representative?'}
        description="They become a regular student again. Their account, password and attendance record are kept."
        confirmLabel="Remove representative"
        tone="danger"
        loading={removeMutation.isPending}
      />

      <ConfirmDialog
        open={bulkRemoveConfirmOpen}
        onClose={() => {
          if (!bulkRemoveRepsMutation.isPending) setBulkRemoveConfirmOpen(false);
        }}
        onConfirm={() => {
          if (selectedRepIds.size > 0) bulkRemoveRepsMutation.mutate([...selectedRepIds]);
        }}
        title={`Remove ${selectedRepIds.size} selected ${selectedRepIds.size === 1 ? 'representative' : 'representatives'}?`}
        description="They become regular students again. Their accounts, passwords and attendance records are kept."
        confirmLabel="Remove rep role"
        tone="danger"
        loading={bulkRemoveRepsMutation.isPending}
      />
    </div>
  );
}

// ---------------------------------------------------------------------------
// Rules tab
// ---------------------------------------------------------------------------

function RulesTab() {
  const { settings, refreshSettings } = useAuth();
  const queryClient = useQueryClient();
  const { toast } = useToast();
  const [threshold, setThreshold] = useState(String(settings.attendance_threshold));
  const [warning, setWarning] = useState(String(settings.warning_threshold));
  const [excused, setExcused] = useState(settings.excused_counts_present);
  const [timezone, setTimezone] = useState(settings.timezone);
  const [timeoutEnabled, setTimeoutEnabled] = useState(settings.student_session_timeout_enabled);
  const [formError, setFormError] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const lastSettingsRef = useRef(settings);

  const timezoneOptions = useMemo(() => {
    const list = [...TIMEZONES];
    if (settings.timezone && !list.includes(settings.timezone)) list.unshift(settings.timezone);
    return list;
  }, [settings.timezone]);

  const settingsLoaded = settings !== DEFAULT_SETTINGS;

  useEffect(() => {
    if (!settingsLoaded) void refreshSettings();
  }, [settingsLoaded, refreshSettings]);

  useEffect(() => {
    if (lastSettingsRef.current === settings) return;
    lastSettingsRef.current = settings;
    if (dirty) return;
    const timer = window.setTimeout(() => {
      setThreshold(String(settings.attendance_threshold));
      setWarning(String(settings.warning_threshold));
      setExcused(settings.excused_counts_present);
      setTimezone(settings.timezone);
      setTimeoutEnabled(settings.student_session_timeout_enabled);
      setFormError(null);
      setDirty(false);
    }, 0);
    return () => window.clearTimeout(timer);
  }, [settings, dirty]);

  const saveMutation = useMutation({
    mutationFn: async () => {
      const danger = Number(threshold);
      const warn = Number(warning);
      if (!Number.isInteger(danger) || danger < 1 || danger > 100) throw new Error('The minimum attendance must be a whole number from 1 to 100.');
      if (!Number.isInteger(warn) || warn < 1 || warn > 100) throw new Error('The safe threshold must be a whole number from 1 to 100.');
      if (warn < danger) throw new Error('The safe threshold must be at least the minimum attendance percentage.');
      if (!timezone.trim()) throw new Error('Choose a timezone.');
      return adminUpdateSettings(danger, warn, excused, timezone.trim(), timeoutEnabled);
    },
    onSuccess: async (saved) => {
      setThreshold(String(saved.attendance_threshold));
      setWarning(String(saved.warning_threshold));
      setExcused(saved.excused_counts_present);
      setTimezone(saved.timezone);
      setTimeoutEnabled(saved.student_session_timeout_enabled);
      setDirty(false);
      setFormError(null);
      await refreshSettings();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.myAttendance }),
        queryClient.invalidateQueries({ queryKey: ['overview'] }),
        queryClient.invalidateQueries({ queryKey: ['report'] }),
        queryClient.invalidateQueries({ queryKey: ['notifications'] }),
      ]);
      toast('Attendance rules updated for everyone.', 'success');
    },
    onError: (error) => setFormError(errorMessage(error, 'Could not save the rules.')),
  });

  const dangerNumber = Number(threshold);
  const warningNumber = Number(warning);
  const previewValid =
    Number.isInteger(dangerNumber) &&
    Number.isInteger(warningNumber) &&
    dangerNumber >= 1 &&
    dangerNumber <= 100 &&
    warningNumber >= dangerNumber &&
    warningNumber <= 100;

  return (
    <div className="space-y-5">
      <Card className="p-4 sm:p-5">
        <SectionTitle
          id="rules-heading"
          title="Attendance rules"
          subtitle="Applies to every section, report, notification and student home screen. Saving recalculates everyone's risk state."
        />
        {!settingsLoaded ? (
          <Notice tone="neutral" role="status" className="mb-4">
            Saved rules are still loading. The form will unlock once they arrive.
          </Notice>
        ) : null}
        <form
          className="space-y-5"
          onSubmit={(event) => {
            event.preventDefault();
            saveMutation.mutate();
          }}
        >
          {formError ? (
            <Notice tone="danger" role="alert">
              {formError}
            </Notice>
          ) : null}

          <div className="grid gap-4 sm:grid-cols-2">
            <Field
              label="Minimum attendance (%)"
              htmlFor="rules-threshold"
              hint="Students below this are “at risk” (red)."
            >
              <Input
                id="rules-threshold"
                type="number"
                inputMode="numeric"
                min={1}
                max={100}
                step={1}
                value={threshold}
                onChange={(event) => {
                  setThreshold(event.target.value);
                  setDirty(true);
                }}
                disabled={!settingsLoaded}
                className="tnum max-w-32"
              />
            </Field>
            <Field
              label="Safe attendance (%)"
              htmlFor="rules-warning"
              hint="Students from the minimum up to just below this are on “warning” (amber); at or above it they are safe (green)."
            >
              <Input
                id="rules-warning"
                type="number"
                inputMode="numeric"
                min={1}
                max={100}
                step={1}
                value={warning}
                onChange={(event) => {
                  setWarning(event.target.value);
                  setDirty(true);
                }}
                disabled={!settingsLoaded}
                className="tnum max-w-32"
              />
            </Field>
          </div>

          {previewValid ? (
            <div className="flex flex-wrap items-center gap-2 rounded-xl bg-surface-2 px-3.5 py-3 text-sm text-ink-2">
              <ShieldCheck aria-hidden className="size-4 shrink-0 text-accent" />
              <span>
                Safe at <strong className="text-safe">{warningNumber}%</strong> or above · Warning from{' '}
                <strong className="text-warning">{dangerNumber}%</strong> to just below {warningNumber}% · At risk below{' '}
                <strong className="text-danger">{dangerNumber}%</strong>
              </span>
            </div>
          ) : (
            <Notice tone="warning">
              Enter whole numbers from 1 to 100. The safe threshold must be at least the minimum attendance percentage.
            </Notice>
          )}

          <div className="rounded-xl border border-line px-3.5">
            <Switch
              checked={excused}
              onChange={(next) => {
                setExcused(next);
                setDirty(true);
              }}
              disabled={!settingsLoaded}
              label="OD and medical leave counts as present"
              description="When on, approved on-duty and medical absences count as attended in percentages, risk states and exports. When off, they count as missed."
            />
          </div>

          <div className="rounded-xl border border-line px-3.5">
            <Switch
              checked={timeoutEnabled}
              onChange={(next) => {
                setTimeoutEnabled(next);
                setDirty(true);
              }}
              disabled={!settingsLoaded}
              label="Student session timeout (3 minutes)"
              description="When on, student accounts are signed out automatically 3 minutes after signing in and see a countdown in the app. Turn off to let students stay signed in. Representatives and admins are never signed out by this timer."
            />
          </div>

          <Field label="College timezone" htmlFor="rules-timezone" hint="Used for “today”, daily reminders and timestamps.">
            <Select
              id="rules-timezone"
              value={timezone}
              onChange={(event) => {
                setTimezone(event.target.value);
                setDirty(true);
              }}
              disabled={!settingsLoaded}
              className="sm:max-w-sm"
            >
              {timezoneOptions.map((zone) => (
                <option key={zone} value={zone}>
                  {zone}
                </option>
              ))}
            </Select>
          </Field>

          <div className="flex flex-wrap items-center justify-end gap-2 border-t border-line pt-4">
            {dirty && settingsLoaded ? <span className="mr-auto text-xs text-muted">Unsaved changes</span> : null}
            <Button
              variant="ghost"
              disabled={!settingsLoaded || !dirty || saveMutation.isPending}
              onClick={() => {
                setThreshold(String(settings.attendance_threshold));
                setWarning(String(settings.warning_threshold));
                setExcused(settings.excused_counts_present);
                setTimezone(settings.timezone);
                setTimeoutEnabled(settings.student_session_timeout_enabled);
                setFormError(null);
                setDirty(false);
              }}
            >
              Discard
            </Button>
            <Button
              type="submit"
              icon={Settings2}
              loading={saveMutation.isPending}
              disabled={!settingsLoaded || !dirty || !previewValid}
            >
              Save rules
            </Button>
          </div>
        </form>
      </Card>

      <Card className="p-4 text-sm text-muted sm:p-5">
        <p className="flex items-start gap-2.5">
          <Info aria-hidden className="mt-0.5 size-4 shrink-0 text-accent" />
          <span>
            Percentages are <strong className="text-ink-2">attended ÷ held classes</strong>, where only held sessions
            count (cancelled classes and holidays are ignored). The exact value decides the colour: a student at{' '}
            {Number.isInteger(dangerNumber) ? dangerNumber : settings.attendance_threshold}% is never rounded up into the
            safe band. Notifications are sent once when a student drops into a lower band (safe → warning → danger) and
            never repeated for the same drop; recovering resets it quietly.
          </span>
        </p>
      </Card>
    </div>
  );
}

// ---------------------------------------------------------------------------
// Page
// ---------------------------------------------------------------------------

export default function AdminPage() {
  const { settings } = useAuth();
  const { toast } = useToast();
  const sectionsQuery = useSections();
  const [tab, setTab] = useState<Tab>('students');
  const [selectedSectionId, setSelectedSectionId] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [issued, setIssued] = useState<TempCredentials[]>([]);
  const [issuedOpen, setIssuedOpen] = useState(false);

  const sections = useMemo(() => sortSections(sectionsQuery.data ?? []), [sectionsQuery.data]);
  const activeSection = sections.find((section) => section.id === selectedSectionId) ?? sections[0] ?? null;

  function handleIssued(rows: TempCredentials[]) {
    if (rows.length === 0) return;
    setIssued((prev) => [...rows, ...prev]);
    setIssuedOpen(true);
  }

  function downloadIssued() {
    if (issued.length === 0) return;
    const stamp = todayIn(settings.timezone);
    exportCredentialsCsv(issued, `student-attendance-credentials-${stamp}.csv`);
    toast(`Downloaded ${issued.length} temporary ${issued.length === 1 ? 'password' : 'passwords'}.`, 'success');
  }

  const credentialsButton = (
    <Button variant="secondary" size="sm" icon={KeyRound} disabled={issued.length === 0} onClick={() => setIssuedOpen(true)}>
      Credentials{issued.length > 0 ? ` (${issued.length})` : ''}
    </Button>
  );

  return (
    <div className="space-y-6">
      <PageHeading
        eyebrow="Admin · enrollment & rules"
        title="Admin console"
        subtitle="Sections, students, representatives and the rules that decide who is safe, on warning or at risk."
        action={credentialsButton}
      />

      {sectionsQuery.isLoading ? (
        <SkeletonCard lines={3} />
      ) : sectionsQuery.isError ? (
        <ErrorState message="Sections could not be loaded." onRetry={() => void sectionsQuery.refetch()} />
      ) : sections.length === 0 ? (
        <Card>
          <EmptyState
            icon={Users}
            title="Create your first section"
            description="Start with a class group such as “CSE-A”. Then import its students and pick a CR and LR. Subjects and the timetable are set up in the database seed or by your Supabase admin."
            action={
              <Button icon={Plus} onClick={() => setCreateOpen(true)}>
                New section
              </Button>
            }
          />
        </Card>
      ) : activeSection ? (
        <>
          <Card className="flex flex-col gap-3 p-4 sm:flex-row sm:items-end sm:justify-between sm:p-5">
            <Field label="Working section" htmlFor="admin-section" className="min-w-0 flex-1 sm:max-w-md">
              <Select id="admin-section" value={activeSection.id} onChange={(event) => setSelectedSectionId(event.target.value)}>
                {sections.map((section) => (
                  <option key={section.id} value={section.id}>
                    {section.name} · Year {section.year} · {section.department}
                  </option>
                ))}
              </Select>
            </Field>
            <div className="flex shrink-0 items-center gap-2">
              <Button variant="secondary" icon={Plus} onClick={() => setCreateOpen(true)}>
                New section
              </Button>
            </div>
          </Card>

          <div className="overflow-x-auto pb-1">
            <SegmentedControl<Tab> label="Admin sections" value={tab} onChange={setTab} options={TAB_OPTIONS} />
          </div>

          {tab === 'students' ? <StudentsTab key={`students-${activeSection.id}`} section={activeSection} onIssued={handleIssued} /> : null}
          {tab === 'import' ? <ImportTab key={`import-${activeSection.id}`} section={activeSection} onIssued={handleIssued} /> : null}
          {tab === 'reps' ? <RepsTab key={`reps-${activeSection.id}`} section={activeSection} onIssued={handleIssued} /> : null}
          {tab === 'notices' ? <AdminNoticesTab key={`notices-${activeSection.id}`} section={activeSection} sections={sections} /> : null}
          {tab === 'calendar' ? <AdminCalendarTab key={`calendar-${activeSection.id}`} section={activeSection} sections={sections} /> : null}
          {tab === 'audit' ? <AdminAuditTab key={`audit-${activeSection.id}`} sections={sections} /> : null}
          {tab === 'deliveries' ? <AdminDeliveriesTab /> : null}
          {tab === 'rules' ? <RulesTab /> : null}
        </>
      ) : null}

      <CreateSectionModal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        onCreated={(section) => {
          setSelectedSectionId(section.id);
          setCreateOpen(false);
        }}
      />

      <Modal
        open={issuedOpen}
        onClose={() => setIssuedOpen(false)}
        title="Temporary passwords"
        description="Share these privately with each person. They are shown only in this browser tab and are not stored anywhere else."
        size="lg"
        footer={
          <>
            <Button variant="ghost" onClick={() => setIssuedOpen(false)}>
              Close
            </Button>
            <Button variant="secondary" icon={Download} onClick={downloadIssued} disabled={issued.length === 0}>
              Download CSV
            </Button>
          </>
        }
      >
        {issued.length === 0 ? (
          <p className="text-sm text-muted">Nothing issued yet in this session.</p>
        ) : (
          <div className="space-y-4">
            <WarningNote>
              These passwords cannot be shown again. Download the CSV or copy each password before closing this window.
              Everyone must choose their own password at first sign-in.
            </WarningNote>
            <div className="overflow-x-auto rounded-xl border border-line">
              <table className="w-full min-w-max border-collapse text-sm">
                <caption className="sr-only">Issued temporary credentials</caption>
                <thead className="bg-bg-tint">
                  <tr className="border-b border-line">
                    <th scope="col" className="px-3 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                      Reg no
                    </th>
                    <th scope="col" className="px-3 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                      Name
                    </th>
                    <th scope="col" className="px-3 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                      Temporary password
                    </th>
                    <th scope="col" className="px-3 py-2.5 text-left text-xs font-bold tracking-wide text-muted uppercase">
                      Sign-in email
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {issued.map((row, index) => (
                    <tr key={`${row.reg_no}-${row.temp_password}-${index}`}>
                      <td className="px-3 py-2.5 font-mono text-xs font-semibold whitespace-nowrap text-ink">{row.reg_no}</td>
                      <td className="px-3 py-2.5 whitespace-nowrap text-ink">{row.full_name}</td>
                      <td className="px-3 py-2.5">
                        <span className="inline-flex items-center gap-1.5">
                          <code className="rounded-lg bg-surface-2 px-2 py-1 font-mono text-xs font-semibold whitespace-nowrap text-ink select-all">
                            {row.temp_password}
                          </code>
                          <CopyButton text={row.temp_password} label="Copy password" />
                        </span>
                      </td>
                      <td className="px-3 py-2.5 font-mono text-xs whitespace-nowrap text-muted">{loginEmailFor(row.reg_no)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <p className="text-xs text-muted">
              Students sign in with their register number and this password. “Sign-in email” is the internal address the
              app uses under the hood; they never need to type it.
            </p>
          </div>
        )}
      </Modal>
    </div>
  );
}
