package com.studentattendance.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class ButtonVariant { PRIMARY, SECONDARY, GHOST, DANGER, SOFT }
enum class ButtonSize { SM, MD, LG }

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.PRIMARY,
    size: ButtonSize = ButtonSize.MD,
    icon: ImageVector? = null,
    loading: Boolean = false,
    enabled: Boolean = true,
    fullWidth: Boolean = false,
) {
    val c = AppTheme.colors
    val shape = when (size) {
        ButtonSize.SM -> RoundedCornerShape(10.dp)
        else -> RoundedCornerShape(12.dp)
    }
    val bg = when (variant) {
        ButtonVariant.PRIMARY -> c.accent
        ButtonVariant.SECONDARY -> c.surface
        ButtonVariant.GHOST -> Color.Transparent
        ButtonVariant.DANGER -> c.danger
        ButtonVariant.SOFT -> c.accentSoft
    }
    val fg = when (variant) {
        ButtonVariant.PRIMARY -> c.accentInk
        ButtonVariant.SECONDARY -> c.ink
        ButtonVariant.GHOST -> c.ink2
        ButtonVariant.DANGER -> c.onDanger
        ButtonVariant.SOFT -> c.accent
    }
    val border = when (variant) {
        ButtonVariant.SECONDARY -> BorderStroke(1.dp, c.lineStrong)
        else -> null
    }
    val hPad = when (size) {
        ButtonSize.SM -> 12.dp
        ButtonSize.MD -> 16.dp
        ButtonSize.LG -> 20.dp
    }
    val vPad = when (size) {
        ButtonSize.SM -> 8.dp
        ButtonSize.MD -> 11.dp
        ButtonSize.LG -> 14.dp
    }
    val fontSize = when (size) {
        ButtonSize.SM -> 13.sp
        ButtonSize.MD -> 15.sp
        ButtonSize.LG -> 16.sp
    }
    val minHeight = when (size) {
        ButtonSize.SM -> 36.dp
        ButtonSize.MD -> 44.dp
        ButtonSize.LG -> 52.dp
    }
    val iconSize = if (size == ButtonSize.SM) 16.dp else 18.dp
    val active = enabled && !loading
    Surface(
        onClick = { if (active) onClick() },
        enabled = active,
        modifier = modifier.then(if (fullWidth) Modifier.fillMaxWidth() else Modifier),
        shape = shape,
        color = bg,
        contentColor = fg,
        border = border,
        shadowElevation = if (variant == ButtonVariant.PRIMARY) 2.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier
                .alpha(if (active) 1f else 0.55f)
                .heightIn(min = minHeight)
                .padding(horizontal = hPad, vertical = vPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(iconSize),
                    strokeWidth = 2.dp,
                    color = fg,
                )
                if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize))
                if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
            }
            if (text.isNotEmpty()) {
                Text(
                    text = text,
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = fontSize,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun AppIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    badge: String? = null,
) {
    val c = AppTheme.colors
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = c.surface,
            contentColor = c.ink2,
            border = BorderStroke(1.dp, c.line),
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(19.dp))
            }
        }
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 0.dp)
                    .background(c.danger, CircleShape)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    badge,
                    color = c.onDanger,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = BodyFont,
                )
            }
        }
    }
}

@Composable
fun CopyButton(text: String, label: String = "Copy", modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AppButton(
        text = if (copied) "Copied" else label,
        onClick = {
            clipboard.setText(AnnotatedString(text))
            copied = true
            scope.launch {
                delay(1800)
                copied = false
            }
        },
        variant = ButtonVariant.SECONDARY,
        size = ButtonSize.SM,
        icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
        modifier = modifier,
    )
}
