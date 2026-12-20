package com.studentattendance.app.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.studentattendance.app.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class TimetableWidgetProvider : AppWidgetProvider() {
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
            val ids = manager.getAppWidgetIds(ComponentName(context, TimetableWidgetProvider::class.java))
            ids.forEach { id -> manager.updateAppWidget(id, buildViews(context)) }
        }

        fun buildViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_timetable)
            val today = LocalDate.now()
            val dayName = today.format(DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.getDefault()))
            views.setTextViewText(R.id.widget_timetable_day, dayName)

            val snapshot = WidgetDataStore.read(context)
            val slots = snapshot?.let { WidgetDataStore.todaySlots(it, today) } ?: emptyList()
            val body = when {
                snapshot == null -> "Open the app to sign in and load your timetable."
                slots.isEmpty() -> "No classes scheduled today. Enjoy the break!"
                else -> slots.take(6).joinToString("\n") { slot ->
                    val time = if (slot.startTime.isNotBlank()) slot.startTime else "P${slot.periodNo}"
                    val room = slot.room?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                    "$time  ${slot.subject}$room"
                } + if (slots.size > 6) "\n+${slots.size - 6} more classes" else ""
            }
            views.setTextViewText(R.id.widget_timetable_body, body)
            views.setTextViewText(R.id.widget_timetable_updated, widgetUpdatedLabel(snapshot?.updatedAt ?: 0L))
            views.setOnClickPendingIntent(R.id.widget_timetable_root, openAppIntent(context, 1002))
            return views
        }
    }
}
