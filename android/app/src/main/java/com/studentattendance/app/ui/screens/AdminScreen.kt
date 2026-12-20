package com.studentattendance.app.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.ImportFailed
import com.studentattendance.app.data.ImportRowPayload
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.RepWithProfile
import com.studentattendance.app.data.Section
import com.studentattendance.app.data.TempCredentials
import com.studentattendance.app.export.exportCredentialsCsv
import com.studentattendance.app.export.shareFile
import com.studentattendance.app.export.templateCsv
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
import com.studentattendance.app.ui.components.CopyButton
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.IsoDatePickerDialog
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.SwitchRow
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.PreviewImportRow
import com.studentattendance.app.util.addDays
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.isValidIsoDate
import com.studentattendance.app.util.loginEmail
import com.studentattendance.app.util.normalizeEmail
import com.studentattendance.app.util.normalizeName
import com.studentattendance.app.util.normalizeRegNo
import com.studentattendance.app.util.parseStudentSheet
import com.studentattendance.app.util.previewImportRows
import com.studentattendance.app.util.todayIn
import com.studentattendance.app.util.validateEmail
import com.studentattendance.app.util.validateRegNo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val ADMIN_TIMEZONES = listOf(
    "Asia/Kolkata",
    "Asia/Dubai",
    "Asia/Singapore",
    "Asia/Tokyo",
    "Europe/London",
    "Europe/Berlin",
    "America/New_York",
    "America/Chicago",
    "America/Los_Angeles",
    "Australia/Sydney",
    "UTC",
)

private const val MAX_IMPORT_ROWS = 200

private data class ImportOutcome(
    val sectionName: String,
    val created: List<TempCredentials>,
    val failed: List<ImportFailed>,
)

private fun sortSections(sections: List<Section>): List<Section> =
    sections.sortedWith(
        compareBy<Section> { it.year }
            .thenBy { it.name.lowercase(Locale.US) }
            .thenBy { it.department.lowercase(Locale.US) },
    )

@Composable
fun AdminScreen(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = todayIn(state.settings.timezone)

    val sectionsHandle = useAsync("admin-sections", state.dataVersion) {
        vm.api.fetchSections()
    }
    val sections = remember(sectionsHandle.dataOrNull) {
        sortSections(sectionsHandle.dataOrNull ?: emptyList())
    }

    var selectedSectionId by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("students") }
    var createOpen by remember { mutableStateOf(false) }
    var issued by remember { mutableStateOf<List<TempCredentials>>(emptyList()) }
    var issuedOpen by remember { mutableStateOf(false) }

    val activeSection = sections.firstOrNull { it.id == selectedSectionId } ?: sections.firstOrNull()

    fun handleIssued(rows: List<TempCredentials>) {
        if (rows.isEmpty()) return
        issued = rows + issued
        issuedOpen = true
    }

    fun downloadIssued() {
        if (issued.isEmpty()) return
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    exportCredentialsCsv(context, issued, "student-attendance-credentials-$today")
                }
                shareFile(context, file, "text/csv")
                vm.toast("Downloaded ${issued.size} temporary ${if (issued.size == 1) "password" else "passwords"}.")
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not create the credentials file."))
            }
        }
    }

    ScreenColumn {
        PageHeading(
            eyebrow = "Admin",
            title = "Admin tools",
            subtitle = "Sections, students, representatives and the rules that decide who is safe, on warning or at risk.",
            action = {
                AppButton(
                    text = "Credentials" + if (issued.isNotEmpty()) " (${issued.size})" else "",
                    onClick = { issuedOpen = true },
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.Key,
                    enabled = issued.isNotEmpty(),
                )
            },
        )

        when {
            sectionsHandle.state is Async.Loading -> LoadingCards(2)
            sectionsHandle.state is Async.Failure -> ErrorState(
                message = "Sections could not be loaded.",
                onRetry = sectionsHandle.reload,
            )
            sections.isEmpty() -> AppCard(modifier = Modifier.fillMaxWidth()) {
                EmptyState(
                    icon = Icons.Outlined.Person,
                    title = "Create your first section",
                    description = "Start with a class group such as “CSE-A”. Then import its students and pick a CR and LR. Subjects and the timetable are set up in the database seed or by your Supabase admin.",
                    action = {
                        AppButton(
                            text = "New section",
                            onClick = { createOpen = true },
                            icon = Icons.Outlined.Add,
                        )
                    },
                )
            }
            activeSection != null -> {
                AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                    Field(label = "Working section") {
                        AppSelect(
                            selected = activeSection.id,
                            options = sections.map {
                                SelectOption(it.id, "${it.name} · Year ${it.year} · ${it.department}")
                            },
                            onSelect = { selectedSectionId = it },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    AppButton(
                        text = "New section",
                        onClick = { createOpen = true },
                        variant = ButtonVariant.SECONDARY,
                        icon = Icons.Outlined.Add,
                    )
                }

                Spacer(Modifier.height(16.dp))

                SegmentedControl(
                    value = tab,
                    onChange = { tab = it },
                    options = listOf(
                        SegmentOption("students", "Students"),
                        SegmentOption("import", "Import"),
                        SegmentOption("reps", "Representatives"),
                        SegmentOption("rules", "Rules"),
                    ),
                )

                Spacer(Modifier.height(18.dp))

                key(activeSection.id) {
                    when (tab) {
                        "import" -> AdminImportTab(vm, state, activeSection, context, ::handleIssued)
                        "reps" -> AdminRepsTab(vm, state, activeSection, ::handleIssued)
                        "rules" -> AdminRulesTab(vm, state)
                        else -> AdminStudentsTab(vm, state, activeSection, sections, ::handleIssued)
                    }
                }
            }
        }
    }

    // Create section dialog
    if (createOpen) {
        var name by remember { mutableStateOf("") }
        var year by remember { mutableStateOf(1) }
        var department by remember { mutableStateOf("") }
        var formError by remember { mutableStateOf<String?>(null) }
        var creating by remember { mutableStateOf(false) }

        fun submit() {
            if (creating) return
            val trimmedName = name.trim()
            val trimmedDept = department.trim()
            if (trimmedName.length !in 1..80) {
                formError = "Section name must be 1 to 80 characters."
                return
            }
            if (trimmedDept.length !in 1..120) {
                formError = "Enter the department (1 to 120 characters)."
                return
            }
            if (year !in 1..6) {
                formError = "Year must be a whole number from 1 to 6."
                return
            }
            formError = null
            creating = true
            scope.launch {
                try {
                    val created = vm.api.adminCreateSection(trimmedName, year, trimmedDept)
                    vm.toast("Section “${created.name}” created.")
                    selectedSectionId = created.id
                    createOpen = false
                    vm.bumpDataVersion()
                } catch (e: Throwable) {
                    formError = errorMessage(e, "Could not create the section.")
                } finally {
                    creating = false
                }
            }
        }

        AlertDialogStyled(
            title = "New section",
            onDismiss = { if (!creating) createOpen = false },
            description = "A section is a class group — for example “CSE-A”. Students and representatives belong to one section at a time.",
            content = {
                if (formError != null) {
                    Notice(formError ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                Field(label = "Section name", hint = "Shown on reports and on every student's home screen.") {
                    AppInput(
                        value = name,
                        onValueChange = { if (it.length <= 80) name = it },
                        placeholder = "CSE-A",
                        enabled = !creating,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field(label = "Year", modifier = Modifier.weight(1f)) {
                        AppSelect(
                            selected = year,
                            options = (1..6).map { SelectOption(it, "Year $it") },
                            onSelect = { year = it },
                            enabled = !creating,
                        )
                    }
                    Field(label = "Department", modifier = Modifier.weight(1.6f)) {
                        AppInput(
                            value = department,
                            onValueChange = { if (it.length <= 120) department = it },
                            placeholder = "Computer Science and Engineering",
                            enabled = !creating,
                        )
                    }
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { createOpen = false },
                    variant = ButtonVariant.GHOST,
                    enabled = !creating,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = "Create section",
                    onClick = { submit() },
                    icon = Icons.Outlined.Add,
                    loading = creating,
                )
            },
        )
    }

    // Issued temporary credentials dialog
    if (issuedOpen) {
        AlertDialogStyled(
            title = "Temporary passwords",
            onDismiss = { issuedOpen = false },
            description = "Share these privately with each person. They are shown only in this app session and are not stored anywhere else.",
            large = true,
            content = {
                if (issued.isEmpty()) {
                    Text("Nothing issued yet in this session.", fontFamily = BodyFont, fontSize = 14.sp, color = c.muted)
                } else {
                    Notice(
                        "These passwords cannot be shown again. Download the CSV or copy each password before closing this window. Everyone must choose their own password at first sign-in.",
                        tone = "warning",
                    )
                    Spacer(Modifier.height(12.dp))
                    issued.forEachIndexed { index, row ->
                        if (index > 0) DividerLine()
                        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    row.regNo,
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = c.ink,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    row.fullName,
                                    fontFamily = BodyFont,
                                    fontSize = 14.sp,
                                    color = c.ink2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    row.tempPassword,
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = c.ink,
                                    modifier = Modifier
                                        .background(c.surface2, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                CopyButton(text = row.tempPassword, label = "Copy password")
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                loginEmail(row.regNo),
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                color = c.muted,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Students sign in with their register number and this password. “Sign-in email” is the internal address the app uses under the hood; they never need to type it.",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = c.muted,
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Close",
                    onClick = { issuedOpen = false },
                    variant = ButtonVariant.GHOST,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = "Download CSV",
                    onClick = { downloadIssued() },
                    variant = ButtonVariant.SECONDARY,
                    icon = Icons.Outlined.Download,
                    enabled = issued.isNotEmpty(),
                )
            },
        )
    }
}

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
private fun AdminStudentsTab(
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
                    description = "Use the Import tab to add students from a CSV or Excel sheet. Each one gets their own temporary password.",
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

// --- Import tab -------------------------------------------------------------

private fun fileNameFor(context: Context, uri: Uri): String {
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val name = cursor.getString(index)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    } catch (_: Throwable) {
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "students.csv"
}

@Composable
private fun AdminImportTab(
    vm: AppViewModel,
    state: AppUiState,
    section: Section,
    context: Context,
    onIssued: (List<TempCredentials>) -> Unit,
) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()

    var fileName by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<List<PreviewImportRow>>(emptyList()) }
    var truncated by remember { mutableStateOf(false) }
    var fileError by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<ImportOutcome?>(null) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }

    val readyRows = remember(preview) { preview.filter { it.error == null } }
    val invalidRows = remember(preview) { preview.filter { it.error != null } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickedUri = uri
    }

    LaunchedEffect(pickedUri) {
        val uri = pickedUri ?: return@LaunchedEffect
        pickedUri = null
        fileError = null
        outcome = null
        reading = true
        try {
            val name = fileNameFor(context, uri)
            val parsed = withContext(Dispatchers.IO) {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw Exception("That file could not be read. Use a .csv or .xlsx file.")
                if (bytes.size > 12 * 1024 * 1024) throw Exception("That file is too large to import.")
                parseStudentSheet(name, bytes, MAX_IMPORT_ROWS)
            }
            if (parsed.rows.isEmpty()) {
                preview = emptyList()
                truncated = false
                fileName = null
                fileError = "No student rows were found in that file. The first row can be a header: reg_no, full_name, contact_email."
            } else {
                preview = previewImportRows(parsed.rows)
                truncated = parsed.truncated
                fileName = name
            }
        } catch (e: Throwable) {
            preview = emptyList()
            truncated = false
            fileName = null
            fileError = errorMessage(e, "That file could not be read. Use a .csv or .xlsx file.")
        } finally {
            reading = false
        }
    }

    fun clearFile() {
        preview = emptyList()
        fileName = null
        truncated = false
        fileError = null
    }

    fun runImport() {
        if (importing || reading || readyRows.isEmpty()) return
        importing = true
        scope.launch {
            try {
                val payload = readyRows.map {
                    ImportRowPayload(
                        regNo = it.regNo,
                        fullName = it.fullName,
                        contactEmail = it.contactEmail.ifEmpty { null },
                    )
                }
                val result = withContext(Dispatchers.IO) { vm.api.importStudents(section.id, payload) }
                val localFailed = invalidRows.map {
                    ImportFailed(
                        regNo = it.regNo.ifEmpty { "Row ${it.row}" },
                        fullName = it.fullName,
                        error = "Row ${it.row}: ${it.error ?: "Invalid row."}",
                    )
                }
                val merged = ImportOutcome(
                    sectionName = result.section.name.ifEmpty { section.name },
                    created = result.created.map { TempCredentials(it.regNo, it.fullName, it.tempPassword) },
                    failed = localFailed + result.failed,
                )
                outcome = merged
                preview = emptyList()
                fileName = null
                truncated = false
                if (merged.created.isNotEmpty()) onIssued(merged.created)
                vm.bumpDataVersion()
                if (merged.created.isNotEmpty()) {
                    vm.toast(
                        "Imported ${merged.created.size} ${if (merged.created.size == 1) "student" else "students"} into ${merged.sectionName}." +
                            if (merged.failed.isNotEmpty()) " ${merged.failed.size} skipped." else "",
                    )
                } else {
                    vm.toast("No students were imported. Check the skipped rows below.")
                }
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "The import could not be completed."))
            } finally {
                importing = false
            }
        }
    }

    fun shareTemplate() {
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { templateCsv(context) }
                shareFile(context, file, "text/csv")
                vm.toast("Template CSV is ready to share.")
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not create the template."))
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            SectionTitle(
                title = "Import students into ${section.name}",
                subtitle = "Upload a CSV or Excel sheet with register number, full name and an optional contact email. Up to 200 students at a time.",
                action = {
                    AppButton(
                        text = "Template CSV",
                        onClick = { shareTemplate() },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Download,
                    )
                },
            )
            Surface(
                onClick = {
                    if (!reading) {
                        try {
                            picker.launch(arrayOf("*/*"))
                        } catch (_: Throwable) {
                        }
                    }
                },
                enabled = !reading,
                shape = RoundedCornerShape(18.dp),
                color = c.bgTint.copy(alpha = 0.45f),
                border = BorderStroke(2.dp, c.lineStrong),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(48.dp).background(c.accentSoft, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Upload, contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (reading) "Reading the sheet…" else "Choose a CSV or Excel file",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = c.ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Columns: reg_no, full_name, contact_email (optional). Headers like “Register No”, “Name” and “Email” also work.",
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = c.muted,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            if (fileError != null) {
                Spacer(Modifier.height(12.dp))
                Notice(fileError ?: "", tone = "danger")
            }
        }

        if (preview.isNotEmpty()) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = c.accent, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                fileName ?: "Selected sheet",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${preview.size} ${if (preview.size == 1) "row" else "rows"} found · ${readyRows.size} ready" +
                                if (invalidRows.isNotEmpty()) " · ${invalidRows.size} need fixing" else "" +
                                if (truncated) " · only the first $MAX_IMPORT_ROWS rows will be imported" else "",
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                    }
                    AppButton(
                        text = "Remove file",
                        onClick = { clearFile() },
                        variant = ButtonVariant.GHOST,
                        size = ButtonSize.SM,
                        enabled = !importing,
                    )
                }
                if (invalidRows.isNotEmpty()) {
                    DividerLine()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Notice(
                            "Rows with problems are skipped and listed after the import. Fix them in the sheet and import again, or import the ${readyRows.size} ready ${if (readyRows.size == 1) "row" else "rows"} now.",
                            tone = "warning",
                        )
                    }
                }
                DividerLine()
                preview.forEachIndexed { index, row ->
                    if (index > 0) DividerLine()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (row.error != null) c.dangerSoft.copy(alpha = 0.35f) else Color.Transparent)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "#${row.row}",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = c.muted,
                                modifier = Modifier.width(40.dp),
                            )
                            Text(
                                row.regNo.ifEmpty { "—" },
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = c.ink,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                row.fullName.ifEmpty { "—" },
                                fontFamily = BodyFont,
                                fontSize = 13.sp,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(40.dp))
                            if (!row.contactEmail.isNullOrBlank()) {
                                Text(
                                    row.contactEmail ?: "",
                                    fontFamily = BodyFont,
                                    fontSize = 12.sp,
                                    color = c.ink2,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Text("No email", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted, modifier = Modifier.weight(1f))
                            }
                            if (row.error != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Close, contentDescription = null, tint = c.danger, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        row.error ?: "",
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 11.sp,
                                        color = c.danger,
                                    )
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = c.safe, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Ready", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = c.safe)
                                }
                            }
                        }
                    }
                }
                DividerLine()
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.Key, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Each new student gets a random temporary password. Passwords are shown once after the import and must be changed at first sign-in.",
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = c.muted,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    AppButton(
                        text = "Import ${readyRows.size} ${if (readyRows.size == 1) "student" else "students"}",
                        onClick = { runImport() },
                        icon = Icons.Outlined.Upload,
                        loading = importing,
                        enabled = readyRows.isNotEmpty() && !reading && !importing,
                        fullWidth = true,
                    )
                }
            }
        }

        val lastOutcome = outcome
        if (lastOutcome != null) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Last import into ${lastOutcome.sectionName}",
                            fontFamily = DisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = c.ink,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${lastOutcome.created.size} created" +
                            if (lastOutcome.failed.isNotEmpty()) " · ${lastOutcome.failed.size} skipped" else "",
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        color = c.muted,
                    )
                }
                DividerLine()
                if (lastOutcome.failed.isEmpty()) {
                    Text(
                        "Every row was imported. Use the Credentials button at the top of the page to view and download the temporary passwords for ${lastOutcome.sectionName}.",
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = c.muted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                } else {
                    lastOutcome.failed.forEachIndexed { index, row ->
                        if (index > 0) DividerLine()
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(row.regNo, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = c.ink)
                                Spacer(Modifier.width(8.dp))
                                Text(row.fullName.ifEmpty { "Unnamed row" }, fontFamily = BodyFont, fontSize = 13.sp, color = c.ink2)
                            }
                            Text(row.error, fontFamily = BodyFont, fontSize = 12.sp, color = c.danger, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

// --- Representatives tab ----------------------------------------------------

@Composable
private fun AdminRepsTab(
    vm: AppViewModel,
    state: AppUiState,
    section: Section,
    onIssued: (List<TempCredentials>) -> Unit,
) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()

    val repsHandle = useAsync("admin-reps", section.id, state.dataVersion) {
        vm.api.fetchSectionReps(section.id)
    }
    val rosterHandle = useAsync("admin-reps-roster", section.id, state.dataVersion) {
        vm.api.fetchSectionRoster(section.id)
    }
    val reps = repsHandle.dataOrNull ?: emptyList()
    val roster = rosterHandle.dataOrNull ?: emptyList()
    val assignable = roster.filter { student -> reps.none { it.rep.profileId == student.id } }

    var repType by remember { mutableStateOf("CR") }
    var regNo by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }

    var assignSeat by remember { mutableStateOf<String?>(null) }
    var assignProfileId by remember { mutableStateOf("") }
    var assigning by remember { mutableStateOf(false) }

    var removeTarget by remember { mutableStateOf<RepWithProfile?>(null) }
    var removing by remember { mutableStateOf(false) }

    fun repFor(type: String): RepWithProfile? = reps.firstOrNull { it.rep.repType.equals(type, ignoreCase = true) }

    fun createRep() {
        if (creating) return
        formError = null
        val regErr = validateRegNo(regNo)
        if (regErr != null) {
            formError = regErr
            return
        }
        val cleanName = normalizeName(fullName)
        if (cleanName.length !in 2..120) {
            formError = "Full name must be 2–120 characters."
            return
        }
        val emailErr = validateEmail(email)
        if (emailErr != null) {
            formError = emailErr
            return
        }
        creating = true
        scope.launch {
            try {
                val result = vm.api.manageRepsCreate(
                    sectionId = section.id,
                    repType = repType.lowercase(Locale.US),
                    regNo = normalizeRegNo(regNo),
                    fullName = cleanName,
                    contactEmail = normalizeEmail(email).ifEmpty { null },
                )
                if (!result.tempPassword.isNullOrBlank()) {
                    onIssued(listOf(TempCredentials(result.regNo, result.fullName ?: "Representative", result.tempPassword ?: "")))
                }
                vm.toast(
                    "${result.fullName ?: result.regNo} is now the ${result.repType ?: repType} of ${section.name}." +
                        if (result.replacedProfileId != null) " The previous representative is now a student." else "",
                )
                regNo = ""
                fullName = ""
                email = ""
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                formError = errorMessage(e, "Could not add the representative.")
            } finally {
                creating = false
            }
        }
    }

    fun openAssign(seat: String) {
        assignSeat = seat
        assignProfileId = assignable.firstOrNull()?.id ?: ""
    }

    fun submitAssign() {
        val seat = assignSeat ?: return
        if (assigning) return
        if (assignProfileId.isEmpty()) return
        assigning = true
        scope.launch {
            try {
                val result = vm.api.manageRepsAssign(section.id, seat.lowercase(Locale.US), assignProfileId)
                vm.toast(
                    "${result.fullName ?: result.regNo} is now the ${result.repType ?: seat} of ${section.name}." +
                        if (result.replacedProfileId != null) " The previous representative is now a student." else "",
                )
                assignSeat = null
                assignProfileId = ""
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not assign the representative."))
                assignSeat = null
            } finally {
                assigning = false
            }
        }
    }

    ConfirmDialog(
        open = removeTarget != null,
        title = removeTarget?.let { "Remove ${it.profile?.fullName ?: "this representative"}?" } ?: "Remove representative?",
        description = "They become a regular student again. Their account, password and attendance record are kept.",
        confirmLabel = "Remove representative",
        onConfirm = {
            val target = removeTarget ?: return@ConfirmDialog
            if (removing) return@ConfirmDialog
            removing = true
            scope.launch {
                try {
                    val result = vm.api.manageRepsRemove(target.rep.profileId)
                    vm.toast("${result.fullName ?: result.regNo} is now a student.")
                    removeTarget = null
                    vm.bumpDataVersion()
                } catch (e: Throwable) {
                    vm.toast(errorMessage(e, "Could not remove the representative."))
                    removeTarget = null
                } finally {
                    removing = false
                }
            }
        },
        onDismiss = { if (!removing) removeTarget = null },
        tone = "danger",
        loading = removing,
    )

    val currentSeat = assignSeat
    if (currentSeat != null) {
        val currentRep = repFor(currentSeat)
        AlertDialogStyled(
            title = "Assign a $currentSeat for ${section.name}",
            onDismiss = { if (!assigning) assignSeat = null },
            description = "Pick a student from this section. They keep their attendance record and sign-in password; their role changes right away.",
            content = {
                if (assignable.isEmpty()) {
                    Notice(
                        "There are no students in ${section.name} who are not already representatives. Import students first or create a new account.",
                        tone = "warning",
                    )
                } else {
                    if (currentRep != null) {
                        Notice(
                            "The current $currentSeat will be moved back to a student account. Their attendance and sign-in stay unchanged.",
                            tone = "warning",
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Field(label = "Student") {
                        AppSelect(
                            selected = assignProfileId,
                            options = assignable.map { SelectOption(it.id, "${it.regNo} — ${it.fullName}") },
                            onSelect = { assignProfileId = it },
                            enabled = !assigning,
                        )
                    }
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { assignSeat = null },
                    variant = ButtonVariant.GHOST,
                    enabled = !assigning,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = "Make $currentSeat",
                    onClick = { submitAssign() },
                    loading = assigning,
                    enabled = assignable.isNotEmpty() && assignProfileId.isNotEmpty(),
                )
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Column {
            SectionTitle(
                title = "Representative seats",
                subtitle = "CR and LR have the same rights: mark attendance, review disputes and see reports for this section only.",
            )
            when {
                repsHandle.state is Async.Loading -> LoadingCards(1)
                repsHandle.state is Async.Failure -> ErrorState(
                    message = "Representatives could not be loaded.",
                    onRetry = repsHandle.reload,
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("CR" to "Class Representative", "LR" to "Lady Representative").forEach { (seat, seatTitle) ->
                        val rep = repFor(seat)
                        val repProfile = rep?.profile
                        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Badge(seat, tone = if (seat == "CR") "accent" else "neutral")
                                    Spacer(Modifier.width(8.dp))
                                    Text(seatTitle, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = c.ink)
                                }
                                if (rep != null) Badge("Filled", tone = "safe", dot = true)
                                else Badge("Open seat", tone = "outline")
                            }
                            Spacer(Modifier.height(10.dp))
                            when {
                                rep != null && repProfile != null -> {
                                    Text(repProfile.fullName, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(repProfile.regNo, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                        Spacer(Modifier.width(8.dp))
                                        if (!repProfile.contactEmail.isNullOrBlank()) {
                                            Icon(Icons.Outlined.Mail, contentDescription = null, tint = c.muted, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                repProfile.contactEmail ?: "",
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
                                    if (repProfile.mustChangePassword) {
                                        Spacer(Modifier.height(6.dp))
                                        Badge("Has not signed in yet", tone = "warning")
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        AppButton(
                                            text = "Replace with student",
                                            onClick = { openAssign(seat) },
                                            variant = ButtonVariant.SECONDARY,
                                            size = ButtonSize.SM,
                                            enabled = assignable.isNotEmpty(),
                                        )
                                        AppButton(
                                            text = "Remove",
                                            onClick = { removeTarget = rep },
                                            variant = ButtonVariant.GHOST,
                                            size = ButtonSize.SM,
                                            icon = Icons.Outlined.Delete,
                                        )
                                    }
                                }
                                rep != null -> {
                                    Text(
                                        "This seat is linked to an account that could not be loaded.",
                                        fontFamily = BodyFont,
                                        fontSize = 13.sp,
                                        color = c.muted,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    AppButton(
                                        text = "Free up seat",
                                        onClick = { removeTarget = rep },
                                        variant = ButtonVariant.GHOST,
                                        size = ButtonSize.SM,
                                        icon = Icons.Outlined.Delete,
                                    )
                                }
                                else -> {
                                    Text(
                                        "Nobody holds this seat yet. Create a new account below, or promote a student from ${section.name}.",
                                        fontFamily = BodyFont,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = c.muted,
                                    )
                                    if (assignable.isNotEmpty()) {
                                        Spacer(Modifier.height(10.dp))
                                        AppButton(
                                            text = "Assign a student",
                                            onClick = { openAssign(seat) },
                                            variant = ButtonVariant.SECONDARY,
                                            size = ButtonSize.SM,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            SectionTitle(
                title = "Create a new representative account",
                subtitle = "Creates a fresh account with a random temporary password. The current holder of the chosen seat becomes a student.",
            )
            if (formError != null) {
                Notice(formError ?: "", tone = "danger")
                Spacer(Modifier.height(12.dp))
            }
            Field(label = "Seat") {
                AppSelect(
                    selected = repType,
                    options = listOf(
                        SelectOption("CR", "CR — Class Representative"),
                        SelectOption("LR", "LR — Lady Representative"),
                    ),
                    onSelect = { repType = it },
                    enabled = !creating,
                )
            }
            Spacer(Modifier.height(12.dp))
            Field(label = "Register number") {
                AppInput(
                    value = regNo,
                    onValueChange = { if (it.length <= 32) regNo = it },
                    placeholder = "22CS045",
                    enabled = !creating,
                )
            }
            Spacer(Modifier.height(12.dp))
            Field(label = "Full name") {
                AppInput(
                    value = fullName,
                    onValueChange = { if (it.length <= 120) fullName = it },
                    placeholder = "Student's full name",
                    enabled = !creating,
                )
            }
            Spacer(Modifier.height(12.dp))
            Field(label = "Contact email (optional)", hint = "Used only for attendance alerts if push is unavailable.") {
                AppInput(
                    value = email,
                    onValueChange = { if (it.length <= 254) email = it },
                    placeholder = "name@example.com",
                    enabled = !creating,
                )
            }
            Spacer(Modifier.height(14.dp))
            AppButton(
                text = "Create $repType account",
                onClick = { createRep() },
                icon = Icons.Outlined.Settings,
                loading = creating,
                fullWidth = true,
            )
        }
    }
}

// --- Rules tab --------------------------------------------------------------

@Composable
private fun AdminRulesTab(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()
    val settings = state.settings

    var threshold by remember(settings.attendanceThreshold) { mutableStateOf(settings.attendanceThreshold.toString()) }
    var warning by remember(settings.warningThreshold) { mutableStateOf(settings.warningThreshold.toString()) }
    var excused by remember(settings.excusedCountsPresent) { mutableStateOf(settings.excusedCountsPresent) }
    var timezone by remember(settings.timezone) { mutableStateOf(settings.timezone) }
    var formError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val timezoneOptions = remember(settings.timezone) {
        val list = ADMIN_TIMEZONES.toMutableList()
        if (settings.timezone.isNotBlank() && settings.timezone !in list) list.add(0, settings.timezone)
        list
    }

    val dangerNumber = threshold.trim().toIntOrNull()
    val warningNumber = warning.trim().toIntOrNull()
    val previewValid = dangerNumber != null && warningNumber != null &&
        dangerNumber in 1..100 && warningNumber in dangerNumber..100
    val dirty = threshold != settings.attendanceThreshold.toString() ||
        warning != settings.warningThreshold.toString() ||
        excused != settings.excusedCountsPresent ||
        timezone != settings.timezone

    fun save() {
        if (saving) return
        formError = null
        val danger = dangerNumber
        val warn = warningNumber
        if (danger == null || danger !in 1..100) {
            formError = "The minimum attendance must be a whole number from 1 to 100."
            return
        }
        if (warn == null || warn !in 1..100) {
            formError = "The safe threshold must be a whole number from 1 to 100."
            return
        }
        if (warn < danger) {
            formError = "The safe threshold must be at least the minimum attendance percentage."
            return
        }
        if (timezone.trim().isEmpty()) {
            formError = "Choose a timezone."
            return
        }
        saving = true
        scope.launch {
            try {
                vm.api.adminUpdateSettings(danger, warn, excused, timezone.trim())
                vm.refreshSettings()
                vm.bumpDataVersion()
                vm.toast("Attendance rules updated for everyone.")
            } catch (e: Throwable) {
                formError = errorMessage(e, "Could not save the rules.")
            } finally {
                saving = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            SectionTitle(
                title = "Attendance rules",
                subtitle = "Applies to every section, report, notification and student home screen. Saving recalculates everyone's risk state.",
            )
            if (formError != null) {
                Notice(formError ?: "", tone = "danger")
                Spacer(Modifier.height(12.dp))
            }
            Field(
                label = "Minimum attendance (%)",
                hint = "Students below this are “at risk” (red).",
            ) {
                AppInput(
                    value = threshold,
                    onValueChange = { if (it.length <= 3 && it.all { ch -> ch.isDigit() }) threshold = it },
                    placeholder = "75",
                    enabled = !saving,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            Spacer(Modifier.height(12.dp))
            Field(
                label = "Safe attendance (%)",
                hint = "Students from the minimum up to just below this are on “warning” (amber); at or above it they are safe (green).",
            ) {
                AppInput(
                    value = warning,
                    onValueChange = { if (it.length <= 3 && it.all { ch -> ch.isDigit() }) warning = it },
                    placeholder = "80",
                    enabled = !saving,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            Spacer(Modifier.height(14.dp))
            if (previewValid && dangerNumber != null && warningNumber != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.surface2, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Safe at ${warningNumber}% or above · Warning from ${dangerNumber}% to just below ${warningNumber}% · At risk below ${dangerNumber}%",
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = c.ink2,
                    )
                }
            } else {
                Notice(
                    "Enter whole numbers from 1 to 100. The safe threshold must be at least the minimum attendance percentage.",
                    tone = "warning",
                )
            }
            Spacer(Modifier.height(14.dp))
            SwitchRow(
                label = "OD and medical leave count as present",
                description = "When on, approved on-duty and medical absences count as attended in percentages, risk states and exports. When off, they count as missed.",
                checked = excused,
                onChange = { excused = it },
                enabled = !saving,
            )
            Spacer(Modifier.height(8.dp))
            Field(
                label = "College timezone",
                hint = "Used for “today”, daily reminders and timestamps.",
            ) {
                AppSelect(
                    selected = timezone,
                    options = timezoneOptions.map { SelectOption(it, it) },
                    onSelect = { timezone = it },
                    enabled = !saving,
                )
            }
            Spacer(Modifier.height(14.dp))
            DividerLine()
            Spacer(Modifier.height(12.dp))
            if (dirty) {
                Text(
                    "Unsaved changes",
                    fontFamily = BodyFont,
                    fontSize = 12.sp,
                    color = c.muted,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppButton(
                    text = "Discard",
                    onClick = {
                        threshold = settings.attendanceThreshold.toString()
                        warning = settings.warningThreshold.toString()
                        excused = settings.excusedCountsPresent
                        timezone = settings.timezone
                        formError = null
                    },
                    variant = ButtonVariant.GHOST,
                    enabled = dirty && !saving,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = "Save rules",
                    onClick = { save() },
                    icon = Icons.Outlined.Settings,
                    loading = saving,
                    enabled = dirty && previewValid && !saving,
                )
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = c.accent, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Percentages are attended ÷ held classes, where only held sessions count (cancelled classes and holidays are ignored). " +
                        "The exact value decides the colour: a student at ${dangerNumber ?: settings.attendanceThreshold}% is never rounded up into the safe band. " +
                        "Notifications are sent once when a student drops into a lower band (safe → warning → danger) and never repeated for the same drop; recovering resets it quietly.",
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = c.muted,
                )
            }
        }
    }
}
