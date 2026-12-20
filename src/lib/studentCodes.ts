// Shared helpers for the new student batch: register-number validation and the
// payload encoded in each student's personal QR code.

import { normalizeRegNo } from './validation';

export const BATCH_REG_NO_HINT = '325506402001–325506402600';
export const STUDENT_QR_PREFIX = 'student-attendance:student:';

const BATCH_REG_NO_RE = /^325506402\d{3}$/;

/** True for register numbers 325506402001 through 325506402600 inclusive. */
export function isAllowedBatchRegNo(input: string): boolean {
  const regNo = normalizeRegNo(input);
  if (!BATCH_REG_NO_RE.test(regNo)) return false;
  const serial = Number.parseInt(regNo.slice(9), 10);
  return serial >= 1 && serial <= 600;
}

export function validateRepStudentRegNo(input: string): string | null {
  const regNo = normalizeRegNo(input);
  if (!regNo) return "Enter the student's register number.";
  if (!isAllowedBatchRegNo(regNo)) return `Use a register number between ${BATCH_REG_NO_HINT}.`;
  return null;
}

/** Payload shown inside a student's QR code. */
export function studentQrPayload(regNo: string): string {
  return `${STUDENT_QR_PREFIX}${normalizeRegNo(regNo)}`;
}

/** Extract the register number from a scanned student QR payload, if it matches. */
export function studentQrRegNo(payload: string): string | null {
  const trimmed = payload.trim();
  if (!trimmed.startsWith(STUDENT_QR_PREFIX)) return null;
  const regNo = normalizeRegNo(trimmed.slice(STUDENT_QR_PREFIX.length));
  return regNo ? regNo : null;
}
