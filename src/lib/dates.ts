// Calendar-date helpers. Dates without a time (class dates, holidays, date
// pickers) are handled as plain YYYY-MM-DD strings so the college timezone —
// not the device timezone — decides what "today" is.

export const WEEKDAYS = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'] as const;
export const WEEKDAYS_SHORT = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'] as const;
export const MONTHS = [
  'January', 'February', 'March', 'April', 'May', 'June',
  'July', 'August', 'September', 'October', 'November', 'December',
] as const;

export const ISO_DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

/** Today's date (YYYY-MM-DD) in the given IANA timezone. */
export function todayIn(timezone: string, at: Date = new Date()): string {
  try {
    return new Intl.DateTimeFormat('en-CA', { timeZone: timezone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(at);
  } catch {
    return new Intl.DateTimeFormat('en-CA', { year: 'numeric', month: '2-digit', day: '2-digit' }).format(at);
  }
}

/** Current local time HH:MM in the given IANA timezone. */
export function timeIn(timezone: string, at: Date = new Date()): string {
  try {
    return new Intl.DateTimeFormat('en-GB', { timeZone: timezone, hour: '2-digit', minute: '2-digit', hour12: false }).format(at).slice(0, 5);
  } catch {
    return new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit', hour12: false }).format(at).slice(0, 5);
  }
}

function toUtcDate(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(Date.UTC(y, (m || 1) - 1, d || 1));
}

function fromUtcDate(date: Date): string {
  const y = date.getUTCFullYear();
  const m = String(date.getUTCMonth() + 1).padStart(2, '0');
  const d = String(date.getUTCDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function isValidIsoDate(value: unknown): value is string {
  if (typeof value !== 'string' || !ISO_DATE_RE.test(value)) return false;
  const date = toUtcDate(value);
  return !Number.isNaN(date.getTime()) && fromUtcDate(date) === value;
}

export function addDays(iso: string, days: number): string {
  const date = toUtcDate(iso);
  date.setUTCDate(date.getUTCDate() + days);
  return fromUtcDate(date);
}

/** Day of week with Monday = 1 … Sunday = 7 (matches timetable_slots.day_of_week). */
export function isoDayOfWeek(iso: string): number {
  const day = toUtcDate(iso).getUTCDay();
  return day === 0 ? 7 : day;
}

export function startOfWeek(iso: string): string {
  return addDays(iso, -(isoDayOfWeek(iso) - 1));
}

export function endOfWeek(iso: string): string {
  return addDays(startOfWeek(iso), 6);
}

/** Inclusive list of dates between two ISO dates. */
export function dateRange(from: string, to: string): string[] {
  const out: string[] = [];
  let cursor = from;
  let guard = 0;
  while (cursor <= to && guard < 400) {
    out.push(cursor);
    cursor = addDays(cursor, 1);
    guard += 1;
  }
  return out;
}

export function formatDate(iso: string, style: 'short' | 'medium' | 'long' | 'weekday' = 'medium'): string {
  if (!isValidIsoDate(iso)) return iso;
  const date = toUtcDate(iso);
  const day = date.getUTCDate();
  const month = date.getUTCMonth();
  const weekday = WEEKDAYS_SHORT[isoDayOfWeek(iso) - 1];
  const weekdayLong = WEEKDAYS[isoDayOfWeek(iso) - 1];
  switch (style) {
    case 'short':
      return `${day} ${MONTHS[month].slice(0, 3)}`;
    case 'long':
      return `${weekdayLong}, ${day} ${MONTHS[month]} ${date.getUTCFullYear()}`;
    case 'weekday':
      return `${weekday}, ${day} ${MONTHS[month].slice(0, 3)}`;
    case 'medium':
    default:
      return `${day} ${MONTHS[month].slice(0, 3)} ${date.getUTCFullYear()}`;
  }
}

/** "Today" / "Tomorrow" / "Yesterday" / short date. */
export function relativeDayLabel(iso: string, today: string): string {
  if (iso === today) return 'Today';
  if (iso === addDays(today, 1)) return 'Tomorrow';
  if (iso === addDays(today, -1)) return 'Yesterday';
  return formatDate(iso, 'short');
}

/** 24h "HH:MM" or "HH:MM:SS" → "9:00 am". */
export function formatTime(time: string | null | undefined): string {
  if (!time) return '';
  const [hStr, mStr] = time.split(':');
  const hours = Number(hStr);
  const minutes = Number(mStr);
  if (!Number.isFinite(hours) || !Number.isFinite(minutes)) return time;
  const suffix = hours >= 12 ? 'pm' : 'am';
  const h12 = hours % 12 === 0 ? 12 : hours % 12;
  return `${h12}:${String(minutes).padStart(2, '0')} ${suffix}`;
}

/** Normalises "09:00:00" to "09:00" for <input type="time">. */
export function toTimeInput(time: string | null | undefined): string {
  if (!time) return '';
  return time.slice(0, 5);
}

export function formatTimeRange(start: string | null | undefined, end: string | null | undefined): string {
  if (!start || !end) return '';
  return `${formatTime(start)} – ${formatTime(end)}`;
}

export function greetingFor(timezone: string, at: Date = new Date()): string {
  const hour = Number(timeIn(timezone, at).slice(0, 2));
  if (hour < 12) return 'Good morning';
  if (hour < 17) return 'Good afternoon';
  return 'Good evening';
}

/** Parses a timestamp for display in the college timezone. */
export function formatTimestamp(ts: string, timezone: string): string {
  const date = new Date(ts);
  if (Number.isNaN(date.getTime())) return ts;
  try {
    return new Intl.DateTimeFormat('en-GB', {
      timeZone: timezone,
      day: 'numeric',
      month: 'short',
      hour: '2-digit',
      minute: '2-digit',
      hour12: true,
    }).format(date);
  } catch {
    return date.toLocaleString();
  }
}

/** "3 min ago" style relative time for notification lists. */
export function timeAgo(ts: string, now: Date = new Date()): string {
  const then = new Date(ts).getTime();
  if (Number.isNaN(then)) return '';
  const diff = Math.max(0, now.getTime() - then);
  const minutes = Math.floor(diff / 60000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} hr ago`;
  const days = Math.floor(hours / 24);
  if (days < 7) return `${days} day${days === 1 ? '' : 's'} ago`;
  return formatDate(new Date(then).toISOString().slice(0, 10), 'short');
}

/** Month grid for calendar views, returned as ISO strings (null = padding). */
export function monthGrid(year: number, monthIndex: number): (string | null)[] {
  const first = `${year}-${String(monthIndex + 1).padStart(2, '0')}-01`;
  const firstDow = isoDayOfWeek(first);
  const daysInMonth = new Date(Date.UTC(year, monthIndex + 1, 0)).getUTCDate();
  const cells: (string | null)[] = [];
  for (let i = 0; i < firstDow - 1; i += 1) cells.push(null);
  for (let d = 1; d <= daysInMonth; d += 1) {
    cells.push(`${year}-${String(monthIndex + 1).padStart(2, '0')}-${String(d).padStart(2, '0')}`);
  }
  while (cells.length % 7 !== 0) cells.push(null);
  return cells;
}
