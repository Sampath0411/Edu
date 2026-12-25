import { describe, expect, it } from 'vitest';
import {
  STUDENT_ID_IMAGE_HEIGHT,
  STUDENT_ID_IMAGE_WIDTH,
  initialsOf,
  readStudentIdPhoto,
  removeStudentIdPhoto,
  studentIdFileName,
  studentIdPhotoKey,
  writeStudentIdPhoto,
} from './studentIdCard';

describe('student ID card helpers', () => {
  it('builds initials from the first two names', () => {
    expect(initialsOf('Aarav Mehta')).toBe('AM');
    expect(initialsOf('  diya   sharma  ')).toBe('DS');
    expect(initialsOf('Sampath')).toBe('S');
    expect(initialsOf('')).toBe('?');
  });

  it('builds a safe PNG filename from the register number', () => {
    expect(studentIdFileName('325506402123')).toBe('student-id-325506402123.png');
    expect(studentIdFileName(' 3255/0640 2123 ')).toBe('student-id-3255-0640-2123.png');
    expect(studentIdFileName('')).toBe('student-id-student.png');
  });

  it('keys local photos per profile and is safe without browser storage', () => {
    expect(studentIdPhotoKey('profile-1')).toBe('student-attendance-id-photo:profile-1');
    expect(readStudentIdPhoto('profile-1')).toBeNull();
    expect(writeStudentIdPhoto('profile-1', 'data:image/jpeg;base64,abc')).toBe(false);
    expect(() => removeStudentIdPhoto('profile-1')).not.toThrow();
  });

  it('renders a two-sided portrait image', () => {
    expect(STUDENT_ID_IMAGE_WIDTH).toBe(1200);
    expect(STUDENT_ID_IMAGE_HEIGHT).toBeGreaterThan(STUDENT_ID_IMAGE_WIDTH);
  });
});
