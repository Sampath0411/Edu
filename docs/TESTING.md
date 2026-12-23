# Testing

How each part of the project is verified: web lint/unit/database/E2E checks, Android unit tests and debug builds, release-build environment variables, coverage, screenshots and testing policies.

## Quick reference

| Area | Command (from repo root unless noted) | Notes |
| --- | --- | --- |
| Web lint | `npm run lint` | ESLint flat config |
| Web unit tests | `npm test` | Vitest; 47 tests in 5 files |
| Web build | `npm run build` | `tsc --noEmit` + `vite build` + PWA service worker |
| Database checks | `npm run test:db` | PGlite applies 16 migrations + seed, runs 137 checks |
| Web E2E smoke | `npm run test:e2e` | Playwright against the live Pages URL with system Edge |
| Android unit tests + debug build | `cd android; .\gradlew.bat testDebugUnitTest assembleDebug --console=plain --no-daemon` | 19 JVM tests + debug APK |
| Android release build | `cd android; .\gradlew.bat assembleRelease --console=plain` | Needs signing env vars (below) |

## Web

### Lint, unit tests, build

```bash
npm run lint
npm test
npm run build
```

- `npm test` runs Vitest: `src/lib/attendance.test.ts`, `src/lib/studentCodes.test.ts`, `src/lib/sessionTimer.test.ts`, `src/lib/sessionGuard.test.ts`, plus `src/lib/sync.test.ts` (47 tests total).
- `npm run build` type-checks with `tsc --noEmit`, then Vite builds `dist/` and generates the inject-manifest service worker.
- `npm run preview` serves the production build locally if you need a production bundle for manual checks.

### Database checks (`npm run test:db`)

```bash
npm run test:db
```

`scripts/test-db.mjs` boots an in-process Postgres (PGlite), applies all 17 SQL migrations from `supabase/migrations/`, and runs 144 assertions covering schema/constraints, RLS isolation per role, attendance formula boundaries, risk-crossing notifications, CR/LR self-attendance (enrollment, personal records, risk state and reports), disputes, CR/LR timetable/notice/student-management RPCs (including the `325506402001`-`325506402600` register range), reports, admin RPCs, dispatch helpers, single-device session claim/replace/release/RLS rejection, service-role session helpers and `keep_alive()`.

Expected tail: `All 144 database checks passed.`

> **Supabase access token:** accessing or linking a hosted Supabase project from this repo's tooling requires the Supabase access token environment variable (`SUPABASE_ACCESS_TOKEN`) to be set. Keep it out of committed files. The PGlite suite itself is self-contained and does not need network access when run locally; set `SUPABASE_ACCESS_TOKEN` in your environment (for example a local `.env` or shell profile) whenever your workflow links a hosted project or runs hosted database checks.

### End-to-end smoke (`npm run test:e2e`)

```bash
npm run test:e2e
```

`playwright.config.ts` and `e2e/web-smoke.spec.ts` define a **read-only** smoke suite (4 tests: login page, student pages, CR pages, admin pages) that signs in with demo accounts, visits every main route for each role, asserts there are no error screens/console errors and saves full-page screenshots to `docs/screenshots/web/`. It writes no attendance data; signing in claims the account's single-device session and releases it on sign-out.

Configuration details and quirks:

- **System Edge, no browser download:** `channel: 'msedge'`, headless, `workers: 1`, no retries; Playwright uses the already-installed Edge instead of downloading Chromium.
- **Live deployment URL:** `baseURL` defaults to `https://student-attendance-ef3.pages.dev` (override with `E2E_BASE_URL`).
- **Host DNS mapping quirk:** the host machine has flaky DNS for the Supabase project domain, so `launchOptions.args` passes `--host-resolver-rules=MAP laeiwkwntxxfeysgsppw.supabase.co 104.18.38.10` for the Edge run only. Remove/update that mapping if the Supabase project host or its Cloudflare IP changes, or when running on a network with reliable DNS.
- **`E2E_EXPECT_SYNC=1`:** opt-in assertion in the student test that a fresh `get_my_attendance` request is issued within 17.5 seconds while Home stays open (proves the 15 s foreground auto-sync poll). It is off by default so the smoke suite can run against the currently deployed build before a Cloudflare rebuild.
- **`E2E_IGNORE_EDGE_CORS=1`:** ignores Edge Function CORS/network console errors when testing against a local preview origin (Edge Functions only allow the deployed site origin).
- **Role credentials:** the suite defaults to the demo accounts seeded by `supabase/seed.sql` (student `23CS101`, CR `23CS003`, admin `ADMIN001`). If an environment has rotated or replaced those accounts, override them with `E2E_STUDENT_REG` / `E2E_STUDENT_PASSWORD`, `E2E_CR_REG` / `E2E_CR_PASSWORD`, and `E2E_ADMIN_REG` / `E2E_ADMIN_PASSWORD` without committing the real credentials. If the CR account is still on a temporary password (`/change-password`), the CR smoke test skips with an explanatory message instead of failing; point `E2E_CR_REG` / `E2E_CR_PASSWORD` at a ready CR account to run it.
- Screenshots are full-page PNGs written by the spec into `docs/screenshots/web/`.

## Android

### Unit tests and debug build

Run from the `android/` directory:

```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug --console=plain --no-daemon
```

Expected result: `BUILD SUCCESSFUL` with 19 unit tests passing:

- `SubjectOrderTest` - 3 tests for `orderedSubjects` (`com.studentattendance.app.ui.screens.student`).
- `UpdateModelsTest` - 16 tests for `latest.json` parsing, version comparison, SHA-256 and formatting helpers.

Debug output: `android/app/build/outputs/apk/debug/app-debug.apk`. Debug builds need no signing environment variables. CI runs the same Gradle command on Ubuntu with JDK 21 and Android SDK platform 36.

### Emulator-only testing policy

- Android UI verification is done on an **Android emulator** only. Automated checks stop at JVM unit tests and building APKs; no automated workflow interacts with a physical phone, installs APKs, or drives `adb`/an emulator.
- Manual device/emulator installs are for reviewers: use a debug build or an emulator for UI checks. Installing a release build over a debug-signed build fails (signature mismatch) — uninstall once or use an older release-signed build to test in-app updates (see `docs/RELEASE.md`).

### Release build environment variables

`android/app/build.gradle.kts` never falls back to the debug key for release builds. If release signing is missing, `assembleRelease` fails fast with a clear error.

For a local signed build (PowerShell):

```powershell
$env:ANDROID_KEYSTORE_PATH = (Resolve-Path "android\app\keystore\release.jks").Path
$env:ANDROID_KEYSTORE_PASSWORD = "<store password>"
$env:ANDROID_KEY_ALIAS = "<key alias>"
$env:ANDROID_KEY_PASSWORD = "<key password>"
cd android
.\gradlew.bat assembleRelease --console=plain
```

- `ANDROID_KEYSTORE_PATH` is optional when the keystore is at the default `android/app/keystore/release.jks` (relative paths resolve against `android/app/`).
- In GitHub Actions (`.github/workflows/android-release.yml`), the four repository secrets are `ANDROID_KEYSTORE_BASE64` (base64 of the `.jks`), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`; the workflow decodes the keystore to a temporary path and maps these to the Gradle env vars above.
- Never commit keystores or passwords; `android/app/keystore/`, `*.jks` and `*.keystore` are git-ignored.
- Version numbers live only in `android/app/build.gradle.kts` (`versionCode` / `versionName`); bump with `node scripts/release/bump-version.mjs <versionName> <versionCode>`. See `docs/RELEASE.md` for the full workflow, APK verification and troubleshooting.

## Coverage summary

| Layer | What is covered |
| --- | --- |
| Web unit (Vitest, 47) | Attendance formulas/thresholds/boundaries, summary helpers, 3-minute session timer formatting, session-id extraction from tokens, sync policy constants |
| Database (PGlite, 144) | All 17 migrations; role-by-role RLS, formula parity, risk crossing notifications, CR/LR self-attendance, disputes, CR/LR timetable + notices + student moves and register range, reports, admin RPCs, notification dispatch helpers, single-device session enforcement, `keep_alive()` |
| Web E2E (Playwright, 4) | Read-only live smoke across login, student, CR and admin routes; healthy headings/no error screens; optional 15 s sync check; screenshots |
| Android unit (JUnit, 19) | Subject ordering logic, update manifest parsing/version/SHA-256 helpers |
| Android build | `assembleDebug` compiles the full Compose app against SDK 36; `assembleRelease` verifies signing configuration |

Not covered by automated tests: pixel-level UI, biometric/install dialogs, real push delivery (requires VAPID/Resend secrets and a deployed cron) and hosted Supabase Auth flows beyond the read-only live smoke.

## Screenshots

| Folder | Contents |
| --- | --- |
| `docs/screenshots/web/` | 23 full-page web screenshots produced by `npm run test:e2e` (login light/dark, student/CR/admin routes, notifications, settings) |
| `docs/screenshots/android/` | 51 Android emulator screenshots (login, mark flows, section, reports, admin tabs, dark theme, splash, updates, floating pill navigation, CR student management and the student QR card) |
| `docs/screenshots/android-phone-legacy/` | 10 historical phone screenshots kept for reference (older UI) |

## CI and release automation

- `.github/workflows/ci.yml` (push to `main`, pull requests, manual dispatch): **Web** job runs `npm ci`, `npm run lint`, `npm test`, `npm run build`, `npm run test:db`; **Android** job sets up JDK 21 and runs `./gradlew testDebugUnitTest assembleDebug --console=plain --no-daemon`.
- `.github/workflows/android-release.yml`: builds the signed release APK, verifies it with `apksigner`, generates `latest.json`, and publishes a GitHub Release (`android-v<versionName>`). Details in `docs/RELEASE.md`.
- `.github/workflows/web-deploy.yml`: builds the site and deploys `dist/` to Cloudflare Pages (`student-attendance`) on web changes to `main`; requires `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` secrets and skips with a notice when they are absent.
- `.github/workflows/supabase-keep-alive.yml`: daily `keep_alive()` RPC call to prevent the free Supabase project from pausing.
- `npm run test:e2e` is not part of CI; it is run manually/local against the live deployment and relies on the host's installed Edge and the host-resolver mapping described above.
