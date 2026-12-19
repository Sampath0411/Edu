# Student Attendance

A mobile-first university attendance PWA for students, class representatives (CR/LR) and administrators. Built with React 19, Vite, TypeScript (strict), Tailwind CSS v4, TanStack Query, Supabase (Postgres, Auth, RLS, Edge Functions, pg_cron) and `vite-plugin-pwa`.

Students sign in with a register number, see their attendance against the 75% / 80% bands, get warned **once** when they drop into a risk band, and can raise disputes. CRs and LRs mark attendance for their own section (including offline), manage sessions, edit their section timetable, publish notices to their students, and resolve disputes. Admins manage sections, students, imports, representatives and rules. Student sessions last 3 minutes and show a live countdown in the navbar before signing out automatically. Every account can be signed in on **one device at a time** - signing in elsewhere succeeds and signs the older device out automatically.

## Features

- **Register-number sign-in** - register numbers map to synthetic emails `<regno>@students.student-attendance.local`. First sign-in forces a password change; admins issue random temporary passwords on create/import/reset. Changing a password (forced or from Settings) always requires entering the current password first.
- **Student session limit** - student sign-ins last 3 minutes from login, survive reloads without resetting, show a live `M:SS` countdown in the navbar, and sign out automatically with a clear notice on the login page. CR/LR and admin sessions are not limited.
- **One active device per account** - the latest sign-in always succeeds and becomes the account's active session; an older device is signed out automatically (checked every few seconds and on focus) and sees a "signed in on another device" notice. Enforced server-side by a restrictive RLS guard on every public table, the app RPCs, and the Edge Functions, so a superseded token is rejected even without the UI. Applies to students, CR/LR and admins, across password, passkey and quick sign-in. Explicit sign-out uses local scope so it never revokes a newer device's session.
- **Passkeys / fingerprint login** - optional biometric or security-key login via WebAuthn (`@simplewebauthn/browser` + `@simplewebauthn/server` in the `passkeys` Edge Function). Students see a one-tap "Set up fingerprint login" card on their home screen until they add a passkey for the device. On the sign-in screen, choose Passkey and confirm with fingerprint, face, or screen lock - a register number is optional. Passkeys can also be managed in Settings.
- **Quick sign-in** - "Continue as ..." one-tap sign-in on a returning browser. A random device token (stored hashed server-side, 30-day expiry) is bound to the HMAC of the FingerprintJS visitor ID, so a copied token fails on another device. Toggle it in Settings; removing the recognised device or an admin password reset revokes it.
- **Exact attendance maths** — integer-only formulas shared by the browser and Postgres:
  - `canSkip = max(0, floor(attended / T − total))`
  - `mustAttend = max(0, ceil((T × total − attended) / (1 − T)))`
  - Held sessions only; OD / medical count as present (configurable); zero held sessions are neutral.
  - Bands: safe ≥ 80%, warning 75–79.99%, danger < 75% (admin-configurable).
- **One notification per crossing** — safe → warning → danger emits one in-app notification per downward crossing; recovery resets silently. Delivered by in-app inbox → Web Push → email fallback (Resend), dispatched by `notify-dispatch`.
- **Attendance marking** — timetable slots or extra/substitute classes, bulk present default, per-student present/absent/OD/medical, edit reasons, cancel/holiday/reopen with audit trail, and an offline queue (IndexedDB) for flaky networks.
- **Disputes** — students dispute a record; their section CR/LR approves or rejects with a notification back.
- **CR/LR section tools** — edit their own section's subjects and weekly timetable periods, and publish notices that fan out to every current student in their section as in-app notifications (and push when enabled).
- **Reports** — per-section summary, subject averages, student × subject matrix, date range presets, Excel (`.xlsx`) and PDF export.
- **Admin** — sections, student roster, section moves with enrollment history, CSV/XLSX import with preview, CR/LR seat management, thresholds and rules.
- **Device signal** — FingerprintJS visitor ID is sent once per session, HMAC-hashed server-side and shown only as a short reference for suspicious-activity review. It never auto-blocks and raw visitor IDs are never stored.
- **PWA** — installable, offline app shell, Web Push notifications, update prompt.

## Tech stack

React 19 · Vite · TypeScript · React Router 7 · TanStack Query · Tailwind CSS v4 · Framer Motion · Supabase (Postgres 17, Auth, RLS, Edge Functions on Deno) · `vite-plugin-pwa` / Workbox · `web-push` · Resend · `@simplewebauthn/*` · FingerprintJS · ExcelJS · jsPDF · Papa Parse.

## Project layout

```
src/                    React app
  components/           UI primitives, overlays (modal/dialog/toast), app shell
  context/              ThemeProvider, AuthContext
  hooks/queries.ts      TanStack Query hooks + query keys
  lib/                  attendance maths, dates, supabase client, API wrappers,
                        push, passkeys, quick login, device signal, offline queue, exports, import parsing
  pages/                Login, ChangePassword, Notifications, Settings, Reports
    student/            Home, Attendance, Timetable
    rep/                Mark, Section (overview, timetable editor, notices)
    admin/              Admin (students, import, representatives, rules)
  sw.ts                 Service worker (precache + push + notification click)
supabase/
  migrations/           15 SQL migrations (schema, RLS, attendance logic, RPCs, grants, single-device sessions, keep-alive)
  seed.sql              Demo data (see below)
  functions/            Edge Functions (admin-import-students, admin-manage-reps,
                        admin-reset-password, device-signal, notify-dispatch, passkeys, quick-login)
  config.toml           Local Supabase CLI configuration
scripts/
  test-db.mjs           Applies migrations + seed to PGlite and runs 129 database checks
  create-admin.mjs      Creates the first admin account on a hosted project
  generate-icons.mjs    Generates PWA icons + favicon from one vector source
.github/workflows/
  supabase-keep-alive.yml  Daily GitHub Actions cron that runs public.keep_alive() on Supabase
public/                 Static assets, icons, _redirects (SPA fallback)
```

## Local development

Requirements: Node 20+ (or 22+), npm.

```powershell
npm install
Copy-Item .env.example .env    # then fill in the values below
npm run dev
```

`.env` (browser-safe values only — never put a service-role key here):

```env
VITE_SUPABASE_URL=https://<project-ref>.supabase.co
VITE_SUPABASE_ANON_KEY=<anon or publishable key>
VITE_VAPID_PUBLIC_KEY=<VAPID public key, optional>
```

Without `VITE_SUPABASE_URL` / `VITE_SUPABASE_ANON_KEY` the app shows a setup screen explaining what to add.

### Scripts

| Command | Purpose |
| --- | --- |
| `npm run dev` | Start the Vite dev server |
| `npm run build` | Type-check (`tsc --noEmit`) and build to `dist/` |
| `npm run preview` | Serve the production build locally |
| `npm run lint` | ESLint (flat config) |
| `npm test` | Unit tests (Vitest) — attendance formulas and helpers |
| `npm run test:db` | Apply migrations + seed in PGlite and run database checks |
| `npm run icons` | Regenerate PWA icons and favicon |
| `npm run seed:admin -- --reg-no ADMIN001 --name "Your Name"` | Create the first admin on a hosted project |

## Supabase setup

### 1. Apply the database migrations

Migrations live in `supabase/migrations/` and are applied in filename order. With the Supabase CLI linked to your project:

```bash
supabase link --project-ref <project-ref>
supabase db push
```

Or run each file with `psql` / the SQL editor against the `postgres` role. The order is:

1. `…000100_schema.sql` — tables, enums, constraints, indexes, triggers
2. `…000200_rls.sql` — row-level security policies for every table
3. `…000300_attendance_logic.sql` — attendance formulas, risk recomputation, notification enqueueing
4. `…000400_rpcs_attendance.sql` — save attendance, session state, disputes, notifications, push subscriptions, `get_my_attendance`
5. `…000500_rpcs_reports_admin.sql` — section overview/report, suspicious activity, admin section/student/settings RPCs
6. `…000600_notification_jobs.sql` — dispatch helpers, daily reminders, `configure_dispatch()`
7. `…000700_auth_hook.sql` — Password Verification Attempt hook (5 failures → 10-minute lockout)
8. `…000800_grants.sql` — execute grants; RPCs callable by `authenticated` only
9. `…000900_passkey_helpers.sql` — service-role-only WebAuthn challenge helpers
10. `…001000_dispatch_helpers.sql` — enqueue/claim helpers for the notification dispatcher
11. `…19000100_quick_login.sql` — Fingerprint-bound quick sign-in device tokens and service-role helpers
12. `…19000200_quick_login_keep_tokens.sql` — keep prior browser tokens valid while capping active tokens per profile + fingerprint
13. `…20261219000300_rep_timetable_notices.sql` — `section_notices` + CR/LR RPCs to manage their section's subjects, timetable periods and notices
14. `.20261219000400_single_device_sessions.sql` - `private.active_sessions`, claim/check/release RPCs, restrictive `session_guard` RLS policy on every public table, session checks in `assert_active_actor()` and the Edge Function helper
15. `.20261219000500_keep_alive.sql` - tiny public `keep_alive()` RPC (`select 1`, callable by `anon`) for the daily keep-alive workflow

If `pg_cron` / `pg_net` are not enabled yet on your project:

```sql
create extension if not exists pg_cron with schema extensions;
create extension if not exists pg_net with schema extensions;
```

### 2. Auth settings

Recommended settings (Dashboard → Authentication):

- Disable new user sign-ups (`disable_signup = true`)
- Minimum password length 12
- Site URL `http://localhost:5173` (dev) and your production URL, e.g. `https://student-attendance-ef3.pages.dev`
- Redirect URLs: both of the above
- **Password Verification Attempt hook** → `pg-functions://postgres/public/hook_password_verification_attempt`

> Note: the password-verification hook (server-side 5-failure lockout) and session timeouts are only configurable on plans/self-hosted setups that allow custom auth hooks. On projects that reject it (e.g. the Free plan), leave the hook SQL in place and rely on Supabase Auth's built-in rate limits; the app still validates password strength client-side.

### 3. Edge Function secrets

```bash
supabase secrets set --project-ref <project-ref> \
  APP_URL="https://student-attendance-ef3.pages.dev" \
  APP_ORIGINS="https://student-attendance-ef3.pages.dev,http://localhost:5173" \
  PASSKEY_RP_ID="student-attendance-ef3.pages.dev" \
  DEVICE_HASH_SECRET="<64 hex chars>" \
  VAPID_PUBLIC_KEY="<public key>" \
  VAPID_PRIVATE_KEY="<private key>" \
  VAPID_SUBJECT="mailto:admin@student-attendance.local" \
  CRON_SECRET="<random string, 16+ chars>"
```

Optional: `RESEND_API_KEY` and `EMAIL_FROM` (defaults to `Student Attendance <onboarding@resend.dev>`) to enable the email fallback for `attendance_warning`, `attendance_danger`, `dispute_approved`, `dispute_rejected` and `new_device`. Without a Resend key, email delivery is skipped.

Generate VAPID keys with `npx web-push generate-vapid-keys` (or any P-256 key generator); the public key must also be in the frontend's `VITE_VAPID_PUBLIC_KEY`.

`DEVICE_HASH_SECRET` is any 32-byte value as 64 hex characters, e.g. `node -e "console.log(require('crypto').randomBytes(32).toString('hex'))"`.

### 4. Deploy Edge Functions

All seven functions verify the caller's JWT (or the cron secret) internally, so platform JWT verification is disabled:

```bash
supabase functions deploy --project-ref <project-ref> --use-api --no-verify-jwt
```

Functions:

| Function | Purpose |
| --- | --- |
| `passkeys` | WebAuthn register/login options and verification (discoverable or register-number scoped); mints a Supabase session on success |
| `quick-login` | Enrols, verifies and revokes Fingerprint-bound device tokens for one-tap returning-device sign-in; mints a normal Supabase session |
| `device-signal` | Hashes the client visitor ID with `DEVICE_HASH_SECRET` and stores a trusted-device signal |
| `notify-dispatch` | Called by pg_cron with `x-cron-secret`; claims queued notifications and delivers Web Push, falling back to Resend email |
| `admin-import-students` | Admin-only bulk create (≤ 200 rows), random temp passwords, returns credentials |
| `admin-manage-reps` | Admin-only create / assign / remove CR & LR seats |
| `admin-reset-password` | Admin-only temporary password reset; signs out existing sessions and revokes quick sign-in tokens |

### 5. Schedule notifications

The cron jobs are **not** created by migrations; configure them once on the deployed project as the `service_role` (SQL editor or RPC):

```sql
select public.configure_dispatch(
  'https://<project-ref>.supabase.co/functions/v1/notify-dispatch',
  '<CRON_SECRET>'
);
```

This schedules `attendance-daily-reminders` and `attendance-dispatch` every minute via `pg_cron`, and stores the URL/secret in `private.integration_config`.

### 6. Keep Supabase awake

Free Supabase projects pause after a week without database activity. The GitHub Actions workflow `.github/workflows/supabase-keep-alive.yml` runs once a day (04:17 UTC) and calls the `keep_alive()` RPC through PostgREST (`POST /rest/v1/rpc/keep_alive` with the public project URL and publishable key). That is a real query against Postgres, so it counts as project activity and keeps the project active. It can also be triggered manually with **workflow_dispatch** (Actions → Supabase keep-alive → Run workflow). The workflow fails if the response is not HTTP 200 with body `1`.

GitHub disables scheduled workflows after 60 days without repository activity; run the workflow manually or make a commit to re-enable it if that happens. For an independent check, run the same request with `curl`:

```bash
curl -X POST "https://<project-ref>.supabase.co/rest/v1/rpc/keep_alive" \
  -H "apikey: <publishable key>" -H "Authorization: Bearer <publishable key>" \
  -H "Content-Type: application/json" -d '{}'
# -> 1 (HTTP 200); confirmed in Supabase project usage as a REST request
```

### 7. First admin account

Either run the helper script (reads `SUPABASE_URL` / `VITE_SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` from the environment or `.env`):

```bash
npm run seed:admin -- --reg-no ADMIN001 --name "Dr. Meera Nair" --email admin@college.edu
```

It creates the auth user, the `profiles` row with role `admin`, prints a generated temporary password once, and forces a password change at first sign-in.

Or sign in with a seeded admin if you loaded the demo seed (below).

### Demo seed (optional, non-production)

`supabase/seed.sql` creates two sections (CSE-A, CSE-B), 4 weeks of marked attendance, subjects, timetable, holidays and example notifications. Every demo account uses the password `Attendance@2026`:

| Register number | Role |
| --- | --- |
| `ADMIN001` | admin |
| `23CS001` / `23CS002` | CR / LR — CSE-A |
| `23CS003` | CR — CSE-B |
| `23CS101` … `23CS108` | students — CSE-A |
| `23CS201` … `23CS204` | students — CSE-B |

Apply with `supabase db reset` locally or run `supabase/seed.sql` once against a fresh project.

## Deploying to Cloudflare Pages

Build with the production environment variables and deploy `dist/` (a `public/_redirects` file provides the SPA fallback):

```bash
npm run build
npx wrangler pages project create student-attendance --production-branch main
npx wrangler pages deploy dist --project-name student-attendance --branch main
```

When connecting the repo in the Cloudflare Pages dashboard instead, use:

- Build command: `npm run build`
- Build output directory: `dist`
- Environment variables: `VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY`, `VITE_VAPID_PUBLIC_KEY`, plus `NODE_VERSION=22`

After the first deployment, update the Supabase Auth Site URL / Redirect URLs and the `APP_URL`, `APP_ORIGINS` and `PASSKEY_RP_ID` Edge Function secrets to the `*.pages.dev` domain (redeploy functions if secrets change).

Web Push and passkeys require HTTPS — they work on `localhost` and on the Pages domain.

## Testing

```bash
npm test        # 37 unit tests for attendance formulas, thresholds, presentation helpers and session guard token parsing
npm run test:db # 129 PGlite checks: schema, RLS per role, formulas, RPCs, notifications, dispatch, single-device sessions
npm run lint
npm run build
```

`test:db` boots an in-process Postgres (PGlite), applies all migrations + the seed, and asserts RLS isolation across student/CR/LR/admin, formula boundary cases, risk-crossing notification rules, dispute resolution, reporting, admin RPCs, single-device session replacement/RLS rejection, service-role session helpers and the `keep_alive()` RPC.

## Security notes

- RLS is enabled on every table in `public` and `private`; reads are select-only grants, writes go through narrow `SECURITY DEFINER` RPCs or admin Edge Functions.
- Every account has one active session at a time. The latest password, passkey or quick sign-in claims the active session; older tokens are rejected by the restrictive `session_guard` RLS policy, `assert_active_actor()` and Edge Function `requireCaller()`. Old devices sign out with local scope only, so they cannot revoke the new device's session.
- Roles (`student`, `cr`, `lr`, `admin`) are stored in `profiles` and cannot be self-modified.
- Service-role keys are never exposed to the browser; only `VITE_*` values are bundled.
- FingerprintJS output is hashed before storage and never used to block automatically.
- `supabase/functions/**` is excluded from the frontend lint/type-check config and runs on Deno.

See `ARCHITECTURE.md` for data model, RPC list and notification pipeline details.
