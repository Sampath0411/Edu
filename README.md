# Student Attendance

A phone-first university attendance system for students, class representatives (CR/LR) and administrators. It ships as an installable React PWA and a native Android app, both backed by the same Supabase project (Postgres, Auth, RLS, Edge Functions, pg_cron).

Students sign in with a register number, see their attendance against the 75% / 80% bands, get warned **once** when they drop into a risk band, and can raise disputes. CRs and LRs mark attendance for their own section (including themselves in the roster and their own risk tracking), manage sessions, edit their section timetable, publish notices and resolve disputes. Admins manage sections, students (including adding one student at a time), imports, representatives and rules. Student sessions last 3 minutes with a live countdown before signing out automatically. Every account can be signed in on **one device at a time**: the latest sign-in succeeds and the older device is signed out automatically.

**Live web app:** <https://student-attendance-ef3.pages.dev>

## Features

- **Register-number sign-in** - register numbers map to synthetic emails `<regno>@students.student-attendance.local`. First sign-in forces a password change; admins issue random temporary passwords on create/import/reset. Changing a password always requires the current password first.
- **One active device per account** - every account has a single active Supabase session. The newest password, passkey or quick sign-in claims it; older devices detect replacement (poll + focus/resume) and sign out locally with a clear notice. Enforced server-side by RLS, RPC checks and Edge Functions.
- **Quick sign-in** - returning browsers get a one-tap "Continue as ..." option bound to a FingerprintJS visitor hash; the Android app unlocks its stored device token with the device's fingerprint, face or screen lock before calling the same `quick-login` Edge Function.
- **Passkeys (web)** - optional WebAuthn login/registration through the `passkeys` Edge Function.
- **Exact attendance maths** - integer-only formulas shared by the browser, Android app and Postgres:
  - `canSkip = max(0, floor(attended / T − total))`
  - `mustAttend = max(0, ceil((T × total − attended) / (1 − T)))`
  - Held sessions only; OD / medical count as present (configurable); zero held sessions are neutral.
  - Bands: safe ≥ 80%, warning 75–79.99%, danger < 75% (admin-configurable).
- **One notification per crossing** - safe → warning → danger emits one in-app notification per downward crossing; recovery resets silently. Delivered in-app, then Web Push, then email fallback (Resend) via `notify-dispatch`.
- **Attendance marking** - timetable slots or extra/substitute classes, bulk present default, per-student present/absent/OD/medical, edit reasons, cancel/holiday/reopen with audit trail, and an offline queue on both web (IndexedDB) and Android (Room).
- **Disputes** - students dispute a record; their section CR/LR approves or rejects with a notification back.
- **CR/LR section tools** - manage the section's subjects, weekly timetable periods and notices (notices fan out to every current student in the section). CR/LRs can also add students to their own section (register numbers must be in `325506402001`-`325506402600`), move students between sections, and remove students from their section. CR/LR accounts are enrolled like students and appear in marking rosters, attendance reports and risk tracking so representatives can mark their own status.
- **Student ID card** - every student has a polished, flippable ID card in Settings on web and Android, with an optional local-only photo (or initials), name, register number, section, overall attendance percentage and their personal QR code encoding `student-attendance:student:<reg_no>`. Students can flip between the front and QR side, then save or share a two-sided PNG image.
- **Fingerprint prompt** - the home screen asks to turn on fingerprint / quick sign-in only while quick sign-in is off; it disappears once enabled.
- **Reports** - per-section summary, subject averages, student × subject matrix, date-range presets, Excel (`.xlsx`) and PDF export (web and Android share the same report RPC data).
- **Admin** - sections, student roster with enrollment history, add-one-student-at-a-time with details, CSV/XLSX import with preview, CR/LR seat management, thresholds and rules.
- **Device signal** - FingerprintJS visitor ID is HMAC-hashed server-side and shown only as a short reference for suspicious-activity review; it never auto-blocks.
- **PWA** - installable, offline app shell, Web Push notifications, update prompt.

## Android app

The native companion in `android/` is written in Kotlin with Jetpack Compose and talks to the same Supabase project.

| Item | Value |
| --- | --- |
| Application ID / namespace | `com.studentattendance.app` |
| UI | Jetpack Compose (Material 3), single-activity `MainActivity` |
| minSdk | 26 (Android 8.0) |
| targetSdk / compileSdk | 36 / 36 |
| Version | `versionName = "1.4.0"`, `versionCode = 15` in `android/app/build.gradle.kts` (single source of truth) |
| Storage | Encrypted SharedPreferences for the session/quick-sign-in token; Room for the offline attendance queue and per-user read cache; plain SharedPreferences cache for widgets |
| Background | WorkManager for periodic alert polling, offline sync, widget refresh and 12-hour update checks |
| Home-screen widgets | Overall attendance widget and today's timetable widget (`com.studentattendance.app.widgets`), refreshed by a connected WorkManager job and on widget updates |
| Navigation | Floating curved pill bottom navigation with rounded icons |

Screens mirror the web routes: login and forced password change; student home, attendance and timetable; CR/LR mark, section (overview / timetable / notices) and reports; admin (students / import / representatives / rules); notifications and settings. The Android screen packages are documented in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

### Test accounts

The optional demo seed (`supabase/seed.sql`) provisions sections CSE-A and CSE-B, sample attendance, subjects, timetable, holidays and notifications. Accounts available for manual testing:

| Register number | Role |
| --- | --- |
| `ADMIN001` | admin |
| `23CS001` / `23CS002` | CR / LR — CSE-A |
| `23CS003` | CR — CSE-B |
| `23CS101` … `23CS108` | students — CSE-A |
| `23CS201` … `23CS204` | students — CSE-B |

Passwords are not reproduced in this README. The demo password is defined in `supabase/seed.sql`; admin-created and imported accounts receive random temporary passwords that must be changed at first sign-in.

## Tech stack

- **Web:** React 19 · Vite · TypeScript (strict) · React Router 7 · TanStack Query · Tailwind CSS v4 · Framer Motion · `vite-plugin-pwa` / Workbox · Supabase JS · ExcelJS · jsPDF · Papa Parse.
- **Android:** Kotlin · Jetpack Compose · Material 3 · Navigation Compose · OkHttp · kotlinx.serialization · Room · WorkManager · AndroidX Security Crypto · AndroidX Biometric.
- **Backend:** Supabase Postgres 17, Auth, Row-Level Security, Edge Functions on Deno (`notify-dispatch`, `passkeys`, `quick-login`, `device-signal`, `admin-import-students`, `admin-manage-reps`, `admin-reset-password`), `pg_cron` + `pg_net`, Web Push (`web-push`) and Resend email fallback.

## Running the web app

Requirements: Node 20+ (Node 22 recommended), npm.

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

| Command | Purpose |
| --- | --- |
| `npm run dev` | Start the Vite dev server |
| `npm run build` | Type-check (`tsc --noEmit`) and build to `dist/` |
| `npm run preview` | Serve the production build locally |
| `npm run lint` | ESLint (flat config) |
| `npm test` | Unit tests (Vitest) |
| `npm run test:db` | Apply migrations + seed in PGlite and run database checks |
| `npm run test:e2e` | Playwright read-only smoke + screenshots against the live site |
| `npm run icons` | Regenerate PWA icons and favicon |
| `npm run seed:admin -- --reg-no ADMIN001 --name "Your Name"` | Create the first admin on a hosted project |

The production web build is deployed to Cloudflare Pages at <https://student-attendance-ef3.pages.dev>. Build with the production env vars and deploy `dist/` (or connect the repo with build command `npm run build`, output `dist`). `public/_redirects` provides the SPA fallback.

## Running the Android app

Requirements: JDK 17+ (CI uses JDK 21) and an Android SDK with platform 36. The debug build bakes `SUPABASE_URL` / `SUPABASE_ANON_KEY` into `BuildConfig` in `android/app/build.gradle.kts`, so no extra local config is needed for a debug build.

```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug --console=plain --no-daemon
```

On macOS/Linux use `./gradlew testDebugUnitTest assembleDebug --console=plain --no-daemon`. The debug APK is written to `android/app/build/outputs/apk/debug/app-debug.apk` and can be installed on an emulator or device. Release builds require the signing environment variables described in [`docs/RELEASE.md`](docs/RELEASE.md).

```powershell
$env:ANDROID_KEYSTORE_PATH = (Resolve-Path "android\app\keystore\release.jks").Path
$env:ANDROID_KEYSTORE_PASSWORD = "<store password>"
$env:ANDROID_KEY_ALIAS = "<key alias>"
$env:ANDROID_KEY_PASSWORD = "<key password>"
cd android
.\gradlew.bat assembleRelease --console=plain
```

## Auto-sync design

Both clients converge within one 15-second sync interval while in the foreground, without waiting for a reload:

- **Web** (`src/lib/sync.ts`, `src/lib/queryClient.ts`): TanStack Query polls active queries every `15_000 ms` (`refetchIntervalInBackground: false`, paused while the tab is hidden). Queries also refresh immediately on window focus, tab visibility change, reconnect, route navigation/mount (`staleTime: 0` for live data), and after every successful write (mutation invalidation). The offline attendance queue is flushed every 15 seconds and on focus/visibility while online.
- **Android** (`ui/AppViewModel.kt`): while signed in, a foreground job bumps `dataVersion` every `SYNC_INTERVAL_MS = 15_000 ms` and refreshes the unread-alert count; screens keyed on `state.dataVersion` reload their queries stale-while-revalidate. `MainActivity.onResume()` calls `onAppResumed()`, which verifies the active session and bumps `dataVersion` immediately; successful writes and navigation also refresh via `bumpDataVersion()`. The Room offline queue is flushed from the foreground and by a WorkManager one-time job when connectivity returns.
- **Session guard**: both clients check the single-device session independently of data polling (every 4 seconds plus focus/visibility/resume) so a replaced device signs out promptly.
- **Push/background**: web pushes arrive through the service worker; Android polls alerts with WorkManager (15 minutes, connected network) and posts local notifications.

## In-app updates (Android)

The app checks a stable GitHub Releases manifest (`latest.json`) for a newer `versionCode`, without blocking or using any secrets. The update flow:

1. Compare `latest.json.versionCode` with `BuildConfig.VERSION_CODE`; show an **Update available** banner (dismissible per version) and the **Settings → App updates** card.
2. Download `app-release.apk` with progress to the app cache, verify its SHA-256 and that it is signed by the same certificate as the installed app.
3. Hand the verified APK to the system installer through a `FileProvider` URI (asking for "Install unknown apps" permission if needed) and let Android install it. This works on Xiaomi/MIUI, where direct `PackageInstaller` sessions are rejected.

Automatic checks run on resume (throttled to at most every 6 hours) and via a 12-hour WorkManager periodic job; **Check for updates** in Settings is immediate. Releases are published by pushing a bumped `versionCode` to `main`, which triggers the **Android release** GitHub Actions workflow (signed APK + `latest.json` on a GitHub Release). Full details: [`docs/UPDATES.md`](docs/UPDATES.md) and [`docs/RELEASE.md`](docs/RELEASE.md).

## Startup splash animation

- **Web:** an inline splash in `index.html` paints before React and offline in the PWA shell. The logo mark pops and pulses, the wordmark rises in, then the splash fades out once the first real screen (login, app shell or boot/error screen) has painted. It respects `prefers-reduced-motion` and has a safety timeout so React boot failures never leave it covering the app. While React boots, `BootSplash` shows the same logo and a spinner.
- **Android:** AndroidX `SplashScreen` holds the system splash window until `AppViewModel` finishes booting, then a Compose `StartupSplash` plays for at least `STARTUP_SPLASH_MIN_MS = 1100 ms`: the app mark springs in with a drawn check, sonar rings pulse, the wordmark and tagline rise, and three dots breathe underneath before the real screen appears.

## Testing and CI

| Check | Command | What runs |
| --- | --- | --- |
| Web lint | `npm run lint` | ESLint |
| Web unit tests | `npm test` | Vitest: 53 tests in 7 files (attendance formulas, QR/register-range helpers, student ID card helpers, session timer, session guard, sync) |
| Web build | `npm run build` | `tsc --noEmit` + Vite production build + service worker |
| Database checks | `npm run test:db` | PGlite applies 16 migrations + seed and runs 137 checks |
| E2E smoke | `npm run test:e2e` | Playwright against the live Pages URL using system Edge, 4 read-only role flows, writes screenshots to `docs/screenshots/web/` |
| Android | `cd android; .\gradlew.bat testDebugUnitTest assembleDebug --console=plain --no-daemon` | 51 JVM tests (attendance helpers, read cache, calendar helpers, holiday CSV, update models/signing, student ID card helpers) + debug APK |

GitHub Actions runs web + Android checks (`.github/workflows/ci.yml`, including the database suite), signed Android releases (`.github/workflows/android-release.yml`), automatic Cloudflare Pages deploys on web changes (`.github/workflows/web-deploy.yml`, enabled when `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` repository secrets are set), and the daily Supabase keep-alive (`.github/workflows/supabase-keep-alive.yml`). See [`docs/TESTING.md`](docs/TESTING.md) for Playwright's DNS-mapping quirk, `E2E_EXPECT_SYNC`, screenshot folders and the Android emulator-only testing policy.

## Project layout

```
src/                         React PWA
  components/                UI primitives, overlays, app shell (layout.tsx)
  context/                   AuthContext, ThemeProvider
  hooks/queries.ts           TanStack Query hooks + keys
  lib/                       attendance maths, dates, Supabase client/API, push, passkeys,
                             quick login, device signal, offline queue, sync policy, exports, import parsing
  pages/                     Login, ChangePassword, Notifications, Settings
    student/                 Home, Attendance, Timetable
    rep/                     Mark, Section, SectionTimetable, SectionNotices
    reports/                 Reports
    admin/                   Admin
  sw.ts                      Service worker (precache + push + notification click)
android/
  app/src/main/java/com/studentattendance/app/
    MainActivity.kt          Single activity: splash hand-off, edge-to-edge Compose, biometric prompt
    StudentAttendanceApp.kt  Application container, notification channels, periodic worker scheduling
    data/                    SupabaseService, AttendanceApi, models, SessionStore, Room OfflineQueue
    export/                  ReportExporter (XLSX/PDF/CSV generation + sharing)
    notifications/           WorkManager workers + local notifications
    ui/                      AppRoot, AppViewModel, AppUiState
      components/            Async, Buttons, Cards, Common, Dialogs, Inputs, Selects, StartupSplash, States
      screens/               LoginScreen, ChangePasswordScreen, NotificationsScreen,
                             SettingsScreen (+ SettingsSupport), and role packages:
        student/             StudentShared, StudentHomeScreen, StudentAttendanceScreen, StudentTimetableScreen
        mark/                MarkScreen, MarkModels, MarkDateChooser, MarkClassChooser, MarkEditor, MarkStateDialog
        section/             SectionScreen, SectionOverviewTab, SectionDisputeCard, SectionTimetableTab,
                             SectionTimetableDialogs, SectionNoticesTab
        admin/               AdminScreen, AdminStudentsTab, AdminImportTab, AdminRepsTab, AdminRulesTab
        reports/             ReportsScreen, ReportBody
      theme/                 Theme tokens + typography
    update/                  UpdateManager, UpdateModels, UpdateUi, UpdateCheckWorker
    util/                    Core attendance maths/helpers, StudentSheetParser
  app/src/test/              SubjectOrderTest, UpdateModelsTest
supabase/
  migrations/                15 SQL migrations (schema, RLS, formulas, RPCs, notifications, auth hook,
                             quick login, rep tools, single-device sessions, keep-alive)
  seed.sql                   Optional demo data
  functions/                 7 Edge Functions + _shared helpers
  config.toml                Supabase CLI config
scripts/
  test-db.mjs                PGlite migration + 129-check database suite
  create-admin.mjs           Create the first admin on a hosted project
  generate-icons.mjs         Generate PWA icons + favicon
  release/                   bump-version.mjs, read-version.mjs, generate-latest-json.mjs
e2e/web-smoke.spec.ts        Playwright read-only smoke across roles
docs/
  ARCHITECTURE.md            System diagram, Android package map, data flows
  TESTING.md                 Commands, E2E policy, release env vars, screenshots
  RELEASE.md                 Android signing + release workflow
  UPDATES.md                 In-app update implementation notes
  screenshots/web/           Web E2E screenshots
  screenshots/android/       Android emulator screenshots
  screenshots/android-phone-legacy/  Older Android phone screenshots (historical)
.github/workflows/           ci.yml, android-release.yml, supabase-keep-alive.yml
public/                      Static assets, icons, _redirects
```

## Backend setup (summary)

Database migrations live in `supabase/migrations/` and are applied in filename order (`supabase link` + `supabase db push`, or with `psql` / the SQL editor as the `postgres` role). Auth settings, Edge Function secrets, deploying functions with `--no-verify-jwt`, scheduling `configure_dispatch(...)` with pg_cron, and the first admin account are covered in the existing web setup guide in [`ARCHITECTURE.md`](ARCHITECTURE.md). Typical hosted setup:

```bash
supabase link --project-ref <project-ref>
supabase db push
supabase secrets set --project-ref <project-ref> \
  APP_URL="https://student-attendance-ef3.pages.dev" \
  APP_ORIGINS="https://student-attendance-ef3.pages.dev,http://localhost:5173" \
  PASSKEY_RP_ID="student-attendance-ef3.pages.dev" \
  DEVICE_HASH_SECRET="<64 hex chars>" \
  VAPID_PUBLIC_KEY="<public key>" \
  VAPID_PRIVATE_KEY="<private key>" \
  VAPID_SUBJECT="mailto:admin@student-attendance.local" \
  CRON_SECRET="<random string, 16+ chars>"
supabase functions deploy --project-ref <project-ref> --use-api --no-verify-jwt
```

Optional `RESEND_API_KEY` / `EMAIL_FROM` enable the email fallback. After configuring the project URL/secret, schedule notification dispatch as `service_role`:

```sql
select public.configure_dispatch(
  'https://<project-ref>.supabase.co/functions/v1/notify-dispatch',
  '<CRON_SECRET>'
);
```

To create the first admin without the seed:

```bash
npm run seed:admin -- --reg-no ADMIN001 --name "Dr. Meera Nair" --email admin@college.edu
```

## Documentation

- [`ARCHITECTURE.md`](ARCHITECTURE.md) - web architecture, data model, RPC surface, Edge Functions, notification pipeline.
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) - full system diagram (web + Android + Supabase), Android package map, marking/offline/sync/update/splash flows.
- [`docs/TESTING.md`](docs/TESTING.md) - web, database, E2E and Android verification, release build env vars, screenshots.
- [`docs/UPDATES.md`](docs/UPDATES.md) - in-app update implementation notes.
- [`docs/RELEASE.md`](docs/RELEASE.md) - Android signing, versioning and release workflow.
