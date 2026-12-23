package com.studentattendance.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle

/**
 * Native Android take on React Bits CountUp: animates a number from 0 to
 * [target] with a smooth ease-out and formats every frame with [formatter].
 * When the system animator scale is off (or reduced motion is requested by
 * the platform), it jumps straight to the final value. Content descriptions
 * always expose the final value so TalkBack never reads transient numbers.
 */
@Composable
fun CountUpText(
    target: Float,
    formatter: (Float) -> String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    durationMillis: Int = 900,
    semanticsLabel: String? = null,
) {
    val context = LocalContext.current
    val reduceMotion = remember {
        try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Throwable) {
            false
        }
    }
    val animated = remember { Animatable(0f) }
    LaunchedEffect(target, reduceMotion, durationMillis) {
        if (reduceMotion || durationMillis <= 0) {
            animated.snapTo(target)
        } else {
            animated.animateTo(target, animationSpec = tween(durationMillis, easing = FastOutSlowInEasing))
        }
    }
    val finalText = semanticsLabel ?: formatter(target)
    Text(
        text = formatter(animated.value),
        modifier = modifier.clearAndSetSemantics { contentDescription = finalText },
        style = style,
        color = color,
    )
}
