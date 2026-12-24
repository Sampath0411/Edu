import { useMemo, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { CalendarPlus, CheckSquare, Pencil, Trash2, Upload } from 'lucide-react';
import Papa from 'papaparse';
import { useAuth } from '../../context/AuthContext';
import { MonthCalendar, monthBounds, type CalendarSessionItem, type SessionMarkSummary } from '../../components/Calendar';
import { ConfirmDialog, useToast } from '../../components/overlays';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  Field,
  Input,
  Notice,
  SectionTitle,
  Select,
} from '../../components/ui';
import {
  queryKeys,
  useHolidays,
  useSectionRecords,
  useSectionSessions,
  useSectionSubjects,
  useTimetable,
} from '../../hooks/queries';
import { adminDeleteHolidays, adminImportHolidays, adminUpsertHoliday, errorMessage } from '../../lib/api';
import { formatDate, todayIn } from '../../lib/dates';
import type { AttendanceStatus } from '../../lib/attendance';
import type { Holiday, HolidayImportResult, Section } from '../../types';

export function AdminCalendarTab({ section, sections }: { section: Section; sections: Section[] }) {
  const { settings } = useAuth();
  const { toast } = useToast();
  const queryClient = useQueryClient();
  const today = todayIn(settings.timezone);
  const [month, setMonth] = useState(() => today.slice(0, 7));
  const bounds = useMemo(() => monthBounds(month), [month]);

  const sessionsQuery = useSectionSessions(section.id, bounds.from, bounds.to);
  const recordsQuery = useSectionRecords(section.id, bounds.from, bounds.to);
  const holidaysQuery = useHolidays();
  const timetableQuery = useTimetable(section.id);
  const subjectsQuery = useSectionSubjects(section.id, false);

  const subjects = useMemo(() => subjectsQuery.data ?? [], [subjectsQuery.data]);
  const subjectMap = useMemo(() => new Map(subjects.map((subject) => [subject.id, subject])), [subjects]);
  const allHolidays = useMemo(() => holidaysQuery.data ?? [], [holidaysQuery.data]);
  const visibleHolidays = useMemo(
    () => allHolidays.filter((holiday) => holiday.section_id === null || holiday.section_id === section.id),
    [allHolidays, section.id],
  );
  const sectionNameMap = useMemo(() => new Map(sections.map((item) => [item.id, item.name])), [sections]);

  const sessions = useMemo<CalendarSessionItem[]>(
    () =>
      (sessionsQuery.data ?? []).map((session) => {
        const subject = subjectMap.get(session.subject_id);
        return {
          id: session.id,
          date: session.date,
          period_no: session.period_no,
          start_time: session.start_time,
          end_time: session.end_time,
          room: session.room,
          status: session.status,
          is_substitute: session.is_substitute,
          subject_id: session.subject_id,
          section_id: session.section_id,
          subject_name: subject?.name ?? 'Class',
          subject_code: subject?.code ?? null,
        };
      }),
    [sessionsQuery.data, subjectMap],
  );

  const sessionMarks = useMemo<Record<string, SessionMarkSummary>>(() => {
    const map: Record<string, SessionMarkSummary> = {};
    for (const record of recordsQuery.data ?? []) {
      const summary = map[record.session_id] ?? { present: 0, absent: 0, od: 0, medical: 0, total: 0 };
      const status = record.status as AttendanceStatus;
      if (status === 'present') summary.present += 1;
      else if (status === 'absent') summary.absent += 1;
      else if (status === 'od') summary.od += 1;
      else if (status === 'medical') summary.medical += 1;
      summary.total += 1;
      map[record.session_id] = summary;
    }
    return map;
  }, [recordsQuery.data]);

  // --- Single holiday add/edit ---------------------------------------------
  const [editing, setEditing] = useState<Holiday | null>(null);
  const [holidayDate, setHolidayDate] = useState(today);
  const [holidayTitle, setHolidayTitle] = useState('');
  const [holidayScope, setHolidayScope] = useState<'global' | 'section'>(section.id ? 'section' : 'global');
  const [holidayError, setHolidayError] = useState<string | null>(null);

  function resetHolidayForm() {
    setEditing(null);
    setHolidayDate(today);
    setHolidayTitle('');
    setHolidayScope('section');
    setHolidayError(null);
  }

  function startEdit(holiday: Holiday) {
    setEditing(holiday);
    setHolidayDate(holiday.date);
    setHolidayTitle(holiday.title);
    setHolidayScope(holiday.section_id ? 'section' : 'global');
    setHolidayError(null);
  }

  const refreshHolidays = () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.holidays }),
      queryClient.invalidateQueries({ queryKey: ['sessions'] }),
    ]);

  const upsertMutation = useMutation({
    mutationFn: () =>
      adminUpsertHoliday({
        holidayId: editing?.id ?? null,
        sectionId: holidayScope === 'section' ? section.id : null,
        date: holidayDate,
        title: holidayTitle.trim(),
      }),
    onSuccess: async (result) => {
      setHolidayError(null);
      toast(
        `${result.created ? 'Added' : 'Updated'} holiday "${result.title}" on ${formatDate(result.date, 'medium')}.`,
        'success',
      );
      resetHolidayForm();
      await refreshHolidays();
    },
    onError: (error) => setHolidayError(errorMessage(error, 'Could not save the holiday.')),
  });

  function submitHoliday() {
    if (!holidayDate) return setHolidayError('Choose a holiday date.');
    const title = holidayTitle.trim();
    if (title.length < 1 || title.length > 120) return setHolidayError('Holiday title must be 1-120 characters.');
    setHolidayError(null);
    upsertMutation.mutate();
  }

  // --- Delete selected holidays --------------------------------------------
  const [selectedHolidayIds, setSelectedHolidayIds] = useState<Set<string>>(() => new Set());
  const [deleteConfirmOpen, setDeleteConfirmOpen] = useState(false);
  const [showAllHolidays, setShowAllHolidays] = useState(false);
  const managedHolidays = showAllHolidays ? allHolidays : visibleHolidays;

  const deleteMutation = useMutation({
    mutationFn: (ids: string[]) => adminDeleteHolidays(ids),
    onSuccess: async (result) => {
      setDeleteConfirmOpen(false);
      setSelectedHolidayIds(new Set());
      toast(`Deleted ${result.deleted} ${result.deleted === 1 ? 'holiday' : 'holidays'}.`, 'success');
      await refreshHolidays();
    },
    onError: (error) => {
      setDeleteConfirmOpen(false);
      toast(errorMessage(error, 'Could not delete the selected holidays.'), 'error');
    },
  });

  function toggleHoliday(id: string) {
    setSelectedHolidayIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  // --- Bulk CSV import -----------------------------------------------------
  const [importError, setImportError] = useState<string | null>(null);
  const [importResult, setImportResult] = useState<HolidayImportResult | null>(null);
  const [pendingImportRows, setPendingImportRows] = useState<
    { row: number; date: string; title: string; section_id: string | null; sectionLabel: string }[]
  >([]);
  const [csvName, setCsvName] = useState('');

  function resolveSectionId(raw: string): { sectionId: string | null; label: string } | null {
    const text = raw.trim();
    if (!text || /^(all|global|none)$/i.test(text)) return { sectionId: null, label: 'All sections' };
    if (sections.some((item) => item.id.toLowerCase() === text.toLowerCase())) {
      return { sectionId: sections.find((item) => item.id.toLowerCase() === text.toLowerCase())!.id, label: sectionNameMap.get(text) ?? text };
    }
    const byName = sections.find((item) => item.name.trim().toLowerCase() === text.toLowerCase());
    if (byName) return { sectionId: byName.id, label: byName.name };
    return null;
  }

  async function handleCsvFile(file: File) {
    setImportError(null);
    setImportResult(null);
    setPendingImportRows([]);
    setCsvName(file.name);
    if (file.size > 512 * 1024) {
      setImportError('CSV file is too large. Keep it under 512 KB (max 1000 rows).');
      return;
    }
    const text = await file.text();
    const parsed = Papa.parse<Record<string, unknown>>(text, { header: true, skipEmptyLines: true });
    const headers = (parsed.meta.fields ?? []).map((header) => header.toLowerCase().replace(/[^a-z0-9]/g, ''));
    const dateIdx = headers.findIndex((h) => h === 'date' || h === 'holidaydate');
    const titleIdx = headers.findIndex((h) => h === 'title' || h === 'name' || h === 'holiday' || h === 'holidayname');
    const sectionIdx = headers.findIndex((h) => h === 'section' || h === 'sectionname' || h === 'scope' || h === 'sectionid');
    if (dateIdx < 0 || titleIdx < 0) {
      setImportError('CSV needs a header row with at least "date" and "title" columns (optional "section").');
      return;
    }
    if (parsed.data.length === 0) {
      setImportError('The CSV has no data rows.');
      return;
    }
    if (parsed.data.length > 1000) {
      setImportError('You can import at most 1000 holidays at once.');
      return;
    }
    const fields = parsed.meta.fields ?? [];
    const rows: { row: number; date: string; title: string; section_id: string | null; sectionLabel: string }[] = [];
    for (let index = 0; index < parsed.data.length; index += 1) {
      const record = parsed.data[index];
      const rawDate = String(record[fields[dateIdx]] ?? '').trim();
      const rawTitle = String(record[fields[titleIdx]] ?? '').trim();
      const rawSection = sectionIdx >= 0 ? String(record[fields[sectionIdx]] ?? '').trim() : '';
      if (!rawDate && !rawTitle && !rawSection) continue;
      if (rawSection) {
        const resolved = resolveSectionId(rawSection);
        if (!resolved) {
          setImportError(`Row ${index + 2}: section "${rawSection}" was not found. Use a section name or leave blank for all sections.`);
          return;
        }
        rows.push({ row: index + 2, date: rawDate, title: rawTitle, section_id: resolved.sectionId, sectionLabel: resolved.label });
      } else {
        rows.push({ row: index + 2, date: rawDate, title: rawTitle, section_id: null, sectionLabel: 'All sections' });
      }
    }
    if (rows.length === 0) {
      setImportError('The CSV has no holiday rows.');
      return;
    }
    setPendingImportRows(rows);
  }

  const importMutation = useMutation({
    mutationFn: () =>
      adminImportHolidays(
        pendingImportRows.map((row) => ({
          date: row.date,
          title: row.title,
          section_id: row.section_id,
        })),
      ),
    onSuccess: async (result) => {
      setImportResult(result);
      setPendingImportRows([]);
      toast(
        `Imported ${result.imported}, updated ${result.updated}${result.skipped ? `, skipped ${result.skipped}` : ''}.`,
        result.imported + result.updated > 0 ? 'success' : 'error',
      );
      await refreshHolidays();
    },
    onError: (error) => setImportError(errorMessage(error, 'Could not import the holidays.')),
  });

  return (
    <div className="space-y-5">
      <MonthCalendar
        month={month}
        onMonthChange={setMonth}
        today={today}
        sessions={sessions}
        timetable={timetableQuery.data ?? []}
        subjects={subjects}
        holidays={visibleHolidays}
        sessionMarks={sessionMarks}
        loading={sessionsQuery.isLoading || recordsQuery.isLoading}
      />

      <Card className="p-4 sm:p-5">
        <SectionTitle
          title={editing ? 'Edit holiday' : 'Add a holiday'}
          subtitle="Holidays apply to all sections, or only to the working section. Adding the same date and scope again updates the title."
        />
        <div className="space-y-4">
          {holidayError ? (
            <Notice tone="danger" role="alert">
              {holidayError}
            </Notice>
          ) : null}
          <div className="grid gap-4 sm:grid-cols-[11rem_minmax(0,1fr)_13rem]">
            <Field label="Date" htmlFor="holiday-date">
              <Input id="holiday-date" type="date" value={holidayDate} onChange={(event) => setHolidayDate(event.target.value)} />
            </Field>
            <Field label="Title" htmlFor="holiday-title" hint="For example: Independence Day, College closed.">
              <Input
                id="holiday-title"
                value={holidayTitle}
                onChange={(event) => setHolidayTitle(event.target.value)}
                maxLength={120}
                placeholder="Holiday name"
                autoComplete="off"
              />
            </Field>
            <Field label="Applies to" htmlFor="holiday-scope">
              <Select id="holiday-scope" value={holidayScope} onChange={(event) => setHolidayScope(event.target.value as 'global' | 'section')}>
                <option value="section">{section.name} only</option>
                <option value="global">All sections</option>
              </Select>
            </Field>
          </div>
          <div className="flex flex-wrap justify-end gap-2">
            {editing ? (
              <Button variant="ghost" onClick={resetHolidayForm} disabled={upsertMutation.isPending}>
                Cancel edit
              </Button>
            ) : null}
            <Button icon={editing ? CheckSquare : CalendarPlus} loading={upsertMutation.isPending} onClick={submitHoliday}>
              {editing ? 'Save holiday' : 'Add holiday'}
            </Button>
          </div>
        </div>
      </Card>

      <Card className="p-4 sm:p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <SectionTitle
            title="Manage holidays"
            subtitle={`Showing ${showAllHolidays ? 'all sections' : `${section.name} and shared holidays`}. Select holidays to delete in bulk.`}
          />
          <Button variant="secondary" size="sm" onClick={() => setShowAllHolidays((value) => !value)}>
            {showAllHolidays ? `Show ${section.name} only` : 'Show all sections'}
          </Button>
        </div>
        {selectedHolidayIds.size > 0 ? (
          <div className="mt-3 mb-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-line bg-bg-tint/60 px-3.5 py-2.5">
            <span className="text-sm font-semibold text-ink-2">{selectedHolidayIds.size} selected</span>
            <div className="flex items-center gap-2">
              <Button variant="ghost" size="sm" onClick={() => setSelectedHolidayIds(new Set())} disabled={deleteMutation.isPending}>
                Clear
              </Button>
              <Button variant="danger" size="sm" icon={Trash2} onClick={() => setDeleteConfirmOpen(true)} disabled={deleteMutation.isPending}>
                Delete selected
              </Button>
            </div>
          </div>
        ) : null}
        {holidaysQuery.isLoading ? (
          <p className="mt-3 text-sm text-muted">Loading holidays.</p>
        ) : managedHolidays.length === 0 ? (
          <EmptyState icon={CalendarPlus} title="No holidays yet" description="Add a holiday above or import a CSV list." />
        ) : (
          <ul className="mt-3 divide-y divide-line">
            {[...managedHolidays]
              .sort((a, b) => a.date.localeCompare(b.date) || a.title.localeCompare(b.title))
              .map((holiday) => (
                <li key={holiday.id} className="flex flex-wrap items-center gap-x-3 gap-y-2 py-2.5">
                  <input
                    type="checkbox"
                    checked={selectedHolidayIds.has(holiday.id)}
                    onChange={() => toggleHoliday(holiday.id)}
                    aria-label={`Select holiday ${holiday.title} on ${holiday.date}`}
                    className="size-4 shrink-0 accent-accent"
                  />
                  <div className="min-w-0 flex-1">
                    <p className="font-semibold text-ink">{holiday.title}</p>
                    <p className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-muted">
                      <span className="tnum">{formatDate(holiday.date, 'medium')}</span>
                      <Badge tone={holiday.section_id ? 'accent' : 'neutral'}>
                        {holiday.section_id ? sectionNameMap.get(holiday.section_id) ?? 'Section' : 'All sections'}
                      </Badge>
                    </p>
                  </div>
                  <Button variant="secondary" size="sm" icon={Pencil} onClick={() => startEdit(holiday)}>
                    Edit
                  </Button>
                </li>
              ))}
          </ul>
        )}
      </Card>

      <Card className="p-4 sm:p-5">
        <SectionTitle
          title="Bulk import holidays"
          subtitle='Upload a CSV with columns date,title,section. Use YYYY-MM-DD dates. Leave section blank or write "all" for every section; a matching section name scopes it. Existing date + scope rows are updated.'
        />
        <div className="mt-3 space-y-3">
          {importError ? (
            <Notice tone="danger" role="alert">
              {importError}
            </Notice>
          ) : null}
          <div className="flex flex-wrap items-center gap-3">
            <label className="inline-flex cursor-pointer items-center gap-2 rounded-full border border-line px-3.5 py-2 text-sm font-semibold text-ink-2 hover:border-accent hover:text-accent">
              <Upload aria-hidden className="size-4" />
              Choose CSV file
              <input
                type="file"
                accept=".csv,text/csv"
                className="sr-only"
                onChange={(event) => {
                  const file = event.target.files?.[0];
                  if (file) void handleCsvFile(file);
                  event.target.value = '';
                }}
              />
            </label>
            {csvName ? <span className="text-xs text-muted">{csvName}</span> : null}
          </div>
          {pendingImportRows.length > 0 ? (
            <div className="space-y-3">
              <div className="max-h-56 overflow-y-auto rounded-xl border border-line">
                <table className="w-full text-left text-sm">
                  <thead className="bg-surface-2 text-xs text-muted">
                    <tr>
                      <th className="px-3 py-2">Date</th>
                      <th className="px-3 py-2">Title</th>
                      <th className="px-3 py-2">Section</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-line">
                    {pendingImportRows.slice(0, 100).map((row) => (
                      <tr key={row.row}>
                        <td className="tnum px-3 py-2">{row.date || '—'}</td>
                        <td className="px-3 py-2">{row.title || '—'}</td>
                        <td className="px-3 py-2 text-muted">{row.sectionLabel}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <p className="text-xs text-muted">
                  {pendingImportRows.length} {pendingImportRows.length === 1 ? 'row' : 'rows'} ready
                  {pendingImportRows.length > 100 ? ` (showing first 100)` : ''}. Invalid rows are reported after import.
                </p>
                <div className="flex gap-2">
                  <Button variant="ghost" size="sm" onClick={() => setPendingImportRows([])} disabled={importMutation.isPending}>
                    Clear
                  </Button>
                  <Button size="sm" icon={Upload} loading={importMutation.isPending} onClick={() => importMutation.mutate()}>
                    Import {pendingImportRows.length} {pendingImportRows.length === 1 ? 'holiday' : 'holidays'}
                  </Button>
                </div>
              </div>
            </div>
          ) : null}
          {importResult ? (
            <div className="space-y-2">
              <Notice tone={importResult.imported + importResult.updated > 0 ? 'accent' : 'warning'}>
                Imported {importResult.imported}, updated {importResult.updated}, skipped {importResult.skipped}.
              </Notice>
              {importResult.errors.length > 0 ? (
                <ul className="max-h-40 space-y-1 overflow-y-auto rounded-xl bg-danger-soft px-3.5 py-2.5 text-sm text-danger">
                  {importResult.errors.map((item, index) => (
                    <li key={`${item.row}-${index}`}>
                      Row {item.row} ({item.date || 'no date'} — {item.title || 'no title'}): {item.error}
                    </li>
                  ))}
                </ul>
              ) : null}
            </div>
          ) : null}
        </div>
      </Card>

      <ConfirmDialog
        open={deleteConfirmOpen}
        onClose={() => {
          if (!deleteMutation.isPending) setDeleteConfirmOpen(false);
        }}
        onConfirm={() => {
          if (selectedHolidayIds.size > 0) deleteMutation.mutate([...selectedHolidayIds]);
        }}
        title={`Delete ${selectedHolidayIds.size} selected ${selectedHolidayIds.size === 1 ? 'holiday' : 'holidays'}?`}
        description="Holiday dates are removed from the calendar for everyone in scope. Attendance already recorded is not affected."
        confirmLabel={`Delete ${selectedHolidayIds.size} ${selectedHolidayIds.size === 1 ? 'holiday' : 'holidays'}`}
        tone="danger"
        loading={deleteMutation.isPending}
      />
    </div>
  );
}
