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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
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

    private val _state = MutableStateFlow(
        AppUiState(
            theme = store.themePreference,
            quickLogin = store.readQuickLogin(),
            passwordSyncPending = store.passwordSyncPending,
        ),
    )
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
        viewModelScope.launch {
            container.readCache.status.collect { status ->
                _state.update { it.copy(cacheUsing = status.usingCache, cacheSavedAt = status.savedAt) }
            }
        }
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
            _state.update { it.copy(booting = true, bootError = null, loginError = null) }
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
                        throw AuthInvalidException("Your session could not be verified. Sign in again.")
                    }
                    val active = api.claimActiveSession(sessionId, false)
                    if (!active) {
                        handleReplacedInternal()
                        return@withContext
                    }
                    val profile = loadProfileOrThrow()
                    val settings = try {
                        container.service.fetchSettings()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        AppSettings()
                    }
                    applySignedIn(profile, settings)
                    clearOtherQueuedUsers(profile.id)
                    clearOtherCachedUsers(profile.id)
                    // Mirror the web's explicit reload behaviour: no quick-token rotation.
                    ensureQuickEnrollment(profile, explicit = false)
                    afterSignInSideEffects(profile)
                }
                _state.update { it.copy(booting = false) }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                when {
                    e is AuthInvalidException ||
                        e is ProfileMissingException ||
                        (e is ApiException && e.status == 401) -> {
                        val message = when (e) {
                            is AuthInvalidException -> e.message ?: "Your session could not be verified. Sign in again."
                            is ProfileMissingException -> e.message ?: "Your account has no profile yet. Ask your admin to finish setting it up."
                            else -> "Your session has expired. Sign in again."
                        }
                        clearStoredAuthForLogin(message)
                    }
                    else -> {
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
        }
    }

    private suspend fun loadProfileOrThrow(): Profile {
        val uid = store.userId ?: throw AuthInvalidException("Your account could not be verified. Sign in again.")
        val profile = api.fetchProfile(uid)
            ?: throw ProfileMissingException("Your account is signed in but has no profile yet. Ask your admin to finish setting it up.")
        return profile
    }

    /** Clear a dead stored session (invalid auth/missing profile) and land on login with a message. */
    private suspend fun clearStoredAuthForLogin(message: String) {
        activePollJob?.cancel()
        studentTimerJob?.cancel()
        notificationsJob?.cancel()
        val uid = _state.value.profile?.id ?: store.userId
        if (uid != null) store.clearDeadline(uid)
        withContext(NonCancellable) {
            if (uid != null) {
                clearQueuedForUser(uid)
                clearCachedForUser(uid)
            }
            clearAllCaches()
            store.clearSession()
        }
        clearWidgetCache()
        deviceSignalSentFor = null
        _state.value = AppUiState(
            booting = false,
            theme = store.themePreference,
            quickLogin = store.readQuickLogin(),
            loginError = message,
            passwordSyncPending = store.passwordSyncPending,
        )
    }

    /**
     * "Sign out / Forget this device" escape hatch from the boot lockout screen:
     * best-effort server cleanup, then forget local session and quick sign-in.
     */
    fun forgetDeviceFromBoot() {
        viewModelScope.launch {
            val uid = _state.value.profile?.id ?: store.userId
            val sid = sessionIdFromToken(store.accessToken)
            val storedQuick = store.readQuickLogin()
            withContext(NonCancellable + Dispatchers.IO) {
                if (uid != null) {
                    clearQueuedForUser(uid)
                    clearCachedForUser(uid)
                }
                clearAllCaches()
                if (sid != null) {
                    try {
                        api.releaseActiveSession(sid)
                    } catch (_: Throwable) {
                    }
                }
                try {
                    if (store.accessToken != null) container.service.signOutLocal()
                } catch (_: Throwable) {
                }
                try {
                    if (store.accessToken != null) container.service.quickRevoke(storedQuick?.token, store.visitorId())
                } catch (_: Throwable) {
                }
                store.clearQuickLogin()
                store.clearSession()
                store.passwordSyncPending = false
            }
            clearWidgetCache()
            deviceSignalSentFor = null
            if (uid != null) store.clearDeadline(uid)
            _state.value = AppUiState(
                booting = false,
                theme = store.themePreference,
                quickLogin = null,
            )
        }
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
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // ignore
            }
        }
        refreshUnreadCount()
        try {
            WidgetScheduler.refreshIfWidgets(getApplication())
        } catch (e: CancellationException) {
            throw e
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
        } catch (e: CancellationException) {
            throw e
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
            // send logout while the access token is still present
            withContext(NonCancellable) {
                if (uid != null) {
                    clearQueuedForUser(uid)
                    clearCachedForUser(uid)
                }
                clearAllCaches()
                try {
                    container.service.signOutLocal()
                } catch (_: Throwable) {
                }
                store.clearSession()
            }
            clearWidgetCache()
            _state.value = AppUiState(
                booting = false,
                theme = store.themePreference,
                quickLogin = store.readQuickLogin(),
                sessionReplacedNotice = true,
                passwordSyncPending = store.passwordSyncPending,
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

    fun clearLoginError() {
        _state.update { it.copy(loginError = null) }
    }

    fun signInWithPassword(regNoInput: String, password: String) {
        val regNo = formatRegNo(regNoInput)
        val validation = when {
            regNo.isEmpty() -> "Enter your register number."
            password.isEmpty() -> "Enter your password."
            else -> null
        }
        if (validation != null) {
            _state.update { it.copy(loginError = validation) }
            return
        }
        if (_state.value.signingIn) return
        _state.update { it.copy(signingIn = true, loginError = null) }
        viewModelScope.launch {
            store.clearAllDeadlines()
            expiring = false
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
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        _state.value.settings
                    }
                    applySignedIn(profile, settings)
                    profile
                }
                clearOtherQueuedUsers(result.id)
                clearOtherCachedUsers(result.id)
                _state.update { it.copy(signingIn = false) }
                viewModelScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            ensureQuickEnrollment(result, explicit = true)
                            afterSignInSideEffects(result)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    _state.update { it.copy(signingIn = false) }
                    throw e
                }
                val message = friendlyAuthError(e)
                if (obtained) {
                    try {
                        abandonSignIn()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
                _state.update { it.copy(signingIn = false, loginError = message) }
            } finally {
                if (_state.value.signingIn) _state.update { it.copy(signingIn = false) }
            }
        }
    }

    fun signInWithQuickLogin() {
        val stored = store.readQuickLogin()
        if (stored == null) {
            _state.update { it.copy(loginError = "Quick sign-in is not set up on this device.") }
            return
        }
        if (_state.value.signingIn) return
        _state.update { it.copy(signingIn = true, loginError = null) }
        viewModelScope.launch {
            store.clearAllDeadlines()
            expiring = false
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
                    val session = response.session
                        ?: throw Exception("Quick sign-in failed. Sign in with your password instead.")
                    val user = response.user
                    store.saveSession(session, user)
                    obtained = true
                    val token = store.accessToken
                        ?: throw Exception("Quick sign-in failed. Sign in with your password instead.")
                    val sid = sessionIdFromToken(token)
                        ?: throw Exception("Quick sign-in failed. Sign in with your password instead.")
                    val active = api.claimActiveSession(sid, true)
                    if (!active) throw Exception("Could not start your session on this device. Please try again.")
                    val loaded = loadProfileOrThrow()
                    val settings = try {
                        container.service.fetchSettings()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        _state.value.settings
                    }
                    applySignedIn(loaded, settings)
                    loaded
                }
                clearOtherQueuedUsers(profile.id)
                clearOtherCachedUsers(profile.id)
                _state.update { it.copy(signingIn = false, quickLogin = store.readQuickLogin()) }
                viewModelScope.launch {
                    try {
                        withContext(Dispatchers.IO) { afterSignInSideEffects(profile) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    _state.update { it.copy(signingIn = false) }
                    throw e
                }
                val message = friendlyAuthError(e)
                if (obtained) {
                    try {
                        abandonSignIn()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
                _state.update {
                    it.copy(
                        signingIn = false,
                        quickLogin = store.readQuickLogin(),
                        loginError = message,
                    )
                }
            } finally {
                if (_state.value.signingIn) _state.update { it.copy(signingIn = false) }
            }
        }
    }

    private suspend fun abandonSignIn() {
        try {
            val token = store.accessToken
            val sid = sessionIdFromToken(token)
            withContext(NonCancellable + Dispatchers.IO) {
                if (sid != null) {
                    try {
                        api.releaseActiveSession(sid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                }
                try {
                    container.service.signOutLocal()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
        } finally {
            activePollJob?.cancel()
            studentTimerJob?.cancel()
            notificationsJob?.cancel()
            withContext(NonCancellable) {
                store.clearSession()
            }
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
        } catch (e: CancellationException) {
            throw e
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

    fun clearPasswordChangeError() {
        _state.update { it.copy(passwordChangeError = null) }
    }

    fun changePassword(currentPassword: String, newPassword: String, onSuccess: (() -> Unit)? = null) {
        val validation = when {
            currentPassword.isEmpty() -> "Enter your current password."
            else -> validateNewPassword(newPassword)
                ?: if (currentPassword == newPassword) {
                    "Choose a new password that is different from your current one."
                } else {
                    null
                }
        }
        if (validation != null) {
            _state.update { it.copy(passwordChangeError = validation) }
            return
        }
        val s = _state.value
        val email = s.profile?.regNo?.takeIf { it.isNotBlank() }?.let { loginEmail(it) }
            ?: store.userEmail
            ?: run {
                _state.update { it.copy(passwordChangeError = "Your account could not be verified. Sign out and sign in again.") }
                return
            }
        if (s.passwordChangeBusy) return
        _state.update { it.copy(passwordChangeBusy = true, passwordChangeError = null) }

        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // 1. Re-authenticate with the current password.
                    val verify = try {
                        container.service.signInWithPassword(email, currentPassword)
                    } catch (e: CancellationException) {
                        throw e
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
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        throw Exception("Could not reach the server to verify your current password. Please try again.")
                    }
                    if (!claimed) throw Exception("Could not verify your session. Please try again.")

                    // 3. Update the password (server applies it once).
                    try {
                        container.service.updatePassword(newPassword, currentPassword)
                    } catch (e: CancellationException) {
                        throw e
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
                }

                // The password is now changed on the server. Persist that the profile
                // still needs its must_change_password flag cleared so a failure below
                // can be retried idempotently without signing the user out.
                store.passwordSyncPending = true
                _state.update { it.copy(passwordSyncPending = true) }

                var syncFailed = false
                try {
                    withContext(Dispatchers.IO) { api.completePasswordChange() }
                    store.passwordSyncPending = false
                    _state.update { it.copy(passwordSyncPending = false) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    syncFailed = true
                    _state.update {
                        it.copy(
                            passwordSyncPending = true,
                            passwordChangeError = errorMessage(
                                e,
                                "Password changed, but your profile could not be updated. Tap retry to finish.",
                            ),
                        )
                    }
                }

                val profile = try {
                    withContext(Dispatchers.IO) { loadProfileOrThrow() }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Server sync succeeded; reflect the cleared flag locally even if the
                    // profile refresh failed so the user can leave this screen.
                    if (!syncFailed) {
                        _state.value.profile?.copy(mustChangePassword = false) ?: _state.value.profile
                    } else {
                        _state.value.profile
                    }
                }
                if (profile != null) {
                    _state.update {
                        it.copy(
                            profile = profile,
                            mustChangePassword = profile.mustChangePassword,
                            dataVersion = it.dataVersion + 1,
                            passwordSyncPending = store.passwordSyncPending,
                        )
                    }
                    startSessionJobs()
                    withContext(NonCancellable) {
                        try {
                            ensureQuickEnrollment(profile, explicit = true)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                        }
                        try {
                            afterSignInSideEffects(profile)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                        }
                    }
                }
                if (!syncFailed) onSuccess?.invoke()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                _state.update {
                    it.copy(passwordChangeError = errorMessage(e, "Could not change your password. Please try again."))
                }
            } finally {
                _state.update { it.copy(passwordChangeBusy = false) }
            }
        }
    }

    /** Retry only the profile flag cleanup after a partial password-change failure. */
    fun retryCompletePasswordChange() {
        if (_state.value.passwordChangeBusy) return
        _state.update { it.copy(passwordChangeBusy = true, passwordChangeError = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.completePasswordChange() }
                store.passwordSyncPending = false
                val profile = withContext(Dispatchers.IO) { loadProfileOrThrow() }
                _state.update {
                    it.copy(
                        profile = profile,
                        mustChangePassword = profile.mustChangePassword,
                        dataVersion = it.dataVersion + 1,
                        passwordSyncPending = false,
                    )
                }
                startSessionJobs()
                withContext(NonCancellable) {
                    try {
                        ensureQuickEnrollment(profile, explicit = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                    try {
                        afterSignInSideEffects(profile)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                _state.update {
                    it.copy(
                        passwordChangeError = errorMessage(
                            e,
                            "Password changed, but your profile could not be updated. Tap retry to finish.",
                        ),
                    )
                }
            } finally {
                _state.update { it.copy(passwordChangeBusy = false) }
            }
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
        val storedQuick = store.readQuickLogin()
        val sid = sessionIdFromToken(store.accessToken)
        withContext(NonCancellable) {
            if (uid != null) {
                clearQueuedForUser(uid)
                clearCachedForUser(uid)
            }
            clearAllCaches()
            withContext(Dispatchers.IO) {
                try {
                    if (sid != null) api.releaseActiveSession(sid)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
                try {
                    container.service.signOutLocal()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
                try {
                    container.service.quickRevoke(storedQuick?.token, store.visitorId())
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
            store.clearQuickLogin()
            store.clearSession()
            store.passwordSyncPending = false
        }
        clearWidgetCache()
        deviceSignalSentFor = null
        _state.value = AppUiState(
            booting = false,
            theme = store.themePreference,
            quickLogin = null,
        )
    }

    private suspend fun clearQueuedForUser(uid: String) {
        try {
            withContext(Dispatchers.IO) { container.offlineQueue.clearForUser(uid) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    private suspend fun clearOtherQueuedUsers(uid: String) {
        try {
            withContext(Dispatchers.IO) { container.offlineQueue.clearOtherUsers(uid) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    private suspend fun clearCachedForUser(uid: String) {
        try {
            withContext(Dispatchers.IO) { container.readCache.clearForUser(uid) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    private suspend fun clearOtherCachedUsers(uid: String) {
        try {
            withContext(Dispatchers.IO) { container.readCache.clearOtherUsers(uid) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    private suspend fun clearAllCaches() {
        try {
            withContext(Dispatchers.IO) { container.readCache.clearAll() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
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
        } catch (e: CancellationException) {
            throw e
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
        } catch (e: CancellationException) {
            throw e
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

    private class AuthInvalidException(message: String) : Exception(message)
    private class ProfileMissingException(message: String) : Exception(message)

    companion object {
        /** Foreground refresh interval shared with the web app's polling policy. */
        const val SYNC_INTERVAL_MS = 15_000L
    }
}
