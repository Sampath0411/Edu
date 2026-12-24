import { useMemo, useState } from 'react';
import { CalendarDays, ChevronLeft, ChevronRight, Clock, MapPin } from 'lucide-react';
import { Badge, Card, cx } from './ui';
import { formatDate, formatTimeRange, isoDayOfWeek, monthGrid, MONTHS, WEEKDAYS_SHORT } from '../lib/dates';
import { statusLabel, type AttendanceStatus } from '../lib/attendance';
import type { Holiday, Subject, TimetableSlot } from '../types';

export interface CalendarSessionItem {
  id: string;
  date: string;
  period_no: number;
  start_time: string | null;
  end_time: string | null;
  room: string | null;
  status: 'held' | 'cancelled' | 'holiday';
  is_substitute?: boolean;
  subject_id: string;
  section_id: string;
  subject_name: string | null;
  subject_code: string | null;
  attendance_status?: AttendanceStatus | null;
  record_id?: string | null;
}

export interface SessionMarkSummary {
  present: number;
  absent: number;
  od: number;
  medical: number;
  total: number;
}

export function monthBounds(month: string): { from: string; to: string } {
  const [year, monthIndex] = month.split('-').map(Number);
  const lastDay = new Date(Date.UTC(year, monthIndex, 0)).getUTCDate();
  return {
    from: `${year}-${String(monthIndex).padStart(2, '0')}-01`,
    to: `${year}-${String(monthIndex).padStart(2, '0')}-${String(lastDay).padStart(2, '0')}`,
  };
}

export function addMonths(month: string, delta: number): string {
  const [year, monthIndex] = month.split('-').map(Number);
  const next = new Date(Date.UTC(year, monthIndex - 1 + delta, 1));
  return `${next.getUTCFullYear()}-${String(next.getUTCMonth() + 1).padStart(2, '0')}`;
}

export function monthLabel(month: string): string {
  const [year, monthIndex] = month.split('-').map(Number);
  return `${MONTHS[Math.max(0, Math.min(11, monthIndex - 1))]} ${year}`;
}

function statusTone(status: AttendanceStatus): 'safe' | 'danger' | 'accent' {
  if (status === 'present') return 'safe';
  if (status === 'absent') return 'danger';
  return 'accent';
}

export function MonthCalendar({
  month,
  onMonthChange,
  today,
  sessions,
  timetable,
  subjects,
  holidays,
  sessionMarks,
  loading = false,
}: {
  month: string;
  onMonthChange: (next: string) => void;
  today: string;
  sessions: CalendarSessionItem[];
  timetable: TimetableSlot[];
  subjects: Subject[];
  holidays: Holiday[];
  /** Present/absent counts per session id (representative and admin views). */
  sessionMarks?: Record<string, SessionMarkSummary>;
  loading?: boolean;
}) {
  const [selectedDate, setSelectedDate] = useState<string>(() =>
    today.startsWith(month) ? today : `${month}-01`,
  );
  const selected = selectedDate.startsWith(month)
    ? selectedDate
    : today.startsWith(month)
      ? today
      : `${month}-01`;

  const [year, monthIndex] = month.split('-').map(Number);
  const cells = useMemo(() => monthGrid(year, monthIndex - 1), [year, monthIndex]);
  const subjectMap = useMemo(() => new Map(subjects.map((subject) => [subject.id, subject])), [subjects]);

  const sessionsByDate = useMemo(() => {
    const map = new Map<string, CalendarSessionItem[]>();
    for (const session of sessions) {
      const list = map.get(session.date) ?? [];
      list.push(session);
      map.set(session.date, list);
    }
    for (const list of map.values()) list.sort((a, b) => a.period_no - b.period_no || a.date.localeCompare(b.date));
    return map;
  }, [sessions]);

  const holidaysByDate = useMemo(() => {
    const map = new Map<string, Holiday[]>();
    for (const holiday of holidays) {
      const list = map.get(holiday.date) ?? [];
      list.push(holiday);
      map.set(holiday.date, list);
    }
    return map;
  }, [holidays]);

  const slotsByDay = useMemo(() => {
    const map = new Map<number, TimetableSlot[]>();
    for (const slot of timetable) {
      const list = map.get(slot.day_of_week) ?? [];
      list.push(slot);
      map.set(slot.day_of_week, list);
    }
    for (const list of map.values()) list.sort((a, b) => a.period_no - b.period_no);
    return map;
  }, [timetable]);

  const daySessions = sessionsByDate.get(selected) ?? [];
  const dayHolidays = holidaysByDate.get(selected) ?? [];
  const daySlots = slotsByDay.get(isoDayOfWeek(selected)) ?? [];
  const unscheduledSlots = daySlots.filter(
    (slot) => !daySessions.some((session) => session.period_no === slot.period_no && session.subject_id === slot.subject_id),
  );

  return (
    <div className="space-y-4">
      <Card className="overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line px-4 py-3 sm:px-5">
          <div className="flex items-center gap-2">
            <CalendarDays aria-hidden className="size-5 text-accent" />
            <h2 className="text-lg font-semibold text-ink">{monthLabel(month)}</h2>
          </div>
          <div className="flex items-center gap-1">
            <button
              type="button"
              aria-label="Previous month"
              onClick={() => onMonthChange(addMonths(month, -1))}
              className="inline-flex size-10 items-center justify-center rounded-full border border-line text-ink-2 hover:border-accent hover:text-accent"
            >
              <ChevronLeft aria-hidden className="size-4" />
            </button>
            <button
              type="button"
              onClick={() => {
                onMonthChange(today.slice(0, 7));
                setSelectedDate(today);
              }}
              className="inline-flex min-h-10 items-center justify-center rounded-full border border-line px-3 text-sm font-semibold text-ink-2 hover:border-accent hover:text-accent"
            >
              Today
            </button>
            <button
              type="button"
              aria-label="Next month"
              onClick={() => onMonthChange(addMonths(month, 1))}
              className="inline-flex size-10 items-center justify-center rounded-full border border-line text-ink-2 hover:border-accent hover:text-accent"
            >
              <ChevronRight aria-hidden className="size-4" />
            </button>
          </div>
        </div>

        <div className="px-2 pt-3 pb-2 sm:px-4">
          <div className="grid grid-cols-7 gap-1">
            {WEEKDAYS_SHORT.map((day) => (
              <div key={day} className="py-1 text-center text-[0.6875rem] font-semibold tracking-wide text-muted uppercase">
                {day}
              </div>
            ))}
            {cells.map((date, index) => {
              if (!date) return <div key={`pad-${index}`} aria-hidden className="min-h-14 rounded-xl" />;
              const dayHolidaysForCell = holidaysByDate.get(date) ?? [];
              const daySessionsForCell = sessionsByDate.get(date) ?? [];
              const absent = daySessionsForCell.some((session) => session.attendance_status === 'absent');
              const present = daySessionsForCell.some(
                (session) => session.attendance_status === 'present' || session.attendance_status === 'od' || session.attendance_status === 'medical',
              );
              const heldCount = daySessionsForCell.filter((session) => session.status === 'held').length;
              const cancelledCount = daySessionsForCell.filter((session) => session.status === 'cancelled').length;
              const isToday = date === today;
              const isSelected = date === selected;
              const isWeekend = index % 7 >= 5;
              return (
                <button
                  key={date}
                  type="button"
                  aria-label={`${formatDate(date, 'long')}${dayHolidaysForCell.length ? `, holiday: ${dayHolidaysForCell[0].title}` : ''}${heldCount ? `, ${heldCount} held class${heldCount === 1 ? '' : 'es'}` : ''}`}
                  aria-pressed={isSelected}
                  onClick={() => setSelectedDate(date)}
                  className={cx(
                    'relative flex min-h-14 flex-col items-center justify-start gap-1 rounded-xl border p-1.5 text-center transition-colors sm:min-h-16',
                    isSelected
                      ? 'border-accent bg-accent-soft text-ink'
                      : dayHolidaysForCell.length > 0
                        ? 'border-warning/40 bg-warning-soft/60 text-ink hover:border-accent'
                        : 'border-transparent hover:border-line hover:bg-surface-2',
                    isToday && !isSelected && 'border-accent/45',
                    isWeekend && !isSelected && 'text-muted',
                  )}
                >
                  <span className={cx('tnum text-sm leading-5 font-semibold', isToday && 'text-accent')}>{Number(date.slice(-2))}</span>
                  {dayHolidaysForCell.length > 0 ? (
                    <span className="line-clamp-1 max-w-full text-[0.5625rem] leading-3 font-semibold text-warning">
                      {dayHolidaysForCell[0].title}
                    </span>
                  ) : null}
                  {daySessionsForCell.length > 0 ? (
                    <span className="mt-auto flex flex-wrap items-center justify-center gap-1">
                      {heldCount > 0 ? (
                        <span
                          className={cx(
                            'tnum inline-flex h-4 min-w-4 items-center justify-center rounded-full px-1 text-[0.625rem] font-bold',
                            absent ? 'bg-danger-soft text-danger' : present ? 'bg-safe-soft text-safe' : 'bg-accent-soft text-accent',
                          )}
                        >
                          {heldCount}
                        </span>
                      ) : null}
                      {cancelledCount > 0 ? (
                        <span className="inline-flex h-4 min-w-4 items-center justify-center rounded-full bg-neutral-soft px-1 text-[0.625rem] font-bold text-muted">
                          ✕
                        </span>
                      ) : null}
                      {!heldCount && !cancelledCount ? (
                        <span className="inline-flex h-4 min-w-4 items-center justify-center rounded-full bg-neutral-soft px-1 text-[0.625rem] font-bold text-muted">
                          {daySessionsForCell.length}
                        </span>
                      ) : null}
                    </span>
                  ) : null}
                </button>
              );
            })}
          </div>
        </div>
        {loading ? (
          <p className="border-t border-line px-4 py-2 text-xs text-muted sm:px-5">Loading this month.</p>
        ) : null}
      </Card>

      <Card>
        <div className="border-b border-line px-4 py-3 sm:px-5">
          <h3 className="font-semibold text-ink">{formatDate(selected, 'long')}</h3>
          <p className="mt-0.5 text-xs text-muted">
            {dayHolidays.length > 0
              ? 'Holiday'
              : daySessions.length > 0
                ? `${daySessions.length} ${daySessions.length === 1 ? 'class' : 'classes'} recorded`
                : 'No classes recorded for this day'}
          </p>
        </div>

        <div className="space-y-4 px-4 py-4 sm:px-5">
          {dayHolidays.length > 0 ? (
            <div className="space-y-1.5">
              {dayHolidays.map((holiday) => (
                <div key={holiday.id} className="flex items-center gap-2 rounded-xl border border-warning/35 bg-warning-soft px-3 py-2 text-sm text-ink">
                  <Badge tone="warning">Holiday</Badge>
                  <span className="font-semibold">{holiday.title}</span>
                  <span className="ml-auto text-xs text-muted">{holiday.section_id ? 'Section' : 'All sections'}</span>
                </div>
              ))}
            </div>
          ) : null}

          {daySessions.length > 0 ? (
            <ul className="space-y-2">
              {daySessions.map((session) => {
                const marks = sessionMarks?.[session.id];
                const cancelled = session.status !== 'held';
                return (
                  <li
                    key={session.id}
                    className={cx(
                      'rounded-xl border px-3 py-2.5',
                      cancelled ? 'border-line bg-surface-2/60' : 'border-line bg-surface',
                    )}
                  >
                    <div className="flex flex-wrap items-start justify-between gap-2">
                      <div className="min-w-0">
                        <p className={cx('font-semibold', cancelled ? 'text-muted' : 'text-ink')}>
                          {session.subject_name ?? 'Class'}
                          {session.subject_code ? <span className="ml-2 text-xs font-semibold text-muted">{session.subject_code}</span> : null}
                          {session.is_substitute ? (
                            <span className="ml-2">
                              <Badge tone="accent">Substitute</Badge>
                            </span>
                          ) : null}
                        </p>
                        <p className="mt-0.5 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs text-muted">
                          <span className="tnum font-semibold text-muted">P{session.period_no}</span>
                          {session.start_time && session.end_time ? (
                            <span className="inline-flex items-center gap-1">
                              <Clock aria-hidden className="size-3" /> {formatTimeRange(session.start_time, session.end_time)}
                            </span>
                          ) : null}
                          {session.room ? (
                            <span className="inline-flex items-center gap-1">
                              <MapPin aria-hidden className="size-3" /> {session.room}
                            </span>
                          ) : null}
                        </p>
                      </div>
                      <div className="flex flex-wrap items-center gap-1.5">
                        {cancelled ? (
                          <Badge tone="neutral">{session.status === 'holiday' ? 'Holiday' : 'Cancelled'}</Badge>
                        ) : session.attendance_status !== undefined ? (
                          session.attendance_status ? (
                            <Badge tone={statusTone(session.attendance_status)} dot>
                              {statusLabel(session.attendance_status).toLowerCase()}
                            </Badge>
                          ) : (
                            <Badge tone="neutral">Not marked</Badge>
                          )
                        ) : marks ? (
                          marks.total > 0 ? (
                            <span className="flex flex-wrap items-center gap-1">
                              <Badge tone="safe">{marks.present} present</Badge>
                              {marks.absent > 0 ? <Badge tone="danger">{marks.absent} absent</Badge> : null}
                              {marks.od + marks.medical > 0 ? (
                                <Badge tone="accent">{marks.od + marks.medical} OD/medical</Badge>
                              ) : null}
                            </span>
                          ) : (
                            <Badge tone="neutral">No marks yet</Badge>
                          )
                        ) : (
                          <Badge tone="safe" dot>
                            Held
                          </Badge>
                        )}
                      </div>
                    </div>
                    {marks && marks.total > 0 ? (
                      <p className="tnum mt-1.5 text-xs text-muted">
                        {marks.total} {marks.total === 1 ? 'student' : 'students'} marked
                      </p>
                    ) : null}
                  </li>
                );
              })}
            </ul>
          ) : dayHolidays.length === 0 ? (
            <p className="text-sm text-muted">No recorded classes on this day.</p>
          ) : null}

          {unscheduledSlots.length > 0 ? (
            <div>
              <p className="mb-2 text-xs font-semibold tracking-wide text-muted uppercase">Timetable · scheduled classes</p>
              <ul className="space-y-1.5">
                {unscheduledSlots.map((slot) => {
                  const subject = subjectMap.get(slot.subject_id);
                  return (
                    <li
                      key={slot.id}
                      className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-dashed border-line px-3 py-2 text-sm"
                    >
                      <div className="min-w-0">
                        <p className="font-semibold text-ink">
                          {subject?.name ?? 'Class'}
                          {subject?.code ? <span className="ml-2 text-xs font-semibold text-muted">{subject.code}</span> : null}
                        </p>
                        <p className="mt-0.5 flex flex-wrap items-center gap-x-3 text-xs text-muted">
                          <span className="tnum font-semibold">P{slot.period_no}</span>
                          <span className="inline-flex items-center gap-1">
                            <Clock aria-hidden className="size-3" /> {formatTimeRange(slot.start_time, slot.end_time)}
                          </span>
                          {slot.room ? (
                            <span className="inline-flex items-center gap-1">
                              <MapPin aria-hidden className="size-3" /> {slot.room}
                            </span>
                          ) : null}
                        </p>
                      </div>
                      <Badge tone="outline">Scheduled</Badge>
                    </li>
                  );
                })}
              </ul>
            </div>
          ) : null}
        </div>
      </Card>
      <p className="px-1 text-xs text-muted">
        Showing {formatDate(monthBounds(month).from, 'short')} to {formatDate(monthBounds(month).to, 'short')}. Use the arrows to browse
        months; select any day to see its classes, marks and holidays.
      </p>
    </div>
  );
}
