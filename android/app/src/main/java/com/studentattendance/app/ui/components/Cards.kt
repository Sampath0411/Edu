package com.studentattendance.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.riskColor
import com.studentattendance.app.ui.theme.riskSoft
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.formatPercent

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = AppTheme.colors
    val glass = c.isLiquidGlass
    val shape = RoundedCornerShape(16.dp)
    val border = BorderStroke(1.dp, if (glass) c.lineStrong.copy(alpha = c.line.alpha + 0.08f) else c.line)
    // SpotlightCard-inspired pointer glow for the native Liquid glass theme.
    var spotlight by remember { mutableStateOf<Offset?>(null) }
    val glassEffect = if (glass) {
        Modifier
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull() ?: continue
                        spotlight = when (event.type) {
                            PointerEventType.Exit -> null
                            else -> change.position
                        }
                    }
                }
            }
            .drawWithContent {
                drawContent()
                val center = spotlight ?: return@drawWithContent
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF), Color.Transparent),
                        center = center,
                        radius = size.minDimension * 1.15f,
                    ),
                )
            }
    } else Modifier
    val cardModifier = modifier.then(glassEffect)
    val inner: @Composable () -> Unit = {
        Box(
            modifier = if (glass) {
                Modifier.background(
                    Brush.linearGradient(listOf(Color(0x38FFFFFF), Color(0x0EFFFFFF))),
                    shape,
                )
            } else Modifier,
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
    val cardColor = if (glass) Color.Transparent else c.surface
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = cardModifier,
            shape = shape,
            color = cardColor,
            border = border,
            shadowElevation = 0.dp,
        ) { inner() }
    } else {
        Surface(
            modifier = cardModifier,
            shape = shape,
            color = cardColor,
            border = border,
            shadowElevation = 0.dp,
        ) { inner() }
    }
}

@Composable
fun SectionTitle(title: String, subtitle: String? = null, action: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = c.ink, lineHeight = 26.sp)
            if (subtitle != null) {
                Text(subtitle, fontFamily = BodyFont, fontSize = 14.sp, color = c.muted, modifier = Modifier.padding(top = 2.dp), lineHeight = 20.sp)
            }
        }
        if (action != null) {
            Spacer(Modifier.width(12.dp))
            action()
        }
    }
}

@Composable
fun PageHeading(
    title: String,
    subtitle: String? = null,
    eyebrow: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (eyebrow != null) {
                Text(
                    eyebrow,
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = c.muted,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.25).sp, color = c.ink)
            if (subtitle != null) {
                Text(subtitle, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (action != null) {
            Spacer(Modifier.width(12.dp))
            action()
        }
    }
}

@Composable
fun Badge(text: String, tone: String = "neutral", dot: Boolean = false, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    val (bg, fg) = when (tone) {
        "safe" -> c.safeSoft to c.safe
        "warning" -> c.warningSoft to c.warning
        "danger" -> c.dangerSoft to c.danger
        "accent" -> c.accentSoft to c.accent
        "outline" -> Color.Transparent to c.muted
        else -> c.neutralSoft to c.neutral
    }
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = modifier
            .then(if (tone == "outline") Modifier.border(1.dp, c.line, shape) else Modifier)
            .background(bg, shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) {
            Box(Modifier.size(6.dp).background(fg, CircleShape))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, color = fg, maxLines = 1)
    }
}

@Composable
fun RiskPill(state: RiskState, percent: Double?, showLabel: Boolean = true, small: Boolean = false) {
    val key = when (state) {
        RiskState.SAFE -> "safe"
        RiskState.WARNING -> "warning"
        RiskState.DANGER -> "danger"
        else -> "neutral"
    }
    val fg = riskColor(key)
    val bg = riskSoft(key)
    val label = when (state) {
        RiskState.SAFE -> "Safe"
        RiskState.WARNING -> "Warning"
        RiskState.DANGER -> "At risk"
        else -> ""
    }
    val text = if (state == RiskState.NEUTRAL) "No classes yet" else "${formatPercent(percent)}" + if (showLabel) " · $label" else ""
    Row(
        modifier = Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .padding(horizontal = if (small) 8.dp else 10.dp, vertical = if (small) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(fg, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = if (small) 12.sp else 13.sp, color = fg)
    }
}

@Composable
fun ProgressBar(state: RiskState, percent: Double?, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    val key = when (state) {
        RiskState.SAFE -> "safe"
        RiskState.WARNING -> "warning"
        RiskState.DANGER -> "danger"
        else -> "neutral"
    }
    val width = (percent ?: 0.0).coerceIn(0.0, 100.0)
    Box(modifier = modifier.fillMaxWidth().height(8.dp).background(c.surface2, RoundedCornerShape(999.dp))) {
        Box(
            Modifier
                .fillMaxWidth((width / 100.0).toFloat())
                .height(8.dp)
                .background(riskColor(key), RoundedCornerShape(999.dp)),
        )
    }
}

@Composable
fun Notice(text: String, tone: String = "accent", modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    val bg = when (tone) {
        "warning" -> c.warningSoft
        "danger" -> c.dangerSoft
        "neutral" -> c.surface2
        else -> c.accentSoft
    }
    val borderColor = when (tone) {
        "warning" -> c.warning.copy(alpha = 0.35f)
        "danger" -> c.danger.copy(alpha = 0.4f)
        "neutral" -> c.line
        else -> c.accent.copy(alpha = 0.3f)
    }
    val icon = when (tone) {
        "warning" -> Icons.Outlined.WarningAmber
        "danger" -> Icons.Outlined.ErrorOutline
        "neutral" -> Icons.Outlined.Info
        else -> Icons.Outlined.Info
    }
    val iconColor = when (tone) {
        "warning" -> c.warning
        "danger" -> c.danger
        "neutral" -> c.muted
        else -> c.accent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(12.dp))
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.ink, modifier = Modifier.weight(1f))
    }
}

@Composable
fun LabelValue(label: String, value: String, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Column(modifier = modifier) {
        Text(label, fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
        Text(value, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun DividerLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(AppTheme.colors.line))
}
