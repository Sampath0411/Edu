package com.studentattendance.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.VerifiedUser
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.OverviewStudent
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.Section
import com.studentattendance.app.data.SectionNotice
import com.studentattendance.app.data.StudentDisputeRow
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.ConfirmDialog
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.StatBlock
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.riskColorFor
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.TIME_RE
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.WEEKDAYS
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.formatTimestamp
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.timeAgo
import com.studentattendance.app.util.toTimeInput
import kotlinx.coroutines.launch
import java.util.Locale

private data class OverviewRow(
    val student: OverviewStudent,
    val percent: Double?,
    val state: RiskState,
)

@Composable
fun SectionScreen(vm: AppViewModel, state: AppUiState) {
    val profile = state.profile ?: return
    val sectionId = profile.sectionId

    if (sectionId == null) {
        ScreenColumn {
            PageHeading(eyebrow = "Representative", title = "My section")
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                Notice(
                    "Your representative account is not attached to a section yet. Ask the admin to assign you before viewing your section.",
                    tone = "warning",
                )
            }
        }
        return
    }

    val sectionHandle = useAsync("section-meta", sectionId, state.dataVersion) {
        vm.api.fetchSection(sectionId)
    }
    val section = sectionHandle.dataOrNull
    var tab by remember { mutableStateOf("overview") }

    ScreenColumn {
        PageHeading(
            eyebrow = "Representative",
            title = section?.name ?: "My section",
            subtitle = if (section != null) {
                "Year ${section.year} · ${section.department}. Students, timetable and notices for your section."
            } else {
                "Students, timetable and notices for your section."
            },
        )

        SegmentedControl(
            value = tab,
            onChange = { tab = it },
            options = listOf(
                SegmentOption("overview", "Overview", Icons.Outlined.Person),
                SegmentOption("timetable", "Timetable", Icons.Outlined.CalendarMonth),
                SegmentOption("notices", "Notices", Icons.Outlined.Campaign),
            ),
        )
        Spacer(Modifier.height(18.dp))

        when (tab) {
            "timetable" -> SectionTimetableTab(vm, state, sectionId)
            "notices" -> SectionNoticesTab(vm, state, sectionId, profile)
            else -> SectionOverviewTab(vm, state, sectionId)
        }
    }
}

// --- Overview ---------------------------------------------------------------

@Composable
private fun DisputeCard(
    dispute: StudentDisputeRow,
    timezone: String,
    busy: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val c = AppTheme.colors
    val record = dispute.attendanceRecords
    val session = record?.classSessions
    val student = record?.profiles
    val subject = session?.subjects?.name ?: "Class"

    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        student?.fullName ?: "Student",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!student?.regNo.isNullOrBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            student?.regNo ?: "",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    subject + if (session != null) " · ${formatDate(session.date, "medium")}, period ${session.periodNo}" else "",
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
                    color = c.muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            when (dispute.status) {
                "pending" -> Badge("Needs review", tone = "warning", dot = true)
                "approved" -> Badge("Approved", tone = "safe", dot = true)
                else -> Badge("Rejected", tone = "danger", dot = true)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "“${dispute.message}”",
            fontFamily = BodyFont,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = c.ink2,
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface2, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Sent ${formatTimestamp(dispute.createdAt, timezone)}" +
                    if (dispute.resolvedAt != null) " · reviewed ${formatTimestamp(dispute.resolvedAt, timezone)}" else "",
                fontFamily = BodyFont,
                fontSize = 11.sp,
                color = c.muted,
                modifier = Modifier.weight(1f),
            )
            if (dispute.status == "pending") {
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton(
                        text = "Reject",
                        onClick = onReject,
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Close,
                        enabled = !busy,
                    )
                    AppButton(
                        text = "Approve",
                        onClick = onApprove,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Check,
                        enabled = !busy,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionOverviewTab(vm: AppViewModel, state: AppUiState, sectionId: String) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()
    val timezone = state.settings.timezone

    val overviewHandle = useAsync("section-overview", sectionId, state.dataVersion) {
        vm.api.getSectionOverview(sectionId)
    }
    val disputesHandle = useAsync("section-disputes", sectionId, state.dataVersion) {
        vm.api.fetchRepDisputes()
    }
    val suspiciousHandle = useAsync("section-suspicious", state.dataVersion) {
        try {
            vm.api.getSuspiciousActivity(null)
        } catch (_: Throwable) {
            null
        }
    }

    var filter by remember { mutableStateOf("all") }
    var search by remember { mutableStateOf("") }
    var showEarlier by remember { mutableStateOf(false) }
    var decision by remember { mutableStateOf<Pair<StudentDisputeRow, Boolean>?>(null) }
    var resolving by remember { mutableStateOf(false) }

    val overview = overviewHandle.dataOrNull
    val dangerThreshold = (overview?.threshold ?: state.settings.attendanceThreshold).toDouble()
    val warningThreshold = (overview?.warningThreshold ?: state.settings.warningThreshold).toDouble()
    val thresholds = Thresholds(danger = dangerThreshold, warning = warningThreshold)

    val students = remember(overview, thresholds) {
        (overview?.students ?: emptyList()).map { student ->
            OverviewRow(
                student = student,
                percent = attendancePercentRounded(student.attended, student.total),
                state = riskState(student.attended, student.total, thresholds),
            )
        }
    }
    val safeCount = students.count { it.state == RiskState.SAFE }
    val warningCount = students.count { it.state == RiskState.WARNING }
    val dangerCount = students.count { it.state == RiskState.DANGER }

    val visibleStudents = remember(students, filter, search) {
        val q = search.trim().lowercase(Locale.US)
        students.filter { row ->
            if (filter == "watch" && row.state != RiskState.WARNING && row.state != RiskState.DANGER) return@filter false
            if (filter == "safe" && row.state != RiskState.SAFE) return@filter false
            if (q.isEmpty()) return@filter true
            row.student.fullName.lowercase(Locale.US).contains(q) || row.student.regNo.lowercase(Locale.US).contains(q)
        }
    }

    val disputes = disputesHandle.dataOrNull ?: emptyList()
    val pendingDisputes = disputes.filter { it.status == "pending" }
    val resolvedDisputes = disputes.filter { it.status != "pending" }

    fun answer(approve: Boolean, dispute: StudentDisputeRow) {
        if (resolving) return
        resolving = true
        scope.launch {
            try {
                vm.api.resolveDispute(dispute.id, approve)
                vm.toast(
                    if (approve) "Dispute approved — the student is now marked present."
                    else "Dispute rejected. The student has been notified.",
                )
                decision = null
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not resolve the dispute."))
                decision = null
            } finally {
                resolving = false
            }
        }
    }

    val currentDecision = decision
    ConfirmDialog(
        open = currentDecision != null,
        title = if (currentDecision?.second == true) "Approve this dispute?" else "Reject this dispute?",
        description = if (currentDecision?.second == true) {
            "The class will be marked present for this student. Their attendance percentage updates immediately, and they will be notified."
        } else {
            "The absence stays. The student will be notified and can talk to you if they have more details."
        },
        confirmLabel = if (currentDecision?.second == true) "Approve & mark present" else "Reject dispute",
        onConfirm = {
            val d = currentDecision ?: return@ConfirmDialog
            answer(d.second, d.first)
        },
        onDismiss = { if (!resolving) decision = null },
        tone = if (currentDecision?.second == true) "primary" else "danger",
        loading = resolving,
    )

    // Stats
    when {
        overviewHandle.state is Async.Loading -> LoadingCards(2)
        overviewHandle.state is Async.Failure -> ErrorState(
            message = "Your section overview could not be loaded.",
            onRetry = overviewHandle.reload,
        )
        else -> {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppCard(modifier = Modifier.weight(1f), contentPadding = 16.dp) {
                        StatBlock(
                            label = "Students",
                            value = students.size.toString(),
                            hint = "Enrolled now",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    AppCard(modifier = Modifier.weight(1f), contentPadding = 16.dp) {
                        StatBlock(
                            label = "Safe",
                            value = safeCount.toString(),
                            hint = "${formatThreshold(warningThreshold)}% and above",
                            valueColor = c.safe,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppCard(modifier = Modifier.weight(1f), contentPadding = 16.dp) {
                        StatBlock(
                            label = "Warning",
                            value = warningCount.toString(),
                            hint = "${formatThreshold(dangerThreshold)}% to below ${formatThreshold(warningThreshold)}%",
                            valueColor = c.warning,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    AppCard(modifier = Modifier.weight(1f), contentPadding = 16.dp) {
                        StatBlock(
                            label = "At risk",
                            value = dangerCount.toString(),
                            hint = "Below ${formatThreshold(dangerThreshold)}%",
                            valueColor = c.danger,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(24.dp))

    // Disputes
    SectionTitle(
        title = "Attendance disputes",
        subtitle = if (pendingDisputes.isNotEmpty()) {
            "${pendingDisputes.size} waiting for a CR or LR to review."
        } else {
            "Students can ask you to review an absence they believe is wrong."
        },
    )
    when {
        disputesHandle.state is Async.Loading -> LoadingCards(1)
        disputesHandle.state is Async.Failure -> ErrorState(
            message = "Disputes could not be loaded.",
            onRetry = disputesHandle.reload,
        )
        disputes.isEmpty() -> {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                EmptyState(
                    icon = Icons.Outlined.VerifiedUser,
                    title = "No disputes",
                    description = "When a student disputes an absence, it will appear here for you or the other representative to review.",
                )
            }
        }
        else -> {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pendingDisputes.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = c.safe, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Nothing waiting for review.", fontFamily = BodyFont, fontSize = 14.sp, color = c.safe)
                    }
                } else {
                    pendingDisputes.forEach { dispute ->
                        DisputeCard(
                            dispute = dispute,
                            timezone = timezone,
                            busy = resolving,
                            onApprove = { decision = dispute to true },
                            onReject = { dispute to false },
                        )
                    }
                }
                if (resolvedDisputes.isNotEmpty()) {
                    AppButton(
                        text = if (showEarlier) "Hide earlier decisions" else "Show ${resolvedDisputes.size} earlier ${if (resolvedDisputes.size == 1) "decision" else "decisions"}",
                        onClick = { showEarlier = !showEarlier },
                        variant = ButtonVariant.GHOST,
                        size = ButtonSize.SM,
                    )
                    if (showEarlier) {
                        resolvedDisputes.take(25).forEach { dispute ->
                            DisputeCard(
                                dispute = dispute,
                                timezone = timezone,
                                busy = resolving,
                                onApprove = {},
                                onReject = {},
                            )
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(24.dp))

    // Roster
    SectionTitle(title = "Students", subtitle = "Overall attendance across every held class.")
    when {
        overviewHandle.state is Async.Loading -> LoadingCards(1)
        overviewHandle.state is Async.Failure -> Unit
        else -> {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    SegmentedControl(
                        value = filter,
                        onChange = { filter = it },
                        options = listOf(
                            SegmentOption("all", "All (${students.size})"),
                            SegmentOption("watch", "Watch (${warningCount + dangerCount})"),
                            SegmentOption("safe", "Safe ($safeCount)"),
                        ),
                        small = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    AppInput(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = "Search students",
                    )
                }
                DividerLine()
                if (visibleStudents.isEmpty()) {
                    EmptyState(
                        icon = Icons.Outlined.Person,
                        title = if (students.isEmpty()) "No students yet" else "No students match",
                        description = if (students.isEmpty()) {
                            "Once the admin imports students into your section, they will appear here."
                        } else {
                            "Try a different filter or clear the search."
                        },
                    )
                } else {
                    visibleStudents.forEachIndexed { index, row ->
                        if (index > 0) DividerLine()
                        val student = row.student
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        student.fullName,
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = c.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(student.regNo, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                        if (!student.contactEmail.isNullOrBlank()) {
                                            Spacer(Modifier.width(10.dp))
                                            Icon(Icons.Outlined.Mail, contentDescription = null, tint = c.muted, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                student.contactEmail ?: "",
                                                fontFamily = BodyFont,
                                                fontSize = 12.sp,
                                                color = c.muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        } else {
                                            Spacer(Modifier.width(10.dp))
                                            Text("No email on file", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                if (row.state == RiskState.NEUTRAL) {
                                    Text("No classes yet", fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = c.muted)
                                } else {
                                    RiskPill(state = row.state, percent = row.percent, small = true)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${student.attended}/${student.total} attended (${student.missed} missed)",
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                color = c.muted,
                            )
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(24.dp))

    // Shared-device signals
    SectionTitle(
        title = "Shared-device signals",
        subtitle = "For a quiet conversation — never for punishing anyone. Shared lab or library computers look like this too.",
    )
    val suspicious = suspiciousHandle.dataOrNull
    AppCard(modifier = Modifier.fillMaxWidth()) {
        when {
            suspiciousHandle.state is Async.Loading -> Column(Modifier.padding(18.dp)) {
                Box(Modifier.width(200.dp).height(16.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                Spacer(Modifier.height(10.dp))
                Box(Modifier.width(260.dp).height(14.dp).background(c.surface2, RoundedCornerShape(8.dp)))
            }
            suspiciousHandle.state is Async.Failure || (suspiciousHandle.state is Async.Success && suspicious == null) -> {
                Text(
                    "Device signals are not available right now. You can still view attendance above.",
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
                    color = c.muted,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                )
            }
            suspicious != null && suspicious.devices.isEmpty() -> EmptyState(
                icon = Icons.Outlined.Devices,
                title = "No shared-device signals",
                description = "In the last ${suspicious.windowDays} days, no hashed device was used by more than one student account.",
            )
            suspicious != null -> {
                suspicious.devices.forEachIndexed { index, device ->
                    if (index > 0) DividerLine()
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Devices, contentDescription = null, tint = c.muted, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Device ", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = c.ink)
                                Text(
                                    device.deviceRef,
                                    fontFamily = BodyFont,
                                    fontSize = 13.sp,
                                    color = c.ink2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Badge("${device.totalAccounts} accounts", tone = "warning")
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Last seen ${timeAgo(device.lastSeen)} · within ${suspicious.windowDays} days",
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                        if (device.accounts.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                device.accounts.forEach { account ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(c.surface2, RoundedCornerShape(10.dp))
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            account.fullName,
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = c.ink,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(account.regNo, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                        if (!account.sectionName.isNullOrBlank()) {
                                            Text(" · ${account.sectionName}", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                DividerLine()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "This is a hashed, one-way device signal stored to help spot accounts being shared. It never blocks sign-in. " +
                            "Two students using the same college computer can trigger it, so check before assuming anything.",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = c.muted,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun formatThreshold(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

// --- Timetable --------------------------------------------------------------

private data class SubjectDraft(
    val id: String? = null,
    val name: String = "",
    val code: String = "",
    val faculty: String = "",
)

private data class SlotDraft(
    val slotId: String? = null,
    val subjectId: String = "",
    val dayOfWeek: Int = 1,
    val periodNo: Int = 1,
    val startTime: String = "09:00",
    val endTime: String = "10:00",
    val room: String = "",
)

@Composable
private fun SectionTimetableTab(vm: AppViewModel, state: AppUiState, sectionId: String) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()

    val subjectsHandle = useAsync("rep-subjects", sectionId, state.dataVersion) {
        vm.api.fetchSubjects(sectionId, false)
    }
    val timetableHandle = useAsync("rep-timetable", sectionId, state.dataVersion) {
        vm.api.fetchTimetable(sectionId)
    }

    val subjects = subjectsHandle.dataOrNull ?: emptyList()
    val activeSubjects = subjects.filter { it.isActive }
    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }
    val slots = timetableHandle.dataOrNull ?: emptyList()

    var subjectDraft by remember { mutableStateOf<SubjectDraft?>(null) }
    var subjectError by remember { mutableStateOf<String?>(null) }
    var subjectSaving by remember { mutableStateOf(false) }
    var slotDraft by remember { mutableStateOf<SlotDraft?>(null) }
    var slotError by remember { mutableStateOf<String?>(null) }
    var slotSaving by remember { mutableStateOf(false) }
    var slotToDelete by remember { mutableStateOf<TimetableSlot?>(null) }
    var deleting by remember { mutableStateOf(false) }

    fun openAddSlot(day: Int? = null) {
        if (activeSubjects.isEmpty()) {
            vm.toast("Add a subject first, then add periods to the timetable.")
            return
        }
        slotError = null
        slotDraft = SlotDraft(subjectId = activeSubjects.first().id, dayOfWeek = day ?: 1)
    }

    fun openEditSlot(slot: TimetableSlot) {
        slotError = null
        slotDraft = SlotDraft(
            slotId = slot.id,
            subjectId = slot.subjectId,
            dayOfWeek = slot.dayOfWeek,
            periodNo = slot.periodNo,
            startTime = toTimeInput(slot.startTime),
            endTime = toTimeInput(slot.endTime),
            room = slot.room ?: "",
        )
    }

    fun submitSubject() {
        val draft = subjectDraft ?: return
        if (subjectSaving) return
        subjectError = null
        val name = draft.name.trim()
        val code = draft.code.trim().uppercase(Locale.US)
        if (name.length !in 1..120) {
            subjectError = "Subject name must be 1-120 characters."
            return
        }
        if (!Regex("^[A-Z0-9][A-Z0-9._-]{1,15}$").matches(code)) {
            subjectError = "Subject code must be 2-16 characters using letters, numbers, dot, underscore or hyphen."
            return
        }
        if (draft.faculty.trim().length > 120) {
            subjectError = "Faculty name must be 120 characters or fewer."
            return
        }
        subjectSaving = true
        scope.launch {
            try {
                vm.api.repSaveSubject(draft.id, name, code, draft.faculty.trim().ifEmpty { null })
                vm.toast(if (draft.id != null) "Subject updated." else "Subject added.")
                subjectDraft = null
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                subjectError = errorMessage(e, "Could not save the subject.")
            } finally {
                subjectSaving = false
            }
        }
    }

    fun submitSlot() {
        val draft = slotDraft ?: return
        if (slotSaving) return
        slotError = null
        if (draft.subjectId.isEmpty()) {
            slotError = "Choose a subject."
            return
        }
        if (!TIME_RE.matches(draft.startTime) || !TIME_RE.matches(draft.endTime)) {
            slotError = "Enter a valid start and end time."
            return
        }
        if (draft.endTime <= draft.startTime) {
            slotError = "The end time must be after the start time."
            return
        }
        if (draft.room.trim().length > 40) {
            slotError = "Room must be 40 characters or fewer."
            return
        }
        slotSaving = true
        scope.launch {
            try {
                vm.api.repSaveTimetableSlot(
                    slotId = draft.slotId,
                    subjectId = draft.subjectId,
                    dayOfWeek = draft.dayOfWeek,
                    periodNo = draft.periodNo,
                    startTime = draft.startTime,
                    endTime = draft.endTime,
                    room = draft.room.trim().ifEmpty { null },
                )
                vm.toast(if (draft.slotId != null) "Class updated." else "Class added to the timetable.")
                slotDraft = null
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                slotError = errorMessage(e, "Could not save this class.")
            } finally {
                slotSaving = false
            }
        }
    }

    val loading = subjectsHandle.state is Async.Loading || timetableHandle.state is Async.Loading
    val loadError = subjectsHandle.state is Async.Failure || timetableHandle.state is Async.Failure

    if (loadError) {
        ErrorState(
            message = "Your section timetable could not be loaded.",
            onRetry = {
                subjectsHandle.reload()
                timetableHandle.reload()
            },
        )
        return
    }
    if (loading) {
        LoadingCards(2)
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Notice(
            "Changes apply to your section's timetable right away. Past attendance records stay exactly as they are.",
            tone = "accent",
        )

        // Subjects
        Column {
            SectionTitle(
                title = "Subjects",
                subtitle = "Courses taught in your section. Add one before scheduling its classes.",
                action = {
                    AppButton(
                        text = "Add subject",
                        onClick = {
                            subjectError = null
                            subjectDraft = SubjectDraft()
                        },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Add,
                    )
                },
            )
            AppCard(modifier = Modifier.fillMaxWidth()) {
                if (subjects.isEmpty()) {
                    EmptyState(
                        icon = Icons.Outlined.Book,
                        title = "No subjects yet",
                        description = "Add your first subject, then add its periods to the weekly timetable.",
                        action = {
                            AppButton(
                                text = "Add subject",
                                onClick = {
                                    subjectError = null
                                    subjectDraft = SubjectDraft()
                                },
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Add,
                            )
                        },
                    )
                } else {
                    subjects.forEachIndexed { index, subject ->
                        if (index > 0) DividerLine()
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        subject.name,
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = c.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Badge(subject.code, tone = "outline")
                                    if (!subject.isActive) {
                                        Spacer(Modifier.width(6.dp))
                                        Badge("Inactive", tone = "neutral")
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    subject.facultyName ?: "No faculty added",
                                    fontFamily = BodyFont,
                                    fontSize = 13.sp,
                                    color = c.muted,
                                )
                            }
                            AppButton(
                                text = "Edit",
                                onClick = {
                                    subjectError = null
                                    subjectDraft = SubjectDraft(
                                        id = subject.id,
                                        name = subject.name,
                                        code = subject.code,
                                        faculty = subject.facultyName ?: "",
                                    )
                                },
                                variant = ButtonVariant.GHOST,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Edit,
                            )
                        }
                    }
                }
            }
        }

        // Weekly timetable
        Column {
            SectionTitle(
                title = "Weekly timetable",
                subtitle = "Periods for Monday to Sunday. Changes show up for every student in your section.",
                action = {
                    AppButton(
                        text = "Add class",
                        onClick = { openAddSlot() },
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Add,
                        enabled = activeSubjects.isNotEmpty(),
                    )
                },
            )
            when {
                activeSubjects.isEmpty() -> Notice(
                    "Add a subject above first, then you can schedule classes.",
                    tone = "warning",
                )
                slots.isEmpty() -> {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyState(
                            icon = Icons.Outlined.CalendarMonth,
                            title = "No classes scheduled yet",
                            description = "Add periods to build your section's weekly timetable.",
                            action = {
                                AppButton(
                                    text = "Add class",
                                    onClick = { openAddSlot() },
                                    size = ButtonSize.SM,
                                    icon = Icons.Outlined.Add,
                                )
                            },
                        )
                    }
                }
                else -> {
                    val daysWithSlots = (1..7).filter { day -> slots.any { it.dayOfWeek == day } }
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        daysWithSlots.forEach { day ->
                            val daySlots = slots.filter { it.dayOfWeek == day }.sortedWith(
                                compareBy<TimetableSlot> { it.periodNo }.thenBy { it.startTime },
                            )
                            val dayName = WEEKDAYS.getOrElse(day - 1) { "Day $day" }
                            AppCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(dayName, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = c.ink)
                                        Text(
                                            "${daySlots.size} ${if (daySlots.size == 1) "class" else "classes"}",
                                            fontFamily = BodyFont,
                                            fontSize = 12.sp,
                                            color = c.muted,
                                        )
                                    }
                                    AppButton(
                                        text = "Add class",
                                        onClick = { openAddSlot(day) },
                                        variant = ButtonVariant.SECONDARY,
                                        size = ButtonSize.SM,
                                        icon = Icons.Outlined.Add,
                                    )
                                }
                                DividerLine()
                                daySlots.forEachIndexed { index, slot ->
                                    if (index > 0) DividerLine()
                                    val subject = subjectMap[slot.subjectId]
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .width(52.dp)
                                                .background(c.surface2, RoundedCornerShape(12.dp))
                                                .padding(vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                "PERIOD",
                                                fontFamily = BodyFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 9.sp,
                                                letterSpacing = 0.6.sp,
                                                color = c.muted,
                                            )
                                            Text(
                                                slot.periodNo.toString(),
                                                fontFamily = DisplayFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp,
                                                color = c.ink,
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    subject?.name ?: "Class",
                                                    fontFamily = BodyFont,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 15.sp,
                                                    color = c.ink,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (subject != null) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Badge(subject.code, tone = "outline")
                                                }
                                            }
                                            Spacer(Modifier.height(3.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Outlined.Schedule, contentDescription = null, tint = c.muted, modifier = Modifier.size(13.dp))
                                                Spacer(Modifier.width(3.dp))
                                                Text(
                                                    formatTimeRange(slot.startTime, slot.endTime),
                                                    fontFamily = BodyFont,
                                                    fontSize = 12.sp,
                                                    color = c.muted,
                                                )
                                                if (!slot.room.isNullOrBlank()) {
                                                    Spacer(Modifier.width(10.dp))
                                                    Icon(Icons.Outlined.Place, contentDescription = null, tint = c.muted, modifier = Modifier.size(13.dp))
                                                    Spacer(Modifier.width(2.dp))
                                                    Text(slot.room ?: "", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                                }
                                            }
                                            if (!subject?.facultyName.isNullOrBlank()) {
                                                Spacer(Modifier.height(2.dp))
                                                Text(subject?.facultyName ?: "", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                            }
                                        }
                                        AppButton(
                                            text = "Edit",
                                            onClick = { openEditSlot(slot) },
                                            variant = ButtonVariant.GHOST,
                                            size = ButtonSize.SM,
                                            icon = Icons.Outlined.Edit,
                                        )
                                        AppButton(
                                            text = "Remove",
                                            onClick = { slotToDelete = slot },
                                            variant = ButtonVariant.GHOST,
                                            size = ButtonSize.SM,
                                            icon = Icons.Outlined.Delete,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Subject dialog
    val currentSubjectDraft = subjectDraft
    if (currentSubjectDraft != null) {
        AlertDialogStyled(
            title = if (currentSubjectDraft.id != null) "Edit subject" else "Add subject",
            onDismiss = { if (!subjectSaving) subjectDraft = null },
            description = "This subject is shared by everyone in your section.",
            content = {
                if (subjectError != null) {
                    Notice(subjectError ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                Field(label = "Subject name") {
                    AppInput(
                        value = currentSubjectDraft.name,
                        onValueChange = { if (it.length <= 120) subjectDraft = currentSubjectDraft.copy(name = it) },
                        placeholder = "Database Management Systems",
                        enabled = !subjectSaving,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Subject code", hint = "2-16 characters, for example CS302.") {
                    AppInput(
                        value = currentSubjectDraft.code,
                        onValueChange = {
                            if (it.length <= 16) subjectDraft = currentSubjectDraft.copy(code = it.uppercase(Locale.US))
                        },
                        placeholder = "CS302",
                        enabled = !subjectSaving,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Faculty (optional)") {
                    AppInput(
                        value = currentSubjectDraft.faculty,
                        onValueChange = { if (it.length <= 120) subjectDraft = currentSubjectDraft.copy(faculty = it) },
                        placeholder = "Prof. Suresh Babu",
                        enabled = !subjectSaving,
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { subjectDraft = null },
                    variant = ButtonVariant.GHOST,
                    enabled = !subjectSaving,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = if (currentSubjectDraft.id != null) "Save subject" else "Add subject",
                    onClick = { submitSubject() },
                    loading = subjectSaving,
                )
            },
        )
    }

    // Slot dialog
    val currentSlotDraft = slotDraft
    if (currentSlotDraft != null) {
        val subjectOptions = buildList {
            activeSubjects.forEach { add(SelectOption(it.id, "${it.code} - ${it.name}")) }
            if (currentSlotDraft.subjectId.isNotEmpty() && activeSubjects.none { it.id == currentSlotDraft.subjectId }) {
                val current = subjectMap[currentSlotDraft.subjectId]
                add(SelectOption(currentSlotDraft.subjectId, "${current?.code ?: "Current"} - ${current?.name ?: "subject"}"))
            }
        }
        AlertDialogStyled(
            title = if (currentSlotDraft.slotId != null) "Edit class" else "Add class",
            onDismiss = { if (!slotSaving) slotDraft = null },
            description = "Pick the day, period and subject for this class.",
            content = {
                if (slotError != null) {
                    Notice(slotError ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                Field(label = "Subject") {
                    AppSelect(
                        selected = currentSlotDraft.subjectId,
                        options = subjectOptions,
                        onSelect = { slotDraft = currentSlotDraft.copy(subjectId = it) },
                        placeholder = "No active subjects",
                        enabled = !slotSaving,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field(label = "Day", modifier = Modifier.weight(1f)) {
                        AppSelect(
                            selected = currentSlotDraft.dayOfWeek,
                            options = WEEKDAYS.mapIndexed { index, day -> SelectOption(index + 1, day) },
                            onSelect = { slotDraft = currentSlotDraft.copy(dayOfWeek = it) },
                            enabled = !slotSaving,
                        )
                    }
                    Field(label = "Period", modifier = Modifier.weight(1f)) {
                        AppSelect(
                            selected = currentSlotDraft.periodNo,
                            options = (1..12).map { SelectOption(it, "Period $it") },
                            onSelect = { slotDraft = currentSlotDraft.copy(periodNo = it) },
                            enabled = !slotSaving,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field(label = "Starts", modifier = Modifier.weight(1f)) {
                        AppInput(
                            value = currentSlotDraft.startTime,
                            onValueChange = { if (it.length <= 5) slotDraft = currentSlotDraft.copy(startTime = it) },
                            placeholder = "HH:MM",
                            enabled = !slotSaving,
                        )
                    }
                    Field(label = "Ends", modifier = Modifier.weight(1f)) {
                        AppInput(
                            value = currentSlotDraft.endTime,
                            onValueChange = { if (it.length <= 5) slotDraft = currentSlotDraft.copy(endTime = it) },
                            placeholder = "HH:MM",
                            enabled = !slotSaving,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Room (optional)") {
                    AppInput(
                        value = currentSlotDraft.room,
                        onValueChange = { if (it.length <= 40) slotDraft = currentSlotDraft.copy(room = it) },
                        placeholder = "LH-101",
                        enabled = !slotSaving,
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { slotDraft = null },
                    variant = ButtonVariant.GHOST,
                    enabled = !slotSaving,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = if (currentSlotDraft.slotId != null) "Save class" else "Add class",
                    onClick = { submitSlot() },
                    loading = slotSaving,
                )
            },
        )
    }

    // Delete confirm
    val deleteSlot = slotToDelete
    ConfirmDialog(
        open = deleteSlot != null,
        title = "Remove this class?",
        description = if (deleteSlot != null) {
            val subject = subjectMap[deleteSlot.subjectId]
            val dayName = WEEKDAYS.getOrElse(deleteSlot.dayOfWeek - 1) { "Day ${deleteSlot.dayOfWeek}" }
            "${subject?.name ?: "Class"} on $dayName, period ${deleteSlot.periodNo} will be removed from your section timetable."
        } else {
            ""
        },
        confirmLabel = "Remove class",
        onConfirm = {
            val target = deleteSlot ?: return@ConfirmDialog
            if (deleting) return@ConfirmDialog
            deleting = true
            scope.launch {
                try {
                    vm.api.repDeleteTimetableSlot(target.id)
                    vm.toast("Class removed from the timetable.")
                    slotToDelete = null
                    vm.bumpDataVersion()
                } catch (e: Throwable) {
                    vm.toast(errorMessage(e, "Could not remove the class."))
                    slotToDelete = null
                } finally {
                    deleting = false
                }
            }
        },
        onDismiss = { if (!deleting) slotToDelete = null },
        tone = "danger",
        loading = deleting,
    )
}

// --- Notices ----------------------------------------------------------------

@Composable
private fun SectionNoticesTab(vm: AppViewModel, state: AppUiState, sectionId: String, profile: Profile) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()
    val noticesHandle = useAsync("section-notices", sectionId, state.dataVersion) {
        vm.api.fetchSectionNotices(sectionId)
    }
    val notices = noticesHandle.dataOrNull ?: emptyList()

    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lastSent by remember { mutableStateOf<Int?>(null) }
    var sending by remember { mutableStateOf(false) }

    fun send() {
        if (sending) return
        error = null
        lastSent = null
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.length !in 3..120) {
            error = "Notice title must be 3-120 characters."
            return
        }
        if (cleanBody.length !in 3..1000) {
            error = "Notice message must be 3-1000 characters."
            return
        }
        sending = true
        scope.launch {
            try {
                val result = vm.api.repSendNotice(cleanTitle, cleanBody)
                title = ""
                body = ""
                error = null
                lastSent = result.recipients
                vm.toast(
                    if (result.recipients > 0) {
                        "Notice sent to ${result.recipients} ${if (result.recipients == 1) "student" else "students"}."
                    } else {
                        "Notice saved, but your section has no students yet."
                    },
                )
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                lastSent = null
                error = errorMessage(e, "Could not send the notice.")
            } finally {
                sending = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column {
            SectionTitle(
                title = "Send a notice",
                subtitle = "Every student in your section gets it in Alerts right away - and on their devices if push is on.",
            )
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(40.dp).background(c.accentSoft, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Campaign, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("New notice", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                        Text("Only students in your section receive it.", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    Notice(error ?: "", tone = "danger")
                }
                if (lastSent != null) {
                    Spacer(Modifier.height(12.dp))
                    val sent = lastSent ?: 0
                    Notice(
                        if (sent > 0) "Notice delivered to $sent ${if (sent == 1) "student" else "students"}. It is now in their Alerts."
                        else "Notice saved, but your section has no students to notify yet.",
                        tone = "accent",
                    )
                }
                Spacer(Modifier.height(14.dp))
                Field(label = "Title") {
                    AppInput(
                        value = title,
                        onValueChange = { if (it.length <= 120) title = it },
                        placeholder = "Class cancelled tomorrow",
                        enabled = !sending,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(
                    label = "Message",
                    hint = "${body.trim().length}/1000 characters. Include the date, period or room if it matters.",
                ) {
                    AppInput(
                        value = body,
                        onValueChange = { if (it.length <= 1000) body = it },
                        placeholder = "Period 2 (Operating Systems) is cancelled on Monday because the faculty is on leave.",
                        enabled = !sending,
                        singleLine = false,
                        minLines = 4,
                        maxLines = 7,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Sent from your ${if (profile.role == "lr") "LR" else "CR"} account. Students see it under Alerts.",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        color = c.muted,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    AppButton(
                        text = "Send notice",
                        onClick = { send() },
                        icon = Icons.Outlined.Send,
                        loading = sending,
                        enabled = title.trim().length >= 3 && body.trim().length >= 3,
                    )
                }
            }
        }

        Column {
            SectionTitle(
                title = "Recent notices",
                subtitle = "What your section has been sent recently.",
            )
            when {
                noticesHandle.state is Async.Loading -> LoadingCards(1)
                noticesHandle.state is Async.Failure -> ErrorState(
                    message = "Recent notices could not be loaded.",
                    onRetry = noticesHandle.reload,
                )
                notices.isEmpty() -> AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(
                        icon = Icons.Outlined.Campaign,
                        title = "No notices sent yet",
                        description = "Your first notice will appear here and in every student's Alerts.",
                    )
                }
                else -> AppCard(modifier = Modifier.fillMaxWidth()) {
                    notices.forEachIndexed { index, notice ->
                        if (index > 0) DividerLine()
                        NoticeRow(notice, profile, state.settings.timezone)
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeRow(notice: SectionNotice, profile: Profile, timezone: String) {
    val c = AppTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                notice.title,
                fontFamily = BodyFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = c.ink,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                formatTimestamp(notice.createdAt, timezone) + if (notice.authorId == profile.id) " - You" else "",
                fontFamily = BodyFont,
                fontSize = 11.sp,
                color = c.muted,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            notice.body,
            fontFamily = BodyFont,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = c.ink2,
        )
    }
}
