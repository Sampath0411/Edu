package com.studentattendance.app.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Metadata published alongside every Android release as `latest.json`:
 *
 * ```json
 * {
 *   "versionCode": 2,
 *   "versionName": "1.1.0",
 *   "apkUrl": "https://github.com/Sampath0411/Edu/releases/download/android-v1.1.0/app-release.apk",
 *   "sha256": "<hex>",
 *   "sizeBytes": 12345678,
 *   "notes": "text",
 *   "publishedAt": "2026-12-20T10:00:00.000Z"
 * }
 * ```
 */
data class UpdateInfo(
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L,
    val notes: String = "",
    val publishedAt: String = "",
) {
    /** True when this release is newer than the installed app. */
    fun isNewerThan(currentVersionCode: Int): Boolean = versionCode > currentVersionCode

    val hasValidChecksum: Boolean get() = UpdateFormat.isValidSha256(sha256)
}

/** Observable state of the in-app updater. */
sealed interface UpdateState {
    /** Nothing checked yet in this process. */
    data object Idle : UpdateState

    /** A (manual) check is in flight. */
    data object Checking : UpdateState

    /** A newer release is available. */
    data class Available(val info: UpdateInfo) : UpdateState

    /** Streaming the APK to the cache directory. [progress] is 0..1, or < 0 when the size is unknown. */
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState

    /** Checking the SHA-256 and the signing certificate of the downloaded APK. */
    data class Verifying(val info: UpdateInfo) : UpdateState

    /** The APK is downloaded and verified, waiting for the user to start the installer. */
    data class ReadyToInstall(val info: UpdateInfo, val apkPath: String) : UpdateState

    /** Android needs the user to allow "Install unknown apps" for this app. */
    data class NeedsPermission(val info: UpdateInfo) : UpdateState

    /** The PackageInstaller session was committed; the system installer is taking over. */
    data class Installing(val info: UpdateInfo) : UpdateState

    /** The installed app is already the newest published version. */
    data class UpToDate(val info: UpdateInfo? = null) : UpdateState

    /** Something went wrong. [manual] is true for errors from a user-triggered check. */
    data class Error(val message: String, val info: UpdateInfo? = null, val manual: Boolean = false) : UpdateState

    val infoOrNull: UpdateInfo?
        get() = when (this) {
            is Available -> info
            is Downloading -> info
            is Verifying -> info
            is ReadyToInstall -> info
            is NeedsPermission -> info
            is Installing -> info
            is UpToDate -> info
            is Error -> info
            Idle, Checking -> null
        }

    /** True while an update flow is actively downloading, verifying or installing. */
    val isBusy: Boolean
        get() = this is Downloading || this is Verifying || this is Installing
}

/** Tolerant JSON parsing for `latest.json`. Pure JVM so it can be unit tested. */
object UpdateJson {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        coerceInputValues = true
    }

    /**
     * Parses `latest.json`. Unknown keys and missing optional fields are tolerated
     * (they fall back to safe defaults). Returns null only when the payload is not a
     * JSON object or does not carry a positive integer `versionCode`.
     */
    fun parse(raw: String?): UpdateInfo? {
        if (raw.isNullOrBlank()) return null
        val text = raw.trim().removePrefix("\uFEFF")
        val element = try {
            json.parseToJsonElement(text)
        } catch (_: Throwable) {
            return null
        }
        val obj = element as? JsonObject ?: return null
        val versionCode = obj.int("versionCode") ?: return null
        if (versionCode <= 0) return null
        return UpdateInfo(
            versionCode = versionCode,
            versionName = obj.string("versionName"),
            apkUrl = obj.string("apkUrl"),
            sha256 = UpdateFormat.normalizeSha256(obj.string("sha256")),
            sizeBytes = obj.long("sizeBytes") ?: 0L,
            notes = obj.string("notes"),
            publishedAt = obj.string("publishedAt"),
        )
    }

    private fun JsonObject.primitive(key: String): JsonPrimitive? {
        val value = this[key] as? JsonPrimitive ?: return null
        return if (value is JsonNull) null else value
    }

    private fun JsonObject.string(key: String): String {
        val value = primitive(key) ?: return ""
        if (!value.isString) return ""
        return (value.contentOrNull ?: "").trim()
    }

    private fun JsonObject.int(key: String): Int? {
        val value = primitive(key) ?: return null
        value.intOrNull?.let { return it }
        val content = value.contentOrNull?.trim() ?: return null
        return content.toIntOrNull() ?: content.toDoubleOrNull()?.toInt()
    }

    private fun JsonObject.long(key: String): Long? {
        val value = primitive(key) ?: return null
        value.longOrNull?.let { return it }
        val content = value.contentOrNull?.trim() ?: return null
        return content.toLongOrNull() ?: content.toDoubleOrNull()?.toLong()
    }
}

/** Pure helpers shared by the updater and its unit tests. */
object UpdateFormat {
    private const val HEX = "0123456789abcdef"

    fun normalizeSha256(raw: String): String {
        val trimmed = raw.trim().lowercase(Locale.US)
        return when {
            trimmed.startsWith("sha256:") -> trimmed.removePrefix("sha256:").trim()
            trimmed.startsWith("sha256=") -> trimmed.removePrefix("sha256=").trim()
            else -> trimmed
        }
    }

    fun isValidSha256(value: String): Boolean =
        value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

    fun sha256Hex(bytes: ByteArray): String =
        hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) digest.update(buffer, 0, read)
        }
        return hex(digest.digest())
    }

    fun sha256Hex(file: File): String = file.inputStream().use { sha256Hex(it) }

    /** True when [file] exists and its SHA-256 matches [expectedSha256]. */
    fun matchesSha256(file: File, expectedSha256: String): Boolean {
        val expected = normalizeSha256(expectedSha256)
        if (!isValidSha256(expected) || !file.isFile) return false
        return try {
            sha256Hex(file) == expected
        } catch (_: Throwable) {
            false
        }
    }

    private fun hex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(out)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = -1
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit++
        }
        return String.format(Locale.US, "%.1f %s", value, units[unit])
    }
}
