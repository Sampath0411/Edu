import { describe, expect, it } from 'vitest';
import { STUDENT_SESSION_MS, formatSessionRemaining } from './sessionTimer';

describe('student session timer', () => {
  it('is three minutes', () => {
    expect(STUDENT_SESSION_MS).toBe(180_000);
  });

  it.each([
    [180_000, '3:00'],
    [179_001, '3:00'],
    [179_000, '2:59'],
    [60_000, '1:00'],
    [5_001, '0:06'],
    [5_000, '0:05'],
    [1, '0:01'],
    [0, '0:00'],
    [-500, '0:00'],
  ])('formats %ims as %s', (ms, expected) => {
    expect(formatSessionRemaining(ms)).toBe(expected);
  });
});
