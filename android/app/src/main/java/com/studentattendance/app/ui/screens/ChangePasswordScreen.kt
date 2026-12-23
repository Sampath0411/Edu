package com.studentattendance.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.SessionTimerChip
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppIconButton
import com.studentattendance.app.ui.components.AppPasswordField
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.Logo
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.appBackground
import com.studentattendance.app.util.checkPassword
import com.studentattendance.app.util.passwordStrength
import com.studentattendance.app.util.validateNewPassword

@Composable
fun ChangePasswordScreen(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    var current by rememberSaveable { mutableStateOf("") }
    var next by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var signingOut by remember { mutableStateOf(false) }
    val error = localError ?: state.passwordChangeError
    val busy = state.passwordChangeBusy

    val checks = checkPassword(next)
    val strength = passwordStrength(next)
    val allOk = checks.allOk
    val profile = state.profile
    val firstName = profile?.fullName?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.takeIf { it.isNotEmpty() }
    val greeting = if (firstName != null) "Hi $firstName, you" else "You"

    val strengthColors = listOf(c.danger, c.danger, c.warning, c.accent, c.safe)

    fun submit() {
        if (busy) return
        localError = null
        vm.clearPasswordChangeError()
        if (current.isEmpty()) {
            localError = "Enter your current (temporary) password."
            return
        }
        validateNewPassword(next)?.let { localError = it; return }
        if (next == current) {
            localError = "Choose a new password that is different from your current one."
            return
        }
        if (next != confirm) {
            localError = "The two passwords do not match."
            return
        }
        val lower = next.lowercase()
        if (lower.contains("attendance@2026") || lower == "password") {
            localError = "Choose a password that is not easy to guess."
            return
        }
        vm.changePassword(current, next)
    }

    Box(Modifier.fillMaxSize().appBackground()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SessionTimerChip(state.sessionDeadline)
                    AppIconButton(
                        icon = if (state.theme == "dark") Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = if (state.theme == "dark") "Switch to light theme" else "Switch to dark theme",
                        onClick = { vm.setTheme(if (state.theme == "dark") "light" else "dark") },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Logo()
            Spacer(Modifier.height(22.dp))

            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = c.accent, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("Choose your own password", fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, color = c.ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    "$greeting signed in with a temporary password" +
                        (profile?.regNo?.takeIf { it.isNotBlank() }?.let { " for $it" } ?: "") +
                        ". Set a password only you know to continue.",
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.muted,
                )
                Spacer(Modifier.height(18.dp))

                if (error != null) {
                    Notice(error ?: "", tone = "danger")
                    Spacer(Modifier.height(10.dp))
                }
                if (state.passwordSyncPending) {
                    Notice(
                        "Your password was changed. Finish clearing the temporary-password flag on your profile.",
                        tone = "warning",
                    )
                    Spacer(Modifier.height(10.dp))
                    AppButton(
                        text = "Retry profile update",
                        onClick = { vm.retryCompletePasswordChange() },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        loading = busy,
                    )
                    Spacer(Modifier.height(14.dp))
                }

                Field(
                    label = "Current password",
                    hint = "Enter the temporary password you just signed in with.",
                ) {
                    AppPasswordField(
                        value = current,
                        onValueChange = { if (it.length <= 128) current = it },
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Field(label = "New password") {
                    AppPasswordField(
                        value = next,
                        onValueChange = { if (it.length <= 128) next = it },
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                }
                Spacer(Modifier.height(12.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Password strength", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = c.muted)
                    Text(
                        strength.label,
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (allOk) c.safe else c.warning,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(4) { index ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (index < strength.score) strengthColors[strength.score] else c.surface2,
                                ),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                val rules = listOf(
                    checks.minLength to "At least 12 characters",
                    checks.upper to "One uppercase letter",
                    checks.lower to "One lowercase letter",
                    checks.digit to "One number",
                    checks.symbol to "One symbol (like ! or #)",
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rules.forEach { (ok, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (ok) Icons.Outlined.Check else Icons.Outlined.Close,
                                contentDescription = null,
                                tint = if (ok) c.safe else c.muted,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(label, fontFamily = BodyFont, fontSize = 14.sp, color = if (ok) c.safe else c.muted)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Field(label = "Confirm new password") {
                    AppPasswordField(
                        value = confirm,
                        onValueChange = { if (it.length <= 128) confirm = it },
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        isError = confirm.isNotEmpty() && confirm != next,
                    )
                }
                if (confirm.isNotEmpty() && confirm != next) {
                    Spacer(Modifier.height(6.dp))
                    Text("The two passwords do not match.", fontFamily = BodyFont, fontSize = 13.sp, color = c.danger)
                }
                Spacer(Modifier.height(16.dp))
                AppButton(
                    text = "Save password and continue",
                    onClick = { submit() },
                    modifier = Modifier.fillMaxWidth(),
                    size = ButtonSize.LG,
                    loading = busy,
                    enabled = current.isNotEmpty() && allOk && next != current && next == confirm && confirm.isNotEmpty(),
                    fullWidth = true,
                )
            }

            Spacer(Modifier.height(14.dp))
            AppButton(
                text = "Sign out instead",
                onClick = {
                    if (!signingOut) {
                        signingOut = true
                        vm.signOut()
                    }
                },
                variant = ButtonVariant.GHOST,
                size = ButtonSize.SM,
                icon = Icons.Outlined.Logout,
                loading = signingOut,
            )
        }
    }
}
