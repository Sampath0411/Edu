package com.studentattendance.app.ui.screens.student

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.ClassSession
import com.studentattendance.app.data.Holiday
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.ProgressBar
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.riskColorFor
import com.studentattendance.app.ui.theme.riskSoftFor
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.greetingFor
import com.studentattendance.app.util.isoDayOfWeek
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.statusHeadline
import com.studentattendance.app.util.summarise
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Student Home
// ---------------------------------------------------------------------------

@Composable
fun StudentHomeScreen(vm: AppViewModel, state: AppUiState, go: (String) -> Unit) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val profile = state.profile
    val sectionId = profile?.sectionId
    val tz = state.settings.timezone
    val today = todayIn(tz)
    val greeting = greetingFor(tz)
    val firstName = profile?.fullName?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.takeIf { it.isNotEmpty() } ?: "there"

    val attendanceHandle = useAsync("my-attendance", profile?.id, state.dataVersion, tz) { vm.api.fetchMyAttendance() }
    val timetableHandle = useAsync("home-timetable", sectionId, state.dataVersion) {
        if (sectionId == null) emptyList() else vm.api.fetchTimetable(sectionId)
    }
    val subjectsHandle = useAsync("home-subjects", sectionId, state.dataVersion) {
        if (sectionId == null) emptyList() else vm.api.fetchSubjects(sectionId, true)
    }
    val holidaysHandle = useAsync("holidays", state.dataVersion) {
        try {
            vm.api.fetchHolidays()
        } catch (_: Throwable) {
            emptyList()
        }
    }
    val sessionsHandle = useAsync("home-sessions", sectionId, today, state.dataVersion) {
        if (sectionId == null) emptyList() else vm.api.fetchSectionSessions(sectionId, today, today)
    }
    val notificationsHandle = useAsync("home-notifications", profile?.id, state.dataVersion) {
        try {
            vm.api.fetchNotifications()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    var quickBusy by remember { mutableStateOf(false) }
    var quickError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val quickOn = profile != null && state.quickLogin?.regNo == profile.regNo

    ScreenColumn {
        when (val a = attendanceHandle.state) {
            Async.Loading -> {
                PageHeading(eyebrow = formatDate(today, "long"), title = "$greeting, $firstName")
                LoadingCards(count = 3)
            }
            is Async.Failure -> {
                PageHeading(eyebrow = formatDate(today, "long"), title = "$greeting, $firstName")
                ErrorState(message = "Your attendance could not be loaded.", onRetry = attendanceHandle.reload)
            }
            is Async.Success -> {
                val att = a.data
                val thresholds = thresholdOf(att, state)
                val summary = summarise(att.overall.attended, att.overall.total, thresholds)
                val danger = thresholds.danger
                val heroState = summary.state
                val heroColor = riskColorFor(heroState)
                val heroSoft = riskSoftFor(heroState)

                val holidays = holidaysHandle.dataOrNull ?: emptyList()
                val holiday = holidays.firstOrNull { it.date == today && (it.sectionId == null || it.sectionId == sectionId) }
                val timetable = timetableHandle.dataOrNull ?: emptyList()
                val subjects = subjectsHandle.dataOrNull ?: emptyList()
                val sessions = sessionsHandle.dataOrNull ?: emptyList()
                val notifications = notificationsHandle.dataOrNull ?: emptyList()
                val unreadAlert = notifications.firstOrNull { it.readAt == null && it.type != "daily_reminder" }
                val subjectMap = subjects.associateBy { it.id }
                val sessionByPeriod = sessions.associateBy { it.periodNo }
                val todaySlots = timetable.filter { it.dayOfWeek == isoDayOfWeek(today) }.sortedBy { it.periodNo }

                PageHeading(
                    eyebrow = formatDate(today, "long"),
                    title = "$greeting, $firstName",
                    subtitle = if (att.overall.total > 0) "Here is where your attendance stands right now." else "Your attendance will appear here as soon as your first class is marked.",
                )

                if (unreadAlert != null) {
                    val tone = if (unreadAlert.type == "attendance_danger") "danger" else "warning"
                    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp, onClick = { go("notifications") }) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                                    .background(com.studentattendance.app.ui.theme.riskSoft(tone)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Outlined.Notifications, contentDescription = null, tint = com.studentattendance.app.ui.theme.riskColor(tone), modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(unreadAlert.title, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                                Spacer(Modifier.height(2.dp))
                                Text(unreadAlert.body, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = c.muted, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // Fingerprint sign-in prompt: shown only until quick sign-in is set up.
                if (!quickOn) {
                AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (quickOn) c.accentSoft else c.surface2),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = if (quickOn) c.accent else c.muted, modifier = Modifier.size(25.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (quickOn) "Fingerprint sign-in is on" else "Sign in faster next time",
                                    fontFamily = DisplayFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 18.sp,
                                    color = c.ink,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (quickOn) {
                                    Spacer(Modifier.width(8.dp))
                                    Badge("Ready", tone = "accent", dot = true)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (quickOn) {
                                    "Next time you sign in, just tap \"Continue as ${profile?.regNo}\" on the sign-in screen. No password needed - your fingerprint, face or screen lock unlocks a private device token."
                                } else {
                                    "Turn on one-tap fingerprint sign-in for this device. Next time you just tap \"Continue as ${profile?.regNo ?: ""}\" - no password needed."
                                },
                                fontFamily = BodyFont,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = c.muted,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (quickOn) {
                        LinkAction("Manage", Icons.Outlined.ArrowForward) { go("settings") }
                    } else {
                        AppButton(
                            text = "Turn on fingerprint sign-in",
                            onClick = {
                                quickBusy = true
                                quickError = null
                                scope.launch {
                                    try {
                                        vm.enableQuickSignInNow()
                                        vm.toast("Fingerprint sign-in is on. Next time tap Continue as ${profile?.regNo}.")
                                    } catch (e: Throwable) {
                                        quickError = errorMessage(e, "Could not turn on fingerprint sign-in. Please try again.")
                                    } finally {
                                        quickBusy = false
                                    }
                                }
                            },
                            icon = Icons.Outlined.Fingerprint,
                            loading = quickBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (quickError != null) {
                        Spacer(Modifier.height(10.dp))
                        Notice(quickError ?: "", tone = "danger")
                    }
                }
                }

                Spacer(Modifier.height(22.dp))

                // Hero
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        Text(
                            "OVERALL ATTENDANCE",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 1.3.sp,
                            color = c.muted,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                formatPercent(summary.percent),
                                fontFamily = DisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 58.sp,
                                lineHeight = 58.sp,
                                color = heroColor,
                            )
                            Spacer(Modifier.width(12.dp))
                            Box(Modifier.padding(bottom = 6.dp)) {
                                RiskPill(state = heroState, percent = summary.percent)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        ProgressBar(state = heroState, percent = summary.percent)
                        Spacer(Modifier.height(12.dp))
                        Row {
                            Text("${summary.attended}", fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = c.ink)
                            Text(" attended out of ", fontFamily = BodyFont, fontSize = 14.sp, color = c.ink2)
                            Text("${summary.total}", fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = c.ink)
                            Text(" held · ", fontFamily = BodyFont, fontSize = 14.sp, color = c.ink2)
                            Text("${summary.missed}", fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = c.ink)
                            Text(" missed", fontFamily = BodyFont, fontSize = 14.sp, color = c.ink2)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (att.excusedCountsPresent) "OD and medical leave count as present." else "OD and medical leave do not count as present right now.",
                            fontFamily = BodyFont,
                            fontSize = 13.sp,
                            color = c.muted,
                        )

                        Spacer(Modifier.height(16.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(heroSoft).padding(16.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    when (heroState) {
                                        RiskState.SAFE -> Icons.Outlined.CheckCircle
                                        RiskState.NEUTRAL -> Icons.Outlined.Schedule
                                        else -> Icons.Outlined.CalendarMonth
                                    },
                                    contentDescription = null,
                                    tint = heroColor,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    when (heroState) {
                                        RiskState.SAFE -> "YOU HAVE ROOM TO BREATHE"
                                        RiskState.NEUTRAL -> "NOT ENOUGH DATA YET"
                                        else -> "TIME TO BUCKLE DOWN"
                                    },
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 0.5.sp,
                                    color = heroColor,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                when (heroState) {
                                    RiskState.SAFE -> summary.canSkip.toString()
                                    RiskState.NEUTRAL -> "—"
                                    RiskState.WARNING -> summary.toSafe.toString()
                                    RiskState.DANGER -> summary.mustAttend.toString()
                                },
                                fontFamily = DisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 38.sp,
                                lineHeight = 38.sp,
                                color = heroColor,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                when (heroState) {
                                    RiskState.SAFE -> "${if (summary.canSkip == 1) "class" else "classes"} you can still skip and stay at or above ${danger.toInt()}%."
                                    RiskState.NEUTRAL -> "Once a class is held and marked, you will see how many you can skip or must attend."
                                    RiskState.WARNING -> "${if (summary.toSafe == 1) "class" else "classes"} to attend next to reach the safe band (${thresholds.warning.toInt()}%)."
                                    RiskState.DANGER -> "${if (summary.mustAttend == 1) "class" else "classes"} you must attend next to climb back to ${danger.toInt()}% or above."
                                },
                                fontFamily = BodyFont,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = c.ink2,
                            )
                            if (heroState != RiskState.NEUTRAL) {
                                Spacer(Modifier.height(10.dp))
                                Box(Modifier.fillMaxWidth().height(1.dp).background(heroColor.copy(alpha = 0.18f)))
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    statusHeadline(summary, danger.toInt(), thresholds.warning.toInt()) + ".",
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = c.ink2,
                                )
                            }
                        }
                    }
                    // Legend
                    Column(
                        modifier = Modifier.fillMaxWidth().background(c.bgTint.copy(alpha = 0.5f)).padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LegendLine(c.safe, "Safe: ${thresholds.warning.toInt()}% and above")
                        LegendLine(c.warning, "Warning: ${danger.toInt()}% to just below ${thresholds.warning.toInt()}%")
                        LegendLine(c.danger, "At risk: below ${danger.toInt()}%")
                    }
                }

                Spacer(Modifier.height(26.dp))

                // Today
                SectionTitle(
                    title = "Today's classes",
                    subtitle = holiday?.title ?: formatDate(today, "weekday"),
                    action = { LinkAction("Full timetable", Icons.Outlined.ArrowForward) { go("timetable") } },
                )
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    if (holiday != null) {
                        EmptyState(icon = Icons.Outlined.Coffee, title = "Holiday — ${holiday.title}", description = "No classes today. Enjoy the break.")
                    } else if (todaySlots.isEmpty()) {
                        EmptyState(icon = Icons.Outlined.Coffee, title = "No classes scheduled today", description = "Check the timetable for the rest of the week.")
                    } else {
                        Column {
                            todaySlots.forEachIndexed { index, slot ->
                                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                                TodaySlotRow(slot, subjectMap[slot.subjectId], sessionByPeriod[slot.periodNo])
                            }
                        }
                    }
                }

                Spacer(Modifier.height(26.dp))

                // By subject
                SectionTitle(
                    title = "By subject",
                    subtitle = "Where every subject stands this term",
                    action = { LinkAction("View history", Icons.Outlined.ArrowForward) { go("attendance") } },
                )
                if (att.subjects.isEmpty()) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyState(icon = Icons.Outlined.Book, title = "No subjects yet", description = "Your section's subjects will appear here once they are set up.")
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        orderedSubjects(att.subjects).forEach { subject ->
                            val percent = attendancePercentRounded(subject.attended, subject.total)
                            val st = riskState(subject.attended, subject.total, thresholds)
                            val sub = summarise(subject.attended, subject.total, thresholds)
                            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Badge(subject.code, tone = "outline")
                                            if (!subject.isCurrent) Badge("Previous section", tone = "neutral")
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(subject.name, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, color = c.ink)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    if (st == RiskState.NEUTRAL) {
                                        Badge("No classes yet", tone = "neutral")
                                    } else {
                                        Text(formatPercent(percent), fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = riskColorFor(st))
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                ProgressBar(state = st, percent = percent)
                                Spacer(Modifier.height(10.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${subject.attended}/${subject.total} attended · ${subject.missed} missed",
                                        fontFamily = BodyFont,
                                        fontSize = 13.sp,
                                        color = c.muted,
                                    )
                                    if (st != RiskState.NEUTRAL) {
                                        Text(
                                            when (st) {
                                                RiskState.SAFE -> "Can skip ${sub.canSkip}"
                                                RiskState.WARNING -> "Attend ${sub.toSafe} to reach ${thresholds.warning.toInt()}%"
                                                else -> "Attend ${sub.mustAttend} to reach ${danger.toInt()}%"
                                            },
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = riskColorFor(st),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (att.overall.total > 0) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = c.accent, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Only held classes are counted. Cancelled classes and holidays never affect your percentage.",
                            fontFamily = BodyFont,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = c.muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendLine(color: androidx.compose.ui.graphics.Color, text: String) {
    val c = AppTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
    }
}

@Composable
private fun TodaySlotRow(slot: TimetableSlot, subject: Subject?, session: ClassSession?) {
    val c = AppTheme.colors
    val cancelled = session?.status == "cancelled" || session?.status == "holiday"
    val held = session?.status == "held"
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeriodBadge(slot.periodNo)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    subject?.name ?: "Class",
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = if (cancelled) c.muted else c.ink,
                    textDecoration = if (cancelled) TextDecoration.LineThrough else null,
                )
                if (subject != null) Badge(subject.code, tone = "outline")
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                MetaLine(Icons.Outlined.Schedule, formatTimeRange(slot.startTime, slot.endTime))
                if (!slot.room.isNullOrBlank()) MetaLine(Icons.Outlined.LocationOn, slot.room ?: "")
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            held -> Badge("Held", tone = "neutral")
            cancelled -> Badge("Cancelled", tone = "warning")
            else -> Badge("Upcoming", tone = "accent", dot = true)
        }
    }
}
