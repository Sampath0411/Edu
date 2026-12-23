import { useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { CalendarDays, Clock, Coffee, MapPin, UserRound } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { PageHeading } from '../../components/layout';
import { Badge, Card, EmptyState, ErrorState, SectionTitle, SkeletonCard, cx } from '../../components/ui';
import { useHolidays, useSectionSubjects, useTimetable } from '../../hooks/queries';
import type { Subject, TimetableSlot } from '../../types';
import {
  WEEKDAYS,
  WEEKDAYS_SHORT,
  addDays,
  formatDate,
  formatTimeRange,
  isoDayOfWeek,
  startOfWeek,
  todayIn,
} from '../../lib/dates';

interface SlotView {
  slot: TimetableSlot;
  subject: Subject | null;
}

function SlotRow({ view }: { view: SlotView }) {
  const { slot, subject } = view;
  return (
    <li className="flex items-center gap-3.5 px-4 py-3.5 sm:px-5">
      <div className="flex w-14 shrink-0 flex-col items-center rounded-xl bg-surface-2 py-1.5">
        <span className="text-xs leading-4 font-semibold text-muted">Period</span>
        <span className="tnum font-display text-lg leading-none font-bold text-ink">{slot.period_no}</span>
      </div>
      <div className="min-w-0 flex-1">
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
    </li>
  );
}

export default function StudentTimetablePage() {
  const { profile, settings } = useAuth();
  const sectionId = profile?.section_id ?? null;
  const today = todayIn(settings.timezone);
  const todayDow = isoDayOfWeek(today);
  const [selectedDay, setSelectedDay] = useState<number>(todayDow);
  const tabRefs = useRef<(HTMLButtonElement | null)[]>([]);

  const timetableQuery = useTimetable(sectionId);
  const subjectsQuery = useSectionSubjects(sectionId, false);
  const holidaysQuery = useHolidays();

  const byDay = useMemo(() => {
    const subjectMap = new Map((subjectsQuery.data ?? []).map((s) => [s.id, s]));
    const groups: SlotView[][] = Array.from({ length: 8 }, () => []);
    for (const slot of timetableQuery.data ?? []) {
      if (slot.day_of_week >= 1 && slot.day_of_week <= 7) {
        groups[slot.day_of_week].push({ slot, subject: subjectMap.get(slot.subject_id) ?? null });
      }
    }
    for (let d = 1; d <= 7; d += 1) groups[d].sort((a, b) => a.slot.period_no - b.slot.period_no);
    return groups;
  }, [timetableQuery.data, subjectsQuery.data]);

  const weekHolidays = useMemo(() => {
    const weekStart = startOfWeek(today);
    const weekEnd = addDays(weekStart, 6);
    return (holidaysQuery.data ?? []).filter(
      (h) => h.date >= weekStart && h.date <= weekEnd && (h.section_id === null || h.section_id === sectionId),
    );
  }, [holidaysQuery.data, today, sectionId]);

  function handleTabKeyDown(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    let nextIndex: number | null = null;
    if (event.key === 'ArrowRight') nextIndex = (index + 1) % WEEKDAYS_SHORT.length;
    else if (event.key === 'ArrowLeft') nextIndex = (index - 1 + WEEKDAYS_SHORT.length) % WEEKDAYS_SHORT.length;
    else if (event.key === 'Home') nextIndex = 0;
    else if (event.key === 'End') nextIndex = WEEKDAYS_SHORT.length - 1;
    if (nextIndex === null) return;
    event.preventDefault();
    setSelectedDay(nextIndex + 1);
    tabRefs.current[nextIndex]?.focus();
  }

  const holidayForDate = (iso: string) =>
    weekHolidays.find((h) => h.date === iso && (h.section_id === null || h.section_id === sectionId)) ?? null;

  const selectedDate = addDays(startOfWeek(today), selectedDay - 1);
  const selectedHoliday = holidayForDate(selectedDate);
  const selectedSlots = byDay[selectedDay] ?? [];
  const isToday = selectedDay === todayDow;
  const weekHasNoClasses = byDay.slice(1, 8).every((list) => list.length === 0);

  const loading = timetableQuery.isLoading || subjectsQuery.isLoading;

  return (
    <div className="space-y-8">
      <PageHeading
        eyebrow="Weekly schedule"
        title="Timetable"
        subtitle={
          profile?.section_id
            ? 'Your section’s regular weekly classes. The period that is happening today is highlighted.'
            : 'Join a section to see your timetable.'
        }
      />

      {loading ? (
        <div className="space-y-4">
          <SkeletonCard lines={2} />
          <SkeletonCard lines={5} />
        </div>
      ) : timetableQuery.isError ? (
        <ErrorState message="Your timetable could not be loaded." onRetry={() => void timetableQuery.refetch()} />
      ) : weekHasNoClasses ? (
        <>
          {holidaysQuery.isError ? (
            <ErrorState message="Holidays could not be loaded." onRetry={() => void holidaysQuery.refetch()} />
          ) : null}
          <Card>
            <EmptyState
              icon={CalendarDays}
              title="No timetable published yet"
              description="Once your CR, LR or admin adds the weekly timetable for your section, it will show up here."
            />
          </Card>
        </>
      ) : (
        <>
          {holidaysQuery.isError ? (
            <ErrorState message="Holidays could not be loaded." onRetry={() => void holidaysQuery.refetch()} />
          ) : weekHolidays.length > 0 ? (
            <section aria-labelledby="holidays-heading">
              <SectionTitle id="holidays-heading" title="Holidays this week" />
              <ul className="grid gap-2.5 sm:grid-cols-2">
                {weekHolidays.map((holiday) => {
                  const isPast = holiday.date < today;
                  return (
                    <Card
                      as="li"
                      key={holiday.id}
                      className={cx('flex items-center gap-3 px-4 py-3', isPast && 'opacity-70')}
                    >
                      <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-warning-soft text-warning">
                        <Coffee aria-hidden className="size-5" />
                      </span>
                      <div className="min-w-0 flex-1">
                        <p className="font-semibold text-ink">{holiday.title}</p>
                        <p className="text-sm text-muted">
                          {formatDate(holiday.date, 'weekday')}
                          {isPast ? ' · Past' : holiday.date === today ? ' · Today' : ''}
                        </p>
                      </div>
                      {isPast ? <Badge tone="neutral">Past</Badge> : holiday.date === today ? <Badge tone="warning">Today</Badge> : null}
                    </Card>
                  );
                })}
              </ul>
            </section>
          ) : null}

          {/* Day picker */}
          <div>
            <div
              role="tablist"
              aria-label="Day of the week"
              className="scrollbar-none -mx-4 flex gap-2 overflow-x-auto px-4 pb-1 sm:mx-0 sm:px-0"
            >
              {WEEKDAYS_SHORT.map((label, index) => {
                const day = index + 1;
                const active = day === selectedDay;
                const count = byDay[day]?.length ?? 0;
                return (
                  <button
                    key={label}
                    ref={(node) => {
                      tabRefs.current[index] = node;
                    }}
                    type="button"
                    role="tab"
                    id={`timetable-day-tab-${day}`}
                    aria-selected={active}
                    aria-controls="day-panel"
                    tabIndex={active ? 0 : -1}
                    onClick={() => setSelectedDay(day)}
                    onKeyDown={(event) => handleTabKeyDown(event, index)}
                    className={cx(
                      'flex min-h-16 min-w-[4.25rem] flex-1 flex-col items-center justify-center gap-0.5 rounded-xl border px-2 py-2 transition-colors duration-100',
                      active
                        ? 'border-accent bg-accent text-accent-ink'
                        : 'border-line bg-surface text-ink-2 hover:border-line-strong',
                    )}
                  >
                    <span className="text-sm font-bold">{label}</span>
                    <span className={cx('text-[0.6875rem] font-medium', active ? 'text-accent-ink/85' : 'text-muted')}>
                      {day === todayDow ? 'Today' : count === 0 ? 'Free' : `${count} ${count === 1 ? 'class' : 'classes'}`}
                    </span>
                  </button>
                );
              })}
            </div>

            <div id="day-panel" role="tabpanel" aria-labelledby={`timetable-day-tab-${selectedDay}`} className="mt-4">
              <SectionTitle
                title={WEEKDAYS[selectedDay - 1]}
                subtitle={
                  isToday
                    ? `Today · ${formatDate(selectedDate, 'medium')}`
                    : formatDate(selectedDate, 'medium')
                }
              />
              <Card>
                {selectedHoliday ? (
                  <EmptyState
                    icon={Coffee}
                    title={`Holiday — ${selectedHoliday.title}`}
                    description="No classes are held on this day."
                  />
                ) : selectedSlots.length === 0 ? (
                  <EmptyState
                    icon={CalendarDays}
                    title="No classes scheduled"
                    description={`${WEEKDAYS[selectedDay - 1]} is free on your timetable.`}
                  />
                ) : (
                  <ul className="divide-y divide-line">
                    {selectedSlots.map((view) => (
                      <SlotRow key={view.slot.id} view={view} />
                    ))}
                  </ul>
                )}
              </Card>
            </div>
          </div>

          {/* Whole week at a glance (desktop) */}
          <section className="hidden lg:block" aria-labelledby="week-heading">
            <SectionTitle id="week-heading" title="Whole week" subtitle="Regular periods for Monday to Sunday." />
            <div className="grid grid-cols-7 gap-2.5">
              {WEEKDAYS_SHORT.map((label, index) => {
                const day = index + 1;
                const slots = byDay[day] ?? [];
                return (
                  <Card key={label} className={cx('flex flex-col p-3', day === todayDow && 'border-accent')}>
                    <div className="mb-2 flex items-center justify-between gap-1">
                      <p className="font-display text-sm font-bold text-ink">{label}</p>
                      {day === todayDow ? <Badge tone="accent">Today</Badge> : null}
                    </div>
                    {slots.length === 0 ? (
                      <p className="py-3 text-center text-xs text-muted">Free</p>
                    ) : (
                      <ul className="space-y-2">
                        {slots.map(({ slot, subject }) => (
                          <li
                            key={slot.id}
                            className={cx(
                              'rounded-xl px-2.5 py-2',
                              day === todayDow ? 'bg-accent-soft' : 'bg-surface-2',
                            )}
                          >
                            <p className="text-xs font-bold text-ink">{subject?.code ?? `P${slot.period_no}`}</p>
                            <p className="mt-0.5 line-clamp-2 text-xs leading-snug text-ink-2">
                              {subject?.name ?? 'Class'}
                            </p>
                            <p className="tnum mt-1 text-[0.6875rem] text-muted">{formatTimeRange(slot.start_time, slot.end_time)}</p>
                          </li>
                        ))}
                      </ul>
                    )}
                  </Card>
                );
              })}
            </div>
          </section>
        </>
      )}
    </div>
  );
}
