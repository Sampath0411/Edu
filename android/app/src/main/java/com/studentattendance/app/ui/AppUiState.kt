package com.studentattendance.app.ui

import com.studentattendance.app.data.AppSettings
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.StoredQuickLogin
import com.studentattendance.app.data.SupabaseService
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64

data class AppUiState(
    val booting: Boolean = true,
    val signingIn: Boolean = false,
    val profile: Profile? = null,
    val settings: AppSettings = AppSettings(),
    val bootError: String? = null,
    val mustChangePassword: Boolean = false,
    val sessionDeadline: Long? = null,
    val sessionReplacedNotice: Boolean = false,
    val sessionExpiredNotice: Boolean = false,
    val quickLogin: StoredQuickLogin? = null,
    val theme: String = "system",
    val unreadCount: Int = 0,
    val dataVersion: Int = 0,
    val pendingNotificationLink: String? = null,
    val loginError: String? = null,
    val passwordChangeBusy: Boolean = false,
    val passwordChangeError: String? = null,
    val passwordSyncPending: Boolean = false,
    val cacheUsing: Boolean = false,
    val cacheSavedAt: Long? = null,
) {
    val signedIn: Boolean get() = profile != null
    val isStudent: Boolean get() = profile?.isStudent == true
}

/** Extract Supabase Auth session id from the access token JWT payload. */
fun sessionIdFromToken(token: String?): String? {
    if (token.isNullOrBlank()) return null
    val parts = token.split(".")
    if (parts.size < 2) return null
    return try {
        val bytes = Base64.getUrlDecoder().decode(parts[1])
        val obj = SupabaseService.sharedJson.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
        val value = obj["session_id"]?.jsonPrimitive?.content
        value?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        null
    }
}
