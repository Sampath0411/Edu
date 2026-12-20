# In-app updates — implementation notes

Companion to [`RELEASE.md`](RELEASE.md). Everything here is in
`android/app/src/main/java/com/studentattendance/app/update/` (package
`com.studentattendance.app.update`), plus small add-only hooks in `MainActivity.kt`,
`ui/AppRoot.kt` and `ui/screens/SettingsScreen.kt`.

## Files

| File | Responsibility |
| --- | --- |
| `UpdateModels.kt` | `UpdateInfo`, `UpdateState` (sealed interface), `UpdateJson.parse` (tolerant `latest.json` parser), `UpdateFormat` (SHA-256, byte formatting). Pure JVM — no Android imports, unit tested. |
| `UpdateManager.kt` | Singleton `object`. `state: StateFlow<UpdateState>`, `dismissedVersion: StateFlow<Int>`, `checkInBackground`, `checkNow(context, force)`, `downloadUpdate`, `installReady`, `onAppResumed`, `onInstallFailed`, `dismissBanner`, `openInstallPermissionSettings`. OkHttp check/download, SHA-256, signer-cert check, PackageInstaller session, SharedPreferences throttle. |
| `UpdateCheckWorker.kt` | `UpdateCheckWorker` (`CoroutineWorker`) + `UpdateScheduler.schedule` (12 h unique periodic work, network constraint, `KEEP`). |
| `UpdateInstallReceiver.kt` | Manifest-declared `BroadcastReceiver` for PackageInstaller status: starts the confirmation activity on `STATUS_PENDING_USER_ACTION`, maps `STATUS_FAILURE*` to readable messages. |
| `UpdateUi.kt` | `UpdateBannerHost()` (banner + dialog; called from `SignedInShell` in `AppRoot.kt`), `UpdateSettingsCard()` (called from `SettingsScreen.kt`). Uses existing `ui/components` (`AppCard`, `AppButton`, `Badge`, `Notice`, `AlertDialogStyled`) and `ui/theme` tokens. |

## State machine

```
Idle
 └─ checkNow(force) / checkInBackground ──► Checking ──► UpToDate(info)        (no banner)
                                                     └─► Available(info)       (banner + dialog; dismissible per versionCode)
                                                     └─► Error(msg, manual=true) (Settings card only; auto-check errors stay silent)

Available(info)
 └─ downloadUpdate() ──► Downloading(info, progress)  (progress 0..1, or <0 if size unknown)
                          ├─ network/HTTP/size error ──► Error(msg, info)  ── Retry ──► downloadUpdate()
                          └─ done ──► Verifying(info)
                                        ├─ SHA-256 mismatch / missing checksum ──► Error(msg, info)
                                        ├─ signer mismatch ──► Error(msg, info)   (APK deleted)
                                        └─ OK ──► ReadyToInstall(info, apkPath)
                                                    ├─ canRequestPackageInstalls() == false ──► NeedsPermission(info)
                                                    │        └─ Allow installs → system settings → onAppResumed() → retries
                                                    └─ commit PackageInstaller session ──► Installing(info)
                                                              ├─ STATUS_PENDING_USER_ACTION → system confirmation activity
                                                              ├─ STATUS_FAILURE* → Error(msg, info)
                                                              └─ cancelled → onAppResumed() → ReadyToInstall / Available
```

`UpdateState.infoOrNull` gives the `UpdateInfo` for every update-bearing state;
`UpdateState.isBusy` is true while actively downloading/verifying/installing.
`checkNow`/`checkInBackground` never interrupt an update flow that is already in
progress (`Downloading`, `Verifying`, `ReadyToInstall`, `NeedsPermission`,
`Installing`).

## Security properties

- **HTTPS only** for both `latest.json` and the APK (GitHub release asset redirects);
  `apkUrl` values that are blank or not `https://` are rejected before any request.
- **Integrity**: the APK's SHA-256 must equal `latest.json.sha256` (normalized to
  lowercase, optional `sha256:` prefix stripped). Missing/invalid checksum rejects
  the file. Mismatch deletes the download.
- **Authenticity**: every signer certificate SHA-256 of the downloaded APK must be
  present in the installed app's signing certificate set (including the rotation
  history on API 28+). This is what makes the PackageInstaller install succeed and
  prevents installing a foreign APK from a tampered manifest/network cache.
- **No silent installs**: the system installer confirmation is always shown; the
  "Install unknown apps" permission is requested through system settings only when
  missing (`REQUEST_INSTALL_PACKAGES` in the manifest).
- **No secrets** in the app: the check is an unauthenticated GET of a public release
  asset with short timeouts (connect 8 s, read 12 s, call 20 s); the download client
  uses no overall call timeout and a 60 s read timeout.

## Storage & throttling

- APK cache: `context.cacheDir/updates/app-update-<versionCode>.apk` (`.part` while
  downloading; stale parts are deleted before a new download).
- Preferences: `app_update_prefs` — `last_check_ms` (auto-check throttle, 6 h;
  recorded on attempt so offline launches don't retry every resume) and
  `dismissed_version_code` (hides the banner for that release only).

## Hooks in existing files (add-only)

- `MainActivity.onCreate`: `UpdateScheduler.schedule(applicationContext)`.
- `MainActivity.onResume`: `UpdateManager.onAppResumed(applicationContext)` and
  `UpdateManager.checkInBackground(applicationContext)`.
- `ui/AppRoot.kt` → `SignedInShell`: `UpdateBannerHost()` between the offline notice
  and the `NavHost`.
- `ui/screens/SettingsScreen.kt`: "App updates" section + `UpdateSettingsCard()`
  above the Session section.

## Tests

`android/app/src/test/java/com/studentattendance/app/update/UpdateModelsTest.kt`
(JUnit 4, no Robolectric) covers `UpdateJson.parse` (full payload, unknown keys,
missing/null/wrong-typed fields, numeric strings, checksum normalization, BOM,
rejection of malformed payloads), version comparison, SHA-256 vectors and file
matching, SHA-256 validation, byte formatting and state helpers.

```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug --console=plain
```

Report: `android/app/build/reports/tests/testDebugUnitTest/index.html`.
