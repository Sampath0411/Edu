import { describe, expect, it } from 'vitest';
import {
  isAllowedBatchRegNo,
  studentQrPayload,
  studentQrRegNo,
  validateRepStudentRegNo,
} from './studentCodes';

describe('batch register numbers', () => {
  it('accepts both ends of 325506402001–325506402600', () => {
    expect(isAllowedBatchRegNo('325506402001')).toBe(true);
    expect(isAllowedBatchRegNo('325506402600')).toBe(true);
    expect(isAllowedBatchRegNo(' 325506402350 ')).toBe(true);
  });

  it('rejects numbers outside the range and legacy formats', () => {
    expect(isAllowedBatchRegNo('325506402000')).toBe(false);
    expect(isAllowedBatchRegNo('325506402601')).toBe(false);
    expect(isAllowedBatchRegNo('325506403001')).toBe(false);
    expect(isAllowedBatchRegNo('23CS001')).toBe(false);
    expect(isAllowedBatchRegNo('')).toBe(false);
  });

  it('explains the allowed range in validation messages', () => {
    expect(validateRepStudentRegNo('')).toMatch(/enter/i);
    expect(validateRepStudentRegNo('325506402601')).toMatch(/325506402001/);
    expect(validateRepStudentRegNo('325506402001')).toBeNull();
  });
});

describe('student QR payload', () => {
  it('round-trips a register number through the payload', () => {
    const payload = studentQrPayload(' 325506402123 ');
    expect(payload).toBe('student-attendance:student:325506402123');
    expect(studentQrRegNo(payload)).toBe('325506402123');
  });

  it('ignores unrelated QR content', () => {
    expect(studentQrRegNo('https://example.com')).toBeNull();
    expect(studentQrRegNo('student-attendance:student:')).toBeNull();
  });
});
