package com.studentattendance.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Minimum time the animated startup splash stays on screen after a cold start. */
const val STARTUP_SPLASH_MIN_MS = 1100L

/**
 * Animated cold-start splash: the app mark pops in with a spring, a check draws
 * into it, sonar rings pulse outwards, then the wordmark and tagline rise in
 * while three dots breathe underneath. Pure Compose so it works on API 26+.
 */
@Composable
fun StartupSplash(modifier: Modifier = Modifier) {
    val c = AppTheme.colors

    val badgeScale = remember { Animatable(0.55f) }
    val badgeAlpha = remember { Animatable(0f) }
    val badgeRot = remember { Animatable(-16f) }
    val checkScale = remember { Animatable(0.3f) }
    val checkAlpha = remember { Animatable(0f) }
    val wordAlpha = remember { Animatable(0f) }
    val wordShift = remember { Animatable(18f) }
    val tagAlpha = remember { Animatable(0f) }
    val tagShift = remember { Animatable(14f) }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch {
                badgeAlpha.animateTo(1f, tween(durationMillis = 220))
                badgeScale.animateTo(
                    1f,
                    spring(dampingRatio = 0.5f, stiffness = 360f),
                )
                badgeRot.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 300f))
            }
            launch {
                delay(170)
                checkAlpha.animateTo(1f, tween(durationMillis = 180))
                checkScale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 420f))
            }
            launch {
                delay(260)
                wordAlpha.animateTo(1f, tween(durationMillis = 420))
                wordShift.animateTo(0f, tween(durationMillis = 420))
            }
            launch {
                delay(430)
                tagAlpha.animateTo(1f, tween(durationMillis = 420))
                tagShift.animateTo(0f, tween(durationMillis = 420))
            }
        }
    }

    val pulse = rememberInfiniteTransition(label = "splash-pulse")
    val ring by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1500, easing = LinearEasing), RepeatMode.Restart),
        label = "ring",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .drawBehind {
                // Soft accent glow behind the mark.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(c.accentSoft.copy(alpha = 0.65f), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.38f),
                        radius = size.width * 0.95f,
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(168.dp)
                    .drawBehind {
                        // Two sonar rings expanding out of the badge.
                        val minDim = size.minDimension
                        val base = minDim * 0.27f
                        val travel = minDim * 0.21f
                        for (phase in floatArrayOf(ring, (ring + 0.5f) % 1f)) {
                            val radius = base + travel * phase
                            drawCircle(
                                color = c.accent.copy(alpha = (1f - phase) * 0.38f),
                                radius = radius,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx()),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .graphicsLayer {
                            scaleX = badgeScale.value
                            scaleY = badgeScale.value
                            rotationZ = badgeRot.value
                            alpha = badgeAlpha.value
                        }
                        .clip(RoundedCornerShape(27.dp))
                        .background(c.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = c.accentInk,
                        modifier = Modifier
                            .size(46.dp)
                            .graphicsLayer {
                                scaleX = checkScale.value
                                scaleY = checkScale.value
                                alpha = checkAlpha.value
                            },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.graphicsLayer {
                    alpha = wordAlpha.value
                    translationY = wordShift.value
                },
            ) {
                Text("Student", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 27.sp, color = c.ink)
                Text(" Attendance", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 27.sp, color = c.accent)
            }

            Spacer(Modifier.height(6.dp))
            Text(
                "Know where you stand.",
                fontFamily = BodyFont,
                fontSize = 13.5.sp,
                letterSpacing = 0.4.sp,
                color = c.muted,
                modifier = Modifier.graphicsLayer {
                    alpha = tagAlpha.value
                    translationY = tagShift.value
                },
            )

            Spacer(Modifier.height(30.dp))

            // Three breathing dots while session/data loads.
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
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
                            .background(c.accent),
                    )
                }
            }
        }
    }
}
