package com.studentattendance.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.roleLabel
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.initialsOf
import com.studentattendance.app.util.validateNewPassword
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.Section

internal fun notificationsEnabled(context: Context): Boolean {
    val nm = NotificationManagerCompat.from(context)
    if (!nm.areNotificationsEnabled()) return false
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

internal fun findActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

internal fun openNotificationSettings(context: Context) {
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

internal fun passwordProblem(password: String): String? {
    validateNewPassword(password)?.let { return it }
    val lower = password.lowercase()
    if (lower.contains("attendance@2026") || lower == "password") {
        return "Choose a password that is not easy to guess."
    }
    return null
}

@Composable
internal fun SettingsProfileCard(profile: Profile, section: Section?, timezone: String) {
    val c = AppTheme.colors
    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    initialsOf(profile.fullName).ifEmpty { "?" },
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = c.accent,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    profile.fullName,
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    color = c.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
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
                    lineHeight = 20.sp,
                    color = c.muted,
                )
            }
        }
        if (profile.isRep || profile.role == "student" || profile.role == "admin") {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (profile.isRep) Badge("Representative", tone = "accent")
                Badge(timezone, tone = "outline")
            }
        }
    }
}

@Composable
internal fun SettingsAppearanceCard(theme: String, onThemeChange: (String) -> Unit) {
    val c = AppTheme.colors
    SectionTitle(title = "Appearance", subtitle = "Light, dark, system, or the standalone liquid glass look.")
    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionIcon(Icons.Outlined.Palette)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Theme", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                Text("Warm paper, calm ink, or liquid glass.", fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted)
            }
        }
        Spacer(Modifier.height(14.dp))
        SegmentedControl(
            value = theme,
            onChange = onThemeChange,
            options = listOf(
                SegmentOption("light", "Light", Icons.Outlined.LightMode),
                SegmentOption("dark", "Dark", Icons.Outlined.DarkMode),
                SegmentOption("system", "System", Icons.Outlined.Computer),
                SegmentOption("liquid-glass", "Glass", Icons.Outlined.AutoAwesome),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun SectionIcon(icon: ImageVector) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = c.ink2, modifier = Modifier.size(20.dp))
    }
}
