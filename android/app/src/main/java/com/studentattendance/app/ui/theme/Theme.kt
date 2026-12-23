package com.studentattendance.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
    val isLiquidGlass: Boolean = false,
)

val LightColors = AppColors(
    bg = Color(0xFFF5F1E8),
    bgTint = Color(0xFFEDE7D9),
    surface = Color(0xFFFFFDF8),
    surface2 = Color(0xFFEBE5D8),
    line = Color(0xFFD8D0BF),
    lineStrong = Color(0xFFB8AE9A),
    ink = Color(0xFF17211F),
    ink2 = Color(0xFF33403D),
    muted = Color(0xFF5A6663),
    accent = Color(0xFF0E7268),
    accentHover = Color(0xFF0A5F57),
    accentInk = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFCFE8E3),
    safe = Color(0xFF1A7448),
    safeSoft = Color(0xFFD5EEDE),
    warning = Color(0xFF8F5205),
    warningSoft = Color(0xFFF8E5BF),
    danger = Color(0xFFA8241A),
    dangerSoft = Color(0xFFF8D9D4),
    neutral = Color(0xFF5A6663),
    neutralSoft = Color(0xFFE6E1D5),
    onDanger = Color(0xFFFFFFFF),
    isDark = false,
)

val DarkColors = AppColors(
    bg = Color(0xFF0E1413),
    bgTint = Color(0xFF121A19),
    surface = Color(0xFF16201E),
    surface2 = Color(0xFF1E2A28),
    line = Color(0xFF2B3936),
    lineStrong = Color(0xFF3F5050),
    ink = Color(0xFFEEF1EA),
    ink2 = Color(0xFFCFD7D2),
    muted = Color(0xFF9EAEAA),
    accent = Color(0xFF4CC4B4),
    accentHover = Color(0xFF6DD3C5),
    accentInk = Color(0xFF062220),
    accentSoft = Color(0xFF123A36),
    safe = Color(0xFF6FD49D),
    safeSoft = Color(0xFF133424),
    warning = Color(0xFFF2B755),
    warningSoft = Color(0xFF3A2A0F),
    danger = Color(0xFFFF9182),
    dangerSoft = Color(0xFF421C17),
    neutral = Color(0xFF9EAEAA),
    neutralSoft = Color(0xFF22302D),
    onDanger = Color(0xFF2A0C08),
    isDark = true,
)
val LocalAppColors = staticCompositionLocalOf { LightColors }

/**
 * Standalone "Liquid glass" palette. It intentionally ignores light/dark/system
 * and pairs with the ocean aurora backdrop and translucent glass surfaces.
 */
val LiquidGlassColors = AppColors(
    bg = Color(0xFF07131C),
    bgTint = Color(0xB3122C3C),
    surface = Color(0xB3163345),
    surface2 = Color(0x8C234C5E),
    line = Color(0x3DA6E2EC),
    lineStrong = Color(0x75C0F2F8),
    ink = Color(0xFFF3FBFF),
    ink2 = Color(0xFFD3E9EF),
    muted = Color(0xFFA6C6D1),
    accent = Color(0xFF7DE9DD),
    accentHover = Color(0xFFA5F5EE),
    accentInk = Color(0xFF04222A),
    accentSoft = Color(0x335CDED0),
    safe = Color(0xFF86F0B9),
    safeSoft = Color(0x3354D692),
    warning = Color(0xFFFFD587),
    warningSoft = Color(0x33F0B64E),
    danger = Color(0xFFFFA096),
    dangerSoft = Color(0x38F57468),
    neutral = Color(0xFFB8D3DC),
    neutralSoft = Color(0x2E9AC6D5),
    onDanger = Color(0xFF2A0C08),
    isDark = true,
    isLiquidGlass = true,
)

/** Ocean aurora backdrop used only by the Liquid glass theme. */
@Composable
fun Modifier.appBackground(): Modifier {
    val c = AppTheme.colors
    if (!c.isLiquidGlass) return background(c.bg)
    return drawBehind {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF07141F), Color(0xFF0A1D29), Color(0xFF061018)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )
        val mintCenter = Offset(size.width * 0.86f, size.height * 0.06f)
        val mintRadius = size.maxDimension * 0.55f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x8040B1A8), Color(0x334B54BE), Color.Transparent),
                center = mintCenter,
                radius = mintRadius,
            ),
            radius = mintRadius,
            center = mintCenter,
        )
        val indigoCenter = Offset(size.width * 0.08f, size.height * 0.9f)
        val indigoRadius = size.maxDimension * 0.6f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x734A59D6), Color.Transparent),
                center = indigoCenter,
                radius = indigoRadius,
            ),
            radius = indigoRadius,
            center = indigoCenter,
        )
        val coralCenter = Offset(size.width * 0.78f, size.height * 0.82f)
        val coralRadius = size.maxDimension * 0.38f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x40E08A6C), Color.Transparent),
                center = coralCenter,
                radius = coralRadius,
            ),
            radius = coralRadius,
            center = coralCenter,
        )
    }
}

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
    val glass = themePreference == "liquid-glass"
    val dark = when (themePreference) {
        "dark", "liquid-glass" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = when {
        glass -> LiquidGlassColors
        dark -> DarkColors
        else -> LightColors
    }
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
        DisposableEffect(dark, view) {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            onDispose {}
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
