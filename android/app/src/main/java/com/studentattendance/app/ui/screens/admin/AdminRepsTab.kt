package com.studentattendance.app.ui.screens.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Settings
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
import com.studentattendance.app.data.RepWithProfile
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
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.normalizeEmail
import com.studentattendance.app.util.normalizeName
import com.studentattendance.app.util.normalizeRegNo
import com.studentattendance.app.util.validateEmail
import com.studentattendance.app.util.validateRegNo
import kotlinx.coroutines.launch
import java.util.Locale

// --- Representatives tab ----------------------------------------------------

@Composable
internal fun AdminRepsTab(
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

    var selectedRepIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bulkRemoveConfirmOpen by remember { mutableStateOf(false) }
    var bulkRemovingReps by remember { mutableStateOf(false) }
    val activeRepSelection = remember(selectedRepIds, reps) {
        val valid = reps.map { it.rep.profileId }.toSet()
        selectedRepIds.filter { it in valid }.toSet()
    }
    val checkboxColors = CheckboxDefaults.colors(
        checkedColor = c.accent,
        uncheckedColor = c.lineStrong,
        checkmarkColor = c.accentInk,
    )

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
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                formError = errorMessage(e, "Could not add the representative.")
            } finally {
                creating = false
            }
        }
    }

    fun toggleRepSelected(id: String) {
        selectedRepIds = if (id in selectedRepIds) selectedRepIds - id else selectedRepIds + id
    }

    fun removeSelectedRepsNow() {
        if (bulkRemovingReps) return
        val ids = activeRepSelection.toList()
        if (ids.isEmpty()) return
        bulkRemovingReps = true
        scope.launch {
            try {
                val result = vm.api.adminRemoveRepsBulk(ids)
                bulkRemoveConfirmOpen = false
                selectedRepIds = result.failed.map { it.profileId }.toSet()
                vm.toast(
                    "Removed ${result.removed.size} ${if (result.removed.size == 1) "representative" else "representatives"}." +
                        if (result.failed.isNotEmpty()) " ${result.failed.size} failed." else "",
                )
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                bulkRemoveConfirmOpen = false
                vm.toast(errorMessage(e, "Could not remove the selected representatives."))
            } finally {
                bulkRemovingReps = false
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
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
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
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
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

    ConfirmDialog(
        open = bulkRemoveConfirmOpen,
        title = "Remove ${activeRepSelection.size} selected ${if (activeRepSelection.size == 1) "representative" else "representatives"}?",
        description = "They become regular students again. Their accounts, passwords and attendance records are kept.",
        confirmLabel = "Remove rep role",
        onConfirm = { removeSelectedRepsNow() },
        onDismiss = { if (!bulkRemovingReps) bulkRemoveConfirmOpen = false },
        tone = "danger",
        loading = bulkRemovingReps,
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

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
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
                    if (activeRepSelection.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${activeRepSelection.size} selected",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = c.muted,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppButton(
                                    text = "Clear",
                                    onClick = { selectedRepIds = emptySet() },
                                    variant = ButtonVariant.GHOST,
                                    size = ButtonSize.SM,
                                    enabled = !bulkRemovingReps,
                                )
                                Spacer(Modifier.width(6.dp))
                                AppButton(
                                    text = "Remove rep role",
                                    onClick = { bulkRemoveConfirmOpen = true },
                                    variant = ButtonVariant.DANGER,
                                    size = ButtonSize.SM,
                                    icon = Icons.Outlined.Delete,
                                    enabled = !bulkRemovingReps,
                                )
                            }
                        }
                    }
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
                                    if (rep != null) {
                                        Checkbox(
                                            checked = rep.rep.profileId in activeRepSelection,
                                            onCheckedChange = { toggleRepSelected(rep.rep.profileId) },
                                            colors = checkboxColors,
                                        )
                                        Spacer(Modifier.width(2.dp))
                                    }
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
                                    Text(repProfile.fullName, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(repProfile.regNo, fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                                        Spacer(Modifier.width(8.dp))
                                        if (!repProfile.contactEmail.isNullOrBlank()) {
                                            Icon(Icons.Outlined.Mail, contentDescription = null, tint = c.muted, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                repProfile.contactEmail ?: "",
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
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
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
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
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
