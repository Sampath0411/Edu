package com.studentattendance.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.studentattendance.app.R

@Immutable
data class AppColors(
    val bg: Color,
    val bgTint: Color,
    val surface: Color,
    val surface2: Color,
    val line: Color,
    val lineStrong: Color,
    val ink: Color,
    val ink2: Color,
    val muted: Color,
    val accent: Color,
    val accentHover: Color,
    val accentInk: Color,
    val accentSoft: Color,
    val safe: Color,
    val safeSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val neutral: Color,
    val neutralSoft: Color,
    val onDanger: Color,
    val isDark: Boolean,
)

val LightColors = AppColors(
    bg = Color(0xFFFEF9F1),
    bgTint = Color(0xFFF3EDE3),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF3EDE3),
    line = Color(0xFFCBC6BA),
    lineStrong = Color(0xFF7E7A70),
    ink = Color(0xFF35322A),
    ink2 = Color(0xFF4C483F),
    muted = Color(0xFF625F55),
    accent = Color(0xFF1C6A66),
    accentHover = Color(0xFF155450),
    accentInk = Color(0xFFE1FFFC),
    accentSoft = Color(0xFFA8F0EA),
    safe = Color(0xFF006D30),
    safeSoft = Color(0xFFC5F5CE),
    warning = Color(0xFF9B4500),
    warningSoft = Color(0xFFFFDBCA),
    danger = Color(0xFFBA1D1D),
    dangerSoft = Color(0xFFFFDAD6),
    neutral = Color(0xFF625F55),
    neutralSoft = Color(0xFFE8E2D5),
    onDanger = Color(0xFFFFFFFF),
    isDark = false,
)

val DarkColors = AppColors(
    bg = Color(0xFF0F0E0A),
    bgTint = Color(0xFF15130E),
    surface = Color(0xFF1B1A13),
    surface2 = Color(0xFF28261E),
    line = Color(0xFF4B483F),
    lineStrong = Color(0xFF79756B),
    ink = Color(0xFFEBE5D8),
    ink2 = Color(0xFFC9C3B6),
    muted = Color(0xFFAFAB9F),
    accent = Color(0xFF9BD0CC),
    accentHover = Color(0xFFB8EDE9),
    accentInk = Color(0xFF0D4845),
    accentSoft = Color(0xFF255B58),
    safe = Color(0xFF79DB8D),
    safeSoft = Color(0xFF005323),
    warning = Color(0xFFFFB68E),
    warningSoft = Color(0xFF763300),
    danger = Color(0xFFFF7164),
    dangerSoft = Color(0xFF7A1215),
    neutral = Color(0xFFAFAB9F),
    neutralSoft = Color(0xFF28261E),
    onDanger = Color(0xFF2A0503),
    isDark = true,
)
val LocalAppColors = staticCompositionLocalOf { LightColors }

object AppTheme {
    val colors: AppColors
        @Composable get() = LocalAppColors.current
}

val DisplayFont = FontFamily(
    Font(R.font.red_hat_display_semibold, FontWeight.W600),
    Font(R.font.red_hat_display_bold, FontWeight.W700),
)

val BodyFont = FontFamily(
    Font(R.font.commissioner_regular, FontWeight.W400),
    Font(R.font.commissioner_medium, FontWeight.W500),
    Font(R.font.commissioner_semibold, FontWeight.W600),
    Font(R.font.commissioner_semibold, FontWeight.W700),
)

val MonoFont = FontFamily(
    Font(R.font.red_hat_mono_medium, FontWeight.W500),
    Font(R.font.red_hat_mono_medium, FontWeight.W600),
)

private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.W700, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    displayMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.W700, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.35).sp),
    headlineLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.W700, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.25).sp),
    headlineMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.W600, fontSize = 20.sp, lineHeight = 26.sp),
    headlineSmall = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.W600, fontSize = 18.sp, lineHeight = 24.sp),
    titleLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.W600, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.W600, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.W400, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.W400, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.W400, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.W600, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.W600, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.W500, fontSize = 11.sp, lineHeight = 15.sp),
)

@Composable
fun StudentAttendanceTheme(themePreference: String, content: @Composable () -> Unit) {
    val dark = when (themePreference) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = if (dark) DarkColors else LightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.accent,
            background = colors.bg,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.ink2,
            outline = colors.line,
            outlineVariant = colors.line,
            error = colors.danger,
            onError = colors.onDanger,
            secondary = colors.accent,
            onSecondary = colors.accentInk,
            tertiary = colors.safe,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.accent,
            background = colors.bg,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.ink2,
            outline = colors.line,
            outlineVariant = colors.line,
            error = colors.danger,
            onError = colors.onDanger,
            secondary = colors.accent,
            onSecondary = colors.accentInk,
            tertiary = colors.safe,
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalAppColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
    }
}

// --- Colour helpers used across screens -------------------------------------

fun riskColor(state: String, colors: AppColors = riskPaletteFallback): Color = when (state) {
    "safe" -> colors.safe
    "warning" -> colors.warning
    "danger" -> colors.danger
    else -> colors.neutral
}

private val riskPaletteFallback = LightColors

@Composable
fun riskColor(state: String): Color {
    val c = AppTheme.colors
    return when (state) {
        "safe" -> c.safe
        "warning" -> c.warning
        "danger" -> c.danger
        else -> c.neutral
    }
}

@Composable
fun riskSoft(state: String): Color {
    val c = AppTheme.colors
    return when (state) {
        "safe" -> c.safeSoft
        "warning" -> c.warningSoft
        "danger" -> c.dangerSoft
        else -> c.neutralSoft
    }
}

@Composable
fun riskColorFor(risk: com.studentattendance.app.util.RiskState): Color = riskColor(
    when (risk) {
        com.studentattendance.app.util.RiskState.SAFE -> "safe"
        com.studentattendance.app.util.RiskState.WARNING -> "warning"
        com.studentattendance.app.util.RiskState.DANGER -> "danger"
        else -> "neutral"
    },
)

@Composable
fun riskSoftFor(risk: com.studentattendance.app.util.RiskState): Color = riskSoft(
    when (risk) {
        com.studentattendance.app.util.RiskState.SAFE -> "safe"
        com.studentattendance.app.util.RiskState.WARNING -> "warning"
        com.studentattendance.app.util.RiskState.DANGER -> "danger"
        else -> "neutral"
    },
)
