package com.studentattendance.app.notifications

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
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
import com.studentattendance.app.MainActivity
import com.studentattendance.app.R
import com.studentattendance.app.StudentAttendanceApp
import com.studentattendance.app.data.ApiException
import com.studentattendance.app.data.NotificationItem
import com.studentattendance.app.ui.sessionIdFromToken
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class NotificationPollWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? StudentAttendanceApp ?: return Result.success()
        val container = app.container
        val store = container.store
        if (!store.hasStoredSession) return Result.success()
        val userId = store.userId ?: return Result.success()
        return try {
            val token = container.service.accessToken()
            val sessionId = sessionIdFromToken(token) ?: return Result.success()
            if (!container.attendanceApi.checkActiveSession(sessionId)) {
                // Session was replaced or is no longer valid: skip quietly, no retry loop.
                return Result.success()
            }
            NotificationSync.sync(applicationContext, container.attendanceApi, store, userId, notifyNew = true)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.status == 401) Result.success() else Result.retry()
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

class OfflineSyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? StudentAttendanceApp ?: return Result.success()
        val container = app.container
        val store = container.store
        if (!store.hasStoredSession) return Result.success()
        val userId = store.userId ?: return Result.success()
        return try {
            val result = container.offlineQueue.flush(userId)
            if (result.synced > 0) {
                postSyncNotice(applicationContext, result.synced)
            }
            when {
                result.authExpired -> Result.success()
                result.failed > 0 && result.synced == 0 -> Result.retry()
                else -> Result.success()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

object BackgroundScheduler {
    private const val PERIODIC_WORK = "attendance-periodic"
    private const val OFFLINE_WORK = "attendance-offline-sync"

    fun schedulePeriodic(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<NotificationPollWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun scheduleOfflineSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<OfflineSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(OFFLINE_WORK, ExistingWorkPolicy.REPLACE, request)
    }
}

private fun canNotify(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    return true
}

private fun contentIntent(context: Context, link: String? = null): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(MainActivity.EXTRA_NOTIFICATION_LINK, link?.takeIf { it.isNotBlank() } ?: "/notifications")
    }
    return PendingIntent.getActivity(
        context,
        0,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

private fun alertIntent(context: Context, link: String?): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(MainActivity.EXTRA_NOTIFICATION_LINK, link?.takeIf { it.isNotBlank() } ?: "/notifications")
    }
    val requestCode = (link ?: "/notifications").hashCode()
    return PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

internal fun postAlert(context: Context, item: NotificationItem) {
    if (!canNotify(context)) return
    val link = item.link?.takeIf { it.isNotBlank() } ?: "/notifications"
    val builder = NotificationCompat.Builder(context, StudentAttendanceApp.ALERT_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_notify)
        .setContentTitle(item.title.ifBlank { "Student Attendance" })
        .setContentText(item.body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(item.body))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setWhen(System.currentTimeMillis())
        .setShowWhen(true)
        .setOnlyAlertOnce(false)
        .setAutoCancel(true)
        .setContentIntent(alertIntent(context, link))
    try {
        NotificationManagerCompat.from(context).notify(item.id.hashCode(), builder.build())
    } catch (_: SecurityException) {
    }
}

private fun postSyncNotice(context: Context, synced: Int) {
    if (!canNotify(context)) return
    val builder = NotificationCompat.Builder(context, StudentAttendanceApp.SYNC_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_notify)
        .setContentTitle("Attendance synced")
        .setContentText("Synced $synced saved attendance ${if (synced == 1) "batch" else "batches"}.")
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setAutoCancel(true)
        .setContentIntent(contentIntent(context))
    try {
        NotificationManagerCompat.from(context).notify("offline-sync".hashCode(), builder.build())
    } catch (_: SecurityException) {
    }
}
