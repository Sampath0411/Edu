package com.studentattendance.app.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.studentattendance.app.MainActivity
import com.studentattendance.app.R
import kotlin.math.roundToInt

class AttendanceWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, buildViews(context)) }
        WidgetScheduler.refresh(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetScheduler.refresh(context)
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, AttendanceWidgetProvider::class.java))
            ids.forEach { id -> manager.updateAppWidget(id, buildViews(context)) }
        }

        fun buildViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_attendance)
            val snapshot = WidgetDataStore.read(context)
            if (snapshot == null) {
                views.setTextViewText(R.id.widget_attendance_percent, "—")
                views.setTextViewText(R.id.widget_attendance_detail, "Open the app to sign in and sync your attendance.")
                views.setTextViewText(R.id.widget_attendance_updated, "")
                views.setProgressBar(R.id.widget_attendance_progress, 100, 0, false)
            } else {
                val hasClasses = snapshot.total > 0
                val percent = if (hasClasses) (snapshot.attended * 100.0 / snapshot.total).roundToInt() else 0
                views.setTextViewText(
                    R.id.widget_attendance_percent,
                    if (hasClasses) "$percent%" else "No classes yet",
                )
                views.setTextViewText(
                    R.id.widget_attendance_detail,
                    if (hasClasses) {
                        "${snapshot.attended} of ${snapshot.total} classes attended · target ${snapshot.threshold}%"
                    } else {
                        "Your attendance appears here after your first class."
                    },
                )
                views.setTextViewText(
                    R.id.widget_attendance_updated,
                    listOf(snapshot.regNo, widgetUpdatedLabel(snapshot.updatedAt)).filter { it.isNotBlank() }.joinToString(" · "),
                )
                views.setProgressBar(R.id.widget_attendance_progress, 100, percent.coerceIn(0, 100), false)
                views.setViewVisibility(R.id.widget_attendance_progress, View.VISIBLE)
            }
            views.setOnClickPendingIntent(R.id.widget_attendance_root, openAppIntent(context, 1001))
            return views
        }
    }
}

internal fun widgetUpdatedLabel(updatedAt: Long): String {
    if (updatedAt <= 0L) return ""
    val minutes = ((System.currentTimeMillis() - updatedAt) / 60_000L).coerceAtLeast(0L)
    return when {
        minutes < 1 -> "Updated just now"
        minutes < 60 -> "Updated ${minutes}m ago"
        minutes < 24 * 60 -> "Updated ${minutes / 60}h ago"
        else -> "Updated ${minutes / (24 * 60)}d ago"
    }
}

internal fun openAppIntent(context: Context, requestCode: Int): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
