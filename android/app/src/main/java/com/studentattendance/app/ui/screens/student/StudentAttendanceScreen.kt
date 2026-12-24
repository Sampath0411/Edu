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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.HistorySession
import com.studentattendance.app.data.Holiday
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
import com.studentattendance.app.ui.components.MonthCalendar
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.StatusPill
import com.studentattendance.app.ui.components.CalendarSessionItem
import com.studentattendance.app.ui.components.monthBounds
import com.studentattendance.app.ui.components.useCachedAsync
import com.studentattendance.app.ui.components.useCachedAsyncOr
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.ui.theme.riskColorFor
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.formatTimestamp
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.summarise
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Student Attendance
// ---------------------------------------------------------------------------

@Composable
fun StudentAttendanceScreen(vm: AppViewModel, state: AppUiState, calendarRequest: Int = 0) {
    val c = AppTheme.colors
    val profile = state.profile
    val tz = state.settings.timezone
    val today = todayIn(tz)
    var mode by remember { mutableStateOf("list") }
    var calendarMonth by remember { mutableStateOf(today.take(7)) }
    LaunchedEffect(calendarRequest) {
        if (calendarRequest > 0) mode = "calendar"
    }
    val attendanceHandle = useCachedAsync(vm, "my-attendance", profile?.id, state.dataVersion, tz) { vm.api.fetchMyAttendance() }
    val historyHandle = useCachedAsync(vm, "my-history:${profile?.id ?: "self"}", profile?.id, state.dataVersion) { vm.api.fetchMyHistory(profile?.id) }
    val disputesHandle = useCachedAsync(vm, "disputes:mine:${profile?.id ?: "self"}", profile?.id, state.dataVersion) { vm.api.fetchMyDisputes(profile?.id) }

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
        val isRep = profile?.isRep == true
        PageHeading(
            eyebrow = "Your record",
            title = if (isRep) "My attendance" else "Attendance",
            subtitle = if (isRep) {
                "Your own attendance as a student in this section, newest first. You can dispute an absence just like any other student."
            } else {
                "Every class that was held, newest first. If an absence looks wrong, you can dispute it with your CR or LR."
            },
        )

        SegmentedControl(
            value = mode,
            onChange = { mode = it },
            options = listOf(
                SegmentOption("list", "List", Icons.Outlined.List),
                SegmentOption("calendar", "Calendar", Icons.Outlined.CalendarMonth),
            ),
        )
        Spacer(Modifier.height(20.dp))

        if (mode == "calendar") {
            StudentCalendarContent(
                vm = vm,
                state = state,
                month = calendarMonth,
                onMonthChange = { calendarMonth = it },
            )
        } else {
        val loading = attendanceHandle.state is Async.Loading || historyHandle.state is Async.Loading
        if (loading) {
            LoadingCards(count = 2)
        } else if (attendanceHandle.state is Async.Failure) {
            ErrorState(message = "Your attendance could not be loaded.", onRetry = attendanceHandle.reload)
        } else if (att != null) {
            // Summary
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SummaryStat("Attended", att.overall.attended.toString(), c.safe, Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(52.dp).background(c.line))
                    SummaryStat("Missed", att.overall.missed.toString(), c.danger, Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(52.dp).background(c.line))
                    SummaryStat("Classes held", att.overall.total.toString(), c.ink, Modifier.weight(1f))
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionTitle(title = "Subjects", subtitle = "Including subjects from a previous section, if you moved.")
            if (att.subjects.isEmpty()) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(icon = Icons.Outlined.Book, title = "No subjects yet", description = "Your section's subjects will show up here.")
                }
            } else {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        orderedSubjects(att.subjects).forEachIndexed { index, subject ->
                            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                            val percent = attendancePercentRounded(subject.attended, subject.total)
                            val st = riskState(subject.attended, subject.total, thresholds)
                            val info = summarise(subject.attended, subject.total, thresholds)
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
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
                                            "${subject.code} · ${subject.attended} attended · ${subject.missed} missed · ${subject.total} held",
                                            fontFamily = BodyFont,
                                            fontSize = 14.sp,
                                            lineHeight = 20.sp,
                                            color = c.muted,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                                        RiskPill(state = st, percent = percent, showLabel = false, small = true)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                if (st != RiskState.NEUTRAL) {
                                    Text(
                                        when (st) {
                                            RiskState.SAFE -> if (info.canSkip > 0) "You can skip ${info.canSkip} more ${if (info.canSkip == 1) "class" else "classes"} in this subject." else "Don't skip the next class in this subject."
                                            RiskState.WARNING -> "Attend the next ${info.toSafe} ${if (info.toSafe == 1) "class" else "classes"} in this subject to reach the safe band (${thresholds.warning.toInt()}%)."
                                            else -> "Attend the next ${info.mustAttend} ${if (info.mustAttend == 1) "class" else "classes"} to reach ${thresholds.danger.toInt()}%."
                                        },
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        color = riskColorFor(st),
                                    )
                                } else {
                                    Text("No held classes yet for this subject.", fontFamily = BodyFont, fontSize = 14.sp, color = c.muted)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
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
                else -> AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        disputes.forEachIndexed { index, dispute ->
                            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                            val session = dispute.attendanceRecords?.classSessions
                            val subject = session?.subjects?.name ?: "Class"
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            subject,
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 16.sp,
                                            lineHeight = 22.sp,
                                            color = c.ink,
                                        )
                                        if (session != null) {
                                            Text("${formatDate(session.date, "medium")}, period ${session.periodNo}", fontFamily = BodyFont, fontSize = 14.sp, color = c.muted)
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text("Sent ${formatTimestamp(dispute.createdAt, tz)}", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    when (dispute.status) {
                                        "pending" -> Badge("Waiting for review", tone = "warning", dot = true)
                                        "approved" -> Badge("Approved", tone = "safe", dot = true)
                                        else -> Badge("Not approved", tone = "danger", dot = true)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "“${dispute.message}”",
                                    fontFamily = BodyFont,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = c.ink2,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.bgTint).padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                                if (dispute.resolvedAt != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text("Reviewed ${formatTimestamp(dispute.resolvedAt, tz)}", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionTitle(title = "Class history", subtitle = "Tap an absent class to dispute it.")
            when {
                historyHandle.state is Async.Failure -> ErrorState(message = "Your class history could not be loaded.", onRetry = historyHandle.reload)
                history.isEmpty() -> AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(icon = Icons.Outlined.History, title = "No classes yet", description = "Classes appear here as soon as they are marked.")
                }
                else -> {
                    val flat = history.take(visibleCount)
                    val grouped = flat.groupBy { it.date }
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        grouped.forEach { (date, sessions) ->
                            Column {
                                Text(
                                    formatDate(date, "weekday"),
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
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
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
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
private fun StudentCalendarContent(
    vm: AppViewModel,
    state: AppUiState,
    month: String,
    onMonthChange: (String) -> Unit,
) {
    val profile = state.profile
    val sectionId = profile?.sectionId
    val tz = state.settings.timezone
    val today = todayIn(tz)
    val bounds = remember(month) { monthBounds(month) }
    val calendarHandle = useCachedAsync(
        vm,
        "my-calendar:${bounds.first}:${bounds.second}",
        profile?.id,
        month,
        state.dataVersion,
        tz,
    ) { vm.api.getMyCalendar(bounds.first, bounds.second) }
    val holidaysHandle = useCachedAsyncOr(vm, "holidays", emptyList(), state.dataVersion) { vm.api.fetchHolidays() }
    val timetableHandle = useCachedAsyncOr(vm, "timetable:$sectionId", emptyList(), sectionId, state.dataVersion) {
        if (sectionId == null) emptyList() else vm.api.fetchTimetable(sectionId)
    }
    val subjectsHandle = useCachedAsyncOr(vm, "subjects:$sectionId:false", emptyList(), sectionId, state.dataVersion) {
        if (sectionId == null) emptyList() else vm.api.fetchSubjects(sectionId, false)
    }

    when (val st = calendarHandle.state) {
        is Async.Failure -> ErrorState(message = "Your calendar could not be loaded.", onRetry = calendarHandle.reload)
        else -> {
            val sessions = (calendarHandle.dataOrNull ?: emptyList()).map { s ->
                CalendarSessionItem(
                    id = s.id,
                    date = s.date,
                    periodNo = s.periodNo,
                    startTime = s.startTime,
                    endTime = s.endTime,
                    room = s.room,
                    status = s.status,
                    isSubstitute = s.isSubstitute,
                    subjectId = s.subjectId,
                    sectionId = s.sectionId,
                    subjectName = s.subjectName ?: "Class",
                    subjectCode = s.subjectCode,
                    attendanceStatus = s.attendanceStatus,
                )
            }
            val holidays = (holidaysHandle.dataOrNull ?: emptyList()).filter { it.sectionId == null || it.sectionId == sectionId }
            MonthCalendar(
                month = month,
                onMonthChange = onMonthChange,
                today = today,
                sessions = sessions,
                timetable = timetableHandle.dataOrNull ?: emptyList(),
                subjects = subjectsHandle.dataOrNull ?: emptyList(),
                holidays = holidays,
                showStudentStatus = true,
                loading = st is Async.Loading,
            )
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Column(modifier = modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(label, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
        Spacer(Modifier.height(2.dp))
        Text(value, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, color = valueColor)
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
                Text("P${session.periodNo}", fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = c.muted)
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        subjectName,
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = if (cancelled) c.muted else c.ink,
                    )
                    if (session.subjects != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(session.subjects.code, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = c.muted)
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
