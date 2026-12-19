#!/usr/bin/env node
// Creates the first admin account for Student Attendance.
//
// Usage:
//   npm run seed:admin -- --reg-no ADMIN001 --name "Dr. Meera Nair"
//   npm run seed:admin -- --reg-no ADMIN001 --name "Dr. Meera Nair" --email admin@college.edu
//   npm run seed:admin -- --reg-no ADMIN001 --name "Dr. Meera Nair" --password "Long-Enough-Passw0rd!"
//
// Reads SUPABASE_URL (or VITE_SUPABASE_URL) and SUPABASE_SERVICE_ROLE_KEY from the
// environment or from .env / .env.local. The service role key is used only here,
// on your machine — never put it in a VITE_ variable or ship it to a browser.
//
// With no --password a strong random temporary password is generated and printed
// once. The admin is always asked to choose their own password at first sign-in
// (pass --no-force-change to skip that).

import { randomInt } from 'node:crypto';
import { existsSync, readFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createClient } from '@supabase/supabase-js';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const EMAIL_DOMAIN = 'students.student-attendance.local';
const REG_NO_RE = /^[A-Z0-9][A-Z0-9._-]{2,31}$/;
const EMAIL_RE = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

function loadEnvFile(filename) {
  const file = path.join(root, filename);
  if (!existsSync(file)) return;
  const text = readFileSync(file, 'utf8');
  for (const rawLine of text.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#')) continue;
    const match = /^(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$/.exec(line);
    if (!match) continue;
    const key = match[1];
    let value = match[2].trim();
    if ((value.startsWith('"') && value.endsWith('"')) || (value.startsWith("'") && value.endsWith("'"))) {
      value = value.slice(1, -1);
    }
    if (process.env[key] === undefined) process.env[key] = value;
  }
}

function parseArgs(argv) {
  const out = {};
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === '--help' || arg === '-h') {
      out.help = true;
      continue;
    }
    if (!arg.startsWith('--')) throw new Error(`Unexpected argument: ${arg}`);
    const key = arg.slice(2);
    if (key === 'no-force-change') {
      out.forceChange = false;
      continue;
    }
    const value = argv[i + 1];
    if (value === undefined || value.startsWith('--')) throw new Error(`Missing value for --${key}`);
    out[key] = value;
    i += 1;
  }
  return out;
}

function printHelp() {
  console.log(`Create an admin account for Student Attendance.

Options:
  --reg-no <REG_NO>      Register/employee number used to sign in (required)
  --name <FULL NAME>     Display name (required)
  --email <EMAIL>        Optional contact email for fallback notifications
  --password <PASSWORD>  Optional password (12+ chars, upper, lower, digit, symbol).
                         Omit to generate a random temporary password.
  --no-force-change      Do not force a password change at first sign-in
  --help                 Show this help

Environment (or .env / .env.local):
  SUPABASE_URL (or VITE_SUPABASE_URL)
  SUPABASE_SERVICE_ROLE_KEY`);
}

function generatePassword(length = 18) {
  const upper = 'ABCDEFGHJKLMNPQRSTUVWXYZ';
  const lower = 'abcdefghijkmnopqrstuvwxyz';
  const digits = '23456789';
  const symbols = '!@#$%&*?-_';
  const all = upper + lower + digits + symbols;
  const pick = (set) => set[randomInt(0, set.length)];
  const chars = [pick(upper), pick(lower), pick(digits), pick(symbols)];
  while (chars.length < length) chars.push(pick(all));
  for (let i = chars.length - 1; i > 0; i -= 1) {
    const j = randomInt(0, i + 1);
    [chars[i], chars[j]] = [chars[j], chars[i]];
  }
  return chars.join('');
}

function validatePassword(password) {
  if (password.length < 12) return 'Password must be at least 12 characters.';
  if (!/[a-z]/.test(password) || !/[A-Z]/.test(password)) return 'Password needs uppercase and lowercase letters.';
  if (!/\d/.test(password)) return 'Password needs at least one number.';
  if (!/[^A-Za-z0-9]/.test(password)) return 'Password needs at least one symbol.';
  return null;
}

async function main() {
  let args;
  try {
    args = parseArgs(process.argv.slice(2));
  } catch (error) {
    console.error(`Error: ${error.message}\n`);
    printHelp();
    process.exitCode = 1;
    return;
  }
  if (args.help) {
    printHelp();
    return;
  }

  loadEnvFile('.env');
  loadEnvFile('.env.local');

  const url = (process.env.SUPABASE_URL ?? process.env.VITE_SUPABASE_URL ?? '').trim();
  const serviceKey = (process.env.SUPABASE_SERVICE_ROLE_KEY ?? process.env.SUPABASE_SERVICE_KEY ?? '').trim();
  if (!url || url.includes('your-project-ref')) {
    console.error('Error: set SUPABASE_URL (or VITE_SUPABASE_URL) to your Supabase project URL.');
    process.exitCode = 1;
    return;
  }
  if (!serviceKey) {
    console.error('Error: set SUPABASE_SERVICE_ROLE_KEY. Find it in Supabase → Project Settings → API (service_role secret).');
    process.exitCode = 1;
    return;
  }

  const regNo = String(args['reg-no'] ?? '').trim().toUpperCase();
  const fullName = String(args.name ?? '').trim().replace(/\s+/g, ' ');
  const email = String(args.email ?? '').trim().toLowerCase() || null;
  const forceChange = args.forceChange !== false;

  if (!REG_NO_RE.test(regNo)) {
    console.error('Error: --reg-no must be 3–32 characters (A–Z, 0–9, dot, underscore or hyphen).');
    process.exitCode = 1;
    return;
  }
  if (fullName.length < 2 || fullName.length > 120) {
    console.error('Error: --name must be 2–120 characters.');
    process.exitCode = 1;
    return;
  }
  if (email && (email.length > 254 || !EMAIL_RE.test(email))) {
    console.error('Error: --email is not a valid email address.');
    process.exitCode = 1;
    return;
  }

  let password = args.password;
  let generated = false;
  if (password) {
    const problem = validatePassword(password);
    if (problem) {
      console.error(`Error: ${problem}`);
      process.exitCode = 1;
      return;
    }
  } else {
    password = generatePassword(18);
    generated = true;
  }

  const supabase = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const loginEmail = `${regNo.toLowerCase()}@${EMAIL_DOMAIN}`;

  const { data: existingLogin, error: loginError } = await supabase.auth.admin.listUsers({ page: 1, perPage: 1000 });
  if (loginError) {
    console.error(`Error: could not list auth users — ${loginError.message}`);
    process.exitCode = 1;
    return;
  }
  if ((existingLogin?.users ?? []).some((user) => (user.email ?? '').toLowerCase() === loginEmail)) {
    console.error(`Error: an auth account already exists for ${regNo} (${loginEmail}).`);
    process.exitCode = 1;
    return;
  }

  const { data: existingProfile, error: profileLookupError } = await supabase
    .from('profiles')
    .select('id, reg_no')
    .eq('reg_no', regNo)
    .maybeSingle();
  if (profileLookupError) {
    console.error(`Error: could not check existing profiles — ${profileLookupError.message}`);
    process.exitCode = 1;
    return;
  }
  if (existingProfile) {
    console.error(`Error: a profile with register number ${regNo} already exists.`);
    process.exitCode = 1;
    return;
  }

  const { data: created, error: createError } = await supabase.auth.admin.createUser({
    email: loginEmail,
    password,
    email_confirm: true,
    user_metadata: { reg_no: regNo, full_name: fullName },
  });
  if (createError || !created.user) {
    console.error(`Error: could not create the auth user — ${createError?.message ?? 'unknown error'}`);
    process.exitCode = 1;
    return;
  }

  const { error: insertError } = await supabase.from('profiles').insert({
    id: created.user.id,
    reg_no: regNo,
    full_name: fullName,
    role: 'admin',
    section_id: null,
    contact_email: email,
    must_change_password: forceChange,
  });
  if (insertError) {
    await supabase.auth.admin.deleteUser(created.user.id).catch(() => undefined);
    console.error(`Error: could not save the admin profile — ${insertError.message}`);
    process.exitCode = 1;
    return;
  }

  console.log('\nAdmin account created.\n');
  console.log(`  Register number : ${regNo}`);
  console.log(`  Full name       : ${fullName}`);
  if (email) console.log(`  Contact email   : ${email}`);
  if (generated) {
    console.log(`  Password        : ${password}`);
    console.log('\n  This password is shown only once — copy it now.');
  }
  console.log(`  Must change password at first sign-in: ${forceChange ? 'yes' : 'no'}`);
  console.log('\nSign in with the register number and password above. You will be able to create sections, import students\nand assign CR/LR representatives from the Admin page.');
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
