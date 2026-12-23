package com.studentattendance.app.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.studentattendance.app.StudentAttendanceApp
import com.studentattendance.app.data.ApiException
import com.studentattendance.app.ui.sessionIdFromToken
import com.studentattendance.app.util.zoneOf
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

@Serializable
data class WidgetTimetableSlot(
    val dayOfWeek: Int = 1,
    val periodNo: Int = 1,
    val startTime: String = "",
    val endTime: String = "",
    val subject: String = "",
    val room: String? = null,
)

@Serializable
data class WidgetSnapshot(
    val regNo: String = "",
    val fullName: String = "",
    val attended: Int = 0,
    val total: Int = 0,
    val threshold: Int = 75,
    val warningThreshold: Int = 80,
    val timetable: List<WidgetTimetableSlot> = emptyList(),
    val updatedAt: Long = 0L,
    /** College timezone used to decide which timetable day is "today". */
    val timezone: String = "",
)

/** Plain (non-secret) cache that home-screen widgets can read without the app running. */
object WidgetDataStore {
    private const val PREFS = "student_attendance_widgets"
    private const val KEY = "snapshot"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun read(context: Context): WidgetSnapshot? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return null
        return try {
            json.decodeFromString<WidgetSnapshot>(raw)
        } catch (_: Throwable) {
            null
        }
    }

    fun write(context: Context, snapshot: WidgetSnapshot) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, json.encodeToString(snapshot))
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    /** Today's date in the college timezone stored with the snapshot. */
    fun todayFor(snapshot: WidgetSnapshot?, now: Instant = Instant.now()): LocalDate {
        val tz = snapshot?.timezone?.takeIf { it.isNotBlank() } ?: ZoneId.systemDefault().id
        return now.atZone(zoneOf(tz)).toLocalDate()
    }

    /** Slots that belong to today in the college timezone, ordered by period. */
    fun todaySlots(snapshot: WidgetSnapshot, now: Instant = Instant.now()): List<WidgetTimetableSlot> {
        val today = todayFor(snapshot, now)
        return snapshot.timetable
            .filter { it.dayOfWeek == today.dayOfWeek.value }
            .sortedBy { it.periodNo }
    }
}

class WidgetRefreshWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? StudentAttendanceApp ?: return Result.success()
        val container = app.container
        val store = container.store
        if (!store.hasStoredSession) {
            WidgetDataStore.clear(applicationContext)
            WidgetUpdater.updateAll(applicationContext)
            return Result.success()
        }
        val userId = store.userId ?: return Result.success()
        return try {
            val token = container.service.accessToken()
            val sessionId = sessionIdFromToken(token)
            if (sessionId == null) {
                WidgetDataStore.clear(applicationContext)
                WidgetUpdater.updateAll(applicationContext)
                return Result.success()
            }
            val active = container.attendanceApi.checkActiveSession(sessionId)
            if (!active) {
                // Session replaced or invalid: skip quietly without retrying.
                WidgetDataStore.clear(applicationContext)
                WidgetUpdater.updateAll(applicationContext)
                return Result.success()
            }
            val profile = container.attendanceApi.fetchProfile(userId)
            if (profile == null || !profile.isStudent) {
                WidgetDataStore.clear(applicationContext)
                WidgetUpdater.updateAll(applicationContext)
                return Result.success()
            }
            val attendance = container.attendanceApi.fetchMyAttendance()
            val settings = try {
                container.service.fetchSettings()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            val timezone = settings?.timezone?.takeIf { it.isNotBlank() }
                ?: WidgetDataStore.read(applicationContext)?.timezone?.takeIf { it.isNotBlank() }
                ?: ZoneId.systemDefault().id
            val sectionId = profile.sectionId
            val slots = if (sectionId != null) container.attendanceApi.fetchTimetable(sectionId) else emptyList()
            val subjects = if (sectionId != null) {
                try {
                    container.attendanceApi.fetchSubjects(sectionId, activeOnly = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    emptyList()
                }
            } else {
                emptyList()
            }
            val subjectNames = subjects.associate { it.id to listOf(it.code, it.name).filter { part -> part.isNotBlank() }.joinToString(" ") }
            val mapped = slots.map { slot ->
                WidgetTimetableSlot(
                    dayOfWeek = slot.dayOfWeek,
                    periodNo = slot.periodNo,
                    startTime = slot.startTime.take(5),
                    endTime = slot.endTime.take(5),
                    subject = subjectNames[slot.subjectId]?.ifBlank { null } ?: "Class",
                    room = slot.room?.takeIf { it.isNotBlank() },
                )
            }
            WidgetDataStore.write(
                applicationContext,
                WidgetSnapshot(
                    regNo = profile.regNo,
                    fullName = profile.fullName,
                    attended = attendance.overall.attended,
                    total = attendance.overall.total,
                    threshold = attendance.threshold,
                    warningThreshold = attendance.warningThreshold,
                    timetable = mapped,
                    updatedAt = System.currentTimeMillis(),
                    timezone = timezone,
                ),
            )
            WidgetUpdater.updateAll(applicationContext)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.status == 401) {
                WidgetDataStore.clear(applicationContext)
                WidgetUpdater.updateAll(applicationContext)
                Result.success()
            } else {
                Result.retry()
            }
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

object WidgetScheduler {
    private const val PERIODIC_WORK = "attendance-widget-refresh"
    private const val NOW_WORK = "attendance-widget-refresh-now"

    fun schedulePeriodic(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun refresh(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    /** Refresh only when at least one widget is placed on a home screen. */
    fun refreshIfWidgets(context: Context) {
        if (WidgetUpdater.hasWidgets(context)) refresh(context)
    }
}

object WidgetUpdater {
    fun hasWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val attendance = manager.getAppWidgetIds(ComponentName(context, AttendanceWidgetProvider::class.java))
        val timetable = manager.getAppWidgetIds(ComponentName(context, TimetableWidgetProvider::class.java))
        return attendance.isNotEmpty() || timetable.isNotEmpty()
    }

    fun updateAll(context: Context) {
        AttendanceWidgetProvider.updateAll(context)
        TimetableWidgetProvider.updateAll(context)
    }
}
