package com.studentattendance.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.studentattendance.app.data.AppDatabase
import com.studentattendance.app.data.AttendanceApi
import com.studentattendance.app.data.OfflineQueue
import com.studentattendance.app.data.ReadCache
import com.studentattendance.app.data.SessionStore
import com.studentattendance.app.data.SupabaseService
import com.studentattendance.app.notifications.BackgroundScheduler
import com.studentattendance.app.widgets.WidgetScheduler

class AppContainer(context: android.content.Context) {
    val store = SessionStore(context)
    val service = SupabaseService(store)
    val attendanceApi = AttendanceApi(service)
    val database = AppDatabase.get(context)
    val offlineQueue = OfflineQueue(database.pendingMarkDao(), service, service.json)
    val readCache = ReadCache(database.readCacheDao(), service.json)
}

class StudentAttendanceApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannel()
        BackgroundScheduler.schedulePeriodic(this)
        WidgetScheduler.schedulePeriodic(this)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Attendance alerts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Attendance warnings, disputes and notices from your section."
            }
            manager.createNotificationChannel(channel)
            val syncChannel = NotificationChannel(
                SYNC_CHANNEL_ID,
                "Saved attendance sync",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Updates when attendance saved offline has been synced."
            }
            manager.createNotificationChannel(syncChannel)
        }
    }

    companion object {
        const val ALERT_CHANNEL_ID = "alerts"
        const val SYNC_CHANNEL_ID = "sync"
    }
}
