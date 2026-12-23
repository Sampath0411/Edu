package com.studentattendance.app.notifications

import android.content.Context
import com.studentattendance.app.data.AttendanceApi
import com.studentattendance.app.data.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Shared notification sync used by both the foreground 15s poll and the
 * WorkManager background worker. New unread alerts arriving after the first
 * initialised poll post a local heads-up notification; the first poll for a
 * user only records existing alerts so signing in never replays old ones.
 */
object NotificationSync {
    private val mutex = Mutex()

    suspend fun sync(
        context: Context,
        api: AttendanceApi,
        store: SessionStore,
        userId: String,
        notifyNew: Boolean = true,
    ): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = api.fetchNotifications().filter { it.profileId == userId || it.profileId.isBlank() }
            val known = store.seenNotificationIds
            val initialized = store.notificationPollInitialized && store.notificationPollUserId == userId
            if (initialized && notifyNew) {
                val fresh = all
                    .filter { it.id !in known && it.readAt == null }
                    .sortedBy { it.createdAt }
                fresh.forEach { postAlert(context.applicationContext, it) }
            }
            val allIds = all.map { it.id }
            val seenBefore = known.filter { it !in allIds }
            store.seenNotificationIds = (allIds + seenBefore).take(200).toSet()
            store.notificationPollUserId = userId
            store.notificationPollInitialized = true
            all.count { it.readAt == null }
        }
    }
}
