package com.studentattendance.app.ui.screens.student

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.Holiday
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.WEEKDAYS
import com.studentattendance.app.util.WEEKDAYS_SHORT
import com.studentattendance.app.util.addDays
import com.studentattendance.app.util.endOfWeek
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.isoDayOfWeek
import com.studentattendance.app.util.startOfWeek
import com.studentattendance.app.util.todayIn

// ---------------------------------------------------------------------------
// Student Timetable
// ---------------------------------------------------------------------------

@Composable
fun StudentTimetableScreen(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val profile = state.profile
    val sectionId = profile?.sectionId
    val tz = state.settings.timezone
    val today = todayIn(tz)
    val todayDow = isoDayOfWeek(today)
    var selectedDay by remember { mutableIntStateOf(todayDow) }

    val timetableHandle = useAsync("timetable", sectionId, state.dataVersion) {
        if (sectionId == null) emptyList() else vm.api.fetchTimetable(sectionId)
    }
    val subjectsHandle = useAsync("timetable-subjects", sectionId, state.dataVersion) {
        if (sectionId == null) emptyList() else vm.api.fetchSubjects(sectionId, false)
    }
    val holidaysHandle = useAsync("timetable-holidays", state.dataVersion) {
        try {
            vm.api.fetchHolidays()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    ScreenColumn {
        PageHeading(
            eyebrow = "Weekly schedule",
            title = "Timetable",
            subtitle = if (profile?.sectionId != null) "Your section’s regular weekly classes. The period that is happening today is highlighted." else "Join a section to see your timetable.",
        )

        when {
            timetableHandle.state is Async.Loading || subjectsHandle.state is Async.Loading -> LoadingCards(2)
            timetableHandle.state is Async.Failure -> ErrorState(message = "Your timetable could not be loaded.", onRetry = timetableHandle.reload)
            else -> {
                val timetable = timetableHandle.dataOrNull ?: emptyList()
                val subjects = subjectsHandle.dataOrNull ?: emptyList()
                val holidays = holidaysHandle.dataOrNull ?: emptyList()
                val subjectMap = subjects.associateBy { it.id }
                val byDay: Map<Int, List<TimetableSlot>> = (1..7).associateWith { d ->
                    timetable.filter { it.dayOfWeek == d }.sortedBy { it.periodNo }
                }
                val weekHasNoClasses = byDay.values.all { it.isEmpty() }
                val weekEnd = endOfWeek(today)
                val upcomingHolidays = holidays.filter { it.date >= today && it.date <= weekEnd && (it.sectionId == null || it.sectionId == sectionId) }
                val selectedDate = addDays(startOfWeek(today), (selectedDay - 1).toLong())
                val selectedHoliday = upcomingHolidays.firstOrNull { it.date == selectedDate && (it.sectionId == null || it.sectionId == sectionId) }
                val selectedSlots = byDay[selectedDay] ?: emptyList()

                if (weekHasNoClasses) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyState(
                            icon = Icons.Outlined.CalendarMonth,
                            title = "No timetable published yet",
                            description = "Once your CR, LR or admin adds the weekly timetable for your section, it will show up here.",
                        )
                    }
                } else {
                    if (upcomingHolidays.isNotEmpty()) {
                        SectionTitle(title = "Holidays this week")
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            upcomingHolidays.forEach { holiday ->
                                AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.warningSoft),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Outlined.Coffee, contentDescription = null, tint = c.warning, modifier = Modifier.size(20.dp))
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text(holiday.title, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                                            Text(formatDate(holiday.date, "weekday"), fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }

                    // Day picker
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WEEKDAYS_SHORT.forEachIndexed { index, label ->
                            val day = index + 1
                            val active = day == selectedDay
                            val count = byDay[day]?.size ?: 0
                            Column(
                                modifier = Modifier
                                    .width(68.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) c.accent else c.surface)
                                    .border(1.dp, if (active) c.accent else c.line, RoundedCornerShape(12.dp))
                                    .clickable { selectedDay = day }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(label, fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (active) c.accentInk else c.ink2)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (day == todayDow) "Today" else if (count == 0) "Free" else "$count ${if (count == 1) "class" else "classes"}",
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    color = if (active) c.accentInk.copy(alpha = 0.85f) else c.muted,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    SectionTitle(
                        title = WEEKDAYS[selectedDay - 1],
                        subtitle = if (selectedDay == todayDow) "Today · ${formatDate(selectedDate, "medium")}" else formatDate(selectedDate, "medium"),
                    )
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        when {
                            selectedHoliday != null -> EmptyState(icon = Icons.Outlined.Coffee, title = "Holiday — ${selectedHoliday.title}", description = "No classes are held on this day.")
                            selectedSlots.isEmpty() -> EmptyState(
                                icon = Icons.Outlined.CalendarMonth,
                                title = "No classes scheduled",
                                description = "${WEEKDAYS[selectedDay - 1]} is free on your timetable.",
                            )
                            else -> Column {
                                selectedSlots.forEachIndexed { index, slot ->
                                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                                    TimetableSlotRow(slot, subjectMap[slot.subjectId])
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    SectionTitle(title = "Whole week", subtitle = "Regular periods for Monday to Sunday.")
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        WEEKDAYS_SHORT.forEachIndexed { index, label ->
                            val day = index + 1
                            val slots = byDay[day] ?: emptyList()
                            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(label, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                                    if (day == todayDow) Badge("Today", tone = "accent")
                                }
                                Spacer(Modifier.height(6.dp))
                                if (slots.isEmpty()) {
                                    Text("Free", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        slots.forEach { slot ->
                                            val subject = subjectMap[slot.subjectId]
                                            Column(
                                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                                    .background(if (day == todayDow) c.accentSoft else c.surface2)
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                            ) {
                                                Text(subject?.code ?: "P${slot.periodNo}", fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = c.ink)
                                                Text(subject?.name ?: "Class", fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text(formatTimeRange(slot.startTime, slot.endTime), fontFamily = BodyFont, fontSize = 11.sp, color = c.muted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimetableSlotRow(slot: TimetableSlot, subject: Subject?) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeriodBadge(slot.periodNo)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(subject?.name ?: "Class", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                if (subject != null) Badge(subject.code, tone = "outline")
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                MetaLine(Icons.Outlined.Schedule, formatTimeRange(slot.startTime, slot.endTime))
                if (!slot.room.isNullOrBlank()) MetaLine(Icons.Outlined.LocationOn, slot.room ?: "")
                if (!subject?.facultyName.isNullOrBlank()) MetaLine(Icons.Outlined.Person, subject?.facultyName ?: "")
            }
        }
    }
}
