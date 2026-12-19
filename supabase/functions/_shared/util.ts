// Validation and secret generation shared by the account-management functions.

export const REG_NO_RE = /^[A-Z0-9][A-Z0-9._-]{2,31}$/;
export const EMAIL_RE = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

export function normalizeRegNo(input: unknown): string {
  return String(input ?? '').trim().toUpperCase();
}

export function normalizeName(input: unknown): string {
  return String(input ?? '').trim().replace(/\s+/g, ' ');
}

export function normalizeEmail(input: unknown): string | null {
  const value = String(input ?? '').trim().toLowerCase();
  return value ? value : null;
}

export function validateStudentRow(row: { reg_no: string; full_name: string; contact_email: string | null }): string | null {
  if (!REG_NO_RE.test(row.reg_no)) {
    return 'Register number must be 3–32 characters (letters, digits, dot, underscore or hyphen).';
  }
  if (row.full_name.length < 2 || row.full_name.length > 120) {
    return 'Full name must be 2–120 characters.';
  }
  if (row.contact_email && (row.contact_email.length > 254 || !EMAIL_RE.test(row.contact_email))) {
    return 'Contact email is not valid.';
  }
  return null;
}

const PASSWORD_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789';
const PASSWORD_SYMBOLS = '!@#$%&*?-_';

/**
 * Random temporary password: 12 characters, mixed case, digits and symbols.
 * Uses the platform CSPRNG; never derived from the register number.
 */
export function generateTempPassword(length = 14): string {
  if (length < 12) throw new Error('Temporary passwords must be at least 12 characters.');
  const bytes = new Uint32Array(length + 8);
  crypto.getRandomValues(bytes);

  const all = PASSWORD_ALPHABET + PASSWORD_SYMBOLS;
  const chars: string[] = [];
  // Guaranteed character classes so the password satisfies the Auth policy.
  chars.push(PASSWORD_ALPHABET[bytes[0] % 24]); // A–Z (no I, O)
  chars.push(PASSWORD_ALPHABET[24 + (bytes[1] % 24)]); // a–z
  chars.push(String(2 + (bytes[2] % 8))); // 2–9
  chars.push(PASSWORD_SYMBOLS[bytes[3] % PASSWORD_SYMBOLS.length]);
  for (let i = 4; i < length; i += 1) {
    chars.push(all[bytes[i] % all.length]);
  }
  // Fisher–Yates shuffle with fresh randomness.
  for (let i = chars.length - 1; i > 0; i -= 1) {
    const j = bytes[length + 8 - (i % 8) - 1] % (i + 1);
    [chars[i], chars[j]] = [chars[j], chars[i]];
  }
  return chars.join('');
}

export async function sha256Hex(value: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

export async function hmacHex(value: string, secret: string): Promise<string> {
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sig = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(value));
  return [...new Uint8Array(sig)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

export function constantTimeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i += 1) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}
