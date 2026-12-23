package com.studentattendance.app.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.studentattendance.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * In-app updater: checks the GitHub release's `latest.json`, downloads the signed
 * APK with progress, verifies SHA-256 + signing certificate and hands the file to
 * the system package installer through a FileProvider URI.
 *
 * All public entry points are safe to call from the main thread; network and disk
 * work runs on [Dispatchers.IO] and state is published through [state].
 */
object UpdateManager {
    const val LATEST_JSON_URL = "https://github.com/Sampath0411/Edu/releases/latest/download/latest.json"
    const val CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    private const val PREFS_NAME = "app_update_prefs"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_DISMISSED = "dismissed_version_code"
    private const val UPDATE_DIR = "updates"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checkMutex = Mutex()
    private val downloadMutex = Mutex()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _dismissedVersion = MutableStateFlow(0)
    val dismissedVersion: StateFlow<Int> = _dismissedVersion.asStateFlow()

    @Volatile private var boundContext: Context? = null

    private val apiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun app(context: Context): Context {
        val c = context.applicationContext ?: context
        if (boundContext == null) {
            boundContext = c
            _dismissedVersion.value = prefs(c).getInt(KEY_DISMISSED, 0)
        }
        return c
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // --- Checking -----------------------------------------------------------

    /** Lightweight, throttled check meant for app launch/resume and WorkManager. */
    fun checkInBackground(context: Context) {
        val c = app(context)
        if (!shouldAutoCheck(c)) return
        val current = _state.value
        if (current is UpdateState.Checking || current.inUpdateFlow()) return
        scope.launch {
            try {
                runCheck(c, manual = false)
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Checks for a newer release. With [force] = false the automatic 6-hour throttle
     * applies; with [force] = true (the Settings button) the check always runs and
     * failures surface as [UpdateState.Error]. Never throws.
     */
    suspend fun checkNow(context: Context, force: Boolean = false): UpdateState {
        val c = app(context)
        return try {
            runCheck(c, manual = force)
        } catch (_: Throwable) {
            if (force) {
                val failed = UpdateState.Error("Could not check for updates. Check your connection and try again.", info = null, manual = true)
                _state.value = failed
                failed
            } else {
                _state.value
            }
        }
    }

    private suspend fun runCheck(context: Context, manual: Boolean): UpdateState = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            val current = _state.value
            // Only an in-progress download/install blocks a check. A downloaded update
            // waiting to install or a missing permission can be re-checked manually,
            // which resets the stale ready/permission state.
            val inProgress = current is UpdateState.Downloading ||
                current is UpdateState.Verifying ||
                current is UpdateState.Installing
            if (inProgress) return@withLock current
            if (!manual && !shouldAutoCheck(context)) return@withLock current

            val previous = when (current) {
                is UpdateState.UpToDate, is UpdateState.Error,
                is UpdateState.ReadyToInstall, is UpdateState.NeedsPermission -> UpdateState.Idle
                else -> current
            }
            // Throttle automatic checks even when the device is offline.
            if (!manual) markChecked(context)
            if (manual) _state.value = UpdateState.Checking

            try {
                val request = Request.Builder()
                    .url(LATEST_JSON_URL)
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache")
                    .header("User-Agent", "StudentAttendance-Android/${BuildConfig.VERSION_NAME}")
                    .get()
                    .build()
                apiClient.newCall(request).execute().use { response ->
                    if (response.code == 404) {
                        return@withLock failCheck(manual, previous, "No app update has been published yet.")
                    }
                    if (!response.isSuccessful) {
                        return@withLock failCheck(manual, previous, "Could not check for updates right now (server said ${response.code}).")
                    }
                    val raw = response.body?.string().orEmpty()
                    val info = UpdateJson.parse(raw)
                        ?: return@withLock failCheck(manual, previous, "The update information could not be read. Please try again later.")
                    markChecked(context)
                    val next = if (info.isNewerThan(BuildConfig.VERSION_CODE)) {
                        UpdateState.Available(info)
                    } else {
                        UpdateState.UpToDate(info)
                    }
                    _state.value = next
                    next
                }
            } catch (_: Throwable) {
                failCheck(manual, previous, "Could not check for updates. Check your connection and try again.")
            }
        }
    }

    private fun failCheck(manual: Boolean, previous: UpdateState, message: String): UpdateState {
        val next = if (manual) UpdateState.Error(message, info = null, manual = true) else previous
        _state.value = next
        return next
    }

    private fun shouldAutoCheck(context: Context): Boolean {
        val last = prefs(context).getLong(KEY_LAST_CHECK, 0L)
        return last <= 0L || System.currentTimeMillis() - last >= CHECK_INTERVAL_MS
    }

    private fun markChecked(context: Context) {
        prefs(context).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    // --- Banner dismissal ---------------------------------------------------

    /** Hides the "Update available" banner for [versionCode] until a newer release appears. */
    fun dismissBanner(context: Context, versionCode: Int) {
        val c = app(context)
        prefs(c).edit().putInt(KEY_DISMISSED, versionCode).apply()
        _dismissedVersion.value = versionCode
    }

    // --- Download + verify --------------------------------------------------

    /** Starts (or retries) downloading the update described by the current state. */
    fun downloadUpdate(context: Context) {
        val c = app(context)
        val info = _state.value.infoOrNull ?: return
        if (!info.isNewerThan(BuildConfig.VERSION_CODE)) return
        val current = _state.value
        if (current is UpdateState.Downloading || current is UpdateState.Verifying || current is UpdateState.Installing) return
        if (current is UpdateState.ReadyToInstall || current is UpdateState.NeedsPermission) return
        scope.launch {
            downloadMutex.withLock {
                try {
                    runDownload(c, info)
                } catch (e: Throwable) {
                    _state.value = UpdateState.Error(
                        e.message?.takeIf { it.isNotBlank() } ?: "The update could not be downloaded. Please try again.",
                        info,
                    )
                }
            }
        }
    }

    private suspend fun runDownload(context: Context, info: UpdateInfo) {
        val dir = File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }
        val apkFile = File(dir, apkFileName(info.versionCode))
        val partFile = File(dir, "${apkFileName(info.versionCode)}.part")

        // A previously verified APK can be reused without downloading it again.
        if (apkFile.isFile && apkFile.length() > 0L && UpdateFormat.matchesSha256(apkFile, info.sha256)) {
            _state.value = UpdateState.Verifying(info)
            verifyAndInstall(context, info, apkFile)
            return
        }
        apkFile.delete()

        _state.value = UpdateState.Downloading(info, 0f)

        val url = info.apkUrl.trim()
        if (url.isEmpty() || !url.startsWith("https://", ignoreCase = true)) {
            _state.value = UpdateState.Error("This update is missing its download link. Please try again later.", info)
            return
        }
        if (info.sizeBytes > 0L) {
            val usable = try {
                dir.usableSpace
            } catch (_: Throwable) {
                Long.MAX_VALUE
            }
            if (usable in 1 until info.sizeBytes + 8L * 1024L * 1024L) {
                _state.value = UpdateState.Error("Not enough free storage to download the update. Free some space and try again.", info)
                return
            }
        }

        partFile.delete()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "StudentAttendance-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        try {
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val message = if (response.code == 404) {
                        "The update file is not available right now. Please try again later."
                    } else {
                        "Download failed (server said ${response.code}). Please try again."
                    }
                    _state.value = UpdateState.Error(message, info)
                    return
                }
                val body = response.body
                if (body == null) {
                    _state.value = UpdateState.Error("The update file was empty. Please try again later.", info)
                    return
                }
                val total = body.contentLength().takeIf { it > 0L } ?: info.sizeBytes
                var downloaded = 0L
                var lastReportedAt = 0L
                var lastProgress = -1f
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportedAt >= 120L || (total > 0L && downloaded >= total)) {
                                lastReportedAt = now
                                val progress = if (total > 0L) {
                                    (downloaded.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
                                } else {
                                    -1f
                                }
                                if (progress < 0f || lastProgress < 0f || progress - lastProgress >= 0.004f || progress >= 1f) {
                                    lastProgress = progress
                                    _state.value = UpdateState.Downloading(info, progress)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (total > 0L && downloaded != total) {
                    partFile.delete()
                    _state.value = UpdateState.Error("The download was interrupted. Please try again.", info)
                    return
                }
                if (info.sizeBytes > 0L && downloaded != info.sizeBytes) {
                    partFile.delete()
                    _state.value = UpdateState.Error("The downloaded update is incomplete. Please try again.", info)
                    return
                }
            }
        } catch (_: Throwable) {
            partFile.delete()
            if (_state.value is UpdateState.Downloading) {
                _state.value = UpdateState.Error("Download failed. Check your connection and try again.", info)
            }
            return
        }

        _state.value = UpdateState.Verifying(info)
        val expected = UpdateFormat.normalizeSha256(info.sha256)
        if (!UpdateFormat.isValidSha256(expected)) {
            partFile.delete()
            _state.value = UpdateState.Error("This update could not be verified because its checksum is missing. Please try again later.", info)
            return
        }
        val actual = try {
            UpdateFormat.sha256Hex(partFile)
        } catch (_: Throwable) {
            ""
        }
        if (actual != expected) {
            partFile.delete()
            _state.value = UpdateState.Error("The downloaded update failed its integrity check and was discarded. Please try again.", info)
            return
        }
        if (apkFile.exists()) apkFile.delete()
        if (!partFile.renameTo(apkFile)) {
            val copied = try {
                partFile.copyTo(apkFile, overwrite = true)
                true
            } catch (_: Throwable) {
                false
            }
            partFile.delete()
            if (!copied) {
                _state.value = UpdateState.Error("Could not save the downloaded update. Free some storage and try again.", info)
                return
            }
        }
        verifyAndInstall(context, info, apkFile)
    }

    /** Verifies the APK was signed by the same key as the installed app, then installs it. */
    private fun verifyAndInstall(context: Context, info: UpdateInfo, apkFile: File) {
        _state.value = UpdateState.Verifying(info)
        val installed = installedSignerDigests(context)
        val downloaded = archiveSignerDigests(context, apkFile.absolutePath)
        if (installed.isEmpty() || downloaded.isEmpty()) {
            _state.value = UpdateState.Error("Could not verify who signed this update, so it was not installed. Please try again later.", info)
            return
        }
        // Every signer of the new APK must be trusted by the installed app.
        val trusted = downloaded.all { it in installed }
        if (!trusted) {
            apkFile.delete()
            _state.value = UpdateState.Error(
                "This update is signed with a different key than the installed app, so Android would reject it. " +
                    "Uninstall the old app once, then install the new version from the releases page.",
                info,
            )
            return
        }
        _state.value = UpdateState.ReadyToInstall(info, apkFile.absolutePath)
        continueInstall(context, info, apkFile)
    }

    private fun continueInstall(context: Context, info: UpdateInfo, apkFile: File) {
        if (!apkFile.isFile) {
            _state.value = UpdateState.Available(info)
            return
        }
        if (!canRequestPackageInstalls(context)) {
            _state.value = UpdateState.NeedsPermission(info)
            return
        }
        try {
            launchSystemInstaller(context, apkFile)
            _state.value = UpdateState.Installing(info)
        } catch (_: Throwable) {
            _state.value = UpdateState.Error(
                "Could not open the Android installer. Please try again.",
                info,
            )
        }
    }

    /**
     * Hands the verified APK to the system package installer through a FileProvider URI.
     *
     * PackageInstaller sessions are rejected on Xiaomi/MIUI ("Install Reject", permission
     * denied) because MIUI only allows its own system installer packages to commit an
     * install. Launching the system installer activity with a readable content URI goes
     * through the allow-listed installer package on every OEM.
     */
    private fun launchSystemInstaller(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        var lastError: Throwable? = null
        for (intent in installerIntents(context, uri)) {
            try {
                context.startActivity(intent)
                return
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("No Android installer is available.")
    }

    @Suppress("DEPRECATION")
    private fun installerIntents(context: Context, uri: Uri): List<Intent> {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        fun base(action: String) = Intent(action).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(flags)
            clipData = ClipData.newRawUri("update", uri)
        }
        val isMiui = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
            Build.BRAND.equals("Xiaomi", ignoreCase = true) ||
            Build.BRAND.equals("Redmi", ignoreCase = true) ||
            Build.BRAND.equals("POCO", ignoreCase = true)
        val packages = if (isMiui) {
            listOf("com.miui.packageinstaller", "com.google.android.packageinstaller", "com.android.packageinstaller")
        } else {
            listOf("com.google.android.packageinstaller", "com.android.packageinstaller", "com.miui.packageinstaller")
        }
        val intents = ArrayList<Intent>(packages.size * 2 + 2)
        for (pkg in packages) intents.add(base(Intent.ACTION_VIEW).setPackage(pkg))
        intents.add(base(Intent.ACTION_VIEW))
        for (pkg in packages) {
            intents.add(
                base(Intent.ACTION_INSTALL_PACKAGE)
                    .setPackage(pkg)
                    .putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, context.packageName),
            )
        }
        intents.add(
            base(Intent.ACTION_INSTALL_PACKAGE)
                .putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, context.packageName),
        )
        return intents
    }

    // --- Install hand-off ---------------------------------------------------

    /**
     * Advances the install step: opens the system installer for a ready APK, or
     * opens the "Install unknown apps" permission screen when it is still missing.
     */
    fun installReady(context: Context) {
        val c = app(context)
        when (val current = _state.value) {
            is UpdateState.ReadyToInstall -> {
                scope.launch {
                    downloadMutex.withLock {
                        try {
                            continueInstall(c, current.info, File(current.apkPath))
                        } catch (_: Throwable) {
                            _state.value = UpdateState.Error("Could not start the installer. Please try again.", current.info)
                        }
                    }
                }
            }
            is UpdateState.NeedsPermission -> {
                if (!canRequestPackageInstalls(c)) {
                    openInstallPermissionSettings(c)
                } else {
                    val apk = apkFile(c, current.info.versionCode)
                    scope.launch {
                        downloadMutex.withLock {
                            if (apk.isFile) {
                                verifyAndInstall(c, current.info, apk)
                            } else {
                                _state.value = UpdateState.Available(current.info)
                            }
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    /** Call from Activity.onResume so returning from the installer or settings continues the flow. */
    fun onAppResumed(context: Context) {
        val c = app(context)
        when (val current = _state.value) {
            is UpdateState.NeedsPermission -> {
                if (canRequestPackageInstalls(c)) {
                    val apk = apkFile(c, current.info.versionCode)
                    if (apk.isFile) {
                        scope.launch {
                            downloadMutex.withLock {
                                if (_state.value is UpdateState.NeedsPermission) {
                                    try {
                                        verifyAndInstall(c, current.info, apk)
                                    } catch (_: Throwable) {
                                        _state.value = UpdateState.Error("Could not start the installer. Please try again.", current.info)
                                    }
                                }
                            }
                        }
                    } else {
                        _state.value = UpdateState.Available(current.info)
                    }
                }
            }
            is UpdateState.Installing -> {
                // The process is still alive, so the install did not complete (cancelled or failed quietly).
                // Return to ReadyToInstall but do not auto-relaunch the installer: the user backed
                // out of it, so we only relaunch when they explicitly tap Install again.
                val apk = apkFile(c, current.info.versionCode)
                _state.value = if (apk.isFile) {
                    UpdateState.ReadyToInstall(current.info, apk.absolutePath)
                } else {
                    UpdateState.Available(current.info)
                }
            }
            is UpdateState.ReadyToInstall -> {
                // Never auto-relaunch the installer on resume after the user backed out of it.
                // If the APK vanished, fall back to Available; otherwise leave the ready state
                // so the Install button stays available for an explicit tap.
                if (!File(current.apkPath).isFile) {
                    _state.value = UpdateState.Available(current.info)
                }
            }
            else -> Unit
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean = try {
        context.packageManager.canRequestPackageInstalls()
    } catch (_: Throwable) {
        false
    }

    /** Opens the system screen where the student allows "Install unknown apps" for this app. */
    fun openInstallPermissionSettings(context: Context) {
        val c = app(context)
        val packageUri = Uri.parse("package:${c.packageName}")
        val candidates = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
        )
        for (intent in candidates) {
            try {
                c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Throwable) {
            }
        }
    }

    // --- Signing certificate checks ----------------------------------------

    private fun installedSignerDigests(context: Context): Set<String> {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val modern = signerDigests(info, includeHistory = true)
                if (modern.isNotEmpty()) return modern
            }
            @Suppress("DEPRECATION")
            val legacy = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            legacySignerDigests(legacy)
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun archiveSignerDigests(context: Context, apkPath: String): Set<String> {
        // Read the signing certificate straight from the APK's signing block. This works
        // even when PackageManager cannot access the app-private cache path (seen on
        // some Android 10 devices).
        val fromBlock = ApkSigningCertificates.certificateDigests(File(apkPath))
        if (fromBlock.isNotEmpty()) return fromBlock

        val direct = archiveSignerDigestsAt(context, apkPath)
        if (direct.isNotEmpty()) return direct

        // Last resort: copy to the app's external cache, which system_server can read.
        val source = File(apkPath)
        if (!source.isFile) return emptySet()
        var copy: File? = null
        return try {
            val dir = (context.externalCacheDir ?: context.cacheDir).apply { mkdirs() }
            val target = File(dir, "verify-${source.name}")
            copy = target
            source.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            archiveSignerDigestsAt(context, target.absolutePath)
        } catch (_: Throwable) {
            emptySet()
        } finally {
            try {
                copy?.delete()
            } catch (_: Throwable) {
            }
        }
    }

    private fun archiveSignerDigestsAt(context: Context, apkPath: String): Set<String> {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val modernInfo = pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
                if (modernInfo != null) {
                    val modern = signerDigests(modernInfo, includeHistory = false)
                    if (modern.isNotEmpty()) return modern
                }
            }
            @Suppress("DEPRECATION")
            val legacyInfo = pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
            if (legacyInfo != null) legacySignerDigests(legacyInfo) else emptySet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun signerDigests(info: PackageInfo, includeHistory: Boolean): Set<String> {
        val digests = LinkedHashSet<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo
            if (signing != null) {
                val signers: Array<Signature> = when {
                    signing.hasMultipleSigners() -> signing.apkContentsSigners
                    includeHistory -> signing.signingCertificateHistory
                    else -> signing.apkContentsSigners
                } ?: emptyArray()
                for (signature in signers) {
                    digests.add(UpdateFormat.sha256Hex(signature.toByteArray()))
                }
            }
        }
        return digests
    }

    private fun legacySignerDigests(info: PackageInfo): Set<String> {
        val digests = LinkedHashSet<String>()
        @Suppress("DEPRECATION")
        val legacy: Array<Signature> = info.signatures ?: emptyArray()
        for (signature in legacy) {
            digests.add(UpdateFormat.sha256Hex(signature.toByteArray()))
        }
        return digests
    }

    // --- Helpers ------------------------------------------------------------

    private fun apkFileName(versionCode: Int): String = "app-update-$versionCode.apk"

    private fun apkFile(context: Context, versionCode: Int): File =
        File(File(context.cacheDir, UPDATE_DIR), apkFileName(versionCode))

    private fun UpdateState.inUpdateFlow(): Boolean =
        this is UpdateState.Downloading || this is UpdateState.Verifying || this is UpdateState.ReadyToInstall ||
            this is UpdateState.NeedsPermission || this is UpdateState.Installing
}
