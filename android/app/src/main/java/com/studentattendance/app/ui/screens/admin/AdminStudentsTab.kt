package com.studentattendance.app.ui.screens.admin

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import com.studentattendance.app.data.BulkMoveResult
import com.studentattendance.app.data.ImportRowPayload
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.Section
import com.studentattendance.app.data.TempCredentials
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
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
import com.studentattendance.app.ui.components.IsoDatePickerDialog
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.isValidIsoDate
import com.studentattendance.app.util.todayIn
import com.studentattendance.app.util.validateImportRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

// --- Students tab -----------------------------------------------------------

@Composable
internal fun AdminStudentsTab(
    vm: AppViewModel,
    state: AppUiState,
    section: Section,
    allSections: List<Section>,
    onIssued: (List<TempCredentials>) -> Unit,
) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()
    val today = todayIn(state.settings.timezone)

    val rosterHandle = useAsync("admin-roster", section.id, state.dataVersion) {
        vm.api.fetchSectionRoster(section.id)
    }
    val students = rosterHandle.dataOrNull ?: emptyList()

    var search by remember { mutableStateOf("") }
    var resetTarget by remember { mutableStateOf<Profile?>(null) }
    var resetting by remember { mutableStateOf(false) }

    var moveTarget by remember { mutableStateOf<Profile?>(null) }
    var moveSectionId by remember { mutableStateOf("") }
    var moveDate by remember { mutableStateOf(today) }
    var moveError by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf(false) }
    var movePickerOpen by remember { mutableStateOf(false) }

    var addOpen by remember { mutableStateOf(false) }
    var addRegNo by remember { mutableStateOf("") }
    var addFullName by remember { mutableStateOf("") }
    var addEmail by remember { mutableStateOf("") }
    var addError by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }

    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bulkConfirm by remember { mutableStateOf(false) }
    var bulkRemoving by remember { mutableStateOf(false) }

    var bulkMoveOpen by remember { mutableStateOf(false) }
    var bulkMoveSectionId by remember { mutableStateOf("") }
    var bulkMoveDate by remember { mutableStateOf(today) }
    var bulkMoveError by remember { mutableStateOf<String?>(null) }
    var bulkMoveResult by remember { mutableStateOf<BulkMoveResult?>(null) }
    var bulkMoving by remember { mutableStateOf(false) }
    var bulkMovePickerOpen by remember { mutableStateOf(false) }

    var bulkResetConfirmOpen by remember { mutableStateOf(false) }
    var bulkResetting by remember { mutableStateOf(false) }

    var assignRepSeat by remember { mutableStateOf<String?>(null) }
    var assignRepConfirmOpen by remember { mutableStateOf(false) }
    var assigningRep by remember { mutableStateOf(false) }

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

    fun submitAdd() {
        if (adding) return
        val rowError = validateImportRow(addRegNo, addFullName, addEmail)
        if (rowError != null) {
            addError = rowError
            return
        }
        addError = null
        adding = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    vm.api.importStudents(
                        section.id,
                        listOf(
                            ImportRowPayload(
                                regNo = addRegNo.trim(),
                                fullName = addFullName.trim(),
                                contactEmail = addEmail.trim().ifEmpty { null },
                            ),
                        ),
                    )
                }
                val created = result.created.firstOrNull()
                if (created == null) {
                    addError = result.failed.firstOrNull()?.error ?: "The student could not be added."
                } else {
                    addOpen = false
                    addRegNo = ""
                    addFullName = ""
                    addEmail = ""
                    addError = null
                    onIssued(listOf(TempCredentials(created.regNo, created.fullName, created.tempPassword)))
                    vm.toast("${created.fullName} added to ${result.section.name.ifEmpty { section.name }}.")
                    vm.bumpDataVersion()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                addError = errorMessage(e, "Could not add the student.")
            } finally {
                adding = false
            }
        }
    }

    val otherSections = allSections.filter { it.id != section.id }
    val visible = remember(students, search) {
        val q = search.trim().lowercase(Locale.US)
        if (q.isEmpty()) students
        else students.filter {
            it.fullName.lowercase(Locale.US).contains(q) ||
                it.regNo.lowercase(Locale.US).contains(q) ||
                (it.contactEmail ?: "").lowercase(Locale.US).contains(q)
        }
    }
    val activeSelection = remember(selectedIds, students) {
        val valid = students.map { it.id }.toSet()
        selectedIds.filter { it in valid }.toSet()
    }
    val allVisibleSelected = visible.isNotEmpty() && visible.all { it.id in activeSelection }

    fun toggleSelected(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun toggleAllVisible() {
        selectedIds = if (allVisibleSelected) {
            selectedIds - visible.map { it.id }.toSet()
        } else {
            selectedIds + visible.map { it.id }.toSet()
        }
    }

    fun removeSelectedNow() {
        if (bulkRemoving) return
        val ids = activeSelection.toList()
        if (ids.isEmpty()) return
        bulkRemoving = true
        scope.launch {
            try {
                val result = vm.api.adminRemoveStudentsBulk(ids)
                bulkConfirm = false
                selectedIds = result.failed.map { it.profileId }.toSet()
                vm.toast(
                    if (result.failed.isNotEmpty()) {
                        "Removed ${result.removed.size} ${if (result.removed.size == 1) "student" else "students"}. ${result.failed.size} could not be removed."
                    } else {
                        "Removed ${result.removed.size} ${if (result.removed.size == 1) "student" else "students"}."
                    },
                )
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                bulkConfirm = false
                vm.toast(errorMessage(e, "Could not remove the selected students."))
            } finally {
                bulkRemoving = false
            }
        }
    }

    fun openMove(student: Profile) {
        moveError = null
        moveTarget = student
        moveSectionId = otherSections.firstOrNull()?.id ?: ""
        moveDate = today
    }

    fun submitMove() {
        val target = moveTarget ?: return
        if (moving) return
        if (moveSectionId.isBlank()) {
            moveError = "Choose the section to move this student into."
            return
        }
        if (moveSectionId == section.id) {
            moveError = "Choose a different section."
            return
        }
        if (!isValidIsoDate(moveDate)) {
            moveError = "Choose the date the move takes effect."
            return
        }
        if (moveDate > today) {
            moveError = "The effective date cannot be in the future."
            return
        }
        moveError = null
        moving = true
        scope.launch {
            try {
                vm.api.adminMoveStudent(target.id, moveSectionId, moveDate)
                val destination = allSections.firstOrNull { it.id == moveSectionId }
                vm.toast(
                    "${target.fullName} moved to ${destination?.name ?: "the new section"}. Earlier attendance stays with this section.",
                )
                moveTarget = null
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                moveError = errorMessage(e, "Could not move the student.")
            } finally {
                moving = false
            }
        }
    }

    val selectedStudents = remember(activeSelection, students) {
        students.filter { it.id in activeSelection }
    }

    fun openBulkMove() {
        bulkMoveError = null
        bulkMoveResult = null
        bulkMoveSectionId = otherSections.firstOrNull()?.id ?: ""
        bulkMoveDate = today
        bulkMoveOpen = true
    }

    fun submitBulkMove() {
        if (bulkMoving) return
        val ids = activeSelection.toList()
        if (ids.isEmpty()) return
        if (bulkMoveSectionId.isBlank()) {
            bulkMoveError = "Choose the section to move these students into."
            return
        }
        if (bulkMoveSectionId == section.id) {
            bulkMoveError = "Choose a different section."
            return
        }
        if (!isValidIsoDate(bulkMoveDate)) {
            bulkMoveError = "Choose the date the move takes effect."
            return
        }
        if (bulkMoveDate > today) {
            bulkMoveError = "The effective date cannot be in the future."
            return
        }
        bulkMoveError = null
        bulkMoving = true
        scope.launch {
            try {
                val result = vm.api.adminMoveStudentsBulk(ids, bulkMoveSectionId, bulkMoveDate)
                bulkMoveResult = result
                selectedIds = result.failed.map { it.studentId }.toSet()
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                bulkMoveError = errorMessage(e, "Could not move the selected students.")
            } finally {
                bulkMoving = false
            }
        }
    }

    fun resetSelectedPasswords() {
        if (bulkResetting) return
        val ids = activeSelection.toList()
        if (ids.isEmpty()) return
        bulkResetting = true
        scope.launch {
            try {
                val result = vm.api.resetPasswordsBulk(ids)
                bulkResetConfirmOpen = false
                val issuedRows = result.results
                    .filter { !it.tempPassword.isNullOrBlank() }
                    .map { TempCredentials(it.regNo ?: "", it.fullName ?: "", it.tempPassword ?: "") }
                if (issuedRows.isNotEmpty()) onIssued(issuedRows)
                selectedIds = result.results.filter { !it.error.isNullOrBlank() }.map { it.profileId }.toSet()
                vm.toast(
                    "Reset ${result.reset} ${if (result.reset == 1) "password" else "passwords"}." +
                        if (result.failed > 0) " ${result.failed} failed." else "",
                )
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                bulkResetConfirmOpen = false
                vm.toast(errorMessage(e, "Could not reset the selected passwords."))
            } finally {
                bulkResetting = false
            }
        }
    }

    fun confirmAssignRep() {
        val seat = assignRepSeat ?: return
        if (assigningRep) return
        val studentId = selectedStudents.firstOrNull()?.id ?: return
        assigningRep = true
        scope.launch {
            try {
                val result = vm.api.manageRepsAssign(section.id, seat.lowercase(Locale.US), studentId)
                assignRepConfirmOpen = false
                assignRepSeat = null
                vm.toast(
                    "${result.fullName ?: result.regNo} is now the $seat of ${section.name}." +
                        if (result.replacedProfileId != null) " The previous representative is now a student." else "",
                )
                selectedIds = emptySet()
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                assignRepConfirmOpen = false
                assignRepSeat = null
                vm.toast(errorMessage(e, "Could not assign the representative."))
            } finally {
                assigningRep = false
            }
        }
    }

    ConfirmDialog(
        open = resetTarget != null,
        title = resetTarget?.let { "Reset password for ${it.fullName}?" } ?: "Reset password?",
        description = "A new random temporary password is generated. Their existing sessions are signed out and they must choose a new password the next time they sign in.",
        confirmLabel = "Reset password",
        onConfirm = {
            val target = resetTarget ?: return@ConfirmDialog
            if (resetting) return@ConfirmDialog
            resetting = true
            scope.launch {
                try {
                    val result = vm.api.resetPassword(target.id)
                    resetTarget = null
                    onIssued(listOf(TempCredentials(result.regNo, result.fullName, result.tempPassword)))
                    vm.toast("Password reset for ${result.fullName}.")
                    vm.bumpDataVersion()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    resetTarget = null
                    vm.toast(errorMessage(e, "Could not reset the password."))
                } finally {
                    resetting = false
                }
            }
        },
        onDismiss = { if (!resetting) resetTarget = null },
        tone = "danger",
        loading = resetting,
    )

    if (bulkConfirm) {
        val count = activeSelection.size
        AlertDialogStyled(
            title = "Remove $count ${if (count == 1) "student" else "students"}?",
            onDismiss = { if (!bulkRemoving) bulkConfirm = false },
            description = "This permanently deletes each selected student's account, login and attendance history. This cannot be undone.",
            content = {
                Text(
                    "The following ${if (count == 1) "account" else "accounts"} will no longer be able to sign in or appear in ${section.name}:",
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
                    selectedStudents.take(12).forEach { student ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                student.fullName,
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
                                student.regNo,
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

    if (bulkMoveOpen) {
        val count = activeSelection.size
        val result = bulkMoveResult
        AlertDialogStyled(
            title = "Move $count selected ${if (count == 1) "student" else "students"}",
            onDismiss = {
                if (!bulkMoving) {
                    bulkMoveOpen = false
                    bulkMoveResult = null
                }
            },
            description = "Past attendance stays with the section where it was marked. The new section applies from the effective date.",
            content = {
                if (bulkMoveError != null) {
                    Notice(bulkMoveError ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                if (result != null) {
                    val movedCount = result.moved.size
                    val failedCount = result.failed.size
                    Notice(
                        text = "Moved $movedCount ${if (movedCount == 1) "student" else "students"} to " +
                            "${result.targetSection.name.ifEmpty { "the new section" }}." +
                            if (failedCount > 0) " $failedCount could not be moved." else "",
                        tone = if (movedCount > 0) "accent" else "danger",
                    )
                    if (result.failed.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.surface2, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            result.failed.forEach { item ->
                                Text(
                                    "${item.fullName} (${item.regNo}): ${item.error}",
                                    fontFamily = BodyFont,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = c.danger,
                                )
                            }
                        }
                    }
                } else {
                    Field(label = "Move to section") {
                        AppSelect(
                            selected = bulkMoveSectionId,
                            options = otherSections.map {
                                SelectOption(it.id, "${it.name} · Year ${it.year} · ${it.department}")
                            },
                            onSelect = { bulkMoveSectionId = it },
                            placeholder = if (otherSections.isEmpty()) "No other sections yet" else "Select…",
                            enabled = otherSections.isNotEmpty() && !bulkMoving,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    AdminDateField(
                        label = "Effective from",
                        iso = bulkMoveDate,
                        onClick = { if (!bulkMoving) bulkMovePickerOpen = true },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Defaults to today. Cannot be in the future.",
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = c.muted,
                    )
                    if (bulkMovePickerOpen) {
                        IsoDatePickerDialog(
                            initialIso = bulkMoveDate,
                            onDismiss = { bulkMovePickerOpen = false },
                            onSelect = {
                                bulkMovePickerOpen = false
                                bulkMoveDate = if (it > today) today else it
                            },
                        )
                    }
                }
            },
            footer = {
                AppButton(
                    text = if (result != null) "Close" else "Cancel",
                    onClick = {
                        bulkMoveOpen = false
                        bulkMoveResult = null
                    },
                    variant = ButtonVariant.GHOST,
                    enabled = !bulkMoving,
                )
                if (result == null) {
                    Spacer(Modifier.width(8.dp))
                    AppButton(
                        text = "Move $count ${if (count == 1) "student" else "students"}",
                        onClick = { submitBulkMove() },
                        icon = Icons.Outlined.ArrowForward,
                        loading = bulkMoving,
                        enabled = otherSections.isNotEmpty() && bulkMoveSectionId.isNotEmpty(),
                    )
                }
            },
        )
    }

    ConfirmDialog(
        open = bulkResetConfirmOpen,
        title = "Reset passwords for ${activeSelection.size} selected ${if (activeSelection.size == 1) "student" else "students"}?",
        description = "Each gets a new random temporary password. Existing sessions are signed out and everyone must choose a new password on next sign-in. The one-time credential list is shown right after.",
        confirmLabel = "Reset ${activeSelection.size} ${if (activeSelection.size == 1) "password" else "passwords"}",
        onConfirm = { resetSelectedPasswords() },
        onDismiss = { if (!bulkResetting) bulkResetConfirmOpen = false },
        tone = "danger",
        loading = bulkResetting,
    )

    val assignStudent = selectedStudents.firstOrNull()
    val assignSeatValue = assignRepSeat
    ConfirmDialog(
        open = assignRepConfirmOpen && assignSeatValue != null,
        title = "Make ${assignStudent?.fullName ?: "this student"} the $assignSeatValue of ${section.name}?",
        description = "The student becomes the $assignSeatValue. If someone already holds that seat, they become a regular student; their attendance and sign-in stay unchanged.",
        confirmLabel = "Make $assignSeatValue",
        onConfirm = { confirmAssignRep() },
        onDismiss = {
            if (!assigningRep) {
                assignRepConfirmOpen = false
                assignRepSeat = null
            }
        },
        tone = "primary",
        loading = assigningRep,
    )

    if (addOpen) {
        AlertDialogStyled(
            title = "Add student to ${section.name}",
            onDismiss = { if (!adding) addOpen = false },
            description = "Create one student account with their details. They will be asked to choose a new password on first sign-in.",
            content = {
                Field(label = "Register number", hint = "For example 23CS110. Must be unique.") {
                    AppInput(
                        value = addRegNo,
                        onValueChange = { if (it.length <= 32) addRegNo = it.uppercase(Locale.US) },
                        placeholder = "23CS110",
                        enabled = !adding,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Full name") {
                    AppInput(
                        value = addFullName,
                        onValueChange = { if (it.length <= 120) addFullName = it },
                        placeholder = "Student's full name",
                        enabled = !adding,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(
                    label = "Contact email (optional)",
                    hint = "Used only for attendance alerts if push is unavailable.",
                ) {
                    AppInput(
                        value = addEmail,
                        onValueChange = { if (it.length <= 254) addEmail = it },
                        placeholder = "name@example.com",
                        enabled = !adding,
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
                    onClick = { addOpen = false },
                    variant = ButtonVariant.GHOST,
                    enabled = !adding,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = "Add student",
                    onClick = { submitAdd() },
                    icon = Icons.Outlined.PersonAdd,
                    loading = adding,
                )
            },
        )
    }

    val pendingMove = moveTarget
    if (pendingMove != null) {
        AlertDialogStyled(
            title = "Move ${pendingMove.fullName}",
            onDismiss = { if (!moving) moveTarget = null },
            description = "Past attendance stays with the section where it was marked. The new section applies from the effective date.",
            content = {
                if (moveError != null) {
                    Notice(moveError ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.surface2, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(pendingMove.fullName, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, color = c.ink)
                        Spacer(Modifier.width(8.dp))
                        Text(pendingMove.regNo, fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                    }
                    Text(
                        "Currently in ${section.name} · Year ${section.year}",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = c.muted,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Move to section") {
                    AppSelect(
                        selected = moveSectionId,
                        options = otherSections.map {
                            SelectOption(it.id, "${it.name} · Year ${it.year} · ${it.department}")
                        },
                        onSelect = { moveSectionId = it },
                        placeholder = if (otherSections.isEmpty()) "No other sections yet" else "Select…",
                        enabled = otherSections.isNotEmpty() && !moving,
                    )
                }
                Spacer(Modifier.height(12.dp))
                AdminDateField(
                    label = "Effective from",
                    iso = moveDate,
                    onClick = { if (!moving) movePickerOpen = true },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Defaults to today. Cannot be in the future.",
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.muted,
                )
                if (movePickerOpen) {
                    IsoDatePickerDialog(
                        initialIso = moveDate,
                        onDismiss = { movePickerOpen = false },
                        onSelect = { moveDate = if (it > today) today else it },
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { moveTarget = null },
                    variant = ButtonVariant.GHOST,
                    enabled = !moving,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = "Move student",
                    onClick = { submitMove() },
                    icon = Icons.Outlined.ArrowForward,
                    loading = moving,
                    enabled = otherSections.isNotEmpty(),
                )
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    "Students in ${section.name}",
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    color = c.ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${students.size} ${if (students.size == 1) "student" else "students"} · Year ${section.year} · ${section.department}",
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.muted,
                )
                Spacer(Modifier.height(10.dp))
                AppInput(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = "Search name, reg no, email",
                )
                Spacer(Modifier.height(10.dp))
                AppButton(
                    text = "Add student",
                    onClick = { openAddStudent() },
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.PersonAdd,
                )
            }
            DividerLine()
            if (students.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = allVisibleSelected,
                        onCheckedChange = { toggleAllVisible() },
                        colors = checkboxColors,
                    )
                    Text(
                        "Select all" +
                            (if (visible.size != students.size) " shown" else "") +
                            " (${visible.size})",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = c.ink2,
                    )
                }
                if (activeSelection.isNotEmpty()) {
                    val busy = bulkRemoving || bulkMoving || bulkResetting || assigningRep
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${activeSelection.size} selected",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = c.muted,
                            )
                            AppButton(
                                text = "Clear",
                                onClick = { selectedIds = emptySet() },
                                variant = ButtonVariant.GHOST,
                                size = ButtonSize.SM,
                                enabled = !busy,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppButton(
                                text = "Move selected",
                                onClick = { openBulkMove() },
                                variant = ButtonVariant.SECONDARY,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.ArrowForward,
                                enabled = otherSections.isNotEmpty() && !busy,
                            )
                            AppButton(
                                text = "Reset passwords",
                                onClick = { bulkResetConfirmOpen = true },
                                variant = ButtonVariant.SECONDARY,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Key,
                                enabled = !busy,
                            )
                            if (activeSelection.size == 1) {
                                listOf("CR", "LR").forEach { seat ->
                                    AppButton(
                                        text = "Make $seat",
                                        onClick = {
                                            assignRepSeat = seat
                                            assignRepConfirmOpen = true
                                        },
                                        variant = ButtonVariant.SECONDARY,
                                        size = ButtonSize.SM,
                                        icon = Icons.Outlined.Person,
                                        enabled = !busy,
                                    )
                                }
                            }
                            AppButton(
                                text = "Remove selected",
                                onClick = { bulkConfirm = true },
                                variant = ButtonVariant.DANGER,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Delete,
                                enabled = !busy,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                DividerLine()
            }
            when {
                rosterHandle.state is Async.Loading -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(4) {
                        Box(Modifier.fillMaxWidth().height(42.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                    }
                }
                rosterHandle.state is Async.Failure -> Column(Modifier.padding(16.dp)) {
                    ErrorState(message = "The student list could not be loaded.", onRetry = rosterHandle.reload)
                }
                students.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.Person,
                    title = "No students in this section yet",
                    description = "Add one student at a time with their details, or use the Import tab for a CSV or Excel sheet. Each one gets their own temporary password.",
                    action = {
                        AppButton(
                            text = "Add student",
                            onClick = { openAddStudent() },
                            size = ButtonSize.SM,
                            icon = Icons.Outlined.PersonAdd,
                        )
                    },
                )
                visible.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.Search,
                    title = "No students match",
                    description = "Nobody in ${section.name} matches “${search.trim()}”.",
                )
                else -> visible.forEachIndexed { index, student ->
                    if (index > 0) DividerLine()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Checkbox(
                            checked = student.id in activeSelection,
                            onCheckedChange = { toggleSelected(student.id) },
                            colors = checkboxColors,
                        )
                        Spacer(Modifier.width(4.dp))
                        Column(Modifier.weight(1f).padding(top = 4.dp, bottom = 4.dp)) {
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
                            if (student.mustChangePassword) {
                                Spacer(Modifier.width(8.dp))
                                Badge("Temp password", tone = "warning")
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(student.regNo, fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                            Spacer(Modifier.width(10.dp))
                            if (!student.contactEmail.isNullOrBlank()) {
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
                                Text("No email on file", fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton(
                                text = "Reset password",
                                onClick = { resetTarget = student },
                                variant = ButtonVariant.SECONDARY,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Key,
                            )
                            AppButton(
                                text = "Move",
                                onClick = { openMove(student) },
                                variant = ButtonVariant.SECONDARY,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.ArrowForward,
                                enabled = otherSections.isNotEmpty(),
                            )
                        }
                        }
                    }
                }
            }
        }
        if (otherSections.isEmpty()) {
            Row(modifier = Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Moving a student needs a second section. Create one above and the Move button will become available. Enrollment history is preserved, so attendance already marked stays with ${section.name}.",
                    fontFamily = BodyFont,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = c.muted,
                )
            }
        }
    }
}
