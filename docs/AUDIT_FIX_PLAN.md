# Audit Fix Plan

Status legend: [ ] pending, [x] done. Scope: web, Android, Supabase backend.

## Backend (migration + Edge Functions + tests)
- [x] Harden `claim_active_session`: bind p_session_id to JWT session id, require fresh auth (amr/iat) for force replacement.
- [x] Make `session_is_active` / `service_active_session_matches` deny-by-default; release deletes the active-session row so a missing row fails closed.
- [x] Enforce `must_change_password` in RLS (own profile read allowed).
- [x] Apply session/password guards to `admin_notices` and all public tables.
- [x] Restrict `rep_move_student` to moving students out of own section; restrict effective date.
- [x] Limit `can_view_profile` to active enrollments.
- [x] Reject push subscription ownership takeover.
- [x] Bound `save_attendance_batch` input sizes.
- [x] Serialize auth hook failures with advisory lock.
- [x] Rate limit unauthenticated auth Edge actions + uniform passkey login-options errors.
- [x] Add `[functions.quick-login] verify_jwt = false` to config.toml.
- [x] Extend `scripts/test-db.mjs` regression checks.

## Web — core (auth/offline/mark/login/exports/sw/headers)
- [x] Mark attendance: initialize only after records/sessions/roster/enrollments settle; include data signatures; confirm before overwriting held records.
- [x] Offline cold start: cache profile/settings, allow cached boot when offline, retry claim on reconnect/retry.
- [x] Offline queue: reset failed DB promise, scope flush by current user/section/role, rollback visibility of errors, dedupe queued session, recover queued baseline from stored queue, drop permanent errors, cap retries.
- [x] Sign-out/replaced session: revoke + clear quick login.
- [x] Password change: retry `complete_password_change` idempotently; local pending flag retried on boot.
- [x] CSV formula injection neutralization in web exports.
- [x] Safe URL parsing in service worker + notification links.
- [x] App error boundary; BootSplash matches splash selector.
- [x] Add `public/_headers` security headers.
- [x] Make e2e role credentials env-configurable; skip CR smoke when account is still on a forced password change.
- [x] Resolve npm audit findings via dependency overrides (exceljs/unzipper/uuid, workbox build glob).

## Web — pages (delegated)
- [x] Student Attendance: apply pagination, allow re-dispute after rejection, align maxLength.
- [x] Timetable: include holidays earlier in current week, surface holiday errors.
- [x] Reports: section error/retry, tomorrow validation, section error, 366-day inclusive bound.
- [x] Student Home: error states for failed queries; immediate quick-login enrollment check.
- [x] Rep Section: confirm move student; move DisputeCard to module scope; tab keyboard nav; SectionTitle ids.
- [x] Settings: notification preference error state, remove-device revoke, duplicate ids, tab/a11y.
- [x] Admin: Rules form dirty sync, notices aria ids.
- [x] Notifications: safe in-app link resolution + optimistic rollback.

## Android
- [x] Dispute Reject button assignment.
- [x] Admin import effect self-cancel, capped read, filename off main thread.
- [x] Sign-in / change-password / sign-out on viewModelScope, ignore CancellationException.
- [x] Boot error recovery (sign out action, distinguish auth/profile/network).
- [x] Refresh token: clear only on definitive 4xx; edgeRaw 401 retry.
- [x] Offline queue: mutex, user/session scoping, clear on sign out, worker session check, permanent error quarantine, active-session check in workers.
- [x] Sign-out clears/revokes quick login.
- [x] UpdateManager installer relaunch guard + manual check state.
- [x] Notification permission settings fallback.
- [x] Password keyboard type + IME padding.
- [x] CancellationException rethrow in loaders; match existing session by full identity.
- [x] Saveable UI state for critical drafts; non-cancellable sign-out cleanup.
- [x] Report exporter files-path, PDF width, CSV escaping.
- [x] Splash theme/window background; widget timezone; accessibility semantics; QR off main thread.
- [x] Fix lintDebug SuspiciousIndentation errors.

## Verification
- [x] `npm run test:db` (185 passing)
- [x] `npm run lint`, `npm test` (49 passing), `npm run build`
- [x] Android `testDebugUnitTest assembleDebug lintDebug` (23 tests, lint 0 errors)
- [x] Web production smoke (splash, offline cold start, headers, no console errors; 3 passed, CR smoke skipped because the production account is still on a forced password change — set `E2E_CR_REG` / `E2E_CR_PASSWORD` for a ready CR account)
