# Architecture

Student Attendance is a single-page PWA backed by Supabase. The browser reads through Row-Level Security (RLS) and performs every write through a narrow `SECURITY DEFINER` RPC or an admin Edge Function. Postgres itself owns the attendance maths, risk-band transitions, notification enqueueing and scheduled dispatch.

> **Scope:** this file is the deep dive for the web PWA and Supabase backend (data model, RPCs, Edge Functions, notification pipeline). For the cross-platform system diagram (web + native Android + Supabase), the Android package map, marking/offline/sync/update/splash flows, and current verification commands, see [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) and [`docs/TESTING.md`](docs/TESTING.md).

## High-level diagram

```
┌──────────────────────────── Browser (React 19 + Vite PWA) ────────────────────────────┐
│  AuthContext · TanStack Query · React Router · Service Worker (precache + push)        │
│  reads: RLS-protected selects ──┐          writes: rpc() / functions.invoke() ──┐      │
└──────────────────────────────────┼──────────────────────────────────────────────┼──────┘
                                   │                                              │
                         ┌─────────▼──────────┐                       ┌───────────▼─────────┐
                         │ PostgREST (RLS)    │                       │ Supabase Auth       │
                         └─────────┬──────────┘                       └───────────┬─────────┘
                                   │                                              │
┌──────────────────────────────────▼──────────────────────────────────────────────▼────────┐
│ Postgres 17                                                                               │
│  public schema   tables + RLS + select grants                                             │
│  RPCs            save_attendance_batch, set_session_state, update_attendance_record,     │
│                  submit_dispute, resolve_dispute, get_my_attendance, get_section_overview,│
│                  get_section_report, get_suspicious_activity, admin_* …                   │
│  private schema  attendance formulas (can_skip / must_attend / risk_for),                │
│                  recompute_attendance_risk, login_attempts, webauthn_challenges,         │
│                  integration_config, enqueue_daily_reminders, dispatch_notification_http │
│  pg_cron         attendance-daily-reminders + attendance-dispatch (every minute)          │
│  pg_net          HTTP POST → notify-dispatch with x-cron-secret                           │
└──────────────────────────────────────────────┬────────────────────────────────────────────┘
                                               │
                 ┌─────────────────────────────▼─────────────────────────────┐
                 │ Edge Functions (Deno)                                     │
                 │  notify-dispatch      → Web Push (web-push) → Resend email│
                 │  passkeys             → WebAuthn register / login         │
                 │  quick-login          → Fingerprint-bound device tokens   │
                 │  device-signal        → HMAC hash of FingerprintJS ID     │
                 │  admin-import-students / admin-manage-reps /              │
                 │  admin-reset-password → service-role account management   │
                 └───────────────────────────────────────────────────────────┘
```

## Roles and access control

Roles live in `public.profiles.role` (`student`, `cr`, `lr`, `admin`) and are never editable by users. CR and LR have identical rights, scoped to their own section (`profiles.section_id` + `section_reps`).

- **RLS on every table** in `public` and `private`; `private` is not exposed through PostgREST.
- **Reads**: select-only grants; policies restrict students to their own rows/subjects/sessions, reps to their section, admins to everything they administer.
- **Writes**: no direct insert/update/delete grants on domain tables. Mutations go through `SECURITY DEFINER` RPCs that re-check role, section, enrollment and state server-side. Exceptions: users may delete their own passkeys/trusted devices and manage their own push subscription through dedicated RPCs.
- **Enrollment history**: `section_enrollments` records each student's section period (`started_on` / `ended_on`). `profiles.section_id` is the current section. Moving a student via `admin_move_student` closes the old enrollment and opens a new one; the Mark page filters the roster to students enrolled on the selected date, and reports attribute sessions to the section that held them.
- **One active device per account**: `private.active_sessions` stores one `session_id` per profile. The access token's `session_id` claim is compared with it by a restrictive `session_guard` RLS policy added to every RLS-enabled `public` table (ANDed with existing policies), by `private.assert_active_actor()` / the few self-service RPCs that skip it, and by Edge Function `requireCaller()` through `service_active_session_matches`. The latest explicit password, passkey or quick sign-in claims the session (`force = true`); a reload claims only if still active. Older devices detect `check_active_session() = false` (poll + focus/visibility), sign out with `scope: 'local'` so the new device is not revoked, and show a replacement notice on `/login`. Rows with no active session entry (legacy sessions) are allowed until first claim.
- **Auth lockout**: `public.hook_password_verification_attempt` (Supabase Auth Password Verification Attempt hook) keeps counters in `private.login_attempts`; 5 failed attempts lock the account for 10 minutes even if someone bypasses the UI. Grant execute to `supabase_auth_admin` is included in the migration.

## Data model

Core tables (`supabase/migrations/20261218000100_schema.sql`):

- `sections`, `profiles`, `section_reps`, `section_enrollments`
- `subjects`, `timetable_slots`, `holidays`
- `class_sessions` (held / cancelled / holiday, one per section+date+period, optional `slot_id`, substitute flag), `attendance_records` (present / absent / od / medical, `marked_by`, `updated_at`)
- Audit: `attendance_audit_log`, `session_audit_log`
- `disputes` (pending / approved / rejected), `passkeys`, `trusted_devices`, `push_subscriptions`
- `notifications`, `notification_preferences`, `notification_deliveries` (push / email queue and results), `section_notices` (select-only for admins/reps; written through `rep_send_notice`)
- `attendance_risk_state` (last band per student/enrollment period for crossing detection)
- `settings` (single row: thresholds, `excused_counts_present`, timezone)
- Private: `login_attempts`, `webauthn_challenges`, `integration_config`, `quick_login_devices`, `active_sessions`

Session-level triggers call `private.recompute_attendance_risk(student_id)` whenever held-session attendance changes. The recompute compares the previous band in `attendance_risk_state` with the new band:

- downward transition `safe/neutral → warning` or `… → danger` inserts **one** notification (`attendance_warning` / `attendance_danger`) and enqueues delivery rows;
- further drops within the same band, or upward recovery, emit nothing; recovery silently resets the stored band so a later re-entry notifies once again.

## Attendance formulas

Implemented twice — `src/lib/attendance.ts` (display, client-side validation) and `private.can_skip` / `private.must_attend` / `private.risk_for` in `20261218000300_attendance_logic.sql` (source of truth for reports, risk state and notifications) — using integer arithmetic so both agree exactly at boundaries.

With `attended = present + (od + medical if excused_counts_present)` and `total = held sessions`:

```
canSkip    = max(0, floor(attended / T − total))
mustAttend = max(0, ceil((T × total − attended) / (1 − T)))
```

`T` is the danger threshold (default 75%). Zero held sessions → neutral state and `0` for both values. Bands are derived from the same percentages: `percent ≥ warning` → safe, `percent ≥ danger` → warning, otherwise danger.

UI copy uses two figures: `canSkip`/`mustAttend` relative to the danger threshold (what the spec calls for), plus `toSafe` — classes needed to climb from the warning band to the safe band (`mustAttend` computed at the warning threshold) so a student at 77.8% is told "attend 1 class to reach the safe band" rather than "0 classes".

## RPC surface

Callable by `authenticated` (all `SECURITY DEFINER`, self-checking):

| RPC | Caller | Purpose |
| --- | --- | --- |
| `get_my_attendance()` | any signed-in user | Student's subjects/overall totals, risk state, thresholds |
| `save_attendance_batch(section, session_payload, records, reason)` | CR/LR of section | Create/update a held session and its attendance; optional edit reason |
| `set_session_state(session, patch, status, reason)` | CR/LR of section | Cancel / holiday / reopen a session with mandatory reason |
| `update_attendance_record(record, status, reason)` | CR/LR of section | Edit one student's mark with reason |
| `submit_dispute(record, message)` | student (own record) | Raise a dispute |
| `resolve_dispute(dispute, approve)` | CR/LR of section | Approve/reject; updates record, audits and notifies the student |
| `rep_save_subject(subject, name, code, faculty)` / `rep_save_timetable_slot(...)` / `rep_delete_timetable_slot(slot)` | CR/LR of own section | Manage the section's subjects and weekly timetable periods (validated, section-scoped) |
| `rep_send_notice(title, body)` | CR/LR of own section | Stores a section notice and fans out one in-app notification to every current student in the section |
| `get_section_overview(section)` / `get_section_report(section, from, to)` | CR/LR or admin | Dashboard, matrix and exports data |
| `get_suspicious_activity(days)` | CR/LR or admin | Shared-device / new-device review using hashed references only |
| `admin_create_section`, `admin_move_student`, `admin_update_settings` | admin | Admin mutations |
| `mark_notifications_read`, `update_notification_preferences`, `register_push_subscription`, `remove_push_subscription`, `complete_password_change` | any signed-in user | Self-service (also require the active session) |
| `claim_active_session(session_id, force)`, `check_active_session(session_id)`, `release_active_session(session_id)` | any signed-in user | Claim/replace the account's single active session, check it, or release it on sign-out |
| `keep_alive()` | `anon`, `authenticated`, `service_role` | Returns `1`; real Postgres query for the daily keep-alive workflow |

Service-role only: `configure_dispatch`, `dispatch_enqueue_deliveries`, `dispatch_claim_deliveries`, `passkey_challenge_create`, `passkey_challenge_consume`, `quick_login_create`, `quick_login_lookup`, `quick_login_revoke`, `service_active_session_matches`, `service_claim_active_session`. `configure_dispatch` validates the Edge URL and secret (≥ 16 chars), stores them in `private.integration_config` and creates/replaces the two pg_cron jobs.

## Edge Functions

All functions are deployed with `verify_jwt = false` and authenticate the caller themselves (`requireCaller` / `requireAdmin` validate the `Authorization: Bearer <jwt>` against Supabase Auth, reject sessions whose `session_id` has been replaced by another device via `service_active_session_matches`, and reject sessions with `must_change_password`). `notify-dispatch` instead requires `x-cron-secret` to equal `CRON_SECRET` (timing-safe comparison).

- **`notify-dispatch`** — loads pending `notification_deliveries`, sends Web Push with `web-push` (payload `{title, body, url, tag}`, VAPID keys from env), deletes stale 404/410 subscriptions, and falls back to Resend email when push is unavailable/fails or the notification type is emailable (`attendance_warning`, `attendance_danger`, `dispute_approved`, `dispute_rejected`, `new_device`), using `contact_email` and idempotency key `notification-<id>`. Missing Resend config marks email as skipped rather than failing.
- **`passkeys`** — actions `register-options`, `register-verify`, `login-options`, `login-verify`. Challenges live in `private.webauthn_challenges` with short TTL. `login-options` accepts an optional `reg_no`: with it, credentials are scoped to that profile; without it, the browser offers discoverable passkeys for the RP ID and login-verify resolves the profile from the credential id. Login verify mints a session via the admin API (`generateLink` magiclink → `verifyOtp` token hash) and force-claims it as the account's active session with `service_claim_active_session` before returning it to the browser. RP ID comes from `PASSKEY_RP_ID`; allowed origins from `APP_ORIGINS`.
- **`quick-login`** — actions `enroll` (signed in), `login` (public) and `revoke` (signed in). Enrolment issues a random 32-byte token and stores only its SHA-256 hash in `private.quick_login_devices`, bound to `HMAC-SHA256(visitorId, DEVICE_HASH_SECRET)` and a 30-day expiry. `login` requires both the token and a matching device hash (timing-safe compare), then mints and force-claims a normal Supabase session the same way passkeys do; a token copied to a different fingerprint is rejected. The browser keeps the token in `localStorage`; the FingerprintJS visitor id is never stored. Re-enrolling keeps up to 10 active tokens per profile + fingerprint (oldest revoked) so closing the tab mid-enrolment never strands the browser, and `revoke` can revoke by fingerprint to turn quick sign-in off across every token for that browser. Removing the matching `trusted_devices` row or an admin password reset revokes tokens server-side.
- **`device-signal`** — receives the FingerprintJS `visitorId` once per browser session, HMAC-SHA256 hashes it with `DEVICE_HASH_SECRET`, stores the 64-hex digest in `trusted_devices` and exposes only the first 12 hex characters (`device_ref`) in admin/rep UI. Never blocks; flags for review only.
- **`admin-import-students`** — admin only, ≤ 200 rows (`reg_no`, `full_name`, optional `contact_email`), validates, creates auth users with random temporary passwords and `must_change_password = true`, inserts profiles + enrollments, returns created/failed rows so the admin can copy or download credentials.
- **`admin-manage-reps`** — `create` (new rep account with temp password), `assign` (promote an existing student in the section; unique seat per section/type), `remove` (demote to student).
- **`admin-reset-password`** — issues a new random temporary password, sets `must_change_password = true`, revokes the target's existing sessions and revokes their quick-login tokens.

Shared helpers live in `supabase/functions/_shared/` (`http.ts` CORS/origins, `auth.ts` caller checks, `util.ts` validation + password generation, `email.ts` Resend).

## Notification pipeline

1. Trigger/RPC inserts into `notifications` and enqueues `notification_deliveries` rows (channel `push` / `email`, status `pending`).
2. Every minute, pg_cron runs `private.enqueue_daily_reminders()` (once-per-day reminders for at-risk students, respecting preferences) and `private.dispatch_notification_http()` which POSTs to the `notify-dispatch` Edge Function URL stored in `private.integration_config` with the `x-cron-secret` header.
3. `notify-dispatch` claims a batch (`dispatch_claim_deliveries`), sends push/email, records `sent` / `failed` / `skipped`, deletes invalid push endpoints, and returns counters.
4. In the browser, `public/sw.ts` shows push notifications and focuses/opens the app at the payload `url` on click. `/calendar` links from older notifications are redirected to `/attendance` in both `App.tsx` and `Notifications.tsx`.

`public/settings` holds thresholds (`attendance_threshold`, `warning_threshold`), `excused_counts_present` (OD/medical count as present toggle) and timezone. Changing thresholds via `admin_update_settings` refreshes risk state without emitting spurious notifications.

## Frontend structure

- **Providers** (`src/main.tsx`): `QueryClientProvider` (`createAppQueryClient`: 15 s foreground polling, `staleTime: 0` for live queries, focus/visibility/reconnect refetch, retry 1) → `ThemeProvider` (light/dark/system, persisted) → `ToastProvider` → `AuthProvider` → `BrowserRouter` → `App`.
- **Auth** (`src/context/AuthContext.tsx`): loads session, profile and settings; exposes `signInWithPassword`, `signInWithPasskey`, `signInWithQuickLogin`, `changePassword`, `sessionDeadline`, `refreshProfile`, `refreshSettings`, `signOut`, `mustChangePassword`. Register numbers are normalised and mapped to synthetic login emails. Profile loading failures show a retry/sign-out panel rather than a blank screen. After an explicit password or passkey sign-in (including the forced first-login password change) the context enrols a fresh quick-login token for the browser; plain reloads keep the existing token. `changePassword(currentPassword, newPassword)` re-authenticates with the stored register number + current password before calling `updateUser`, so the current password is required even when the hosted auth setting is off; the fresh session from that re-auth is force-claimed before `complete_password_change()`. Student accounts get a per-account 3-minute deadline in `localStorage` (survives reloads, cleared on sign-out/expiry); `AppShell` shows it as a live `M:SS` timer and expiry signs out with a notice on the login page. For single-device sessions, explicit password/passkey/quick sign-in force-claims the session id decoded from the access token (passkey/quick Edge Functions also claim server-side), a reload claims only if still active, boot checks the claim before loading the profile, and a 4-second poll plus focus/visibility listeners call `check_active_session()`. When replaced, the context marks the one-time flag consumed by `/login`, clears the deadline, clears TanStack Query caches and signs out with `scope: 'local'`. Explicit `signOut()` cleans up push, releases its own active-session row and also uses local scope.
- **Section tools** (`src/pages/rep/Section.tsx`, `SectionTimetable.tsx`, `SectionNotices.tsx`): tabs for overview, timetable editor (subjects + periods, add/edit/remove) and notice composer/recent notices; student `/timetable` renders the updated schedule including Sunday periods.
- **Routing** (`src/App.tsx`): lazy-loaded pages behind `Suspense`; guards on session → profile → `must_change_password`; role-scoped routes inside `AppShell`:
  - student: `/` (home), `/attendance`, `/calendar` → redirect, `/timetable`, `/notifications`, `/settings`
  - CR/LR: `/mark`, `/section`, `/reports`, `/notifications`, `/settings`
  - admin: `/admin`, `/reports`, `/notifications`, `/settings`
  - unknown/logged-in auth routes redirect to the role's home; unauthenticated users go to `/login`.
- **PWA** (`vite.config.ts` + `src/sw.ts` + `PwaPrompt` in `App.tsx`): `injectManifest` with Workbox precache of the app shell, `registerType: 'prompt'`, hourly update check, toast-style "new version ready" prompt (bottom banner above mobile nav), push and notification-click handlers. `public/_redirects` gives Cloudflare Pages SPA fallback.
- **Offline marking** (`src/lib/offline.ts` + `Mark.tsx`): failed mark saves are queued in IndexedDB with their payload and shown as a pending count; the queue is retried when the browser reconnects. The service worker does not alter attendance data.
- **Design system** (`src/index.css`, `src/components/ui.tsx`): Tailwind v4 `@theme` tokens for warm paper/ink surfaces, teal accent, amber/red/green risk states, light/dark variables, Bricolage Grotesque + Atkinson Hyperlegible Next fonts, AA contrast, reduced-motion support, shared primitives (`Button`, `Card`, `Field`, `Modal`, `ConfirmDialog`, `Notice`, `RiskPill`, `ProgressBar`, `Skeleton`, etc.).
- **Reports & exports** (`src/pages/reports/Reports.tsx`, `src/lib/exports.ts`): date-range report for reps/admin; Excel via ExcelJS and PDF via jsPDF + autoTable loaded lazily as separate chunks; CSV template/import helpers via Papa Parse and ExcelJS in `src/lib/importSheet.ts`.

## Deployment topology

- **Frontend**: static `dist/` on Cloudflare Pages (SPA redirect via `_redirects`), HTTPS for PWA/Web Push/WebAuthn.
- **Backend**: hosted Supabase project - 15 migrations applied in order, seven Edge Functions deployed with `--no-verify-jwt`, secrets set with `supabase secrets set`, cron configured once with `select public.configure_dispatch(...)`, first admin created with `scripts/create-admin.mjs`.
- **Keep-alive**: `.github/workflows/supabase-keep-alive.yml` runs daily at 04:17 UTC (and on `workflow_dispatch`) calling `POST /rest/v1/rpc/keep_alive` with the publishable key and checks the response is `200` / `1`, preventing a free Supabase project from pausing for inactivity.
- **Environments**: `APP_ORIGINS`, `APP_URL`, `PASSKEY_RP_ID` and Supabase Auth redirect URLs must match the deployed frontend origin; localhost and the Pages domain can be listed together for origins/redirects, while `PASSKEY_RP_ID` must be a single domain (passkeys registered on one RP ID cannot be used on another).

## Verification

- `src/lib/attendance.test.ts` - Vitest suite for formula boundary cases, thresholds, bands, rounding and summary helpers; `src/lib/sessionTimer.test.ts` covers the 3-minute student deadline formatting, `src/lib/sessionGuard.test.ts` covers reading `session_id` from access tokens and `src/lib/sync.test.ts` covers the shared sync policy (42 tests total; see `docs/TESTING.md`).
- `scripts/test-db.mjs` - in-process PGlite harness that applies all 15 migrations and the seed, then runs 129 checks covering schema, RLS isolation per role, formula parity with the client, risk crossing/notification behaviour, disputes, CR/LR timetable and notice RPCs, reports, admin RPCs, dispatch helpers, single-device session claim/replace/release/RLS rejection, service-role session helpers and `keep_alive()`.
- `tsc --noEmit`, `eslint .`, and `vite build` (with PWA service worker generation) run cleanly in CI/local.
