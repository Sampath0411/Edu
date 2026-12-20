package com.studentattendance.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.studentattendance.app.data.NotificationPreference
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppPasswordField
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SwitchRow
import com.studentattendance.app.ui.components.roleLabel
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.update.UpdateSettingsCard
import com.studentattendance.app.util.checkPassword
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.initialsOf
import com.studentattendance.app.util.passwordStrength
import com.studentattendance.app.util.validateNewPassword
import kotlinx.coroutines.launch

private fun notificationsEnabled(context: Context): Boolean {
    val nm = NotificationManagerCompat.from(context)
    if (!nm.areNotificationsEnabled()) return false
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    }
    try {
        context.startActivity(intent)
    } catch (_: Throwable) {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        } catch (_: Throwable) {
        }
    }
}

private fun passwordProblem(password: String): String? {
    validateNewPassword(password)?.let { return it }
    val lower = password.lowercase()
    if (lower.contains("attendance@2026") || lower == "password") {
        return "Choose a password that is not easy to guess."
    }
    return null
}

@Composable
fun SettingsScreen(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = state.profile ?: return

    val sectionHandle = useAsync("settings-section", profile.sectionId, state.dataVersion) {
        val sid = profile.sectionId
        if (sid == null) null else vm.api.fetchSection(sid)
    }
    val section = sectionHandle.dataOrNull

    // --- Local notification permission -------------------------------------
    var notifGranted by remember { mutableStateOf(notificationsEnabled(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifGranted = granted && notificationsEnabled(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = notificationsEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // --- Notification preferences ------------------------------------------
    val prefsHandle = useAsync("settings-prefs", profile.id, state.dataVersion) {
        vm.api.fetchNotificationPreferences()
    }
    var prefsOverride by remember { mutableStateOf<NotificationPreference?>(null) }
    val prefs = prefsOverride
        ?: (prefsHandle.dataOrNull)
        ?: NotificationPreference(profileId = profile.id, dailyReminder = false, emailFallback = true)
    var prefsBusy by remember { mutableStateOf(false) }

    fun savePrefs(dailyReminder: Boolean, emailFallback: Boolean) {
        if (prefsBusy) return
        prefsBusy = true
        scope.launch {
            try {
                prefsOverride = vm.api.updateNotificationPreferences(dailyReminder, emailFallback)
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not save your notification settings."))
            } finally {
                prefsBusy = false
            }
        }
    }

    // --- Quick sign-in ------------------------------------------------------
    var quickBusy by remember { mutableStateOf(false) }
    val quickOn = state.quickLogin != null && state.quickLogin.regNo == profile.regNo

    fun toggleQuick(next: Boolean) {
        if (quickBusy) return
        quickBusy = true
        scope.launch {
            try {
                if (next) {
                    vm.enableQuickSignInNow()
                    vm.toast("Quick sign-in is on for this device.")
                } else {
                    vm.revokeQuickSignIn()
                    vm.toast("Quick sign-in is off for this device.")
                }
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not change quick sign-in."))
            } finally {
                quickBusy = false
            }
        }
    }

    // --- Password change ----------------------------------------------------
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var passwordBusy by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }

    val checks = checkPassword(newPassword)
    val strength = passwordStrength(newPassword)
    val strengthColors = listOf(c.danger, c.danger, c.warning, c.accent, c.safe)

    fun submitPassword() {
        passwordError = null
        if (currentPassword.isEmpty()) {
            passwordError = "Enter your current password."
            return
        }
        passwordProblem(newPassword)?.let { passwordError = it; return }
        if (newPassword == currentPassword) {
            passwordError = "Choose a new password that is different from your current one."
            return
        }
        if (newPassword != confirmPassword) {
            passwordError = "The two passwords do not match."
            return
        }
        passwordBusy = true
        scope.launch {
            try {
                vm.changePassword(currentPassword, newPassword)
                currentPassword = ""
                newPassword = ""
                confirmPassword = ""
                vm.toast("Password updated.")
            } catch (e: Throwable) {
                passwordError = errorMessage(e, "Could not change your password.")
            } finally {
                passwordBusy = false
            }
        }
    }

    fun signOutNow() {
        if (signingOut) return
        signingOut = true
        scope.launch {
            try {
                vm.signOutInternal()
            } finally {
                signingOut = false
            }
        }
    }

    ScreenColumn {
        PageHeading(
            eyebrow = "Your account",
            title = "Settings",
            subtitle = "Notifications, security and appearance for your account on this device.",
        )

        // Profile card
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        initialsOf(profile.fullName).ifEmpty { "?" },
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        color = c.accent,
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.fullName, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = c.ink)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        buildString {
                            append(profile.regNo)
                            append(" · ")
                            append(roleLabel(profile.role))
                            if (profile.role != "admin" && section != null) {
                                append(" · ")
                                append(section.name)
                            }
                        },
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        color = c.muted,
                    )
                }
            }
            if (profile.isRep || profile.role == "student" || profile.role == "admin") {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (profile.isRep) Badge("Representative", tone = "accent")
                    Badge(state.settings.timezone, tone = "outline")
                }
            }
        }

        Spacer(Modifier.height(26.dp))

        // Appearance
        SectionTitle(title = "Appearance", subtitle = "Light, dark, or follow your device.")
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionIcon(Icons.Outlined.Palette)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Theme", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                    Text("Warm paper by day, calm ink by night.", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                }
            }
            Spacer(Modifier.height(14.dp))
            SegmentedControl(
                value = state.theme,
                onChange = { vm.setTheme(it) },
                options = listOf(
                    SegmentOption("light", "Light", Icons.Outlined.LightMode),
                    SegmentOption("dark", "Dark", Icons.Outlined.DarkMode),
                    SegmentOption("system", "System", Icons.Outlined.Computer),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(26.dp))

        // Notifications
        SectionTitle(
            title = "Notifications",
            subtitle = "Alerts are always saved in the app. Choose how else we reach you.",
        )
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (notifGranted) c.accentSoft else c.surface2),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = if (notifGranted) c.accent else c.muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Notifications", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Get alerts on this device even when the app is closed.",
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = c.muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (notifGranted) "On for this device" else "Off for this device",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = c.muted,
                    )
                }
                Spacer(Modifier.width(10.dp))
                AppButton(
                    text = if (notifGranted) "Turn off" else "Turn on",
                    onClick = {
                        if (notifGranted) {
                            openNotificationSettings(context)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            try {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } catch (_: Throwable) {
                                openNotificationSettings(context)
                            }
                        } else {
                            openNotificationSettings(context)
                        }
                    },
                    variant = if (notifGranted) ButtonVariant.SECONDARY else ButtonVariant.PRIMARY,
                    size = ButtonSize.SM,
                )
            }
            if (!notifGranted) {
                Text(
                    "Notifications are off for this app. Allow them in your device's settings, then come back and try again.",
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = c.warning,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
            when (prefsHandle.state) {
                Async.Loading -> {
                    Column(Modifier.padding(16.dp)) {
                        Box(Modifier.fillMaxWidth(0.55f).height(18.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.fillMaxWidth(0.8f).height(14.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                    }
                }
                else -> {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        SwitchRow(
                            label = "Daily reminder",
                            description = "A gentle nudge at ${state.settings.dailyReminderTime} (${state.settings.timezone}) if you have a low-attendance subject. Delivered in the app and by notification.",
                            checked = prefs.dailyReminder,
                            enabled = !prefsBusy,
                            onChange = { next -> savePrefs(next, prefs.emailFallback) },
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                        SwitchRow(
                            label = "Email fallback",
                            description = if (!profile.contactEmail.isNullOrBlank()) {
                                "If notifications cannot be delivered, send important alerts to ${profile.contactEmail}. Your admin can change this address."
                            } else {
                                "No email address is on file yet. Ask your admin to add one so email fallback can reach you."
                            },
                            checked = prefs.emailFallback,
                            enabled = !prefsBusy,
                            onChange = { next -> savePrefs(prefs.dailyReminder, next) },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 4.dp)) {
            Icon(Icons.Outlined.Mail, contentDescription = null, tint = c.accent, modifier = Modifier.padding(top = 2.dp).size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Warning and at-risk alerts, dispute decisions and new-device notices are the only emails we send — and only when notifications are unavailable.",
                fontFamily = BodyFont,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = c.muted,
            )
        }

        Spacer(Modifier.height(26.dp))

        // Quick sign-in
        SectionTitle(
            title = "Quick sign-in",
            subtitle = "One tap on the sign-in screen using a device token bound to this phone.",
        )
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (quickOn) c.accentSoft else c.surface2),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Fingerprint,
                        contentDescription = null,
                        tint = if (quickOn) c.accent else c.muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Remember this device", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (quickOn) {
                            "On for this device — your name and register number appear on the sign-in screen for one-tap access."
                        } else {
                            "Off — sign in with your password."
                        },
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = c.muted,
                    )
                }
                Spacer(Modifier.width(10.dp))
                AppButton(
                    text = if (quickOn) "Turn off" else "Turn on",
                    onClick = { toggleQuick(!quickOn) },
                    variant = if (quickOn) ButtonVariant.SECONDARY else ButtonVariant.PRIMARY,
                    size = ButtonSize.SM,
                    loading = quickBusy,
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            Text(
                "A random device token is stored in encrypted storage on this phone only, expires after 30 days, and can be revoked here. Your fingerprint, face or screen lock is required every time you use it.",
                fontFamily = BodyFont,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = c.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        Spacer(Modifier.height(26.dp))

        // Password
        SectionTitle(
            title = "Password",
            subtitle = "Use at least 12 characters with upper and lower case letters, a number and a symbol.",
        )
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionIcon(Icons.Outlined.Shield)
                Spacer(Modifier.width(12.dp))
                Text("Change password", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
            }
            Spacer(Modifier.height(14.dp))

            if (passwordError != null) {
                Notice(passwordError ?: "", tone = "danger")
                Spacer(Modifier.height(14.dp))
            }

            Field(label = "Current password", hint = "Required to confirm it is you.") {
                AppPasswordField(
                    value = currentPassword,
                    onValueChange = { if (it.length <= 128) currentPassword = it },
                    enabled = !passwordBusy,
                )
            }
            Spacer(Modifier.height(14.dp))
            Field(label = "New password") {
                AppPasswordField(
                    value = newPassword,
                    onValueChange = { if (it.length <= 128) newPassword = it },
                    enabled = !passwordBusy,
                )
            }
            if (newPassword.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Password strength", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = c.muted)
                    Text(
                        strength.label,
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (strength.score >= 3) c.safe else c.warning,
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
                                .background(if (index < strength.score) strengthColors[strength.score] else c.surface2),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (checks.allOk) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Check, contentDescription = null, tint = c.safe, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Meets every requirement", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                    }
                } else {
                    Text(
                        "Still needs: 12+ characters, upper and lower case, a number and a symbol.",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = c.muted,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Field(label = "Confirm new password") {
                AppPasswordField(
                    value = confirmPassword,
                    onValueChange = { if (it.length <= 128) confirmPassword = it },
                    enabled = !passwordBusy,
                    isError = confirmPassword.isNotEmpty() && confirmPassword != newPassword,
                )
            }
            if (confirmPassword.isNotEmpty() && confirmPassword != newPassword) {
                Spacer(Modifier.height(6.dp))
                Text("The two passwords do not match.", fontFamily = BodyFont, fontSize = 13.sp, color = c.danger)
            }
            Spacer(Modifier.height(16.dp))
            AppButton(
                text = "Update password",
                onClick = { submitPassword() },
                loading = passwordBusy,
                enabled = currentPassword.isNotEmpty() &&
                    newPassword.isNotEmpty() &&
                    confirmPassword.isNotEmpty() &&
                    newPassword != currentPassword &&
                    newPassword == confirmPassword,
                fullWidth = true,
            )
        }

        Spacer(Modifier.height(26.dp))

        // App updates
        SectionTitle(
            title = "App updates",
            subtitle = "Check for the newest version and install it right from the app.",
        )
        UpdateSettingsCard()

        Spacer(Modifier.height(26.dp))

        // Session
        SectionTitle(
            title = "Session",
            subtitle = "Signed in on this device. Only one device can be signed in to an account at a time; signing in on another device signs this one out.",
        )
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Logout, contentDescription = null, tint = c.ink2, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.regNo, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
                    Text(
                        "Signing out also turns off local notifications for this device.",
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        color = c.muted,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            AppButton(
                text = "Sign out",
                onClick = { confirmSignOut = true },
                variant = ButtonVariant.SECONDARY,
                icon = Icons.Outlined.Logout,
                loading = signingOut,
                fullWidth = true,
            )
        }

        if (confirmSignOut) {
            AlertDialogStyled(
                title = "Sign out of this device?",
                onDismiss = { if (!signingOut) confirmSignOut = false },
                description = "You will need to sign in again. Local notifications stop until you sign back in.",
                content = {
                    Notice(
                        "Signing out also turns off quick sign-in on this device.",
                        tone = "neutral",
                    )
                },
                footer = {
                    AppButton(
                        text = "Cancel",
                        onClick = { confirmSignOut = false },
                        variant = ButtonVariant.GHOST,
                        enabled = !signingOut,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppButton(
                        text = "Sign out",
                        onClick = {
                            confirmSignOut = false
                            signOutNow()
                        },
                        variant = ButtonVariant.DANGER,
                        icon = Icons.Outlined.Logout,
                        loading = signingOut,
                    )
                },
            )
        }
    }
}

@Composable
private fun SectionIcon(icon: ImageVector) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = c.ink2, modifier = Modifier.size(20.dp))
    }
}
