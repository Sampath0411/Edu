package com.studentattendance.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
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
                    Badge(timezone, tone = "outline")
                }
            }
        }
}

private fun studentQrBitmap(payload: String, size: Int = 512): Bitmap? = try {
    val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val offset = y * size
        for (x in 0 until size) {
            pixels[offset + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, size, 0, 0, size, size)
    }
} catch (_: Throwable) {
    null
}

/** Each student's personal QR code, encoded from their register number. */
@Composable
internal fun StudentQrCard(profile: Profile) {
    val c = AppTheme.colors
    val payload = "student-attendance:student:${profile.regNo}"
    val bitmap = remember(profile.regNo) { studentQrBitmap(payload) }
    SectionTitle(
        title = "Your student QR code",
        subtitle = "Show this code to your CR, LR or faculty to verify your registration number.",
    )
    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(androidx.compose.ui.graphics.Color.White)
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "QR code for ${profile.regNo}",
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text("QR code could not be drawn", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "REGISTRATION NUMBER",
                fontFamily = BodyFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                color = c.muted,
            )
            Spacer(Modifier.height(4.dp))
            Text(profile.regNo, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = c.ink)
            Spacer(Modifier.height(2.dp))
            Text(profile.fullName, fontFamily = BodyFont, fontSize = 14.sp, color = c.muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                "This QR code belongs to you. It contains only your registration number.",
                fontFamily = BodyFont,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = c.muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun SettingsAppearanceCard(theme: String, onThemeChange: (String) -> Unit) {
    val c = AppTheme.colors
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
                value = theme,
                onChange = onThemeChange,
                options = listOf(
                    SegmentOption("light", "Light", Icons.Outlined.LightMode),
                    SegmentOption("dark", "Dark", Icons.Outlined.DarkMode),
                    SegmentOption("system", "System", Icons.Outlined.Computer),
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
