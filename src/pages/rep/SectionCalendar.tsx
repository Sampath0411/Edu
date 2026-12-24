import { useMemo, useState } from 'react';
import { useAuth } from '../../context/AuthContext';
import { MonthCalendar, monthBounds, type CalendarSessionItem, type SessionMarkSummary } from '../../components/Calendar';
import { useHolidays, useSectionRecords, useSectionSessions, useSectionSubjects, useTimetable } from '../../hooks/queries';
import { todayIn } from '../../lib/dates';
import type { AttendanceStatus } from '../../lib/attendance';

export function SectionCalendar({ sectionId }: { sectionId: string | null }) {
  const { settings } = useAuth();
  const today = todayIn(settings.timezone);
  const [month, setMonth] = useState(() => today.slice(0, 7));
  const bounds = useMemo(() => monthBounds(month), [month]);

  const sessionsQuery = useSectionSessions(sectionId, bounds.from, bounds.to);
  const recordsQuery = useSectionRecords(sectionId, bounds.from, bounds.to);
  const holidaysQuery = useHolidays();
  const timetableQuery = useTimetable(sectionId);
  const subjectsQuery = useSectionSubjects(sectionId, false);

  const subjects = useMemo(() => subjectsQuery.data ?? [], [subjectsQuery.data]);
  const subjectMap = useMemo(() => new Map(subjects.map((subject) => [subject.id, subject])), [subjects]);

  const sessions = useMemo<CalendarSessionItem[]>(() => {
    return (sessionsQuery.data ?? []).map((session) => {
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
    });
  }, [sessionsQuery.data, subjectMap]);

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

  return (
    <MonthCalendar
      month={month}
      onMonthChange={setMonth}
      today={today}
      sessions={sessions}
      timetable={timetableQuery.data ?? []}
      subjects={subjects}
      holidays={(holidaysQuery.data ?? []).filter((holiday) => holiday.section_id === null || holiday.section_id === sectionId)}
      sessionMarks={sessionMarks}
      loading={sessionsQuery.isLoading}
    />
  );
}
