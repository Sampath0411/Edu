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
    // --- Encrypted storage with fail-closed secret handling ----------------
    // Long-lived tokens (auth session, quick sign-in) are only persisted when
    // AES-encrypted SharedPreferences are available. If the keystore/encrypted
    // prefs fail (e.g. corrupted keystore after backup restore), secrets live
    // in memory for the current process only and any legacy plaintext tokens
    // are scrubbed; non-sensitive UI flags keep working in plain prefs.
    private val encryptedPrefs: SharedPreferences? = try {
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
        null
    }
    private val fallbackPrefs: SharedPreferences =
        context.getSharedPreferences("student_attendance_fallback", Context.MODE_PRIVATE)
    private val prefs: SharedPreferences = encryptedPrefs ?: fallbackPrefs
    private val volatileSecrets = mutableMapOf<String, String>()

    init {
        if (encryptedPrefs == null) {
            // Never leave tokens that older builds may have persisted in plaintext.
            fallbackPrefs.edit()
                .remove("access_token")
                .remove("refresh_token")
                .remove("expires_at")
                .remove("user_id")
                .remove("user_email")
                .remove("quick_login")
                .apply()
        }
    }

    private val secretsPersist: Boolean get() = encryptedPrefs != null

    private fun readSecret(key: String): String? =
        if (secretsPersist) encryptedPrefs!!.getString(key, null) else volatileSecrets[key]

    private fun writeSecret(key: String, value: String?) {
        if (secretsPersist) {
            val editor = encryptedPrefs!!.edit()
            if (value == null) editor.remove(key) else editor.putString(key, value)
            editor.apply()
        } else if (value == null) {
            volatileSecrets.remove(key)
        } else {
            volatileSecrets[key] = value
        }
    }

    private fun readSecretLong(key: String, default: Long): Long =
        if (secretsPersist) encryptedPrefs!!.getLong(key, default)
        else volatileSecrets[key]?.toLongOrNull() ?: default

    private fun writeSecretLong(key: String, value: Long) {
        if (secretsPersist) {
            encryptedPrefs!!.edit().putLong(key, value).apply()
        } else {
            volatileSecrets[key] = value.toString()
        }
    }

    private val secretKeys = listOf("access_token", "refresh_token", "expires_at", "user_id", "user_email", "quick_login")

    private fun clearSecretKeys() {
        if (secretsPersist) {
            val editor = encryptedPrefs!!.edit()
            secretKeys.forEach { editor.remove(it) }
            editor.apply()
        } else {
            secretKeys.forEach { volatileSecrets.remove(it) }
        }
    }

    // --- Auth session ------------------------------------------------------
    var accessToken: String?
        get() = readSecret("access_token")
        set(value) = writeSecret("access_token", value)

    var refreshToken: String?
        get() = readSecret("refresh_token")
        set(value) = writeSecret("refresh_token", value)

    var expiresAt: Long
        get() = readSecretLong("expires_at", 0L)
        set(value) = writeSecretLong("expires_at", value)

    var userId: String?
        get() = readSecret("user_id")
        set(value) = writeSecret("user_id", value)

    var userEmail: String?
        get() = readSecret("user_email")
        set(value) = writeSecret("user_email", value)

    val hasStoredSession: Boolean get() = !accessToken.isNullOrBlank() && !refreshToken.isNullOrBlank()

    fun saveSession(auth: AuthResponse) {
        val expires = auth.expiresAt?.takeIf { it > 0 }
            ?: (System.currentTimeMillis() / 1000 + auth.expiresIn)
        if (secretsPersist) {
            encryptedPrefs!!.edit()
                .putString("access_token", auth.accessToken)
                .putString("refresh_token", auth.refreshToken)
                .putLong("expires_at", expires)
                .putString("user_id", auth.user?.id)
                .putString("user_email", auth.user?.email)
                .apply()
        } else {
            volatileSecrets["access_token"] = auth.accessToken
            volatileSecrets["refresh_token"] = auth.refreshToken
            volatileSecrets["expires_at"] = expires.toString()
            auth.user?.id?.let { volatileSecrets["user_id"] = it } ?: volatileSecrets.remove("user_id")
            auth.user?.email?.let { volatileSecrets["user_email"] = it } ?: volatileSecrets.remove("user_email")
        }
    }

    fun saveSession(auth: AuthSession, user: AuthUser? = null) {
        val expires = auth.expiresAt?.takeIf { it > 0 }
            ?: (System.currentTimeMillis() / 1000 + auth.expiresIn)
        if (secretsPersist) {
            val editor = encryptedPrefs!!.edit()
                .putString("access_token", auth.accessToken)
                .putString("refresh_token", auth.refreshToken)
                .putLong("expires_at", expires)
            if (user != null) {
                editor.putString("user_id", user.id).putString("user_email", user.email)
            }
            editor.apply()
        } else {
            volatileSecrets["access_token"] = auth.accessToken
            volatileSecrets["refresh_token"] = auth.refreshToken
            volatileSecrets["expires_at"] = expires.toString()
            if (user != null) {
                volatileSecrets["user_id"] = user.id
                volatileSecrets["user_email"] = user.email ?: ""
            }
        }
    }

    fun clearSession() {
        clearSecretKeys()
        // Session-scoped non-sensitive flags live with the current storage.
        prefs.edit()
            .remove("seen_notifications")
            .remove("notif_poll_initialized")
            .remove("notif_poll_user")
            .apply()
        if (!secretsPersist) {
            fallbackPrefs.edit()
                .remove("seen_notifications")
                .remove("notif_poll_initialized")
                .remove("notif_poll_user")
                .apply()
        }
    }

    // --- Quick sign-in ----------------------------------------------------
    fun readQuickLogin(): StoredQuickLogin? {
        val raw = readSecret("quick_login") ?: return null
        return try {
            val parsed = json.decodeFromString<StoredQuickLogin>(raw)
            if (parsed.token.isBlank() || parsed.regNo.isBlank()) {
                writeSecret("quick_login", null)
                return null
            }
            val expiry = parseIsoMillis(parsed.expiresAt)
            if (expiry != null && expiry <= System.currentTimeMillis()) {
                writeSecret("quick_login", null)
                return null
            }
            parsed
        } catch (_: Throwable) {
            writeSecret("quick_login", null)
            null
        }
    }

    fun writeQuickLogin(entry: StoredQuickLogin) {
        writeSecret("quick_login", json.encodeToString(entry))
    }

    fun clearQuickLogin() {
        writeSecret("quick_login", null)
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

    /** True when the password was changed but the profile flag could not be cleared yet. */
    var passwordSyncPending: Boolean
        get() = prefs.getBoolean("password_sync_pending", false)
        set(value) = prefs.edit().putBoolean("password_sync_pending", value).apply()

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

    /** Whether the system notification permission prompt has already been shown once. */
    var notificationPermissionAsked: Boolean
        get() = prefs.getBoolean("notif_permission_asked", false)
        set(value) = prefs.edit().putBoolean("notif_permission_asked", value).apply()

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
        editor.apply()
        if (!keepQuickLogin) clearQuickLogin()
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
