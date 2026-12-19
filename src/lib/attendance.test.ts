import { describe, expect, it } from 'vitest';
import {
  attendancePercentRounded,
  canSkip,
  countAttended,
  formatPercent,
  mustAttend,
  riskState,
  summarise,
  type AttendanceStatus,
} from './attendance';

describe('bunk formulas', () => {
  // attended, total, threshold, canSkip, mustAttend — same table as scripts/test-db.mjs
  const cases: [number, number, number, number, number][] = [
    [0, 0, 75, 0, 0],
    [10, 13, 75, 0, 0],
    [13, 13, 75, 4, 0],
    [8, 13, 75, 0, 7],
    [0, 10, 75, 0, 30],
    [3, 4, 75, 0, 0],
    [2, 4, 80, 0, 6],
    [10, 10, 100, 0, 0],
    [9, 10, 100, 0, 1],
    [0, 1, 75, 0, 3],
    [7, 10, 75, 0, 2],
    [1, 2, 65, 0, 1],
    [100, 100, 75, 33, 0],
    [75, 100, 75, 0, 0],
    [79, 100, 75, 5, 0],
  ];

  it.each(cases)('attended %i of %i at %i%%', (attended, total, threshold, skip, must) => {
    expect(canSkip(attended, total, threshold)).toBe(skip);
    expect(mustAttend(attended, total, threshold)).toBe(must);
  });

  it('never returns negative values for impossible inputs', () => {
    expect(canSkip(-3, 10, 75)).toBe(0);
    expect(mustAttend(20, 10, 75)).toBe(0);
    expect(canSkip(5, -1, 75)).toBe(0);
    expect(mustAttend(5, 0, 75)).toBe(0);
  });

  it('handles decimal thresholds by rounding to whole percentages', () => {
    expect(canSkip(79, 100, 74.5)).toBe(5);
    expect(mustAttend(74, 100, 75.4)).toBe(4);
  });

  it('can skip exactly the surplus before dropping below the line', () => {
    // 90/100 at 75%: skipping 20 leaves 90/120 = 75%; the 21st would break it.
    expect(canSkip(90, 100, 75)).toBe(20);
    expect((90 / 120) * 100).toBe(75);
  });
});

describe('risk states', () => {
  it('follows the ≥80 safe / 75–79.99 warning / <75 danger bands', () => {
    expect(riskState(0, 0)).toBe('neutral');
    expect(riskState(80, 100)).toBe('safe');
    expect(riskState(799, 1000)).toBe('warning'); // 79.9%
    expect(riskState(795, 1000)).toBe('warning'); // 79.5%
    expect(riskState(4, 5)).toBe('safe');
    expect(riskState(3, 4)).toBe('warning'); // exactly 75%
    expect(riskState(749, 1000)).toBe('danger'); // 74.9%
  });

  it('treats 74.99% as danger (strictly below 75)', () => {
    expect(riskState(7499, 10000)).toBe('danger');
  });

  it('honours custom thresholds', () => {
    const thresholds = { danger: 65, warning: 70 };
    expect(riskState(64, 100, thresholds)).toBe('danger');
    expect(riskState(65, 100, thresholds)).toBe('warning');
    expect(riskState(69, 100, thresholds)).toBe('warning');
    expect(riskState(70, 100, thresholds)).toBe('safe');
  });

  it('is neutral when no sessions were held, even with zero attended', () => {
    expect(riskState(0, 0)).toBe('neutral');
  });
});

describe('presentation helpers', () => {
  it('rounds percentages to one decimal and shows a dash for no data', () => {
    expect(attendancePercentRounded(0, 0)).toBeNull();
    expect(attendancePercentRounded(2, 3)).toBe(66.7);
    expect(attendancePercentRounded(4, 5)).toBe(80);
    expect(formatPercent(null)).toBe('—');
    expect(formatPercent(80)).toBe('80%');
    expect(formatPercent(66.7)).toBe('66.7%');
    expect(formatPercent(76.666)).toBe('76.7%');
  });

  it('summarises counts for cards', () => {
    const s = summarise(7, 9, { danger: 75, warning: 80 });
    // 77.8%: above the 75% minimum (0 must attend to stay safe from shortage),
    // but one more class reaches the 80% safe band.
    expect(s).toMatchObject({ attended: 7, total: 9, missed: 2, percent: 77.8, state: 'warning', canSkip: 0, mustAttend: 0, toSafe: 1 });
    const safe = summarise(9, 10, { danger: 75, warning: 80 });
    expect(safe).toMatchObject({ state: 'safe', canSkip: 2, mustAttend: 0, toSafe: 0 });
    const atRisk = summarise(6, 9, { danger: 75, warning: 80 });
    expect(atRisk).toMatchObject({ state: 'danger', canSkip: 0, mustAttend: 3, toSafe: 0 });
    const neutral = summarise(0, 0);
    expect(neutral).toMatchObject({ state: 'neutral', percent: null, canSkip: 0, mustAttend: 0, toSafe: 0 });
  });

  it('counts OD and medical as attended only when enabled', () => {
    const statuses: AttendanceStatus[] = ['present', 'absent', 'od', 'medical'];
    expect(countAttended(statuses, true)).toBe(3);
    expect(countAttended(statuses, false)).toBe(1);
  });
});
