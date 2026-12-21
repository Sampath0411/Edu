# Architecture (web + Android + Supabase)

This document describes the whole system across the React PWA, the native Android app and the shared Supabase backend, and maps the Android source packages after the screen/component split. The web data model, RPC list, Edge Function details and notification pipeline are covered in depth in the root [`ARCHITECTURE.md`](../ARCHITECTURE.md); update internals and release operations live in [`UPDATES.md`](UPDATES.md) and [`RELEASE.md`](RELEASE.md); verification lives in [`TESTING.md`](TESTING.md).

## System diagram

```
┌─────────────────────────────── Web PWA (React 19 + Vite) ───────────────────────────────┐
│  src/pages/* · components/ · context/ · hooks/queries.ts · lib/*                        │
│  TanStack Query (15 s foreground poll, focus/visibility/reconnect/mutation refresh)     │
│  Service worker (precache, push) · IndexedDB offline queue · passkeys · quick-login    │
│  reads: RLS selects ──┐          writes: rpc() / functions.invoke() ──┐                │
└───────────────────────┼────────────────────────────────────────────────┼────────────────┘
                        │                                                │
┌───────────────────────┼──────────── Android app (Kotlin + Compose) ─────┼────────────────┐
│  MainActivity · AppViewModel/AppUiState · ui/screens/* · ui/components/*                 │
│  SessionStore (EncryptedSharedPreferences) · Room OfflineQueue · WorkManager             │
│  OkHttp SupabaseService (Auth, PostgREST, Edge Functions) · UpdateManager                │
│  reads: RLS selects ──┤          writes: rpc() / functions.invoke() ──┤                  │
└───────────────────────┼────────────────────────────────────────────────┼────────────────┘
                        │                                                │
              ┌─────────▼──────────┐                         ┌───────────▼─────────┐
              │ PostgREST (RLS)    │                         │ Supabase Auth       │
              └─────────┬──────────┘                         └───────────┬─────────┘
                        │                                                │
┌───────────────────────▼────────────────────────────────────────────────▼────────────────┐
│ Supabase Postgres 17                                                                     │
│  public schema    tables + RLS + select grants (session_guard restrictive policy)        │
│  RPCs             save_attendance_batch, set_session_state, update_attendance_record,    │
│                   submit_dispute, resolve_dispute, get_my_attendance, rep_* timetable/   │
│                   notice RPCs, get_section_overview, get_section_report, admin_*,       │
│                   claim/check/release_active_session, keep_alive, ...                    │
│  private schema   formulas (can_skip / must_attend / risk_for), risk recompute,          │
│                   login_attempts, webauthn_challenges, quick_login_devices,              │
│                   active_sessions, integration_config                                    │
│  pg_cron          daily reminders + notification dispatch HTTP every minute              │
└───────────────────────────────────────┬──────────────────────────────────────────────────┘
                                        │
                  ┌─────────────────────▼────────────────────────────────┐
                  │ Edge Functions (Deno, verify_jwt = false)            │
                  │  notify-dispatch → Web Push → Resend email fallback  │
                  │  passkeys · quick-login · device-signal              │
                  │  admin-import-students · admin-manage-reps ·         │
                  │  admin-reset-password                                │
                  └──────────────────────────────────────────────────────┘

Update channel: Android app ──HTTPS GET──▶ GitHub Releases latest.json + app-release.apk
```

Both clients are stateless apart from local session storage, sync caches and offline queues; Postgres owns attendance maths, risk-band transitions, notification enqueueing, single-device session enforcement and scheduled dispatch.

## Android package map

Root package `com.studentattendance.app` (`android/app/src/main/java/com/studentattendance/app/`):

### App entry and container

| File | Purpose |
| --- | --- |
| `MainActivity.kt` | Single `FragmentActivity`: installs the AndroidX splash screen, keeps it until boot completes, hosts Compose (`AppRoot`), triggers `onAppResumed()` + update checks in `onResume`, and provides the `BiometricPrompt` helper/launcher for quick sign-in. |
| `StudentAttendanceApp.kt` | `Application` + `AppContainer`: builds `SessionStore`, `SupabaseService`, `AttendanceApi`, Room database and `OfflineQueue`; creates notification channels and schedules periodic alert work. |

### `data` — network, models, local persistence

| File | Purpose |
| --- | --- |
| `SupabaseService.kt` | OkHttp client for Supabase Auth (password/refresh/logout), PostgREST table queries/RPCs and Edge Function invocation; attaches bearer/anon headers and maps errors to `ApiException`. |
| `AttendanceApi.kt` | Typed wrappers around every table query, RPC and Edge Function used by the UI (profile, attendance, marking, section tools including CR/LR student add/move/remove, reports, admin, notifications, quick login). |
| `Models.kt` | Serializable data models shared across the app (profile, sections, reps, subjects, timetable slots, holidays, sessions, attendance rows, reports, notices, imports, notifications). |
| `SessionStore.kt` | Encrypted SharedPreferences storage for tokens, user identity, quick-sign-in device token, installation id, theme, student deadline and one-time notices, with a non-encrypted fallback if keystore init fails. |
| `OfflineQueue.kt` | Room database (`pending_marks`) + `OfflineQueue`: enqueues attendance batches saved offline and flushes them sequentially through `save_attendance_batch`. |

### `export` — report files

| File | Purpose |
| --- | --- |
| `ReportExporter.kt` | Turns report data into `.xlsx`/PDF/CSV files (lightweight XLSX writer, `PdfDocument`), writes to the app exports directory and shares via `FileProvider`. |

### `notifications` — background work and local alerts

| File | Purpose |
| --- | --- |
| `BackgroundWork.kt` | `NotificationPollWorker` (periodic 15-minute alert poll), `OfflineSyncWorker` (one-time connected-network queue flush), `BackgroundScheduler` (unique WorkManager scheduling) and notification channel/posting helpers. |

### `widgets` - home-screen widgets

| File | Responsibility |
| --- | --- |
| `WidgetData.kt` | `WidgetSnapshot` / `WidgetTimetableSlot` models, plain SharedPreferences cache (`WidgetDataStore`), `WidgetRefreshWorker` (fetches profile, attendance and timetable when needed and updates every placed widget), `WidgetScheduler` (30-minute connected periodic refresh plus on-demand refresh when widgets exist) and `WidgetUpdater`. |
| `AttendanceWidgetProvider.kt` | Overall attendance widget: shows percentage, attended/total, target and progress bar from the cached snapshot; taps open the app. |
| `TimetableWidgetProvider.kt` | Today's timetable widget: lists up to six classes for the current weekday; taps open the app. |

Widget layouts live in `res/layout/widget_attendance.xml` and `widget_timetable.xml`, metadata in `res/xml/widget_*_info.xml`, and both receivers are declared in `AndroidManifest.xml`. The cache is cleared on sign-out.

### `update` - in-app updater

| File | Purpose |
| --- | --- |
| `UpdateModels.kt` | Pure-JVM update models (`UpdateInfo`, `UpdateState`), tolerant `latest.json` parser and SHA-256/byte formatting helpers; unit tested. |
| `UpdateManager.kt` | Singleton update state machine: throttled background/manual checks, APK download with progress, SHA-256 + signer-certificate verification, `PackageInstaller` session and resume/install-failure handling. |
| `UpdateUi.kt` | Compose UI: `UpdateBannerHost` (banner + update dialog, mounted in `SignedInShell`) and `UpdateSettingsCard` (Settings → App updates). |
| `UpdateCheckWorker.kt` | `UpdateCheckWorker` coroutine worker + `UpdateScheduler` (12-hour unique periodic work with network constraint). |
| `UpdateInstallReceiver.kt` | Receives `PackageInstaller` session status broadcasts and reports completion/failure back to `UpdateManager`. |

### `util` — pure helpers

| File | Purpose |
| --- | --- |
| `Core.kt` | Pure attendance maths and formatting: thresholds, `canSkip`/`mustAttend`, percentage/risk-state helpers shared by screens and tests. |
| `StudentSheetParser.kt` | CSV/XLSX import sheet parsing: header aliases, row normalization, validation and preview row generation for admin import. |

### `ui` — root UI state and shell

| File | Purpose |
| --- | --- |
| `AppRoot.kt` | Root composable: cold-start splash gate, boot/error screens, auth routing (`LoginScreen`, forced `ChangePasswordScreen`), navigation shell with role-specific rounded-icon items in a floating curved pill bottom bar, session timer chip, offline notice, background offline-flush launcher and `UpdateBannerHost`. |
| `AppUiState.kt` | Immutable `AppUiState` snapshot (session, profile, settings, theme, toasts, sync `dataVersion`, login/quick-login state) + JWT `sessionIdFromToken` decoder. |
| `AppViewModel.kt` | `AndroidViewModel` owning app state and all actions: boot/session restore, password/quick login, forced password change, sign out, foreground 15 s sync tick, 4 s active-session guard, student 3-minute expiry, profile/settings/unread refresh, theme and toast/notice helpers. |
| `theme/Theme.kt` | `AppTheme` color tokens (light/dark), typography and Material theme wrapper. |

### `ui.components` — shared Compose primitives

| File | Purpose |
| --- | --- |
| `Common.kt` | Shared small pieces: `RiskState`, role labels, home route resolver, loading/boot screens, no-section notice, inline links and action chips. |
| `Async.kt` | `Async` / `AsyncHandle` helper for loading/error/retry state around screen data loads. |
| `Buttons.kt` | `AppButton`, `AppIconButton`, `CopyButton`, variants and sizes. |
| `Cards.kt` | `AppCard`, `SectionTitle`, `PageHeading`, `Badge`, `RiskPill`, `ProgressBar`, `Notice`, `LabelValue`. |
| `Inputs.kt` | Themed text/password inputs, `Field` and `SwitchRow`. |
| `Selects.kt` | Dropdown/segmented selection controls (`SegmentOption`, `SelectOption`, `AppSelect`). |
| `Dialogs.kt` | `ConfirmDialog`, `AlertDialogStyled`, `IsoDatePickerDialog` and ISO date validation. |
| `States.kt` | `EmptyState`, `ErrorState`, loading card skeletons and `Logo`. |
| `StartupSplash.kt` | Animated Compose cold-start splash (`STARTUP_SPLASH_MIN_MS`) with spring badge, drawn check, pulse rings, wordmark/tagline rise and breathing dots. |

### `ui.screens` — root screens

| File | Purpose |
| --- | --- |
| `LoginScreen.kt` | Register-number + password sign-in, register-paper backdrop, quick sign-in card with biometric unlock, theme toggle and login notices. |
| `ChangePasswordScreen.kt` | Forced first-login / voluntary password change form with strength validation. |
| `NotificationsScreen.kt` | Notification inbox, unread handling, type metadata and navigation to target routes. |
| `SettingsScreen.kt` | Settings hub: profile/appearance cards, quick sign-in management, notification preferences, permissions, password, app updates card, sign out/theme. (Path kept stable; referenced by release/update docs.) |
| `SettingsSupport.kt` | Helpers extracted from Settings: profile card, appearance card, notification permission helpers, password validation and section icon. |

### `ui.screens.student` — student tabs

| File | Purpose |
| --- | --- |
| `StudentShared.kt` | Shared student helpers: `LinkAction`, `PeriodBadge`, `MetaLine`, threshold helper and `orderedSubjects` (covered by `SubjectOrderTest`). |
| `StudentHomeScreen.kt` | Home dashboard: overall risk, today's timetable/sessions, subject summaries, quick links. |
| `StudentAttendanceScreen.kt` | Per-subject attendance detail with history rows and summary. |
| `StudentTimetableScreen.kt` | Weekly timetable grouped by day with subject details. |

### `ui.screens.mark` — CR/LR attendance marking

| File | Purpose |
| --- | --- |
| `MarkScreen.kt` | Mark tab container: date and class selection, roster/session loading, save orchestration, offline enqueue fallback and pending-count notice. |
| `MarkModels.kt` | Mark-screen models/helpers: custom form state, state-dialog info, status options, network-error detection and picker abstraction. |
| `MarkDateChooser.kt` | Date navigation/chooser strip for picking the attendance date. |
| `MarkClassChooser.kt` | Timetable slot / extra class / substitute session chooser. |
| `MarkEditor.kt` | Attendance editor: session details, per-student status controls, bulk actions and save button. |
| `MarkStateDialog.kt` | Cancel/holiday/reopen session dialog capturing the mandatory reason. |

### `ui.screens.section` — CR/LR section tools

| File | Purpose |
| --- | --- |
| `SectionScreen.kt` | Section container with tabs: Overview, Timetable and Notices. |
| `SectionOverviewTab.kt` | Section overview: student risk rows, session summary, thresholds formatting, CR/LR roster management (add student in `325506402001`–`325506402600`, move to another section, remove with confirmation) and management dialogs. |
| `SectionDisputeCard.kt` | Dispute review card with approve/reject actions. |
| `SectionTimetableTab.kt` | Timetable editor: subject list and weekly period list with add/edit/remove triggers. |
| `SectionTimetableDialogs.kt` | Subject/slot draft models and subject/slot edit dialogs. |
| `SectionNoticesTab.kt` | Notice composer, recent notices list and notice rows. |

### `ui.screens.admin` — admin tools

| File | Purpose |
| --- | --- |
| `AdminScreen.kt` | Admin container with tabs (Students, Import, Representatives, Rules) and section ordering helper. |
| `AdminStudentsTab.kt` | Student roster, add-one-student-at-a-time dialog with issued credentials, section assignment/move, password reset and date field helper. |
| `AdminImportTab.kt` | CSV/XLSX import sheet parsing preview, credential outcomes and file naming helper. |
| `AdminRepsTab.kt` | CR/LR seat creation, assignment and removal. |
| `AdminRulesTab.kt` | Thresholds, excused-count toggle and timezone rules. |

### `ui.screens.reports` — reports and exports

| File | Purpose |
| --- | --- |
| `ReportsScreen.kt` | Report filters (date presets/range), report loading and export actions. |
| `ReportBody.kt` | Report rendering: summary cards, percentage cells and the student × subject matrix. |

### Tests

| File | Purpose |
| --- | --- |
| `app/src/test/.../ui/SubjectOrderTest.kt` | Verifies `orderedSubjects` ordering logic (3 tests). |
| `app/src/test/.../update/UpdateModelsTest.kt` | Verifies `latest.json` parsing, version comparison, SHA-256/formatting (16 tests). |

### Web structure (summary)

`src/pages/{student,rep,reports,admin}` maps one-to-one to the Android role packages; `src/lib/{attendance,sync,offline,sessionGuard,sessionTimer,exports,importSheet,api}.ts` holds the shared maths, sync policy, IndexedDB queue, single-device helpers and export/import logic; `src/components/layout.tsx` drives navigation, session countdown and offline-queue flushing; `src/sw.ts` handles precache, push and notification clicks.

## Data flow: marking attendance

1. **Selection** - `MarkScreen` (Android) or `src/pages/rep/Mark.tsx` (web) picks a date and a class: a timetable slot, an extra/substitute class, or an existing session.
2. **Roster load** - reads section enrollments on that date, subjects, existing session and records through PostgREST queries (RLS scoped to the rep's section).
3. **Editing** - `MarkEditor` maintains per-student status (present / absent / OD / medical) with a bulk-present default; `MarkStateDialog` handles cancel/holiday/reopen reasons.
4. **Save** - calls the `save_attendance_batch` RPC with section, session payload, records and optional reason. The RPC re-checks CR/LR role, section ownership, enrollment and state, writes session + records + audit rows, then Postgres triggers `private.recompute_attendance_risk(student_id)`.
5. **Risk transitions** - the recompute compares the stored band with the new band; a downward crossing inserts exactly one notification (`attendance_warning` / `attendance_danger`) and enqueues delivery rows. Notifications are dispatched by pg_cron → `notify-dispatch` (Web Push, email fallback).
6. **Client refresh** - on success the client bumps its sync version (`vm.bumpDataVersion()` on Android, TanStack Query invalidation on web), so every open view reloads from the server.
7. **Network failure** - if the error looks like connectivity (`isNetworkError`), the Android app writes the batch into Room (`OfflineQueue.enqueue`), schedules `OfflineSyncWorker` and shows the pending count; the web app queues the payload in IndexedDB (`src/lib/offline.ts`). The UI reports saved-offline rather than losing the marks.

## Auth and single-device session

- **Sign-in** - password sign-in uses Supabase Auth (`/auth/v1/token?grant_type=password`) with `<regno>@students.student-attendance.local`; quick sign-in exchanges the stored device token + installation/visitor id through the `quick-login` Edge Function, whose returned session is force-claimed server-side.
- **Single active device** - the JWT `session_id` is compared with `private.active_sessions` by the restrictive `session_guard` RLS policy, `assert_active_actor()` and Edge Function `requireCaller()`. A new sign-in claims/replaces the row; the older device is rejected server-side.
- **Client guard** - Android polls `check_active_session()` every 4 seconds from `AppViewModel.startSessionJobs()`, and also checks on `onAppResumed()`; web does the same every 4 seconds plus focus/visibility. A replaced device clears local state and signs out with `scope: 'local'` so it cannot revoke the new device; a one-time notice explains the sign-out on the login screen.
- **Student limit** - student deadlines are persisted locally (`SessionStore` / `localStorage`) for 3 minutes from sign-in, survive reloads, and trigger automatic local sign-out with a notice when they expire. CR/LR and admin sessions do not expire on this timer.
- **Forced password change** - `must_change_password` gates the app to `ChangePasswordScreen`; changing password requires the current password and force-claims the fresh session.

## Offline queue

- **Android**: Room table `pending_marks` stores `sectionId`, serialized `SessionInput`, serialized `AttendanceRowInput` list, optional reason, timestamp and marker. Flush runs sequentially in creation order: each successful `save_attendance_batch` deletes its row; failures stay queued and report `FlushResult(synced, failed, lastError)`. Flushes happen when the app shell detects connectivity/foreground activity and through `OfflineSyncWorker` (network-constrained, exponential backoff, unique work).
- **Web**: `src/lib/offline.ts` stores equivalent payloads in IndexedDB; `AppShell` retries every 15 seconds and on focus/visibility while online, shows the pending count and toasts when batches sync. The service worker only handles app-shell precache and push — it never mutates attendance data.

## Sync

- **Web** - `src/lib/sync.ts` defines `SYNC_POLL_INTERVAL_MS = 15_000`, `refetchIntervalInBackground = false` and `staleTime = 0` for live queries (60 s for static roots). TanStack Query auto-refetches active queries on the interval and immediately on focus, visibility, reconnect and mount; mutations invalidate attendance-related query roots.
- **Android** - `AppViewModel` runs a foreground loop with `SYNC_INTERVAL_MS = 15_000`: every tick increments `dataVersion` (screens observe it in `produceState`/`LaunchedEffect` keys and reload stale-while-revalidate) and refreshes the unread count. `onAppResumed()` forces an immediate session check and `dataVersion` bump; navigation and writes bump `dataVersion` directly.
- **Result** - a change saved on one client (for example a CR marking attendance on Android) is visible on the web and other devices within one 15-second interval, or immediately when the app resumes/focuses or the user navigates.

## In-app update subsystem

- `UpdateManager` checks `https://github.com/Sampath0411/Edu/releases/latest/download/latest.json` over HTTPS, compares `versionCode` with `BuildConfig.VERSION_CODE` and exposes `UpdateState` (`Idle`, `Checking`, `Available`, `Downloading`, `Verifying`, `ReadyToInstall`, `NeedsPermission`, `Installing`, `UpToDate`, `Error`).
- Automatic checks: `onAppResumed` (install continuation + throttled check at most every 6 hours via `SharedPreferences("app_update_prefs")`) and `UpdateCheckWorker` (12-hour periodic work). Manual checks from Settings always run and surface errors.
- Download verifies SHA-256 from `latest.json`, reuses a cached valid APK, and checks the APK signing certificate matches the installed app before handing it to `PackageInstaller`; `UpdateInstallReceiver` reports the install result. Banners are dismissible per `versionCode`.
- UI hooks: `UpdateBannerHost()` in `AppRoot.SignedInShell` and `UpdateSettingsCard()` in `SettingsScreen`. Full state machine and security notes: [`UPDATES.md`](UPDATES.md); signing/release workflow: [`RELEASE.md`](RELEASE.md).

## Startup splash

- **Android (system + Compose)** - `MainActivity` calls `installSplashScreen()` and keeps the system splash window while `AppViewModel.state.booting` is true. `AppRoot` then holds the animated `StartupSplash` until both boot completes and `STARTUP_SPLASH_MIN_MS` (1100 ms) has elapsed. The Compose splash animates the badge pop/rotation with a spring, draws in the check, pulses sonar rings, rises the wordmark and tagline, and breathes three dots; it then swaps to the login screen or signed-in shell.
- **Web** - `index.html` contains inline CSS/HTML for the startup splash so it paints before React and works offline from the precached shell. The mark pops, pulses and the name rises; `main.tsx`/`App.tsx` hide it after the first real screen paints (or on a safety timeout), respecting `prefers-reduced-motion`. During React boot `BootSplash` shows the logo + spinner.
