package com.studentattendance.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.Holiday
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.MONTHS
import com.studentattendance.app.util.WEEKDAYS_SHORT
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.isoDayOfWeek
import com.studentattendance.app.util.monthGrid
import com.studentattendance.app.util.statusLabel
import java.time.YearMonth

data class CalendarSessionItem(
    val id: String,
    val date: String,
    val periodNo: Int,
    val startTime: String? = null,
    val endTime: String? = null,
    val room: String? = null,
    val status: String = "held",
    val isSubstitute: Boolean = false,
    val subjectId: String = "",
    val sectionId: String = "",
    val subjectName: String? = null,
    val subjectCode: String? = null,
    val attendanceStatus: String? = null,
)

data class SessionMarkSummary(
    val present: Int = 0,
    val absent: Int = 0,
    val od: Int = 0,
    val medical: Int = 0,
    val total: Int = 0,
)

fun monthBounds(month: String): Pair<String, String> {
    val ym = try {
        YearMonth.parse(month)
    } catch (_: Throwable) {
        YearMonth.now()
    }
    return ym.atDay(1).toString() to ym.atEndOfMonth().toString()
}

fun addMonths(month: String, delta: Int): String {
    val ym = try {
        YearMonth.parse(month)
    } catch (_: Throwable) {
        YearMonth.now()
    }
    return ym.plusMonths(delta.toLong()).toString()
}

fun monthLabel(month: String): String {
    val ym = try {
        YearMonth.parse(month)
    } catch (_: Throwable) {
        YearMonth.now()
    }
    val index = (ym.monthValue - 1).coerceIn(0, 11)
    return "${MONTHS[index]} ${ym.year}"
}

private fun statusTone(status: String): String = when (status) {
    "present" -> "safe"
    "absent" -> "danger"
    else -> "accent"
}

@Composable
fun MonthCalendar(
    month: String,
    onMonthChange: (String) -> Unit,
    today: String,
    sessions: List<CalendarSessionItem>,
    timetable: List<TimetableSlot>,
    subjects: List<Subject>,
    holidays: List<Holiday>,
    sessionMarks: Map<String, SessionMarkSummary>? = null,
    showStudentStatus: Boolean = false,
    loading: Boolean = false,
) {
    val c = AppTheme.colors
    val initialSelected = if (today.startsWith(month)) today else "$month-01"
    var selectedDate by remember { mutableStateOf(initialSelected) }
    val selected = when {
        selectedDate.startsWith(month) -> selectedDate
        today.startsWith(month) -> today
        else -> "$month-01"
    }
    val year = month.substringBefore('-').toIntOrNull() ?: 2026
    val monthIndex = (month.substringAfter('-').take(2).toIntOrNull() ?: 1) - 1
    val cells = remember(month) { monthGrid(year, monthIndex) }
    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }

    val sessionsByDate = remember(sessions) {
        sessions.groupBy { it.date }.mapValues { (_, list) -> list.sortedBy { it.periodNo } }
    }
    val holidaysByDate = remember(holidays) { holidays.groupBy { it.date } }
    val slotsByDay = remember(timetable) {
        timetable.groupBy { it.dayOfWeek }.mapValues { (_, list) -> list.sortedBy { it.periodNo } }
    }

    val daySessions = sessionsByDate[selected] ?: emptyList()
    val dayHolidays = holidaysByDate[selected] ?: emptyList()
    val daySlots = slotsByDay[isoDayOfWeek(selected)] ?: emptyList()
    val unscheduledSlots = daySlots.filter { slot ->
        daySessions.none { it.periodNo == slot.periodNo && it.subjectId == slot.subjectId }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        monthLabel(month),
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = c.ink,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CalendarNavButton(Icons.Rounded.ChevronLeft, "Previous month") {
                            onMonthChange(addMonths(month, -1))
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .border(1.dp, c.line, RoundedCornerShape(999.dp))
                                .clickable {
                                    onMonthChange(today.take(7))
                                    selectedDate = today
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text("Today", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = c.ink2)
                        }
                        CalendarNavButton(Icons.Rounded.ChevronRight, "Next month") {
                            onMonthChange(addMonths(month, 1))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        WEEKDAYS_SHORT.forEach { day ->
                            Text(
                                day,
                                modifier = Modifier.weight(1f).padding(vertical = 3.dp),
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                color = c.muted,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    cells.chunked(7).forEach { week ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            week.forEachIndexed { col, cell ->
                                val date = cell.iso
                                if (date == null) {
                                    Box(Modifier.weight(1f).height(62.dp))
                                } else {
                                    val dayHolidaysForCell = holidaysByDate[date] ?: emptyList()
                                    val daySessionsForCell = sessionsByDate[date] ?: emptyList()
                                    val absent = daySessionsForCell.any { it.attendanceStatus == "absent" }
                                    val present = daySessionsForCell.any {
                                        it.attendanceStatus == "present" || it.attendanceStatus == "od" || it.attendanceStatus == "medical"
                                    }
                                    val heldCount = daySessionsForCell.count { it.status == "held" }
                                    val cancelledCount = daySessionsForCell.count { it.status == "cancelled" }
                                    val isToday = date == today
                                    val isSelected = date == selected
                                    val isWeekend = col >= 5
                                    val bg = when {
                                        isSelected -> c.accentSoft
                                        dayHolidaysForCell.isNotEmpty() -> c.warningSoft.copy(alpha = 0.6f)
                                        else -> Color.Transparent
                                    }
                                    val borderColor = when {
                                        isSelected -> c.accent
                                        dayHolidaysForCell.isNotEmpty() -> c.warning.copy(alpha = 0.4f)
                                        isToday -> c.accent.copy(alpha = 0.45f)
                                        else -> Color.Transparent
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(62.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(bg)
                                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                            .clickable { selectedDate = date }
                                            .padding(horizontal = 3.dp, vertical = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            cell.day?.toString() ?: "",
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = if (isToday) c.accent else if (isWeekend && !isSelected) c.muted else c.ink,
                                        )
                                        if (dayHolidaysForCell.isNotEmpty()) {
                                            Text(
                                                dayHolidaysForCell.first().title,
                                                fontFamily = BodyFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 8.sp,
                                                lineHeight = 10.sp,
                                                color = c.warning,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(Modifier.weight(1f))
                                        if (daySessionsForCell.isNotEmpty()) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                                if (heldCount > 0) {
                                                    val heldBg = when {
                                                        absent -> c.dangerSoft
                                                        present -> c.safeSoft
                                                        else -> c.accentSoft
                                                    }
                                                    val heldColor = when {
                                                        absent -> c.danger
                                                        present -> c.safe
                                                        else -> c.accent
                                                    }
                                                    CountPill(heldCount.toString(), heldBg, heldColor)
                                                }
                                                if (cancelledCount > 0) {
                                                    CountPill("✕", c.surface2, c.muted)
                                                }
                                                if (heldCount == 0 && cancelledCount == 0) {
                                                    CountPill(daySessionsForCell.size.toString(), c.surface2, c.muted)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                    }
                }
                if (loading) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    Text(
                        "Loading this month.",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        color = c.muted,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
            Column {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        formatDate(selected, "long"),
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = c.ink,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        when {
                            dayHolidays.isNotEmpty() -> "Holiday"
                            daySessions.isNotEmpty() -> "${daySessions.size} ${if (daySessions.size == 1) "class" else "classes"} recorded"
                            else -> "No classes recorded for this day"
                        },
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        color = c.muted,
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (dayHolidays.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            dayHolidays.forEach { holiday ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(c.warningSoft)
                                        .border(1.dp, c.warning.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Badge("Holiday", tone = "warning")
                                    Text(
                                        holiday.title,
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = c.ink,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        if (holiday.sectionId != null) "Section" else "All sections",
                                        fontFamily = BodyFont,
                                        fontSize = 11.sp,
                                        color = c.muted,
                                    )
                                }
                            }
                        }
                    }

                    if (daySessions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            daySessions.forEach { session ->
                                val marks = sessionMarks?.get(session.id)
                                CalendarSessionRow(
                                    session = session,
                                    marks = marks,
                                    showStudentStatus = showStudentStatus,
                                )
                            }
                        }
                    } else if (dayHolidays.isEmpty()) {
                        Text("No recorded classes on this day.", fontFamily = BodyFont, fontSize = 14.sp, color = c.muted)
                    }

                    if (unscheduledSlots.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "TIMETABLE · SCHEDULED CLASSES",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = c.muted,
                            )
                            unscheduledSlots.forEach { slot ->
                                val subject = subjectMap[slot.subjectId]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.dp, c.line, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            subject?.name ?: "Class",
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = c.ink,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            buildString {
                                                append("P${slot.periodNo}")
                                                val range = formatTimeRange(slot.startTime, slot.endTime)
                                                if (range.isNotBlank()) append(" · $range")
                                                if (!slot.room.isNullOrBlank()) append(" · ${slot.room}")
                                            },
                                            fontFamily = BodyFont,
                                            fontSize = 12.sp,
                                            color = c.muted,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Badge("Scheduled", tone = "outline")
                                }
                            }
                        }
                    }
                }
            }
        }

        Text(
            "Showing ${formatDate(monthBounds(month).first, "short")} to ${formatDate(monthBounds(month).second, "short")}. " +
                "Use the arrows to browse months; select any day to see its classes, marks and holidays.",
            fontFamily = BodyFont,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = c.muted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun CalendarNavButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .border(1.dp, c.line, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = c.ink2, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun CountPill(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(bg).padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 9.sp, color = fg, lineHeight = 11.sp)
    }
}

@Composable
private fun CalendarSessionRow(
    session: CalendarSessionItem,
    marks: SessionMarkSummary?,
    showStudentStatus: Boolean,
) {
    val c = AppTheme.colors
    val cancelled = session.status != "held"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (cancelled) c.surface2.copy(alpha = 0.6f) else c.surface)
            .border(1.dp, c.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        session.subjectName ?: "Class",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = if (cancelled) c.muted else c.ink,
                    )
                    if (!session.subjectCode.isNullOrBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(session.subjectCode ?: "", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = c.muted)
                    }
                    if (session.isSubstitute) {
                        Spacer(Modifier.width(6.dp))
                        Badge("Substitute", tone = "accent")
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    buildString {
                        append("P${session.periodNo}")
                        val range = formatTimeRange(session.startTime, session.endTime)
                        if (range.isNotBlank()) append(" · $range")
                        if (!session.room.isNullOrBlank()) append(" · ${session.room}")
                    },
                    fontFamily = MonoFont,
                    fontSize = 11.sp,
                    color = c.muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (cancelled) {
                    Badge(if (session.status == "holiday") "Holiday" else "Cancelled", tone = "neutral")
                } else if (showStudentStatus) {
                    val status = session.attendanceStatus
                    if (status != null) {
                        Badge(statusLabel(status).lowercase(), tone = statusTone(status), dot = true)
                    } else {
                        Badge("Not marked", tone = "neutral")
                    }
                } else if (marks != null) {
                    if (marks.total > 0) {
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Badge("${marks.present} present", tone = "safe")
                                if (marks.absent > 0) Badge("${marks.absent} absent", tone = "danger")
                            }
                            if (marks.od + marks.medical > 0) {
                                Badge("${marks.od + marks.medical} OD/medical", tone = "accent")
                            }
                        }
                    } else {
                        Badge("No marks yet", tone = "neutral")
                    }
                } else {
                    Badge("Held", tone = "safe", dot = true)
                }
            }
        }
        if (marks != null && marks.total > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                "${marks.total} ${if (marks.total == 1) "student" else "students"} marked",
                fontFamily = BodyFont,
                fontSize = 11.sp,
                color = c.muted,
            )
        }
    }
}
