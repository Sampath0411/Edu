package com.studentattendance.app.ui.screens.student

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.ClassSession
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.CountUpText
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.key
import com.studentattendance.app.ui.components.roleLabel
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.ui.theme.riskColorFor
import com.studentattendance.app.ui.theme.riskSoftFor
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.isoDayOfWeek
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.statusHeadline
import com.studentattendance.app.util.summarise
import com.studentattendance.app.util.todayIn
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Student Home
// ---------------------------------------------------------------------------

@Composable
fun StudentHomeScreen(vm: AppViewModel, state: AppUiState, go: (String) -> Unit) {
    val c = AppTheme.colors
    val profile = state.profile
    val sectionId = profile?.sectionId
    val tz = state.settings.timezone
    val today = todayIn(tz)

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
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    var quickBusy by remember { mutableStateOf(false) }
    var quickError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val quickOn = profile != null && state.quickLogin?.regNo == profile.regNo

    ScreenColumn {
        val headerTitle = profile?.fullName ?: "Student"
        val headerEyebrow = profile?.let { "${it.regNo} · ${roleLabel(it.role)}" } ?: ""

        when (val a = attendanceHandle.state) {
            Async.Loading -> {
                HomeHeader(headerEyebrow, headerTitle, today)
                LoadingCards(count = 3)
            }
            is Async.Failure -> {
                HomeHeader(headerEyebrow, headerTitle, today)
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

                HomeHeader(headerEyebrow, headerTitle, today)

                Spacer(Modifier.height(18.dp))

                // Primary attendance summary
                AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AttendanceRing(percent = summary.percent, state = heroState, color = heroColor)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Overall attendance", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = c.muted)
                                StatusBadge(heroState)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val countStyle = TextStyle(
                                    fontFamily = DisplayFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 18.sp,
                                    lineHeight = 24.sp,
                                )
                                CountUpText(
                                    target = summary.attended.toFloat(),
                                    formatter = { it.roundToInt().toString() },
                                    style = countStyle,
                                    color = c.ink,
                                )
                                Text(" / ", style = countStyle, color = c.ink)
                                CountUpText(
                                    target = summary.total.toFloat(),
                                    formatter = { it.roundToInt().toString() },
                                    style = countStyle,
                                    color = c.ink,
                                )
                                Text(" classes", style = countStyle, color = c.ink)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${danger.toInt()}% required · ${summary.missed} missed",
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                color = c.muted,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        when (heroState) {
                            RiskState.SAFE -> "You can miss ${summary.canSkip} ${if (summary.canSkip == 1) "class" else "classes"} and stay at ${danger.toInt()}% or above."
                            RiskState.NEUTRAL -> "Your first marked class will show what you can skip or need to attend."
                            RiskState.WARNING -> "Attend the next ${summary.toSafe} ${if (summary.toSafe == 1) "class" else "classes"} to reach the safe band (${thresholds.warning.toInt()}%)."
                            RiskState.DANGER -> "Attend the next ${summary.mustAttend} ${if (summary.mustAttend == 1) "class" else "classes"} to climb back to ${danger.toInt()}% or above."
                        },
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = c.ink2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.bgTint)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    if (!att.excusedCountsPresent) {
                        Spacer(Modifier.height(8.dp))
                        Text("OD and medical leave do not count as present right now.", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                    }
                }

                if (unreadAlert != null) {
                    Spacer(Modifier.height(16.dp))
                    val tone = if (unreadAlert.type == "attendance_danger") "danger" else "warning"
                    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp, onClick = { go("notifications") }) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(riskSoftFor(if (unreadAlert.type == "attendance_danger") RiskState.DANGER else RiskState.WARNING)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Outlined.Notifications,
                                    contentDescription = null,
                                    tint = riskColorFor(if (unreadAlert.type == "attendance_danger") RiskState.DANGER else RiskState.WARNING),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(unreadAlert.title, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, color = c.ink)
                                Spacer(Modifier.height(2.dp))
                                Text(unreadAlert.body, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = c.muted, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                        }
                    }
                }

                // Fingerprint sign-in prompt: shown only until quick sign-in is set up.
                if (!quickOn) {
                    Spacer(Modifier.height(16.dp))
                    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(40.dp).clip(CircleShape).background(c.accentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Enable fingerprint", fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                                Text("Skip password on next sign-in", fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted)
                            }
                            Spacer(Modifier.width(8.dp))
                            AppButton(
                                text = "Set up",
                                onClick = {
                                    quickBusy = true
                                    quickError = null
                                    scope.launch {
                                        try {
                                            vm.enableQuickSignInNow()
                                            vm.toast("Fingerprint sign-in is on. Next time tap Continue as ${profile?.regNo}.")
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (e: Throwable) {
                                            quickError = errorMessage(e, "Could not turn on fingerprint sign-in. Please try again.")
                                        } finally {
                                            quickBusy = false
                                        }
                                    }
                                },
                                size = ButtonSize.SM,
                                loading = quickBusy,
                            )
                        }
                        if (quickError != null) {
                            Spacer(Modifier.height(10.dp))
                            Notice(quickError ?: "", tone = "danger")
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                // Today
                SectionTitle(
                    title = "Today's classes",
                    subtitle = holiday?.title ?: formatDate(today, "weekday"),
                    action = { LinkAction("Timetable", Icons.Outlined.ArrowForward) { go("timetable") } },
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

                Spacer(Modifier.height(24.dp))

                // Subjects
                SectionTitle(
                    title = "Subject snapshot",
                    subtitle = "Where every subject stands this term",
                    action = { LinkAction("View all", Icons.Outlined.ArrowForward) { go("attendance") } },
                )
                if (att.subjects.isEmpty()) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyState(icon = Icons.Outlined.Book, title = "No subjects yet", description = "Your section's subjects will appear here once they are set up.")
                    }
                } else {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            orderedSubjects(att.subjects).forEachIndexed { index, subject ->
                                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                                val percent = attendancePercentRounded(subject.attended, subject.total)
                                val st = riskState(subject.attended, subject.total, thresholds)
                                val sub = summarise(subject.attended, subject.total, thresholds)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            subject.name + if (!subject.isCurrent) "  · Previous section" else "",
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 16.sp,
                                            lineHeight = 22.sp,
                                            color = c.ink,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            "${subject.attended} / ${subject.total} classes · " + when (st) {
                                                RiskState.SAFE -> "Can skip ${sub.canSkip}"
                                                RiskState.WARNING -> "Attend next ${sub.toSafe} for ${thresholds.warning.toInt()}%"
                                                RiskState.DANGER -> "Attend next ${sub.mustAttend} for ${danger.toInt()}%"
                                                else -> "No held classes yet"
                                            },
                                            fontFamily = BodyFont,
                                            fontSize = 14.sp,
                                            lineHeight = 20.sp,
                                            color = c.muted,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    if (st != RiskState.NEUTRAL) {
                                        Text(
                                            formatPercent(percent),
                                            fontFamily = DisplayFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 16.sp,
                                            color = riskColorFor(st),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    StatusBadge(st)
                                }
                            }
                        }
                    }
                }
                if (att.overall.total > 0) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = c.accent, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            statusHeadline(summary, danger.toInt(), thresholds.warning.toInt()) + ".",
                            fontFamily = BodyFont,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = c.muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(eyebrow: String, title: String, today: String) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(eyebrow, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
            Spacer(Modifier.height(2.dp))
            Text(
                title,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.25).sp,
                color = c.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            formatDate(today, "short"),
            fontFamily = MonoFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = c.muted,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun AttendanceRing(percent: Double?, state: RiskState, color: Color) {
    val c = AppTheme.colors
    val progress = ((percent ?: 0.0).coerceIn(0.0, 100.0) / 100.0).toFloat()
    Box(modifier = Modifier.size(104.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(104.dp),
            color = if (state == RiskState.NEUTRAL) c.neutral else color,
            trackColor = c.surface2,
            strokeWidth = 10.dp,
            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        CountUpText(
            target = (percent ?: 0.0).toFloat(),
            formatter = { formatPercent(it.toDouble()) },
            style = TextStyle(
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 30.sp,
            ),
            color = c.ink,
            durationMillis = 1000,
            semanticsLabel = "Overall attendance ${formatPercent(percent)}",
        )
    }
}

@Composable
private fun StatusBadge(state: RiskState) {
    val label = when (state) {
        RiskState.SAFE -> "Safe"
        RiskState.WARNING -> "Warning"
        RiskState.DANGER -> "At risk"
        RiskState.NEUTRAL -> "No data"
    }
    val tone = when (state) {
        RiskState.SAFE -> "safe"
        RiskState.WARNING -> "warning"
        RiskState.DANGER -> "danger"
        RiskState.NEUTRAL -> "neutral"
    }
    Badge(label, tone = tone)
}

@Composable
private fun TodaySlotRow(slot: TimetableSlot, subject: Subject?, session: ClassSession?) {
    val c = AppTheme.colors
    val cancelled = session?.status == "cancelled" || session?.status == "holiday"
    val held = session?.status == "held"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (!held && !cancelled) c.bgTint else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                subject?.name ?: "Class",
                fontFamily = BodyFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                color = if (cancelled) c.muted else c.ink,
                textDecoration = if (cancelled) TextDecoration.LineThrough else null,
            )
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Period ${slot.periodNo}", fontFamily = BodyFont, fontSize = 14.sp, color = c.muted)
                MetaLine(Icons.Outlined.Schedule, formatTimeRange(slot.startTime, slot.endTime))
                if (!slot.room.isNullOrBlank()) MetaLine(Icons.Outlined.LocationOn, slot.room ?: "")
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            held -> Badge("Held", tone = "safe", dot = true)
            cancelled -> Badge("Cancelled", tone = "neutral")
            else -> Badge("Upcoming", tone = "accent")
        }
    }
}
