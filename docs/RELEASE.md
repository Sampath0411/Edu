# Android release & in-app updates

How a push to `main` becomes a signed APK that installed apps discover and install
themselves, and how to set it up once.

```
bump versionCode/versionName  ──►  push to main  ──►  GitHub Actions "Android release"
                                                         │  assembleRelease (signed)
                                                         │  verifies apksigner + writes latest.json
                                                         ▼
                                   GitHub Release "android-v<versionName>" (marked latest)
                                     ├── app-release.apk
                                     └── latest.json
                                              │
                    installed app (older) ────┘  GET /releases/latest/download/latest.json
                      versionCode newer? → "Update available" banner
                      → download APK with progress → verify SHA-256 + signing cert
                      → system installer ("Install unknown apps" permission) → Android installs it
```

| Piece | Location |
| --- | --- |
| Version (single source of truth) | `android/app/build.gradle.kts` → `versionCode`, `versionName` |
| Release signing config | `android/app/build.gradle.kts` (`signingConfigs.release`, env-driven) |
| Release workflow | `.github/workflows/android-release.yml` |
| CI (web + Android debug) | `.github/workflows/ci.yml` |
| Web deploy (Cloudflare Pages) | `.github/workflows/web-deploy.yml` |
| Helper scripts | `scripts/release/bump-version.mjs`, `read-version.mjs`, `generate-latest-json.mjs` |
| In-app updater | `android/app/src/main/java/com/studentattendance/app/update/` |
| Update UI | `update/UpdateUi.kt` → `UpdateBannerHost()` (called from `ui/AppRoot.kt`), `UpdateSettingsCard()` (called from `ui/screens/SettingsScreen.kt`) |
| Manifest additions | `REQUEST_INSTALL_PACKAGES`, existing `FileProvider` (path `cache/updates/`) |
| Tests | `android/app/src/test/java/com/studentattendance/app/update/UpdateModelsTest.kt` |

Manifest URL hard-coded in the app (`UpdateManager.LATEST_JSON_URL`):
`https://github.com/Sampath0411/Edu/releases/latest/download/latest.json`

---

## 1. One-time setup: signing keystore + GitHub secrets

The release APK must always be signed with the **same key**. Android refuses to
install an update over an app signed with a different key.

### 1.1 Generate the keystore (once, keep it forever)

```powershell
# from the repo root; the keystore directory is git-ignored
New-Item -ItemType Directory -Force android\app\keystore | Out-Null
keytool -genkeypair -v `
  -keystore android\app\keystore\release.jks `
  -alias student-attendance `
  -keyalg RSA -keysize 2048 -validity 10000 `
  -dname "CN=Student Attendance, O=Student Attendance, C=IN"
```

`keytool` prompts for the keystore password (and uses it for the key). Use a long
random password and store both the `.jks` file and the passwords in a password
manager. **Back up `release.jks` and never commit it** (`android/app/keystore/`,
`*.jks`, `*.keystore` are in `.gitignore`).

> If the keystore is lost, existing installs cannot be updated in place. Students
> would have to uninstall the old app once and install the new release manually.

In CI the keystore is stored **base64-encoded** in a secret. PowerShell:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("android\app\keystore\release.jks")) |
  Set-Content -NoNewline keystore.b64
# copy the single-line contents of keystore.b64 into the ANDROID_KEYSTORE_BASE64 secret,
# then delete keystore.b64
```

(macOS/Linux: `base64 -w0 android/app/keystore/release.jks`.)

### 1.2 Add the four repository secrets

GitHub → repo `Sampath0411/Edu` → **Settings → Secrets and variables → Actions →
New repository secret** (or via API `PUT /repos/Sampath0411/Edu/actions/secrets/<NAME>`
with a sealed secret):

| Secret name | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | base64 of `release.jks` (single line) |
| `ANDROID_KEYSTORE_PASSWORD` | keystore (store) password |
| `ANDROID_KEY_ALIAS` | key alias, e.g. `student-attendance` |
| `ANDROID_KEY_PASSWORD` | key password (usually the same as the store password) |

These exact names are read by `.github/workflows/android-release.yml` and mapped to
the Gradle env vars `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. `GITHUB_TOKEN` (automatic) is used to
create the release (`permissions: contents: write`).

If a secret is missing the workflow stops with a clear `::error::` message. If the
key password/alias is wrong, `./gradlew assembleRelease` fails at the signing step.

---

## 2. Versioning: the single source of truth

`versionCode` and `versionName` live only in `android/app/build.gradle.kts`
(`android { defaultConfig { ... } }`). The Android release workflow reads them with
`scripts/release/read-version.mjs`; the app reads them at runtime through
`BuildConfig.VERSION_CODE` / `BuildConfig.VERSION_NAME`.

**Rule: every release must increase `versionCode`.** Android only installs an update
when the new APK's `versionCode` is greater than the installed one. `versionName` is
the human-readable label ("1.1.0") shown in the banner, dialog and Settings, and is
part of the release tag (`android-v1.1.0`).

Bump both with the helper:

```powershell
node scripts/release/bump-version.mjs 1.1.0 2
# Bumped 1.0.0 (1) -> 1.1.0 (2) in android/app/build.gradle.kts
```

The helper validates the version name/number, refuses to reuse or lower the current
`versionCode` (unless `--force`), and edits only those two lines. `node
scripts/release/read-version.mjs` prints the current values (`--json` for JSON,
`--github-output` for CI).

Current baseline: `versionName = "1.0.0"`, `versionCode = 1`.

---

## 3. How a new release happens

1. Make your Android changes and bump the version:
   ```powershell
   node scripts/release/bump-version.mjs 1.1.0 2
   ```
2. Optional: write release notes in `RELEASE_NOTES.md` (repo root) or
   `android/RELEASE_NOTES.md`. If neither exists the workflow builds notes from the
   commits touching `android/` since the previous `android-v*` tag, and falls back to
   "Bug fixes and improvements."
3. Commit and push to `main`:
   ```powershell
   git add android/app/build.gradle.kts
   git commit -m "Android v1.1.0"
   git push origin main
   ```
   The push triggers **Android release** because `android/**`, `scripts/release/**` or
   `.github/workflows/android-release.yml` changed. You can also run it manually:
   **Actions → Android release → Run workflow** (`workflow_dispatch`).
4. The workflow (`.github/workflows/android-release.yml`):
   - reads `versionName` / `versionCode` from `android/app/build.gradle.kts`;
   - **skips quietly** (green run, `::notice::`) if tag/release `android-v<versionName>`
     already exists **or** the latest published `latest.json` has a `versionCode` ≥
     this build's — this is the "you forgot to bump" guard and makes re-runs
     idempotent;
   - decodes `ANDROID_KEYSTORE_BASE64` to `android/app/keystore/release.jks`;
   - runs `./gradlew assembleRelease` with the signing env vars → signed
     `android/app/build/outputs/apk/release/app-release.apk`;
   - verifies the APK exists and is **not** signed with the Android debug key
     (`apksigner verify --print-certs`);
   - computes SHA-256 + size and writes `latest.json`
     (`scripts/release/generate-latest-json.mjs`);
   - creates the GitHub Release with `gh release create`:
     - tag `android-v<versionName>` at the pushed commit,
     - title `Student Attendance v<versionName>`,
     - assets `app-release.apk` and `latest.json`,
     - release notes as the body, marked **latest** (`--latest`, not a prerelease).

### `latest.json` shape

```json
{
  "versionCode": 2,
  "versionName": "1.1.0",
  "apkUrl": "https://github.com/Sampath0411/Edu/releases/download/android-v1.1.0/app-release.apk",
  "sha256": "<64 lowercase hex chars>",
  "sizeBytes": 12345678,
  "notes": "Bug fixes and improvements.",
  "publishedAt": "2026-12-20T10:00:00.000Z"
}
```

The app parses this tolerantly: unknown keys are ignored, missing/null text fields
become `""`, missing size becomes `0`, numeric strings are coerced, and anything
without a positive integer `versionCode` is rejected. `apkUrl` is only followed when
it starts with `https://`.

---

## 4. How the in-app update works

Everything lives in `com.studentattendance.app.update` (see `docs/UPDATES.md` for the
class-by-class map).

1. **When it checks**
   - `MainActivity.onResume()` → `UpdateManager.onAppResumed()` then
     `UpdateManager.checkInBackground()`: a throttled check, at most once every **6
     hours** (timestamp stored in `SharedPreferences("app_update_prefs")`). Errors
     from automatic checks are silent.
   - `UpdateCheckWorker` (WorkManager unique periodic work, **12 h**, network
     required, `ExistingPeriodicWorkPolicy.KEEP`) scheduled from
     `MainActivity.onCreate()`.
   - Settings → **App updates → Check for updates** →
     `UpdateManager.checkNow(context, force = true)`: bypasses the throttle, shows
     `Checking…`, then "You're on the latest version." or "Update available — vX"
     (or the error message if offline/not published yet).
2. **Comparison** — `UpdateState.Available(info)` only when
   `info.versionCode > BuildConfig.VERSION_CODE`. `versionName` is display-only.
3. **Banner & dialog** — `UpdateBannerHost()` in `AppRoot.kt` (inside
   `SignedInShell`, right under the top bar and offline notice; it does not cover the
   login or other screens). When `Available`, a dismissible card appears:
   **"Update available — v1.1.0"** with **Update** and a close (×) button. Dismissing
   hides it for that `versionCode` only. **Update** opens the dialog and immediately
   starts the download; the dialog shows version, size, notes, progress bar, and
   context-specific actions (`Download & install`, `Hide`, `Install`, `Allow
   installs`, `Retry`, `Close`). The banner also reflects `Downloading`,
   `Verifying`, `ReadyToInstall`, `NeedsPermission`, `Installing` and `Error`
   states.
4. **Download** — `UpdateManager.downloadUpdate()` streams
   `apkUrl` (OkHttp, redirects followed, no auth) to
   `context.cacheDir/updates/app-update-<versionCode>.apk.part`, publishing progress
   in `UpdateState.Downloading(info, progress)`. On completion it checks the expected
   size, then computes the file's SHA-256 and compares it to `info.sha256`; on a
   mismatch the file is deleted and an error is shown (`Error`). A previously
   downloaded APK whose SHA-256 still matches is reused without re-downloading.
5. **Signature check** — before installing, the downloaded APK's signer certificate
   SHA-256 (`PackageManager.getPackageArchiveInfo` with `GET_SIGNING_CERTIFICATES`
   on API 28+, `GET_SIGNATURES` on API 26–27) must match the installed app's signing
   certificate (`getPackageInfo`). A mismatch deletes the APK and shows a clear
   message telling the student to uninstall the old app once.
6. **Install** - the verified APK is shared with the system installer through the app's
   `FileProvider` (`cache/updates/` -> `content://<applicationId>.fileprovider/updates/...`)
   with `FLAG_GRANT_READ_URI_PERMISSION`. The updater targets the OEM package installer
   (`com.miui.packageinstaller` first on Xiaomi, then `com.google.android.packageinstaller`
   and `com.android.packageinstaller`, with implicit `ACTION_VIEW` and
   `ACTION_INSTALL_PACKAGE` fallbacks). On Xiaomi/MIUI this is required because direct
   `PackageInstaller` sessions from third-party UIDs are rejected with "Permission
   Denied"; routing through the system installer package works on every OEM.
7. **"Install unknown apps" permission** — `REQUEST_INSTALL_PACKAGES` is declared in
   the manifest. If `packageManager.canRequestPackageInstalls()` is false the state
   becomes `NeedsPermission`; **Allow installs** opens
   `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` for this package. When the student
   returns to the app, `onAppResumed()` notices the permission is granted and
   continues the install automatically. (First update only; Android remembers it.)
8. **Cancel/back out** — if the student cancels the system installer and returns,
   `onAppResumed()` moves `Installing` back to `ReadyToInstall`/`Available` so they
   can retry from the banner.

---

## 5. Verifying a release

```powershell
# 1. latest.json is live at the stable URL
curl.exe -L https://github.com/Sampath0411/Edu/releases/latest/download/latest.json

# 2. Published APK matches the manifest
curl.exe -L -o app-release.apk https://github.com/Sampath0411/Edu/releases/download/android-v1.1.0/app-release.apk
Get-FileHash app-release.apk -Algorithm SHA256   # compare with "sha256" / "sizeBytes" in latest.json

# 3. It is signed with your release key (not the debug key)
& "$env:ANDROID_HOME\build-tools\36.0.0\apksigner.bat" verify --print-certs app-release.apk
```

On a device with an older version installed (signed with the same release key):

- Open the app → within a few seconds the **"Update available — vX"** banner appears
  at the top of the signed-in shell (first check on resume is never throttled on a
  fresh install).
- Or go to **Settings → App updates** → it shows `Student Attendance v<old>`,
  `Build <oldCode>`, and **Check for updates**.
- Tap **Update** → watch progress → **Install** (or **Allow installs** the first
  time) → confirm in the Android installer → app restarts on the new version
  (`Settings → App updates` shows the new version, banner disappears).

---

## 6. Local signed release build

Set the same env vars the workflow uses (PowerShell):

```powershell
$env:ANDROID_KEYSTORE_PATH = (Resolve-Path "android\app\keystore\release.jks").Path
$env:ANDROID_KEYSTORE_PASSWORD = "…"
$env:ANDROID_KEY_ALIAS = "student-attendance"
$env:ANDROID_KEY_PASSWORD = "…"
cd android
.\gradlew.bat assembleRelease --console=plain
```

- Signed output: `android/app/build/outputs/apk/release/app-release.apk`.
- `ANDROID_KEYSTORE_PATH` is optional when the keystore is at the default location
  `android/app/keystore/release.jks` (relative paths resolve against `android/app/`).
- Without a keystore/passwords, `assembleRelease` fails fast with:
  `Release signing is not configured. Provide ANDROID_KEYSTORE_PATH (or place the keystore at android/app/keystore/release.jks) plus …`
  Debug builds (`assembleDebug`, `testDebugUnitTest`) do not need any signing env
  vars and keep working; the release build never falls back to the debug key.
- Generate `latest.json` locally for inspection:
  ```powershell
  node scripts/release/generate-latest-json.mjs `
    --version-name 1.1.0 --version-code 2 `
    --apk android/app/build/outputs/apk/release/app-release.apk `
    --notes "Bug fixes and improvements." --output latest.json
  ```

---

## 7. Troubleshooting

| Symptom | Cause / fix |
| --- | --- |
| In-app error: *"This update is signed with a different key than the installed app…"* | The installed build was signed with another key (typically the debug key from `assembleDebug`, or an older keystore). Android cannot replace it in place. Uninstall the app **once** and install the release APK from the GitHub Releases page; later updates work in-app. |
| Banner never appears, Settings says *"You're on the latest version."* | The published `latest.json` `versionCode` is ≤ the installed `BuildConfig.VERSION_CODE`. Bump with `bump-version.mjs` and push. Check with `curl -L …/latest.json`. |
| Pushed an Android change but no new release appeared | The workflow skips publishing when `versionCode` was not bumped (idempotent guard). Look for the `::notice::Skipping release…` line in the Actions log; bump `versionCode` and push again. |
| Automatic check shows nothing on a flaky network | Automatic checks are silent and throttled to once per 6 h. Use **Settings → App updates → Check for updates** for immediate feedback and an error message. |
| Stuck at *"Allow installs"* / installer doesn't open | Enable **Settings → Apps → Student Attendance → Install unknown apps → Allow from this source** (the **Allow installs** button opens this screen), then return to the app. Some OEM skins label it "Install unknown apps". |
| *"Could not check for updates"* / *"Download failed"* on campus Wi-Fi or behind a proxy/VPN | GitHub (`github.com`, `objects.githubusercontent.com`) may be blocked or slow on that network. Retry on another network (mobile data/hotspot), disable blocking VPNs, or update manually from the Releases page. The app never crashes on network errors and keeps the last state usable. |
| Workflow fails at *Decode release keystore* | `ANDROID_KEYSTORE_BASE64` is missing/empty/not valid base64. Re-encode with `[Convert]::ToBase64String([IO.File]::ReadAllBytes(...))` as a single line. |
| Workflow fails at `assembleRelease` with keystore/password errors | `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` or `ANDROID_KEY_PASSWORD` does not match the keystore. Re-check the four secrets. |
| Workflow fails at *Verify the release APK…* (`CN=Android Debug` or missing APK) | The keystore was not used (missing env/secret) — check the secrets and the Gradle log. |
| `gh release create` fails with 403/404 | The workflow needs `permissions: contents: write` (already set) and Actions must be allowed to create releases in the repo settings. |
| App shows "Update available" but tapping Update on an emulator with a debug build errors at install | Expected: debug-signed install ≠ release-signed APK. To test the full flow, first install an **older release-signed** build (built locally with the release keystore, lower `versionCode`), then publish the newer release and update from the app. |
| Release notes are always *"Bug fixes and improvements."* | No `RELEASE_NOTES.md` / `android/RELEASE_NOTES.md` and no commits touching `android/` since the previous `android-v*` tag. Add a notes file before pushing. |
