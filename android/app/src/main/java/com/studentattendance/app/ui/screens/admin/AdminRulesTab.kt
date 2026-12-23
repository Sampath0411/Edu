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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Warning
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.SwitchRow
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.util.errorMessage
import kotlinx.coroutines.launch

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

// --- Rules tab --------------------------------------------------------------

@Composable
internal fun AdminRulesTab(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()
    val settings = state.settings

    var threshold by remember(settings.attendanceThreshold) { mutableStateOf(settings.attendanceThreshold.toString()) }
    var warning by remember(settings.warningThreshold) { mutableStateOf(settings.warningThreshold.toString()) }
    var excused by remember(settings.excusedCountsPresent) { mutableStateOf(settings.excusedCountsPresent) }
    var timezone by remember(settings.timezone) { mutableStateOf(settings.timezone) }
    var timeoutEnabled by remember(settings.studentSessionTimeoutEnabled) { mutableStateOf(settings.studentSessionTimeoutEnabled) }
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
        timezone != settings.timezone ||
        timeoutEnabled != settings.studentSessionTimeoutEnabled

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
                vm.api.adminUpdateSettings(danger, warn, excused, timezone.trim(), timeoutEnabled)
                vm.refreshSettings()
                vm.bumpDataVersion()
                vm.toast("Attendance rules updated for everyone.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                formError = errorMessage(e, "Could not save the rules.")
            } finally {
                saving = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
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
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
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
            SwitchRow(
                label = "Student session timeout (3 minutes)",
                description = "When on, student accounts are signed out automatically 3 minutes after signing in and see a countdown in the app. Turn off to let students stay signed in. Representatives and admins are never signed out by this timer.",
                checked = timeoutEnabled,
                onChange = { timeoutEnabled = it },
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
                        timeoutEnabled = settings.studentSessionTimeoutEnabled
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
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.muted,
                )
            }
        }
    }
}
