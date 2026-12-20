package com.studentattendance.app.ui.screens.section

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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.OverviewStudent
import com.studentattendance.app.data.StudentDisputeRow
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.ConfirmDialog
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.StatBlock
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.timeAgo
import kotlinx.coroutines.launch
import java.util.Locale

private data class OverviewRow(
    val student: OverviewStudent,
    val percent: Double?,
    val state: RiskState,
)

@Composable
internal fun SectionOverviewTab(vm: AppViewModel, state: AppUiState, sectionId: String) {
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
