package com.studentattendance.app.data

import com.studentattendance.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(
    override val message: String,
    val code: String? = null,
    val status: Int = 0,
) : Exception(message)

/**
 * Direct Supabase client: Auth, PostgREST (tables + RPCs) and Edge Functions
 * over OkHttp. Mirrors the same endpoints and payloads as the web client.
 */
class SupabaseService(
    private val store: SessionStore,
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = false
        isLenient = true
        coerceInputValues = true
    },
) {
    private val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY.trim()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val refreshMutex = Mutex()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    // --- Low-level HTTP ----------------------------------------------------

    private fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String? = null,
        query: List<Pair<String, String>> = emptyList(),
    ): Pair<Int, String> {
        val parsed = url.toHttpUrl()
        val builder = parsed.newBuilder()
        query.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        val reqBuilder = Request.Builder().url(builder.build())
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        when (method) {
            "GET" -> reqBuilder.get()
            "POST" -> reqBuilder.post((body ?: "{}").toRequestBody(jsonMedia))
            "PATCH" -> reqBuilder.patch((body ?: "{}").toRequestBody(jsonMedia))
            "PUT" -> reqBuilder.put((body ?: "{}").toRequestBody(jsonMedia))
            "DELETE" -> reqBuilder.delete()
            else -> reqBuilder.method(method, body?.toRequestBody(jsonMedia))
        }
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                resp.code to (resp.body?.string() ?: "")
            }
        } catch (e: IOException) {
            throw ApiException("Could not reach the server. Check your connection and try again.", status = 0)
        }
    }

    private fun parseError(status: Int, raw: String, fallback: String): ApiException {
        val payload = try {
            json.decodeFromString<ErrorPayload>(raw)
        } catch (_: Throwable) {
            null
        }
        val message = sequenceOf(
            payload?.errorDescription,
            payload?.message,
            payload?.msg,
            payload?.error,
        ).firstOrNull { !it.isNullOrBlank() } ?: fallback
        return ApiException(message, payload?.code ?: payload?.errorCode, status)
    }

    // --- Auth token management --------------------------------------------

    private suspend fun refreshTokenLocked(): String {
        val refresh = store.refreshToken
            ?: throw ApiException("Your session has expired. Sign in again.", status = 401)
        val (status, raw) = execute(
            method = "POST",
            url = "$baseUrl/auth/v1/token",
            headers = baseHeaders(null),
            body = json.encodeToString(mapOf("refresh_token" to refresh)),
            query = listOf("grant_type" to "refresh_token"),
        )
        if (status !in 200..299) {
            // Only a definitive rejection of the refresh token means the stored
            // session is dead. Rate limits/server hiccups are retryable and
            // must keep the tokens so a later attempt can succeed.
            if (status == 400 || status == 401 || status == 403) {
                store.clearSession()
                throw ApiException("Your session has expired. Sign in again.", status = 401)
            }
            throw ApiException("Could not refresh your session right now. Please try again.", status = status)
        }
        val auth = try {
            json.decodeFromString<AuthResponse>(raw)
        } catch (_: Throwable) {
            // Malformed success response is not proof the refresh token is invalid.
            throw ApiException("Could not refresh your session right now. Please try again.", status = 0)
        }
        store.saveSession(auth)
        return auth.accessToken
    }

    suspend fun accessToken(forceRefresh: Boolean = false): String = refreshMutex.withLock {
        val current = store.accessToken
        val expires = store.expiresAt
        val nowSec = System.currentTimeMillis() / 1000
        if (!forceRefresh && !current.isNullOrBlank() && expires - nowSec > 45) return current
        refreshTokenLocked()
    }

    private fun baseHeaders(accessToken: String?): MutableMap<String, String> {
        val headers = mutableMapOf(
            "apikey" to anonKey,
            "Accept" to "application/json",
            "Content-Type" to "application/json",
        )
        headers["Authorization"] = "Bearer " + (accessToken ?: anonKey)
        return headers
    }

    // --- Auth endpoints ----------------------------------------------------

    suspend fun signInWithPassword(email: String, password: String): AuthResponse = withContext(Dispatchers.IO) {
        val (status, raw) = execute(
            method = "POST",
            url = "$baseUrl/auth/v1/token",
            headers = baseHeaders(null),
            body = json.encodeToString(mapOf("email" to email, "password" to password)),
            query = listOf("grant_type" to "password"),
        )
        if (status !in 200..299) {
            val err = parseError(status, raw, "Sign-in failed. Please try again.")
            // Surface raw auth errors so the friendly mapper can translate them.
            throw err
        }
        val auth = json.decodeFromString<AuthResponse>(raw)
        store.saveSession(auth)
        auth
    }

    suspend fun updatePassword(newPassword: String, currentPassword: String): Unit = withContext(Dispatchers.IO) {
        val token = accessToken()
        val (status, raw) = execute(
            method = "PUT",
            url = "$baseUrl/auth/v1/user",
            headers = baseHeaders(token),
            body = json.encodeToString(mapOf("password" to newPassword, "current_password" to currentPassword)),
        )
        if (status !in 200..299) {
            throw parseError(status, raw, "Could not update your password. Please try again.")
        }
    }

    suspend fun signOutLocal() {
        withContext(Dispatchers.IO) {
            val token = store.accessToken ?: return@withContext
            try {
                execute(
                    method = "POST",
                    url = "$baseUrl/auth/v1/logout",
                    headers = baseHeaders(token),
                    body = "{}",
                    query = listOf("scope" to "local"),
                )
            } catch (_: Throwable) {
                // Local cleanup happens regardless of network result.
            }
        }
    }

    // --- Edge Functions ----------------------------------------------------

    suspend fun edgeRaw(
        name: String,
        payload: JsonObject,
        accessTokenOverride: String?,
        bearerAnon: Boolean = false,
        useAccessToken: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        val token = when {
            accessTokenOverride != null -> accessTokenOverride
            bearerAnon -> anonKey
            useAccessToken -> accessToken()
            else -> null
        }
        val url = "$baseUrl/functions/v1/$name"
        var (status, raw) = execute(
            method = "POST",
            url = url,
            headers = baseHeaders(token),
            body = payload.toString(),
        )
        if (status == 401 && accessTokenOverride == null && useAccessToken && !bearerAnon) {
            val fresh = accessToken(forceRefresh = true)
            val retry = execute(
                method = "POST",
                url = url,
                headers = baseHeaders(fresh),
                body = payload.toString(),
            )
            status = retry.first
            raw = retry.second
        }
        if (status !in 200..299) throw parseError(status, raw, "The request could not be completed.")
        raw
    }

    // --- PostgREST tables --------------------------------------------------

    suspend fun select(
        table: String,
        params: List<Pair<String, String>> = emptyList(),
        single: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val allParams = params.toMutableList()
        if (single) allParams.add("limit" to "1")
        var (status, raw) = execute(
            method = "GET",
            url = "$baseUrl/rest/v1/$table",
            headers = baseHeaders(accessToken()),
            query = allParams,
        )
        if (status == 401) {
            val fresh = accessToken(forceRefresh = true)
            val retry = execute(
                method = "GET",
                url = "$baseUrl/rest/v1/$table",
                headers = baseHeaders(fresh),
                query = allParams,
            )
            status = retry.first
            raw = retry.second
        }
        if (status !in 200..299) throw parseError(status, raw, "The request could not be completed.")
        raw
    }

    // --- RPCs --------------------------------------------------------------

    suspend fun rpcRaw(name: String, payload: JsonObject = JsonObject(emptyMap())): String = withContext(Dispatchers.IO) {
        val url = "$baseUrl/rest/v1/rpc/$name"
        var (status, raw) = execute(
            method = "POST",
            url = url,
            headers = baseHeaders(accessToken()),
            body = payload.toString(),
        )
        if (status == 401) {
            val fresh = accessToken(forceRefresh = true)
            val retry = execute(
                method = "POST",
                url = url,
                headers = baseHeaders(fresh),
                body = payload.toString(),
            )
            status = retry.first
            raw = retry.second
        }
        if (status !in 200..299) throw parseError(status, raw, "The request could not be completed.")
        raw
    }

    suspend inline fun <reified T> rpc(name: String, payload: JsonObject = JsonObject(emptyMap())): T {
        val raw = rpcRaw(name, payload)
        return json.decodeFromString<T>(raw)
    }

    suspend inline fun <reified T> selectList(table: String, params: List<Pair<String, String>> = emptyList()): List<T> {
        val raw = select(table, params)
        return json.decodeFromString<List<T>>(raw)
    }

    suspend inline fun <reified T> selectMaybe(table: String, params: List<Pair<String, String>>): T? {
        val raw = select(table, params + ("limit" to "1"))
        val list = json.decodeFromString<List<T>>(raw)
        return list.firstOrNull()
    }

    // --- Settings ----------------------------------------------------------

    suspend fun fetchSettings(): AppSettings {
        val rows = selectList<SettingRow>("settings", listOf("select" to "key,value"))
        val defaults = AppSettings()
        var threshold = defaults.attendanceThreshold
        var warning = defaults.warningThreshold
        var excused = defaults.excusedCountsPresent
        var timezone = defaults.timezone
        var reminder = defaults.dailyReminderTime
        var suspicious = defaults.suspiciousWindowDays
        var timeoutEnabled = defaults.studentSessionTimeoutEnabled
        val map = rows.associate { it.key to it.value }
        fun primitive(key: String): JsonPrimitive? = (map[key] as? JsonPrimitive)
        primitive("attendance_threshold")?.let { p -> (p.intOrNull ?: p.doubleOrNull?.toInt())?.let { threshold = it } }
        primitive("warning_threshold")?.let { p -> (p.intOrNull ?: p.doubleOrNull?.toInt())?.let { warning = it } }
        primitive("excused_counts_present")?.let { p -> p.booleanOrNull?.let { excused = it } }
        primitive("timezone")?.let { p -> p.contentOrNull?.takeIf { it.isNotBlank() }?.let { timezone = it } }
        primitive("daily_reminder_time")?.let { p -> p.contentOrNull?.takeIf { it.isNotBlank() }?.let { reminder = it } }
        primitive("suspicious_window_days")?.let { p -> (p.intOrNull ?: p.doubleOrNull?.toInt())?.let { suspicious = it } }
        primitive("student_session_timeout_enabled")?.let { p -> p.booleanOrNull?.let { timeoutEnabled = it } }
        return AppSettings(threshold, warning, excused, timezone, reminder, suspicious, timeoutEnabled)
    }

    // --- Quick login Edge Function ----------------------------------------

    suspend fun quickEnroll(visitorId: String): QuickLoginEnrollResponse {
        val payload = buildJsonObject {
            put("action", "enroll")
            put("visitor_id", visitorId)
        }
        val raw = edgeRaw("quick-login", payload, accessTokenOverride = null)
        return json.decodeFromString(raw)
    }

    suspend fun quickLogin(token: String, visitorId: String): QuickLoginSessionResponse {
        val payload = buildJsonObject {
            put("action", "login")
            put("token", token)
            put("visitor_id", visitorId)
        }
        val raw = edgeRaw("quick-login", payload, accessTokenOverride = null, bearerAnon = true, useAccessToken = false)
        return json.decodeFromString(raw)
    }

    suspend fun quickRevoke(token: String?, visitorId: String) {
        // Send JSON null for a missing token so the function revokes every token for this visitor.
        val payload = JsonObject(
            buildMap {
                put("action", JsonPrimitive("revoke"))
                put("visitor_id", JsonPrimitive(visitorId))
                put("token", if (token != null) JsonPrimitive(token) else kotlinx.serialization.json.JsonNull)
            },
        )
        edgeRaw("quick-login", payload, accessTokenOverride = null)
    }

    /** device-signal Edge Function – records a hashed device/account signal. */
    suspend fun recordDeviceSignal(visitorId: String): String {
        val payload = buildJsonObject { put("visitor_id", visitorId) }
        return edgeRaw("device-signal", payload, accessTokenOverride = null)
    }

    companion object {
        val sharedJson = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = false
            isLenient = true
            coerceInputValues = true
        }

        fun buildJsonObject(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject =
            kotlinx.serialization.json.buildJsonObject { block() }
    }
}

private fun kotlinx.serialization.json.JsonObjectBuilder.put(key: String, value: String) {
    put(key, JsonPrimitive(value))
}

private fun kotlinx.serialization.json.JsonObjectBuilder.put(key: String, value: Int) {
    put(key, JsonPrimitive(value))
}

private fun kotlinx.serialization.json.JsonObjectBuilder.put(key: String, value: Boolean) {
    put(key, JsonPrimitive(value))
}
