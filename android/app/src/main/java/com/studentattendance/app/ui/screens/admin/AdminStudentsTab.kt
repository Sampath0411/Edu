package com.studentattendance.app.ui.screens.admin

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.isValidIsoDate
import com.studentattendance.app.util.todayIn
import com.studentattendance.app.util.validateImportRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
private fun AdminDateField(label: String, iso: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Field(label = label, modifier = modifier) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (isValidIsoDate(iso)) formatDate(iso, "medium") else "Choose a date",
                    fontFamily = BodyFont,
                    fontSize = 15.sp,
                    color = c.ink,
                )
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = c.muted)
            }
        }
    }
}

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
            } catch (e: Throwable) {
                moveError = errorMessage(e, "Could not move the student.")
            } finally {
                moving = false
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
                        Text(pendingMove.fullName, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = c.ink)
                        Spacer(Modifier.width(8.dp))
                        Text(pendingMove.regNo, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                    }
                    Text(
                        "Currently in ${section.name} · Year ${section.year}",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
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
                    fontSize = 13.sp,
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
                    fontSize = 18.sp,
                    color = c.ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${students.size} ${if (students.size == 1) "student" else "students"} · Year ${section.year} · ${section.department}",
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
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
            when {
                rosterHandle.state is Async.Loading -> Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                student.fullName,
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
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
                            Text(student.regNo, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                            Spacer(Modifier.width(10.dp))
                            if (!student.contactEmail.isNullOrBlank()) {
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
                                Text("No email on file", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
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
