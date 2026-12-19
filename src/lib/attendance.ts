// Core attendance maths. Every formula is evaluated with integer arithmetic so
// the browser and Postgres always agree on boundary cases (80.0%, 75.0%, …).
// Mirrors private.can_skip / private.must_attend / private.risk_for in
// supabase/migrations/20261218000300_attendance_logic.sql.

export type RiskState = 'neutral' | 'safe' | 'warning' | 'danger';
export type AttendanceStatus = 'present' | 'absent' | 'od' | 'medical';
export type SessionStatus = 'held' | 'cancelled' | 'holiday';

export interface Thresholds {
  /** Attendance below this percentage is a danger (e.g. 75). */
  danger: number;
  /** Attendance below this percentage (and at/above danger) is a warning (e.g. 80). */
  warning: number;
}

export const DEFAULT_THRESHOLDS: Thresholds = { danger: 75, warning: 80 };

function clampThreshold(value: number, min: number, max: number): number {
  if (!Number.isFinite(value)) return min;
  return Math.min(max, Math.max(min, value));
}

/** Normalises a percentage into the integer 1–100 range used by the DB. */
function thresholdInt(value: number, fallback: number): number {
  const n = Number.isFinite(value) ? Math.round(value) : fallback;
  return Math.min(100, Math.max(1, n));
}

/**
 * How many upcoming classes a student can skip while staying at or above the
 * threshold percentage (percent form of floor(attended/T − total), min 0).
 * Returns 0 when the student has attended nothing yet or has no classes.
 */
export function canSkip(attended: number, total: number, thresholdPercent: number): number {
  const a = Math.max(0, Math.trunc(attended));
  const t = Math.max(0, Math.trunc(total));
  const threshold = thresholdInt(thresholdPercent, 75);
  if (t <= 0 || a <= 0) return 0;
  const numerator = a * 100 - threshold * t; // attended/T − total, scaled by 100·T
  if (numerator <= 0) return 0;
  return Math.floor(numerator / threshold);
}

/**
 * How many consecutive upcoming classes a student must attend to reach the
 * threshold percentage (percent form of ceil((T·total − attended)/(1−T)), min 0).
 */
export function mustAttend(attended: number, total: number, thresholdPercent: number): number {
  const a = Math.max(0, Math.trunc(attended));
  const t = Math.max(0, Math.trunc(total));
  const threshold = thresholdInt(thresholdPercent, 75);
  if (t <= 0) return 0;
  if (a >= t) return 0;
  if (threshold >= 100) return t - a;
  const numerator = threshold * t - a * 100;
  if (numerator <= 0) return 0;
  const denominator = 100 - threshold;
  return Math.ceil(numerator / denominator);
}

/** Exact attendance percentage (0–100), or null when no class has been held. */
export function attendancePercent(attended: number, total: number): number | null {
  if (total <= 0) return null;
  return (attended / total) * 100;
}

/** Rounded to one decimal for display; null when there is no data. */
export function attendancePercentRounded(attended: number, total: number): number | null {
  if (total <= 0) return null;
  return Math.round((attended * 1000) / total) / 10;
}

/**
 * Colour state. Bands follow the brief:
 *   total = 0            → neutral (no data)
 *   pct < danger (75)    → danger
 *   danger ≤ pct < warn  → warning  (75–79.99)
 *   pct ≥ warning (80)   → safe
 * Integer comparison: attended·100 vs threshold·total.
 */
export function riskState(attended: number, total: number, thresholds: Thresholds = DEFAULT_THRESHOLDS): RiskState {
  const a = Math.max(0, Math.trunc(attended));
  const t = Math.max(0, Math.trunc(total));
  if (t <= 0) return 'neutral';
  const danger = clampThreshold(thresholds.danger, 0, 100);
  const warning = Math.max(danger, clampThreshold(thresholds.warning, 0, 100));
  if (a * 100 < danger * t) return 'danger';
  if (a * 100 < warning * t) return 'warning';
  return 'safe';
}

/** Risk of one held class. */
export function riskStateForSession(status: AttendanceStatus, excusedCountsPresent = true): RiskState {
  if (status === 'present') return 'safe';
  if (excusedCountsPresent && (status === 'od' || status === 'medical')) return 'safe';
  return 'danger';
}

/** Counts attended classes from statuses; OD/medical count only when enabled. */
export function countAttended(statuses: AttendanceStatus[], excusedCountsPresent = true): number {
  let attended = 0;
  for (const status of statuses) {
    if (status === 'present') attended += 1;
    else if (excusedCountsPresent && (status === 'od' || status === 'medical')) attended += 1;
  }
  return attended;
}

export interface AttendanceSummary {
  attended: number;
  total: number;
  missed: number;
  percent: number | null;
  state: RiskState;
  /** Classes that can still be skipped while staying at or above the minimum (danger) threshold. */
  canSkip: number;
  /** Consecutive classes needed to reach the minimum (danger) threshold. */
  mustAttend: number;
  /** Classes needed to climb from the warning band into the safe band. */
  toSafe: number;
}

/** Full summary for a single student / subject / overall row. */
export function summarise(
  attended: number,
  total: number,
  thresholds: Thresholds = DEFAULT_THRESHOLDS,
): AttendanceSummary {
  const a = Math.max(0, Math.trunc(attended));
  const t = Math.max(0, Math.trunc(total));
  const state = riskState(a, t, thresholds);
  return {
    attended: a,
    total: t,
    missed: Math.max(0, t - a),
    percent: attendancePercentRounded(a, t),
    state,
    canSkip: state === 'neutral' ? 0 : canSkip(a, t, thresholds.danger),
    mustAttend: state === 'danger' ? mustAttend(a, t, thresholds.danger) : 0,
    toSafe: state === 'warning' ? mustAttend(a, t, thresholds.warning) : 0,
  };
}

export function formatPercent(percent: number | null): string {
  if (percent === null) return '—';
  const rounded = Math.round(percent * 10) / 10;
  return `${Number.isInteger(rounded) ? rounded.toFixed(0) : rounded.toFixed(1)}%`;
}

/** One-line status copy used across cards. */
export function statusHeadline(
  summary: Pick<AttendanceSummary, 'state' | 'canSkip' | 'mustAttend' | 'toSafe'>,
  danger = 75,
  warning = 80,
): string {
  switch (summary.state) {
    case 'neutral':
      return 'No classes held yet';
    case 'safe':
      return summary.canSkip > 0
        ? `You can skip ${summary.canSkip} more ${summary.canSkip === 1 ? 'class' : 'classes'}`
        : `You're safe, but don't skip the next class`;
    case 'warning':
      return `You're above ${danger}% — attend the next ${summary.toSafe} ${summary.toSafe === 1 ? 'class' : 'classes'} to reach the safe band (${warning}%)`;
    case 'danger':
      return `Attend the next ${summary.mustAttend} ${summary.mustAttend === 1 ? 'class' : 'classes'} to reach ${danger}%`;
  }
}

/** Display label and tone token for an attendance status mark. */
export function statusLabel(status: AttendanceStatus): string {
  switch (status) {
    case 'present':
      return 'Present';
    case 'absent':
      return 'Absent';
    case 'od':
      return 'On duty';
    case 'medical':
      return 'Medical';
  }
}

/** True when a mark counts towards "attended" under the current setting. */
export function countsAsAttended(status: AttendanceStatus, excusedCountsPresent = true): boolean {
  return status === 'present' || (excusedCountsPresent && (status === 'od' || status === 'medical'));
}
