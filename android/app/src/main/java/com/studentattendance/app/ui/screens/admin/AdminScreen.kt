package com.studentattendance.app.ui.screens.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.Section
import com.studentattendance.app.data.TempCredentials
import com.studentattendance.app.export.exportCredentialsCsv
import com.studentattendance.app.export.shareFile
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.CopyButton
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.loginEmail
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val TempCredentialsListSaver = listSaver<List<TempCredentials>, String>(
    save = { rows -> rows.flatMap { listOf(it.regNo, it.fullName, it.tempPassword) } },
    restore = { flat ->
        flat.chunked(3).mapNotNull { parts ->
            if (parts.size < 3) null else TempCredentials(parts[0], parts[1], parts[2])
        }
    },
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

    var selectedSectionId by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf("students") }
    var createOpen by remember { mutableStateOf(false) }
    var issued by rememberSaveable(stateSaver = TempCredentialsListSaver) { mutableStateOf<List<TempCredentials>>(emptyList()) }
    var issuedOpen by rememberSaveable { mutableStateOf(false) }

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
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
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
                        SegmentOption("reps", "Reps"),
                        SegmentOption("calendar", "Calendar"),
                        SegmentOption("notices", "Notices"),
                        SegmentOption("audit", "Audit log"),
                        SegmentOption("deliveries", "Deliveries"),
                        SegmentOption("rules", "Rules"),
                    ),
                )

                Spacer(Modifier.height(24.dp))

                key(activeSection.id) {
                    when (tab) {
                        "import" -> AdminImportTab(vm, state, activeSection, context, ::handleIssued)
                        "reps" -> AdminRepsTab(vm, state, activeSection, ::handleIssued)
                        "calendar" -> AdminCalendarTab(vm, state, activeSection, sections)
                        "notices" -> AdminNoticesTab(vm, state, activeSection, sections)
                        "audit" -> AdminAuditTab(vm, state, sections)
                        "deliveries" -> AdminDeliveriesTab(vm, state)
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
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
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
                                    fontFamily = MonoFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = c.ink,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    row.fullName,
                                    fontFamily = BodyFont,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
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
                                    fontFamily = MonoFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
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
                                fontFamily = MonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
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
