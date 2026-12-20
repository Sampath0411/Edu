package com.studentattendance.app.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.ClassSession
import com.studentattendance.app.data.HistorySession
import com.studentattendance.app.data.Holiday
import com.studentattendance.app.data.MyAttendance
import com.studentattendance.app.data.NotificationItem
import com.studentattendance.app.data.StudentDisputeRow
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.SubjectAttendance
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.ProgressBar
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.StatusPill
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.riskColorFor
import com.studentattendance.app.ui.theme.riskSoftFor
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.WEEKDAYS
import com.studentattendance.app.util.WEEKDAYS_SHORT
import com.studentattendance.app.util.addDays
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.endOfWeek
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.formatTimestamp
import com.studentattendance.app.util.greetingFor
import com.studentattendance.app.util.isoDayOfWeek
import com.studentattendance.app.util.relativeDayLabel
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.startOfWeek
import com.studentattendance.app.util.statusHeadline
import com.studentattendance.app.util.statusLabel
import com.studentattendance.app.util.summarise
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.launch

@Composable
private fun LinkAction(text: String, icon: ImageVector? = null, onClick: () -> Unit) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = c.accent)
        if (icon != null) {
            Spacer(Modifier.width(3.dp))
            Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun PeriodBadge(period: Int) {
    val c = AppTheme.colors
    Column(
        modifier = Modifier.width(54.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("PERIOD", fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 9.sp, letterSpacing = 0.8.sp, color = c.muted)
        Text(period.toString(), fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 20.sp, color = c.ink)
    }
}

@Composable
private fun MetaLine(icon: ImageVector, text: String) {
    val c = AppTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = c.muted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
    }
}

private fun thresholdOf(att: MyAttendance?, state: AppUiState): Thresholds = Thresholds(
    danger = (att?.threshold ?: state.settings.attendanceThreshold).toDouble(),
    warning = (att?.warningThreshold ?: state.settings.warningThreshold).toDouble(),
)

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

                // Quick sign-in status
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

// ---------------------------------------------------------------------------
// Student Attendance
// ---------------------------------------------------------------------------

/**
 * Subjects that actually have held classes come first (busiest first), so the
 * subjects a student cares about are not pushed below untouched ones.
 */
internal fun orderedSubjects(list: List<SubjectAttendance>): List<SubjectAttendance> =
    list.sortedWith(
        compareByDescending<SubjectAttendance> { it.total > 0 }
            .thenByDescending { it.total }
            .thenBy { it.code },
    )

@Composable
fun StudentAttendanceScreen(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val profile = state.profile
    val tz = state.settings.timezone
    val attendanceHandle = useAsync("attendance", profile?.id, state.dataVersion, tz) { vm.api.fetchMyAttendance() }
    val historyHandle = useAsync("history", profile?.id, state.dataVersion) { vm.api.fetchMyHistory() }
    val disputesHandle = useAsync("my-disputes", profile?.id, state.dataVersion) { vm.api.fetchMyDisputes() }

    var visibleCount by remember { mutableIntStateOf(40) }
    var disputeRecordId by remember { mutableStateOf<String?>(null) }
    var disputeLabel by remember { mutableStateOf("") }
    var disputeMessage by remember { mutableStateOf("") }
    var disputeError by remember { mutableStateOf<String?>(null) }
    var disputeBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val att = attendanceHandle.dataOrNull
    val thresholds = thresholdOf(att, state)
    val disputes = disputesHandle.dataOrNull ?: emptyList()
    val history = historyHandle.dataOrNull ?: emptyList()

    val pendingByRecord = remember(disputes) {
        val map = mutableMapOf<String, String>()
        for (d in disputes) {
            if (!map.containsKey(d.recordId) || d.status == "pending") map[d.recordId] = d.status
        }
        map
    }
    val disputedIds = remember(disputes) { disputes.map { it.recordId }.toSet() }

    ScreenColumn {
        PageHeading(
            eyebrow = "Your record",
            title = "Attendance",
            subtitle = "Every class that was held, newest first. If an absence looks wrong, you can dispute it with your CR or LR.",
        )

        val loading = attendanceHandle.state is Async.Loading || historyHandle.state is Async.Loading
        if (loading) {
            LoadingCards(count = 2)
        } else if (attendanceHandle.state is Async.Failure) {
            ErrorState(message = "Your attendance could not be loaded.", onRetry = attendanceHandle.reload)
        } else if (att != null) {
            // Summary
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    SummaryRow("Attended", att.overall.attended.toString(), c.safe)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    SummaryRow("Missed", att.overall.missed.toString(), c.danger)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    SummaryRow("Classes held", att.overall.total.toString(), c.ink)
                }
            }

            Spacer(Modifier.height(26.dp))
            SectionTitle(title = "Subjects", subtitle = "Including subjects from a previous section, if you moved.")
            if (att.subjects.isEmpty()) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(icon = Icons.Outlined.Book, title = "No subjects yet", description = "Your section's subjects will show up here.")
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    orderedSubjects(att.subjects).forEach { subject ->
                        val percent = attendancePercentRounded(subject.attended, subject.total)
                        val st = riskState(subject.attended, subject.total, thresholds)
                        val info = summarise(subject.attended, subject.total, thresholds)
                        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Badge(subject.code, tone = "outline")
                                        if (!subject.isCurrent) Badge("Previous section", tone = "neutral")
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(subject.name, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, color = c.ink)
                                }
                                Spacer(Modifier.width(8.dp))
                                RiskPill(state = st, percent = percent, showLabel = false)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text("${subject.attended} attended", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                                Text("${subject.missed} missed", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                                Text("${subject.total} held", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                            }
                            Spacer(Modifier.height(8.dp))
                            if (st != RiskState.NEUTRAL) {
                                Text(
                                    when (st) {
                                        RiskState.SAFE -> if (info.canSkip > 0) "You can skip ${info.canSkip} more ${if (info.canSkip == 1) "class" else "classes"} in this subject." else "Don't skip the next class in this subject."
                                        RiskState.WARNING -> "Attend the next ${info.toSafe} ${if (info.toSafe == 1) "class" else "classes"} in this subject to reach the safe band (${thresholds.warning.toInt()}%)."
                                        else -> "Attend the next ${info.mustAttend} ${if (info.mustAttend == 1) "class" else "classes"} to reach ${thresholds.danger.toInt()}%."
                                    },
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = riskColorFor(st),
                                )
                            } else {
                                Text("No held classes yet for this subject.", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(26.dp))
            SectionTitle(title = "Your disputes", subtitle = "Absences you asked your CR or LR to review.")
            when {
                disputesHandle.state is Async.Loading -> LoadingCards(1)
                disputes.isEmpty() -> AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(
                        icon = Icons.Outlined.Shield,
                        title = "No disputes yet",
                        description = "If you were present but marked absent, open the class below and tap Dispute.",
                    )
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    disputes.forEach { dispute ->
                        val session = dispute.attendanceRecords?.classSessions
                        val subject = session?.subjects?.name ?: "Class"
                        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        subject + (if (session != null) " · ${formatDate(session.date, "medium")}, period ${session.periodNo}" else ""),
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = c.ink,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text("Sent ${formatTimestamp(dispute.createdAt, tz)}", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                }
                                Spacer(Modifier.width(8.dp))
                                when (dispute.status) {
                                    "pending" -> Badge("Waiting for review", tone = "warning", dot = true)
                                    "approved" -> Badge("Approved", tone = "safe", dot = true)
                                    else -> Badge("Not approved", tone = "danger", dot = true)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "“${dispute.message}”",
                                fontFamily = BodyFont,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = c.ink2,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                            if (dispute.resolvedAt != null) {
                                Spacer(Modifier.height(8.dp))
                                Text("Reviewed ${formatTimestamp(dispute.resolvedAt, tz)}", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(26.dp))
            SectionTitle(title = "Class history", subtitle = "Tap an absent class to dispute it.")
            when {
                historyHandle.state is Async.Failure -> ErrorState(message = "Your class history could not be loaded.", onRetry = historyHandle.reload)
                history.isEmpty() -> AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(icon = Icons.Outlined.History, title = "No classes yet", description = "Classes appear here as soon as they are marked.")
                }
                else -> {
                    val flat = history.take(visibleCount)
                    val grouped = flat.groupBy { it.date }
                    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        grouped.forEach { (date, sessions) ->
                            Column {
                                Text(
                                    formatDate(date, "weekday").uppercase(),
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    letterSpacing = 0.6.sp,
                                    color = c.muted,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                                )
                                AppCard(modifier = Modifier.fillMaxWidth()) {
                                    sessions.forEachIndexed { index, session ->
                                        if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                                        HistoryRow(
                                            session = session,
                                            thresholds = thresholds,
                                            pendingByRecord = pendingByRecord,
                                            disputedIds = disputedIds,
                                            onDispute = { recordId, label ->
                                                disputeRecordId = recordId
                                                disputeLabel = label
                                                disputeMessage = ""
                                                disputeError = null
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (visibleCount < history.size) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                AppButton(
                                    text = "Show older classes",
                                    onClick = { visibleCount += 40 },
                                    variant = ButtonVariant.SECONDARY,
                                    icon = Icons.Outlined.History,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (disputeRecordId != null) {
        AlertDialogStyled(
            title = "Dispute this absence",
            onDismiss = { if (!disputeBusy) disputeRecordId = null },
            description = disputeLabel,
            content = {
                Notice(
                    "You appeared absent for this class. Your CR/LR will review your note and either mark you present or reject the dispute. You can only have one open dispute per class.",
                    tone = "neutral",
                )
                if (disputeError != null) {
                    Notice(disputeError ?: "", tone = "danger")
                }
                Field(
                    label = "What happened?",
                    hint = "Example: I was present in period 2 but my roll number was skipped.",
                    error = if (disputeMessage.length > 1000) "Keep it under 1000 characters." else null,
                ) {
                    AppInput(
                        value = disputeMessage,
                        onValueChange = { disputeMessage = it },
                        placeholder = "Explain briefly…",
                        singleLine = false,
                        minLines = 4,
                        maxLines = 5,
                        enabled = !disputeBusy,
                    )
                }
            },
            footer = {
                AppButton(text = "Cancel", onClick = { if (!disputeBusy) disputeRecordId = null }, variant = ButtonVariant.GHOST, enabled = !disputeBusy)
                AppButton(
                    text = "Send dispute",
                    onClick = {
                        val trimmed = disputeMessage.trim()
                        if (trimmed.length < 5) {
                            disputeError = "Explain briefly why this absence is wrong (at least 5 characters)."
                        } else if (disputeRecordId != null) {
                            disputeBusy = true
                            disputeError = null
                            scope.launch {
                                try {
                                    vm.api.submitDispute(disputeRecordId ?: "", trimmed)
                                    vm.toast("Dispute sent to your CR/LR.")
                                    disputeRecordId = null
                                    disputeMessage = ""
                                    disputesHandle.reload()
                                    historyHandle.reload()
                                    attendanceHandle.reload()
                                    vm.refreshUnreadCount()
                                } catch (e: Throwable) {
                                    disputeError = errorMessage(e, "Could not send the dispute.")
                                } finally {
                                    disputeBusy = false
                                }
                            }
                        }
                    },
                    loading = disputeBusy,
                    enabled = disputeMessage.trim().length >= 5,
                )
            },
        )
    }
}

@Composable
private fun SummaryRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = c.muted)
        Text(value, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = valueColor)
    }
}

@Composable
private fun HistoryRow(
    session: HistorySession,
    thresholds: Thresholds,
    pendingByRecord: Map<String, String>,
    disputedIds: Set<String>,
    onDispute: (String, String) -> Unit,
) {
    val c = AppTheme.colors
    val record = session.attendanceRecords.firstOrNull()
    val cancelled = session.status != "held"
    val status: String? = if (!cancelled) (record?.status ?: "absent") else null
    val pending = record?.let { pendingByRecord[it.id] }
    val alreadyDisputed = record != null && record.id in disputedIds
    val canDispute = status == "absent" && session.status == "held" && record != null && pending != "pending" && !alreadyDisputed
    val subjectName = session.subjects?.name ?: "Class"

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(34.dp), contentAlignment = Alignment.Center) {
                Text("P${session.periodNo}", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = c.muted)
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        subjectName,
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = if (cancelled) c.muted else c.ink,
                    )
                    if (session.subjects != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(session.subjects.code, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = c.muted)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!session.startTime.isNullOrBlank() && !session.endTime.isNullOrBlank()) {
                        MetaLine(Icons.Outlined.Schedule, formatTimeRange(session.startTime, session.endTime))
                    }
                    if (!session.room.isNullOrBlank()) MetaLine(Icons.Outlined.LocationOn, session.room ?: "")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                cancelled -> Badge(if (session.status == "holiday") "Holiday" else "Cancelled", tone = "neutral")
                status != null -> {
                    StatusPill(status = status, mutedText = if (record == null) "not marked" else null)
                    if (alreadyDisputed) {
                        Badge(
                            when (pending) {
                                "pending" -> "Dispute pending"
                                "approved" -> "Dispute approved"
                                else -> "Dispute rejected"
                            },
                            tone = when (pending) {
                                "pending" -> "warning"
                                "approved" -> "safe"
                                else -> "danger"
                            },
                        )
                    } else if (canDispute && record != null) {
                        AppButton(
                            text = "Dispute",
                            onClick = { onDispute(record.id, "$subjectName · ${formatDate(session.date, "short")}, period ${session.periodNo}") },
                            variant = ButtonVariant.GHOST,
                            size = ButtonSize.SM,
                            icon = Icons.Outlined.Warning,
                        )
                    }
                }
            }
        }
    }
}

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
                                            Text(holiday.title, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                                            Text(formatDate(holiday.date, "weekday"), fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(22.dp))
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
                                    .width(72.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (active) c.accent else c.surface)
                                    .border(1.dp, if (active) c.accent else c.line, RoundedCornerShape(16.dp))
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
                                    fontSize = 10.sp,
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

                    Spacer(Modifier.height(26.dp))
                    SectionTitle(title = "Whole week", subtitle = "Regular periods for Monday to Sunday.")
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        WEEKDAYS_SHORT.forEachIndexed { index, label ->
                            val day = index + 1
                            val slots = byDay[day] ?: emptyList()
                            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(label, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = c.ink)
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
                Text(subject?.name ?: "Class", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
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
