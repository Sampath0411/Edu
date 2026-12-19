// Client-side validation mirroring the database constraints.

export const REG_NO_RE = /^[A-Z0-9][A-Z0-9._-]{2,31}$/;
export const EMAIL_RE = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
export const TIME_RE = /^([01]\d|2[0-3]):[0-5]\d$/;

export function normalizeRegNo(input: string): string {
  return input.trim().toUpperCase();
}

export function normalizeName(input: string): string {
  return input.trim().replace(/\s+/g, ' ');
}

export function normalizeEmail(input: string): string {
  return input.trim().toLowerCase();
}

export function validateRegNo(input: string): string | null {
  const regNo = normalizeRegNo(input);
  if (!regNo) return 'Enter your register number.';
  if (!REG_NO_RE.test(regNo)) {
    return 'Register numbers are 3–32 characters: letters, digits, dot, underscore or hyphen.';
  }
  return null;
}

export interface PasswordCheck {
  minLength: boolean;
  lower: boolean;
  upper: boolean;
  digit: boolean;
  symbol: boolean;
}

export function checkPassword(password: string): PasswordCheck {
  return {
    minLength: password.length >= 12,
    lower: /[a-z]/.test(password),
    upper: /[A-Z]/.test(password),
    digit: /\d/.test(password),
    symbol: /[^A-Za-z0-9]/.test(password),
  };
}

/** Returns a human message when the password is not acceptable, else null. */
export function validateNewPassword(password: string): string | null {
  const checks = checkPassword(password);
  if (!checks.minLength) return 'Use at least 12 characters.';
  if (!checks.lower || !checks.upper) return 'Include both uppercase and lowercase letters.';
  if (!checks.digit) return 'Include at least one number.';
  if (!checks.symbol) return 'Include at least one symbol (for example ! or #).';
  return null;
}

export function passwordStrength(password: string): { score: 0 | 1 | 2 | 3 | 4; label: string } {
  const checks = checkPassword(password);
  if (!password) return { score: 0, label: 'Empty' };
  let score = 0;
  if (checks.minLength) score += 1;
  if (checks.lower && checks.upper) score += 1;
  if (checks.digit) score += 1;
  if (checks.symbol && password.length >= 14) score += 1;
  const labels = ['Too weak', 'Weak', 'Fair', 'Good', 'Strong'] as const;
  return { score: score as 0 | 1 | 2 | 3 | 4, label: labels[score] };
}

export function validateEmail(input: string, required = false): string | null {
  const email = normalizeEmail(input);
  if (!email) return required ? 'Enter an email address.' : null;
  if (email.length > 254 || !EMAIL_RE.test(email)) return 'That email address does not look right.';
  return null;
}

export function validateReason(input: string, min = 3): string | null {
  const value = input.trim();
  if (value.length < min) return `Give a short reason (at least ${min} characters).`;
  if (value.length > 500) return 'Keep the reason under 500 characters.';
  return null;
}

export function validateTimeRange(start: string, end: string): string | null {
  if (!start && !end) return null;
  if (!start || !end) return 'Enter both the start and end time, or leave both empty.';
  if (!TIME_RE.test(start) || !TIME_RE.test(end)) return 'Use HH:MM for times.';
  if (end <= start) return 'The end time must be after the start time.';
  return null;
}

/** Validates one parsed spreadsheet row for the importer. */
export function validateImportRow(row: { reg_no: string; full_name: string; contact_email: string }): string | null {
  const regNo = normalizeRegNo(row.reg_no);
  const name = normalizeName(row.full_name);
  if (!regNo) return 'Register number is missing.';
  if (!REG_NO_RE.test(regNo)) return 'Register number must be 3–32 characters (A–Z, 0–9, . _ -).';
  if (name.length < 2 || name.length > 120) return 'Full name must be 2–120 characters.';
  return validateEmail(row.contact_email);
}
