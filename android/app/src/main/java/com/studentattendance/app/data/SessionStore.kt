package com.studentattendance.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Encrypted on-device storage for the Supabase session, quick sign-in device
 * token, installation id and small UI flags (theme, timer deadline, notices).
 */
class SessionStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "student_attendance_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (_: Throwable) {
        context.getSharedPreferences("student_attendance_fallback", Context.MODE_PRIVATE)
    }

    // --- Auth session ------------------------------------------------------
    var accessToken: String?
        get() = prefs.getString("access_token", null)
        set(value) = prefs.edit().putString("access_token", value).apply()

    var refreshToken: String?
        get() = prefs.getString("refresh_token", null)
        set(value) = prefs.edit().putString("refresh_token", value).apply()

    var expiresAt: Long
        get() = prefs.getLong("expires_at", 0L)
        set(value) = prefs.edit().putLong("expires_at", value).apply()

    var userId: String?
        get() = prefs.getString("user_id", null)
        set(value) = prefs.edit().putString("user_id", value).apply()

    var userEmail: String?
        get() = prefs.getString("user_email", null)
        set(value) = prefs.edit().putString("user_email", value).apply()

    val hasStoredSession: Boolean get() = !accessToken.isNullOrBlank() && !refreshToken.isNullOrBlank()

    fun saveSession(auth: AuthResponse) {
        val expires = auth.expiresAt?.takeIf { it > 0 }
            ?: (System.currentTimeMillis() / 1000 + auth.expiresIn)
        prefs.edit()
            .putString("access_token", auth.accessToken)
            .putString("refresh_token", auth.refreshToken)
            .putLong("expires_at", expires)
            .putString("user_id", auth.user?.id)
            .putString("user_email", auth.user?.email)
            .apply()
    }

    fun saveSession(auth: AuthSession, user: AuthUser? = null) {
        val expires = auth.expiresAt?.takeIf { it > 0 }
            ?: (System.currentTimeMillis() / 1000 + auth.expiresIn)
        val editor = prefs.edit()
            .putString("access_token", auth.accessToken)
            .putString("refresh_token", auth.refreshToken)
            .putLong("expires_at", expires)
        if (user != null) {
            editor.putString("user_id", user.id).putString("user_email", user.email)
        }
        editor.apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove("access_token")
            .remove("refresh_token")
            .remove("expires_at")
            .remove("user_id")
            .remove("user_email")
            .remove("seen_notifications")
            .remove("notif_poll_initialized")
            .remove("notif_poll_user")
            .apply()
    }

    // --- Quick sign-in ----------------------------------------------------
    fun readQuickLogin(): StoredQuickLogin? {
        val raw = prefs.getString("quick_login", null) ?: return null
        return try {
            val parsed = json.decodeFromString<StoredQuickLogin>(raw)
            if (parsed.token.isBlank() || parsed.regNo.isBlank()) {
                prefs.edit().remove("quick_login").apply()
                return null
            }
            val expiry = parseIsoMillis(parsed.expiresAt)
            if (expiry != null && expiry <= System.currentTimeMillis()) {
                prefs.edit().remove("quick_login").apply()
                return null
            }
            parsed
        } catch (_: Throwable) {
            prefs.edit().remove("quick_login").apply()
            null
        }
    }

    fun writeQuickLogin(entry: StoredQuickLogin) {
        prefs.edit().putString("quick_login", json.encodeToString(entry)).apply()
    }

    fun clearQuickLogin() {
        prefs.edit().remove("quick_login").apply()
    }

    /** Stable random installation id for the quick-login Edge Function. */
    fun visitorId(): String {
        val existing = prefs.getString("visitor_id", null)
        if (!existing.isNullOrBlank()) return existing
        val fresh = "android-" + UUID.randomUUID().toString()
        prefs.edit().putString("visitor_id", fresh).apply()
        return fresh
    }

    // --- Student session timer --------------------------------------------
    fun readDeadline(userId: String): Long? {
        val raw = prefs.getString("deadline:$userId", null) ?: return null
        return raw.toLongOrNull()?.takeIf { it > 0 }
    }

    fun writeDeadline(userId: String, deadline: Long) {
        prefs.edit().putString("deadline:$userId", deadline.toString()).apply()
    }

    fun clearDeadline(userId: String) {
        prefs.edit().remove("deadline:$userId").apply()
    }

    fun clearAllDeadlines() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("deadline:") }.forEach { editor.remove(it) }
        editor.apply()
    }

    var sessionExpiredFlag: Boolean
        get() = prefs.getBoolean("session_expired", false)
        set(value) = prefs.edit().putBoolean("session_expired", value).apply()

    var sessionReplacedFlag: Boolean
        get() = prefs.getBoolean("session_replaced", false)
        set(value) = prefs.edit().putBoolean("session_replaced", value).apply()

    fun consumeSessionExpired(): Boolean {
        val v = sessionExpiredFlag
        if (v) sessionExpiredFlag = false
        return v
    }

    fun consumeSessionReplaced(): Boolean {
        val v = sessionReplacedFlag
        if (v) sessionReplacedFlag = false
        return v
    }

    // --- Appearance --------------------------------------------------------
    var themePreference: String
        get() = prefs.getString("theme", "system") ?: "system"
        set(value) = prefs.edit().putString("theme", value).apply()

    // --- Notifications polling --------------------------------------------
    var seenNotificationIds: Set<String>
        get() = prefs.getStringSet("seen_notifications", emptySet())?.toSet() ?: emptySet()
        set(value) {
            // Keep the persisted list bounded – newest ids are added by caller.
            prefs.edit().putStringSet("seen_notifications", value.toList().takeLast(200).toSet()).apply()
        }

    var notificationPollInitialized: Boolean
        get() = prefs.getBoolean("notif_poll_initialized", false)
        set(value) = prefs.edit().putBoolean("notif_poll_initialized", value).apply()

    var notificationPollUserId: String?
        get() = prefs.getString("notif_poll_user", null)
        set(value) = prefs.edit().putString("notif_poll_user", value).apply()

    var lastUnreadCount: Int
        get() = prefs.getInt("last_unread_count", 0)
        set(value) = prefs.edit().putInt("last_unread_count", value).apply()

    fun clearUserScoped(keepQuickLogin: Boolean = true) {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("deadline:") }.forEach { editor.remove(it) }
        editor.remove("session_expired").remove("session_replaced")
        if (!keepQuickLogin) editor.remove("quick_login")
        editor.apply()
    }

    companion object {
        private fun parseIsoMillis(value: String?): Long? {
            if (value.isNullOrBlank()) return null
            return try {
                java.time.Instant.parse(value).toEpochMilli()
            } catch (_: Throwable) {
                try {
                    java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli()
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }
}
