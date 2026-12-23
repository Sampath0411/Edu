package com.studentattendance.app.ui.components

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Minimum time the animated startup splash stays on screen after a cold start. */
const val STARTUP_SPLASH_MIN_MS = 2200L

private val SplashBackground = Color(0xFF07131C)
private val SplashBackgroundDeep = Color(0xFF040C13)
private val SplashInk = Color(0xFF06121C)
private val SplashWordmarkColors = listOf(
    Color(0xFF54DED1),
    Color(0xFF7DB5FF),
    Color(0xFFC9B5FF),
    Color(0xFFFFF2D8),
)
private val SplashPanelColors = listOf(
    Color(0xFF1560D8),
    Color(0xFF4F86FF),
    Color(0xFF9BB7FF),
    Color(0xFFD9C4FF),
    Color(0xFFFFF2D8),
)

/**
 * Cinematic cold-start splash inspired by a kinetic wordmark intro:
 * the huge gradient app name sweeps in, a bright gradient panel flips the
 * wordmark to dark ink, then the panel fades while the name shrinks into a
 * centred gradient lockup with the app badge, tagline and loading dots.
 *
 * Pure Compose, works from API 26, and stays accessible by reading the app
 * name and tagline as real text.
 */
@Composable
fun StartupSplash(modifier: Modifier = Modifier) {
    // The splash is always dark like a cinema title card. Keep system bar icons
    // light while it is visible, then restore the active theme's icon style.
    val colors = AppTheme.colors
    val view = LocalView.current
    DisposableEffect(colors.isDark) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
        onDispose {
            if (controller != null) {
                controller.isAppearanceLightStatusBars = !colors.isDark
                controller.isAppearanceLightNavigationBars = !colors.isDark
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(SplashBackground),
        contentAlignment = Alignment.Center,
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val density = LocalDensity.current
        val baseFontSize = (maxWidth.value * 0.105f).coerceIn(32f, 46f).sp
        val baseFontDp = with(density) { baseFontSize.toDp() }
        val wordHeightDp = baseFontDp * 2.04f
        // Keep the oversized "Attendance" line inside the screen so no letters clip.
        val measuredWidthFactor = 5.06f
        val fitScale = (maxWidth.value * 0.90f) / (baseFontDp.value * measuredWidthFactor)
        val giantScale = minOf(1.72f, fitScale).coerceAtLeast(1.25f)
        val panelScale = (giantScale * 0.90f).coerceAtLeast(1.25f)
        val badgeShift = with(density) { (wordHeightDp / 2 + 16.dp + 36.dp).toPx() }
        val taglineShift = with(density) { (wordHeightDp / 2 + 18.dp + 10.dp).toPx() }
        val dotsShift = with(density) { (wordHeightDp / 2 + 62.dp).toPx() }

        val gradientBrush = remember { Brush.verticalGradient(SplashWordmarkColors) }
        val panelBrush = remember { Brush.verticalGradient(SplashPanelColors) }

        val wordScale = remember { Animatable(giantScale * 1.42f) }
        val wordTx = remember(widthPx) { Animatable(-widthPx * 0.70f) }
        val wordAlpha = remember { Animatable(0f) }
        val panelAlpha = remember { Animatable(0f) }
        val badgeAlpha = remember { Animatable(0f) }
        val badgeScale = remember { Animatable(0.55f) }
        val footerAlpha = remember { Animatable(0f) }
        val footerTy = remember { Animatable(18f) }

        LaunchedEffect(widthPx, giantScale, panelScale) {
            coroutineScope {
                // 1. Giant gradient wordmark sweeps in from the left.
                launch { wordAlpha.animateTo(1f, tween(durationMillis = 140, easing = LinearEasing)) }
                launch {
                    wordScale.animateTo(
                        giantScale,
                        tween(durationMillis = 760, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)),
                    )
                }
                launch {
                    wordTx.animateTo(
                        0f,
                        tween(durationMillis = 760, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)),
                    )
                }

                // 2. Gradient panel sweeps up; wordmark flips to dark ink and drifts.
                launch {
                    delay(740)
                    launch { panelAlpha.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing)) }
                    launch { wordScale.animateTo(panelScale, tween(durationMillis = 420, easing = FastOutSlowInEasing)) }
                    launch {
                        wordTx.animateTo(
                            widthPx * 0.05f,
                            tween(durationMillis = 420, easing = FastOutSlowInEasing),
                        )
                    }
                }

                // 3. Panel and its ink wordmark crossfade away together while the name shrinks home.
                launch {
                    delay(1260)
                    val shrink = tween<Float>(durationMillis = 640, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
                    launch { wordScale.animateTo(1f, shrink) }
                    launch { wordTx.animateTo(0f, shrink) }
                    launch { panelAlpha.animateTo(0f, tween(durationMillis = 440, easing = FastOutSlowInEasing)) }
                }

                // 4. Badge, tagline and loading dots settle into the final lockup.
                launch {
                    delay(1480)
                    badgeAlpha.animateTo(1f, tween(durationMillis = 220, easing = LinearEasing))
                    badgeScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 340f))
                }
                launch {
                    delay(1560)
                    footerAlpha.animateTo(1f, tween(durationMillis = 300, easing = LinearEasing))
                    footerTy.animateTo(
                        0f,
                        tween(durationMillis = 360, easing = CubicBezierEasing(0.2f, 1f, 0.3f, 1f)),
                    )
                }
            }
        }

        // Deep navy backdrop with two soft brand aurora glows.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(SplashBackground, Color(0xFF0A1A26), SplashBackgroundDeep),
                ),
            )
            val mintCenter = Offset(size.width * 0.86f, size.height * 0.14f)
            val mintRadius = size.minDimension * 0.85f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0x4454DED1), Color(0x1854DED1), Color.Transparent),
                    center = mintCenter,
                    radius = mintRadius,
                ),
                radius = mintRadius,
                center = mintCenter,
            )
            val indigoCenter = Offset(size.width * 0.12f, size.height * 0.86f)
            val indigoRadius = size.minDimension * 0.8f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0x3D5C74FF), Color(0x145C74FF), Color.Transparent),
                    center = indigoCenter,
                    radius = indigoRadius,
                ),
                radius = indigoRadius,
                center = indigoCenter,
            )
        }

        // Shared wordmark transform for the gradient base and the dark-ink panel copy.
        val gradientWordTransform: Modifier = Modifier.graphicsLayer {
            alpha = wordAlpha.value
            scaleX = wordScale.value
            scaleY = wordScale.value
            translationX = wordTx.value
        }
        SplashWordmark(
            fontSize = baseFontSize,
            brush = gradientBrush,
            modifier = gradientWordTransform,
        )

        // Bright gradient panel from the reference intro. The dark-ink wordmark
        // lives inside this layer so panel and ink crossfade away together,
        // never leaving dark text on the dark background.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = panelAlpha.value
                    val s = 1.05f - 0.05f * panelAlpha.value
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(panelBrush),
            )
            SplashWordmark(
                fontSize = baseFontSize,
                color = SplashInk,
                modifier = gradientWordTransform,
            )
        }

        // App badge above the final wordmark.
        Box(
            modifier = Modifier
                .graphicsLayer {
                    translationY = -badgeShift
                    alpha = badgeAlpha.value
                    scaleX = badgeScale.value
                    scaleY = badgeScale.value
                }
                .size(72.dp)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0x6654DED1), Color(0x2254DED1), Color.Transparent),
                            center = center,
                            radius = size.minDimension / 2f,
                        ),
                        radius = size.minDimension / 2f,
                        center = center,
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF67E7D9), Color(0xFF6BA7F7)),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = SplashInk,
                    modifier = Modifier.size(31.dp),
                )
            }
        }

        // Tagline + breathing dots.
        Text(
            text = "Know where you stand.",
            fontFamily = BodyFont,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.2.sp,
            color = Color(0xFFD5E4E4),
            modifier = Modifier.graphicsLayer {
                translationY = taglineShift + with(density) { footerTy.value.dp.toPx() }
                alpha = footerAlpha.value
            },
        )

        val pulse = rememberInfiniteTransition(label = "splash-pulse")
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.graphicsLayer {
                translationY = dotsShift + with(density) { footerTy.value.dp.toPx() }
                alpha = footerAlpha.value
            },
        ) {
            repeat(3) { index ->
                val breath by pulse.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 620, delayMillis = index * 140, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "dot-$index",
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer {
                            alpha = breath
                            scaleX = 0.8f + 0.2f * breath
                            scaleY = 0.8f + 0.2f * breath
                        }
                        .clip(CircleShape)
                        .background(SplashWordmarkColors[0]),
                )
            }
        }
    }
}

@Composable
private fun SplashWordmark(
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    brush: Brush? = null,
    color: Color = Color.Unspecified,
) {
    val lineHeight = (fontSize.value * 1.02f).sp
    val style = if (brush != null) {
        TextStyle(
            brush = brush,
            fontFamily = DisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            lineHeight = lineHeight,
            letterSpacing = (-0.8).sp,
        )
    } else {
        TextStyle(
            color = color,
            fontFamily = DisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            lineHeight = lineHeight,
            letterSpacing = (-0.8).sp,
        )
    }
    Text(
        text = "Student\nAttendance",
        textAlign = TextAlign.Center,
        style = style,
        modifier = modifier,
    )
}
