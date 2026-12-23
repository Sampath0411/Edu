package com.studentattendance.app.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.studentattendance.app.AppContainer
import com.studentattendance.app.StudentAttendanceApp
import com.studentattendance.app.data.ApiException
import com.studentattendance.app.data.AppSettings
import com.studentattendance.app.data.AttendanceApi
import com.studentattendance.app.data.AuthResponse
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.SessionStore
import com.studentattendance.app.data.StoredQuickLogin
import com.studentattendance.app.data.SupabaseService
import com.studentattendance.app.notifications.NotificationSync
import com.studentattendance.app.util.STUDENT_SESSION_MS
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatRegNo
import com.studentattendance.app.util.friendlyAuthError
import com.studentattendance.app.util.loginEmail
import com.studentattendance.app.util.normalizeRegNo
import com.studentattendance.app.util.validateNewPassword
import com.studentattendance.app.widgets.WidgetDataStore
import com.studentattendance.app.widgets.WidgetScheduler
import com.studentattendance.app.widgets.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64
import kotlin.math.min

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StudentAttendanceApp
    val container: AppContainer get() = app.container
    val api: AttendanceApi get() = container.attendanceApi
    val store: SessionStore get() = container.store

    private val _state = MutableStateFlow(AppUiState(theme = store.themePreference, quickLogin = store.readQuickLogin()))
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private var activePollJob: Job? = null
    private var studentTimerJob: Job? = null
    private var notificationsJob: Job? = null
    private var checkingSession = false
    private var replacing = false
    private var expiring = false
    private var deviceSignalSentFor: String? = null
    private var quickEnrollInFlight = false

    init {
        boot()
    }

    fun toast(message: String) {
        _events.tryEmit(message)
    }

    fun consumeLoginNotices() {
        val expired = store.consumeSessionExpired()
        val replaced = store.consumeSessionReplaced()
        _state.update {
            it.copy(
                sessionExpiredNotice = it.sessionExpiredNotice || expired,
                sessionReplacedNotice = it.sessionReplacedNotice || replaced,
                quickLogin = store.readQuickLogin(),
            )
        }
    }

    fun clearLoginNotices() {
        _state.update { it.copy(sessionExpiredNotice = false, sessionReplacedNotice = false) }
    }

    fun setTheme(preference: String) {
        store.themePreference = preference
        _state.update { it.copy(theme = preference) }
    }

    // --- Boot & session restoration ---------------------------------------

    fun boot() {
        viewModelScope.launch {
            _state.update { it.copy(booting = true, bootError = null) }
            if (!store.hasStoredSession) {
                clearWidgetCache()
                _state.update { it.copy(booting = false, quickLogin = store.readQuickLogin()) }
                return@launch
            }
            try {
                withContext(Dispatchers.IO) {
                    val token = container.service.accessToken()
                    val sessionId = sessionIdFromToken(token)
                    if (sessionId == null) {
                        store.clearSession()
                        return@withContext
                    }
                    val active = api.claimActiveSession(sessionId, false)
                    if (!active) {
                        handleReplacedInternal()
                        return@withContext
                    }
                    val profile = loadProfileOrThrow()
                    val settings = try {
                        container.service.fetchSettings()
                    } catch (_: Throwable) {
                        AppSettings()
                    }
                    applySignedIn(profile, settings)
                    // Mirror the web's explicit reload behaviour: no quick-token rotation.
                    ensureQuickEnrollment(profile, explicit = false)
                    afterSignInSideEffects(profile)
                }
                _state.update { it.copy(booting = false) }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                _state.update {
                    it.copy(
                        booting = false,
                        bootError = "Could not reach the server. Check your connection and try again.",
                        quickLogin = store.readQuickLogin(),
                    )
                }
            }
        }
    }

    private suspend fun loadProfileOrThrow(): Profile {
        val uid = store.userId ?: throw ApiExceptionLocal("Your account could not be verified. Sign out and sign in again.")
        val profile = api.fetchProfile(uid)
            ?: throw ApiExceptionLocal("Your account is signed in but has no profile yet. Ask your admin to finish setting it up.")
        return profile
    }

    private fun applySignedIn(profile: Profile, settings: AppSettings) {
        val deadline = resolveDeadline(profile, settings)
        _state.update {
            it.copy(
                profile = profile,
                settings = settings,
                mustChangePassword = profile.mustChangePassword,
                sessionDeadline = deadline,
                bootError = null,
                sessionExpiredNotice = false,
                sessionReplacedNotice = false,
            )
        }
        startSessionJobs()
    }

    /** Only students with the admin toggle on get a 3-minute deadline. */
    private fun resolveDeadline(profile: Profile, settings: AppSettings): Long? {
        if (!profile.isStudent) return null
        if (!settings.studentSessionTimeoutEnabled) {
            store.clearDeadline(profile.id)
            return null
        }
        val existing = store.readDeadline(profile.id)
        if (existing != null) return existing
        val fresh = System.currentTimeMillis() + STUDENT_SESSION_MS
        store.writeDeadline(profile.id, fresh)
        return fresh
    }

    private suspend fun afterSignInSideEffects(profile: Profile) {
        if (profile.mustChangePassword) return
        if (deviceSignalSentFor != profile.id) {
            deviceSignalSentFor = profile.id
            try {
                container.service.recordDeviceSignal(store.visitorId())
            } catch (_: Throwable) {
                // ignore
            }
        }
        refreshUnreadCount()
        try {
            WidgetScheduler.refreshIfWidgets(getApplication())
        } catch (_: Throwable) {
        }
    }

    // --- Session jobs ------------------------------------------------------

    private fun startSessionJobs() {
        activePollJob?.cancel()
        studentTimerJob?.cancel()
        notificationsJob?.cancel()
        activePollJob = viewModelScope.launch {
            while (isActive) {
                delay(4000)
                verifyActiveSession()
            }
        }
        studentTimerJob = viewModelScope.launch {
            while (isActive) {
                val s = _state.value
                val profile = s.profile
                val deadline = s.sessionDeadline
                if (profile == null) break
                if (!profile.isStudent || deadline == null) {
                    // Timer can be switched back on by the admin at any time.
                    delay(1000L)
                    continue
                }
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) {
                    // Do not call signOutInternal() from this job: it cancels
                    // studentTimerJob, which would cancel this coroutine mid-sign-out
                    // and leave the app stuck at 0:00 with an expired session.
                    viewModelScope.launch { handleStudentExpired() }
                    break
                }
                delay(min(remaining, 1000L))
            }
        }
        // Foreground auto-sync: every 15 seconds bump dataVersion (screens reload
        // their queries in the background, stale-while-revalidate) and refresh
        // the unread-alerts badge. Matches the web's 15s polling policy so the
        // app and website converge within one sync interval.
        notificationsJob = viewModelScope.launch {
            while (isActive) {
                delay(SYNC_INTERVAL_MS)
                if (_state.value.profile == null) break
                bumpDataVersion()
                refreshUnreadCount()
                refreshSettings()
            }
        }
    }

    fun onAppResumed() {
        if (_state.value.profile == null) return
        viewModelScope.launch {
            verifyActiveSession()
            refreshSettings()
            val s = _state.value
            val deadline = s.sessionDeadline
            if (s.profile?.isStudent == true && deadline != null && System.currentTimeMillis() >= deadline) {
                handleStudentExpired()
            }
            // Instant refresh on resume: pull fresh server data right away.
            bumpDataVersion()
            refreshUnreadCount()
        }
    }

    suspend fun verifyActiveSession() {
        if (checkingSession || replacing) return
        val token = store.accessToken ?: return
        val sessionId = sessionIdFromToken(token) ?: return
        checkingSession = true
        try {
            val active = withContext(Dispatchers.IO) { api.checkActiveSession(sessionId) }
            if (!active) {
                val latest = sessionIdFromToken(store.accessToken)
                if (latest != null && latest != sessionId) return
                handleReplacedInternal()
            }
        } catch (_: Throwable) {
            // Network hiccups never sign anyone out.
        } finally {
            checkingSession = false
        }
    }

    private suspend fun handleReplacedInternal() {
        if (replacing) return
        replacing = true
        try {
            activePollJob?.cancel()
            studentTimerJob?.cancel()
            notificationsJob?.cancel()
            val uid = _state.value.profile?.id ?: store.userId
            if (uid != null) store.clearDeadline(uid)
            store.sessionReplacedFlag = true
            store.clearSession()
            withContext(Dispatchers.IO) { container.service.signOutLocal() }
            clearWidgetCache()
            _state.value = AppUiState(
                booting = false,
                theme = store.themePreference,
                quickLogin = store.readQuickLogin(),
                sessionReplacedNotice = true,
            )
            deviceSignalSentFor = null
        } finally {
            replacing = false
            expiring = false
        }
    }

    private suspend fun handleStudentExpired() {
        if (expiring) return
        expiring = true
        try {
            val uid = _state.value.profile?.id ?: store.userId
            if (uid != null) store.clearDeadline(uid)
            store.sessionExpiredFlag = true
            signOutInternal()
            _state.update { it.copy(sessionExpiredNotice = true, sessionReplacedNotice = false) }
        } finally {
            expiring = false
        }
    }

    // --- Sign-in -----------------------------------------------------------

    suspend fun signInWithPassword(regNoInput: String, password: String) {
        val regNo = formatRegNo(regNoInput)
        if (regNo.isEmpty()) throw Exception("Enter your register number.")
        if (password.isEmpty()) throw Exception("Enter your password.")
        store.clearAllDeadlines()
        expiring = false
        _state.update { it.copy(signingIn = true) }
        var obtained = false
        try {
            val result: Profile = withContext(Dispatchers.IO) {
                val auth = container.service.signInWithPassword(loginEmail(regNo), password)
                obtained = true
                val sid = sessionIdFromToken(auth.accessToken)
                    ?: throw Exception("Sign-in failed. Please try again.")
                val active = api.claimActiveSession(sid, true)
                if (!active) throw Exception("Could not start your session on this device. Please try again.")
                val profile = loadProfileOrThrow()
                val settings = try {
                    container.service.fetchSettings()
                } catch (_: Throwable) {
                    _state.value.settings
                }
                applySignedIn(profile, settings)
                profile
            }
            _state.update { it.copy(signingIn = false) }
            viewModelScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        ensureQuickEnrollment(result, explicit = true)
                        afterSignInSideEffects(result)
                    }
                } catch (_: Throwable) {
                }
            }
        } catch (e: Throwable) {
            if (obtained) abandonSignIn()
            _state.update { it.copy(signingIn = false) }
            throw Exception(friendlyAuthError(e), e)
        }
    }

    suspend fun signInWithQuickLogin() {
        val stored = store.readQuickLogin() ?: throw Exception("Quick sign-in is not set up on this device.")
        store.clearAllDeadlines()
        expiring = false
        _state.update { it.copy(signingIn = true) }
        var obtained = false
        try {
            val profile: Profile = withContext(Dispatchers.IO) {
                val visitor = store.visitorId()
                val response = try {
                    container.service.quickLogin(stored.token, visitor)
                } catch (e: ApiException) {
                    if (e.status == 401 || e.status == 404 || e.status == 410) {
                        store.clearQuickLogin()
                        _state.update { it.copy(quickLogin = null) }
                    }
                    throw e
                }
                val session = response.session ?: throw Exception("Quick sign-in failed. Sign in with your password instead.")
                val user = response.user
                store.saveSession(session, user)
                obtained = true
                val token = store.accessToken ?: throw Exception("Quick sign-in failed. Sign in with your password instead.")
                val sid = sessionIdFromToken(token)
                    ?: throw Exception("Quick sign-in failed. Sign in with your password instead.")
                val active = api.claimActiveSession(sid, true)
                if (!active) throw Exception("Could not start your session on this device. Please try again.")
                val loaded = loadProfileOrThrow()
                val settings = try {
                    container.service.fetchSettings()
                } catch (_: Throwable) {
                    _state.value.settings
                }
                applySignedIn(loaded, settings)
                loaded
            }
            _state.update { it.copy(signingIn = false, quickLogin = store.readQuickLogin()) }
            viewModelScope.launch {
                withContext(Dispatchers.IO) { afterSignInSideEffects(profile) }
            }
        } catch (e: Throwable) {
            if (obtained) abandonSignIn()
            _state.update { it.copy(signingIn = false, quickLogin = store.readQuickLogin()) }
            throw Exception(friendlyAuthError(e), e)
        }
    }

    private suspend fun abandonSignIn() {
        try {
            val token = store.accessToken
            val sid = sessionIdFromToken(token)
            withContext(Dispatchers.IO) {
                if (sid != null) {
                    try {
                        api.releaseActiveSession(sid)
                    } catch (_: Throwable) {
                    }
                }
                container.service.signOutLocal()
            }
        } catch (_: Throwable) {
        } finally {
            activePollJob?.cancel()
            studentTimerJob?.cancel()
            notificationsJob?.cancel()
            store.clearSession()
            _state.update {
                it.copy(
                    signingIn = false,
                    profile = null,
                    mustChangePassword = false,
                    sessionDeadline = null,
                    bootError = null,
                )
            }
            deviceSignalSentFor = null
        }
    }

    // --- Quick sign-in enrollment -----------------------------------------

    suspend fun ensureQuickEnrollment(profile: Profile, explicit: Boolean): Boolean {
        if (quickEnrollInFlight) return false
        if (profile.mustChangePassword) return false
        val stored = store.readQuickLogin()
        if (!explicit && stored != null && stored.regNo == profile.regNo) {
            _state.update { it.copy(quickLogin = stored) }
            return true
        }
        quickEnrollInFlight = true
        return try {
            val visitor = store.visitorId()
            val result = container.service.quickEnroll(visitor)
            if (result.token.isBlank()) return false
            val entry = StoredQuickLogin(
                token = result.token,
                regNo = profile.regNo,
                fullName = profile.fullName,
                deviceRef = result.deviceRef,
                expiresAt = result.expiresAt,
            )
            store.writeQuickLogin(entry)
            _state.update { it.copy(quickLogin = entry) }
            true
        } catch (_: Throwable) {
            false
        } finally {
            quickEnrollInFlight = false
        }
    }

    suspend fun enableQuickSignInNow(): Boolean {
        val profile = _state.value.profile ?: return false
        val ok = withContext(Dispatchers.IO) { ensureQuickEnrollment(profile, explicit = true) }
        if (!ok) throw Exception("Could not turn on quick sign-in on this device. Please try again.")
        return true
    }

    suspend fun revokeQuickSignIn() {
        val stored = store.readQuickLogin()
        withContext(Dispatchers.IO) {
            try {
                if (store.accessToken != null) {
                    container.service.quickRevoke(stored?.token, store.visitorId())
                }
            } catch (_: Throwable) {
            } finally {
                store.clearQuickLogin()
            }
        }
        _state.update { it.copy(quickLogin = null) }
    }

    fun forgetQuickSignIn() {
        store.clearQuickLogin()
        _state.update { it.copy(quickLogin = null) }
    }

    // --- Password change ---------------------------------------------------

    suspend fun changePassword(currentPassword: String, newPassword: String) {
        if (currentPassword.isEmpty()) throw Exception("Enter your current password.")
        validateNewPassword(newPassword)?.let { throw Exception(it) }
        if (currentPassword == newPassword) throw Exception("Choose a new password that is different from your current one.")
        val s = _state.value
        val email = s.profile?.regNo?.takeIf { it.isNotBlank() }?.let { loginEmail(it) }
            ?: store.userEmail
            ?: throw Exception("Your account could not be verified. Sign out and sign in again.")

        withContext(Dispatchers.IO) {
            // 1. Re-authenticate with the current password.
            val verify = try {
                container.service.signInWithPassword(email, currentPassword)
            } catch (e: Throwable) {
                val raw = (e.message ?: "").lowercase()
                if ("invalid login credentials" in raw || "invalid_credentials" in raw) {
                    throw Exception("Current password is incorrect.")
                }
                throw Exception(friendlyAuthError(e))
            }
            // 2. Claim the fresh auth session as this device's active session.
            val sid = sessionIdFromToken(verify.accessToken)
                ?: throw Exception("Could not verify your session. Please try again.")
            val claimed = try {
                api.claimActiveSession(sid, true)
            } catch (_: Throwable) {
                throw Exception("Could not reach the server to verify your current password. Please try again.")
            }
            if (!claimed) throw Exception("Could not verify your session. Please try again.")

            // 3. Update the password and clear the forced-change flag.
            try {
                container.service.updatePassword(newPassword, currentPassword)
            } catch (e: Throwable) {
                val raw = ((e as? ApiException)?.code ?: "") + " " + (e.message ?: "")
                val lower = raw.lowercase()
                throw Exception(
                    when {
                        "same_password" in lower -> "Choose a new password that is different from your current one."
                        "current password" in lower || "invalid login credentials" in lower || "invalid_credentials" in lower ->
                            "Current password is incorrect."
                        else -> friendlyAuthError(e)
                    },
                )
            }
            try {
                api.completePasswordChange()
            } catch (e: Throwable) {
                throw Exception(errorMessage(e, "Password changed, but your profile could not be updated. Reload the page."))
            }
            val profile = loadProfileOrThrow()
            _state.update {
                it.copy(
                    profile = profile,
                    mustChangePassword = profile.mustChangePassword,
                    dataVersion = it.dataVersion + 1,
                )
            }
            startSessionJobs()
            ensureQuickEnrollment(profile, explicit = true)
            afterSignInSideEffects(profile)
        }
    }

    // --- Sign out & refresh ------------------------------------------------

    fun signOut() {
        viewModelScope.launch {
            expiring = true
            try {
                signOutInternal()
            } finally {
                expiring = false
            }
        }
    }

    suspend fun signOutInternal() {
        activePollJob?.cancel()
        studentTimerJob?.cancel()
        notificationsJob?.cancel()
        val uid = _state.value.profile?.id ?: store.userId
        if (uid != null) store.clearDeadline(uid)
        val sid = sessionIdFromToken(store.accessToken)
        withContext(Dispatchers.IO) {
            try {
                if (sid != null) api.releaseActiveSession(sid)
            } catch (_: Throwable) {
            }
            container.service.signOutLocal()
        }
        store.clearSession()
        clearWidgetCache()
        deviceSignalSentFor = null
        _state.value = AppUiState(
            booting = false,
            theme = store.themePreference,
            quickLogin = store.readQuickLogin(),
        )
    }

    suspend fun refreshProfile() {
        withContext(Dispatchers.IO) {
            val profile = loadProfileOrThrow()
            _state.update { it.copy(profile = profile, mustChangePassword = profile.mustChangePassword) }
            afterSignInSideEffects(profile)
        }
    }

    suspend fun refreshSettings() {
        try {
            val settings = withContext(Dispatchers.IO) { container.service.fetchSettings() }
            val profile = _state.value.profile
            val deadline = if (profile != null) resolveDeadline(profile, settings) else null
            _state.update { it.copy(settings = settings, sessionDeadline = deadline) }
        } catch (_: Throwable) {
        }
    }

    fun handleNotificationIntent(intent: Intent?) {
        val link = intent?.getStringExtra(com.studentattendance.app.MainActivity.EXTRA_NOTIFICATION_LINK) ?: return
        _state.update { it.copy(pendingNotificationLink = link) }
    }

    fun consumePendingNotificationLink() {
        _state.update { it.copy(pendingNotificationLink = null) }
    }

    suspend fun refreshUnreadCount() {
        val profile = _state.value.profile ?: return
        val userId = store.userId ?: profile.id
        try {
            val count = NotificationSync.sync(getApplication(), api, store, userId, notifyNew = true)
            _state.update { it.copy(unreadCount = count) }
        } catch (_: Throwable) {
        }
    }

    private fun clearWidgetCache() {
        try {
            val context = getApplication<Application>()
            WidgetDataStore.clear(context)
            WidgetUpdater.updateAll(context)
        } catch (_: Throwable) {
        }
    }

    fun bumpDataVersion() {
        _state.update { it.copy(dataVersion = it.dataVersion + 1) }
    }

    fun updateUnreadCount(count: Int) {
        _state.update { it.copy(unreadCount = count.coerceAtLeast(0)) }
    }

    private class ApiExceptionLocal(message: String) : Exception(message)

    companion object {
        /** Foreground refresh interval shared with the web app's polling policy. */
        const val SYNC_INTERVAL_MS = 15_000L
    }
}
