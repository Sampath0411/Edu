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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.AttendanceApi
import com.studentattendance.app.data.OverviewStudent
import com.studentattendance.app.data.Section
import com.studentattendance.app.data.StudentDisputeRow
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppIconButton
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
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.StatBlock
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.normalizeEmail
import com.studentattendance.app.util.normalizeName
import com.studentattendance.app.util.normalizeRegNo
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.timeAgo
import com.studentattendance.app.util.validateEmail
import com.studentattendance.app.util.validateImportRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

private const val BATCH_REG_NO_HINT = "325506402001–325506402600"

private fun isAllowedBatchRegNo(input: String): Boolean {
    val regNo = normalizeRegNo(input)
    if (!Regex("^325506402\\d{3}$").matches(regNo)) return false
    val serial = regNo.substring(9).toIntOrNull() ?: return false
    return serial in 1..600
}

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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
    val sectionsHandle = useAsync("section-all-list", state.dataVersion) {
        try {
            vm.api.fetchSections()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }
    val repsHandle = useAsync("section-reps", sectionId, state.dataVersion) {
        try {
            vm.api.fetchSectionReps(sectionId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }
    val repSeats = remember(repsHandle.dataOrNull) {
        (repsHandle.dataOrNull ?: emptyList()).associate { it.rep.profileId to it.rep.repType }
    }
    val context = LocalContext.current

    var filter by rememberSaveable { mutableStateOf("all") }
    var search by rememberSaveable { mutableStateOf("") }
    var showEarlier by rememberSaveable { mutableStateOf(false) }
    var decision by remember { mutableStateOf<Pair<StudentDisputeRow, Boolean>?>(null) }
    var resolving by remember { mutableStateOf(false) }

    // Roster management: add, move and remove students.
    var addOpen by remember { mutableStateOf(false) }
    var addRegNo by remember { mutableStateOf("") }
    var addFullName by remember { mutableStateOf("") }
    var addEmail by remember { mutableStateOf("") }
    var addError by remember { mutableStateOf<String?>(null) }
    var addBusy by remember { mutableStateOf(false) }
    var addedRegNo by rememberSaveable { mutableStateOf<String?>(null) }
    var addedName by rememberSaveable { mutableStateOf("") }
    var addedPassword by rememberSaveable { mutableStateOf("") }
    var manageStudent by remember { mutableStateOf<OverviewStudent?>(null) }
    var moveTarget by remember { mutableStateOf("") }
    var moveBusy by remember { mutableStateOf(false) }
    var removeStudent by remember { mutableStateOf<OverviewStudent?>(null) }
    var removeBusy by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bulkConfirm by remember { mutableStateOf(false) }
    var bulkRemoving by remember { mutableStateOf(false) }
    val checkboxColors = CheckboxDefaults.colors(
        checkedColor = c.accent,
        uncheckedColor = c.lineStrong,
        checkmarkColor = c.accentInk,
    )

    fun openAddStudent() {
        addRegNo = ""
        addFullName = ""
        addEmail = ""
        addError = null
        addOpen = true
    }

    fun submitAddStudent() {
        if (addBusy) return
        val regNo = normalizeRegNo(addRegNo)
        val fullName = normalizeName(addFullName)
        val email = normalizeEmail(addEmail)
        val problem = when {
            regNo.isEmpty() -> "Enter the student's register number."
            !isAllowedBatchRegNo(regNo) -> "Use a register number between $BATCH_REG_NO_HINT."
            else -> validateImportRow(regNo, fullName, email) ?: validateEmail(email)
        }
        if (problem != null) {
            addError = problem
            return
        }
        addBusy = true
        addError = null
        scope.launch {
            try {
                val result = vm.api.repAddStudent(regNo, fullName, email.ifBlank { null })
                addOpen = false
                addedRegNo = result.student.regNo
                addedName = result.student.fullName
                addedPassword = result.tempPassword
                vm.toast("${result.student.fullName} was added to your section.")
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                addError = errorMessage(e, "Could not add the student.")
            } finally {
                addBusy = false
            }
        }
    }

    fun moveStudent(student: OverviewStudent) {
        if (moveBusy || moveTarget.isBlank()) return
        moveBusy = true
        scope.launch {
            try {
                vm.api.repMoveStudent(student.studentId, moveTarget)
                val targetName = (sectionsHandle.dataOrNull ?: emptyList()).firstOrNull { it.id == moveTarget }?.name ?: "the new section"
                vm.toast("${student.fullName} was moved to $targetName.")
                manageStudent = null
                moveTarget = ""
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not move the student."))
            } finally {
                moveBusy = false
            }
        }
    }

    fun removeStudentNow() {
        val student = removeStudent ?: return
        if (removeBusy) return
        removeBusy = true
        scope.launch {
            try {
                vm.api.repRemoveStudent(student.studentId)
                vm.toast("${student.fullName} was removed from your section.")
                removeStudent = null
                manageStudent = null
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not remove the student."))
            } finally {
                removeBusy = false
            }
        }
    }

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
    // CR/LR accounts appear in the overview too, but only student accounts can
    // be deleted. Representatives are never selectable.
    val activeSelection = remember(selectedIds, students, repSeats) {
        val valid = students.map { it.student.studentId }.filter { it !in repSeats }.toSet()
        selectedIds.filter { it in valid }.toSet()
    }
    val selectableVisible = remember(visibleStudents, repSeats) {
        visibleStudents.filter { it.student.studentId !in repSeats }
    }
    val allVisibleSelected =
        selectableVisible.isNotEmpty() && selectableVisible.all { it.student.studentId in activeSelection }
    val selectedRows = remember(activeSelection, students) {
        students.filter { it.student.studentId in activeSelection }
    }

    fun toggleSelected(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun toggleAllVisible() {
        if (allVisibleSelected) {
            selectedIds = selectedIds - selectableVisible.map { it.student.studentId }.toSet()
        } else {
            selectedIds = selectedIds + selectableVisible.map { it.student.studentId }.toSet()
        }
    }

    fun removeSelectedNow() {
        if (bulkRemoving) return
        val ids = activeSelection.toList()
        if (ids.isEmpty()) return
        bulkRemoving = true
        scope.launch {
            try {
                val result = vm.api.repRemoveStudentsBulk(ids)
                bulkConfirm = false
                selectedIds = result.failed.map { it.profileId }.toSet()
                vm.toast(
                    if (result.failed.isNotEmpty()) {
                        "Removed ${result.removed.size} ${if (result.removed.size == 1) "student" else "students"}. ${result.failed.size} could not be removed."
                    } else {
                        "Removed ${result.removed.size} ${if (result.removed.size == 1) "student" else "students"} from your section."
                    },
                )
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                bulkConfirm = false
                vm.toast(errorMessage(e, "Could not remove the selected students."))
            } finally {
                bulkRemoving = false
            }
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
                            onReject = { decision = dispute to false },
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
    SectionTitle(
        title = "Students",
        subtitle = "Add students in the $BATCH_REG_NO_HINT range, move them between sections, or remove them.",
        action = {
            AppButton(
                text = "Add student",
                onClick = { openAddStudent() },
                icon = Icons.Outlined.PersonAdd,
                size = ButtonSize.SM,
            )
        },
    )
    when {
        overviewHandle.state is Async.Loading -> LoadingCards(1)
        overviewHandle.state is Async.Failure -> Unit
        else -> {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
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
                if (students.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = allVisibleSelected,
                            onCheckedChange = { toggleAllVisible() },
                            enabled = selectableVisible.isNotEmpty(),
                            colors = checkboxColors,
                        )
                        Text(
                            "Select all" +
                                (if (selectableVisible.size != students.size - repSeats.size) " shown" else "") +
                                " (${selectableVisible.size})",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            color = if (selectableVisible.isEmpty()) c.muted else c.ink2,
                        )
                    }
                    if (activeSelection.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${activeSelection.size} selected",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = c.muted,
                            )
                            Spacer(Modifier.width(8.dp))
                            AppButton(
                                text = "Clear",
                                onClick = { selectedIds = emptySet() },
                                variant = ButtonVariant.GHOST,
                                size = ButtonSize.SM,
                                enabled = !bulkRemoving,
                            )
                            Spacer(Modifier.width(6.dp))
                            AppButton(
                                text = "Remove selected",
                                onClick = { bulkConfirm = true },
                                variant = ButtonVariant.DANGER,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Delete,
                                enabled = !bulkRemoving,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                DividerLine()
                if (visibleStudents.isEmpty()) {
                    EmptyState(
                        icon = Icons.Outlined.Person,
                        title = if (students.isEmpty()) "No students yet" else "No students match",
                        description = if (students.isEmpty()) {
                            "Tap Add student to enrol someone in your section, or ask the admin to import students."
                        } else {
                            "Try a different filter or clear the search."
                        },
                    )
                } else {
                    visibleStudents.forEachIndexed { index, row ->
                        if (index > 0) DividerLine()
                        val student = row.student
                        val seat = repSeats[student.studentId]
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            if (seat == null) {
                                Checkbox(
                                    checked = student.studentId in activeSelection,
                                    onCheckedChange = { toggleSelected(student.studentId) },
                                    colors = checkboxColors,
                                )
                                Spacer(Modifier.width(4.dp))
                            } else {
                                Spacer(Modifier.width(12.dp))
                            }
                            Column(Modifier.weight(1f).padding(top = 4.dp, bottom = 4.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            student.fullName,
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 16.sp,
                                            lineHeight = 22.sp,
                                            color = c.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (seat != null) {
                                            Spacer(Modifier.width(6.dp))
                                            Badge(seat, tone = "accent")
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(student.regNo, fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                                        if (!student.contactEmail.isNullOrBlank()) {
                                            Spacer(Modifier.width(10.dp))
                                            Icon(Icons.Outlined.Mail, contentDescription = null, tint = c.muted, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                student.contactEmail ?: "",
                                                fontFamily = BodyFont,
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                color = c.muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        } else {
                                            Spacer(Modifier.width(10.dp))
                                            Text("No email on file", fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                if (row.state == RiskState.NEUTRAL) {
                                    Text("No classes yet", fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = c.muted)
                                } else {
                                    RiskPill(state = row.state, percent = row.percent, small = true)
                                }
                                AppIconButton(
                                    icon = Icons.Outlined.MoreVert,
                                    contentDescription = "Manage ${student.fullName}",
                                    onClick = {
                                        moveTarget = ""
                                        manageStudent = student
                                    },
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${student.attended}/${student.total} attended (${student.missed} missed)",
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = c.muted,
                            )
                            }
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
            suspiciousHandle.state is Async.Loading -> Column(Modifier.padding(16.dp)) {
                Box(Modifier.width(200.dp).height(16.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                Spacer(Modifier.height(10.dp))
                Box(Modifier.width(260.dp).height(14.dp).background(c.surface2, RoundedCornerShape(8.dp)))
            }
            suspiciousHandle.state is Async.Failure || (suspiciousHandle.state is Async.Success && suspicious == null) -> {
                Text(
                    "Device signals are not available right now. You can still view attendance above.",
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.muted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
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
                                Text("Device ", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, color = c.ink)
                                Text(
                                    device.deviceRef,
                                    fontFamily = MonoFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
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
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                            color = c.ink,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(account.regNo, fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, color = c.muted)
                                        if (!account.sectionName.isNullOrBlank()) {
                                            Text(" · ${account.sectionName}", fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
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

    // --- Add student dialog -------------------------------------------------
    if (addOpen) {
        AlertDialogStyled(
            title = "Add a student",
            description = "Create an account for a student in your section. They will be asked to choose a new password on first sign-in.",
            onDismiss = { if (!addBusy) addOpen = false },
            content = {
                Field(
                    label = "Register number",
                    hint = "Must be between $BATCH_REG_NO_HINT (12 digits).",
                ) {
                    AppInput(
                        value = addRegNo,
                        onValueChange = { addRegNo = it.uppercase(Locale.US).take(12) },
                        placeholder = "325506402001",
                        enabled = !addBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Full name") {
                    AppInput(
                        value = addFullName,
                        onValueChange = { addFullName = it },
                        placeholder = "Student's full name",
                        enabled = !addBusy,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Contact email", hint = "Optional. Used for important fallback alerts.") {
                    AppInput(
                        value = addEmail,
                        onValueChange = { addEmail = it },
                        placeholder = "name@example.com",
                        enabled = !addBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )
                }
                if (addError != null) {
                    Spacer(Modifier.height(12.dp))
                    Notice(addError ?: "", tone = "danger")
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { if (!addBusy) addOpen = false },
                    variant = ButtonVariant.GHOST,
                    enabled = !addBusy,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = "Add student",
                    onClick = { submitAddStudent() },
                    icon = Icons.Outlined.PersonAdd,
                    loading = addBusy,
                )
            },
        )
    }

    // --- Temporary credentials after adding a student ----------------------
    if (addedRegNo != null) {
        AlertDialogStyled(
            title = "Student added",
            description = "Share these temporary credentials with the student. They must change the password at first sign-in.",
            onDismiss = { addedRegNo = null },
            content = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.surface2, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                ) {
                    Text(addedName, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                    Text(addedRegNo ?: "", fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                }
                Spacer(Modifier.height(14.dp))
                Text("Temporary password", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.surface, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        addedPassword,
                        fontFamily = MonoFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        color = c.ink,
                        modifier = Modifier.weight(1f),
                    )
                    AppIconButton(
                        icon = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy password",
                        onClick = {
                            val manager = context.getSystemService(android.content.ClipboardManager::class.java)
                            manager?.setPrimaryClip(android.content.ClipData.newPlainText("Temporary password", addedPassword))
                            vm.toast("Temporary password copied.")
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Notice("This password is shown only once. If it is lost, ask the admin to reset the student's password.", tone = "neutral")
            },
            footer = {
                AppButton(text = "Done", onClick = { addedRegNo = null })
            },
        )
    }

    // --- Manage one student: move or remove --------------------------------
    val managed = manageStudent
    if (managed != null) {
        val managedSeat = repSeats[managed.studentId]
        val otherSections = (sectionsHandle.dataOrNull ?: emptyList()).filter { it.id != sectionId }
        AlertDialogStyled(
            title = managed.fullName,
            description = "${managed.regNo} · currently in your section",
            onDismiss = { if (!moveBusy && !removeBusy) manageStudent = null },
            content = {
                Field(label = "Move to another section", hint = "Their attendance history stays with them.") {
                    AppSelect(
                        selected = moveTarget,
                        options = if (otherSections.isEmpty()) {
                            emptyList()
                        } else {
                            otherSections.map { SelectOption(it.id, "${it.name} · Year ${it.year} · ${it.department}") }
                        },
                        onSelect = { moveTarget = it },
                        placeholder = if (otherSections.isEmpty()) "No other sections available" else "Choose a section…",
                        enabled = otherSections.isNotEmpty() && !moveBusy,
                    )
                }
                Spacer(Modifier.height(10.dp))
                AppButton(
                    text = "Move student",
                    onClick = { moveStudent(managed) },
                    icon = Icons.Outlined.SwapHoriz,
                    enabled = moveTarget.isNotBlank() && !moveBusy && !removeBusy,
                    loading = moveBusy,
                    fullWidth = true,
                )
                Spacer(Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.dangerSoft.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(14.dp),
                ) {
                    Text("Remove from section", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (managedSeat != null) {
                            "Representative accounts cannot be removed here. Ask the admin to replace or remove this seat."
                        } else {
                            "Deletes this student's account and attendance history. Use this only when the student has left the class or was added by mistake."
                        },
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = c.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    AppButton(
                        text = "Remove student",
                        onClick = { removeStudent = managed },
                        variant = ButtonVariant.DANGER,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Delete,
                        enabled = !moveBusy && !removeBusy && managedSeat == null,
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Close",
                    onClick = { manageStudent = null },
                    variant = ButtonVariant.GHOST,
                    enabled = !moveBusy && !removeBusy,
                )
            },
        )
    }

    val removing = removeStudent
    ConfirmDialog(
        open = removing != null,
        title = "Remove ${removing?.fullName ?: "student"}?",
        description = "This permanently deletes the student's account, login and attendance history. This cannot be undone.",
        confirmLabel = "Remove student",
        onConfirm = { removeStudentNow() },
        onDismiss = { if (!removeBusy) removeStudent = null },
        tone = "danger",
        loading = removeBusy,
    )

    if (bulkConfirm) {
        val count = activeSelection.size
        AlertDialogStyled(
            title = "Remove $count ${if (count == 1) "student" else "students"}?",
            onDismiss = { if (!bulkRemoving) bulkConfirm = false },
            description = "This permanently deletes each selected student's account, login and attendance history. This cannot be undone.",
            content = {
                Text(
                    "The following ${if (count == 1) "account" else "accounts"} will no longer be able to sign in or appear in your section:",
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.muted,
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.surface2, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    selectedRows.take(12).forEach { row ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                row.student.fullName,
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                row.student.regNo,
                                fontFamily = MonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = c.muted,
                            )
                        }
                    }
                    if (count > 12) {
                        Text(
                            "and ${count - 12} more",
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                    }
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { if (!bulkRemoving) bulkConfirm = false },
                    variant = ButtonVariant.GHOST,
                    enabled = !bulkRemoving,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = "Remove $count ${if (count == 1) "student" else "students"}",
                    onClick = { removeSelectedNow() },
                    variant = ButtonVariant.DANGER,
                    loading = bulkRemoving,
                )
            },
        )
    }
}

private fun formatThreshold(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
