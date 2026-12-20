package com.studentattendance.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.riskColor
import com.studentattendance.app.ui.theme.riskSoft
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.formatPercent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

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
fun AppCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = AppTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val border = BorderStroke(1.dp, c.line)
    val inner: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = c.surface,
            border = border,
            shadowElevation = 3.dp,
        ) { inner() }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = c.surface,
            border = border,
            shadowElevation = 3.dp,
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
            Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = c.ink, lineHeight = 24.sp)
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
                    eyebrow.uppercase(),
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 1.4.sp,
                    color = c.accent,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 32.sp, color = c.ink)
            if (subtitle != null) {
                Text(subtitle, fontFamily = BodyFont, fontSize = 15.sp, lineHeight = 22.sp, color = c.muted, modifier = Modifier.padding(top = 6.dp))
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
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .then(if (tone == "outline") Modifier.border(1.dp, c.line, shape) else Modifier)
            .background(bg, shape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) {
            Box(Modifier.size(6.dp).background(fg, CircleShape))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = fg, maxLines = 1)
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
            .background(bg, RoundedCornerShape(999.dp))
            .padding(horizontal = if (small) 8.dp else 12.dp, vertical = if (small) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(fg, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = if (small) 12.sp else 14.sp, color = fg)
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
            .background(bg, RoundedCornerShape(14.dp))
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 21.sp, color = c.ink, modifier = Modifier.weight(1f))
    }
}

@Composable
fun Field(
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    error: String? = null,
    content: @Composable () -> Unit,
) {
    val c = AppTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(label, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = c.ink2, modifier = Modifier.padding(bottom = 6.dp))
        content()
        if (error != null) {
            Text(error, fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = c.danger, modifier = Modifier.padding(top = 6.dp))
        } else if (hint != null) {
            Text(hint, fontFamily = BodyFont, fontSize = 13.sp, color = c.muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
fun appFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = AppTheme.colors.ink,
    unfocusedTextColor = AppTheme.colors.ink,
    disabledTextColor = AppTheme.colors.muted,
    focusedContainerColor = AppTheme.colors.surface,
    unfocusedContainerColor = AppTheme.colors.surface,
    disabledContainerColor = AppTheme.colors.surface2,
    errorContainerColor = AppTheme.colors.surface,
    cursorColor = AppTheme.colors.accent,
    focusedBorderColor = AppTheme.colors.accent,
    unfocusedBorderColor = AppTheme.colors.line,
    disabledBorderColor = AppTheme.colors.line,
    errorBorderColor = AppTheme.colors.danger,
    focusedLabelColor = AppTheme.colors.accent,
    unfocusedLabelColor = AppTheme.colors.muted,
    focusedPlaceholderColor = AppTheme.colors.muted.copy(alpha = 0.82f),
    unfocusedPlaceholderColor = AppTheme.colors.muted.copy(alpha = 0.82f),
)

@Composable
fun AppInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 5,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        placeholder = placeholder?.let { { Text(it, fontFamily = BodyFont) } },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = AppTheme.colors.ink),
        shape = RoundedCornerShape(12.dp),
        colors = appFieldColors(),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        isError = isError,
    )
}

@Composable
fun AppPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    isError: Boolean = false,
) {
    var visible by remember { mutableStateOf(false) }
    AppInput(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        isError = isError,
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password",
                    tint = AppTheme.colors.muted,
                )
            }
        },
    )
}

@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    description: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val c = AppTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.ink)
            if (description != null) {
                Text(description, fontFamily = BodyFont, fontSize = 13.sp, lineHeight = 19.sp, color = c.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = if (c.isDark) c.ink else Color.White,
                checkedTrackColor = c.accent,
                checkedBorderColor = c.accent,
                uncheckedThumbColor = if (c.isDark) c.ink else Color.White,
                uncheckedTrackColor = c.surface2,
                uncheckedBorderColor = c.lineStrong,
            ),
        )
    }
}

data class SegmentOption<T>(val value: T, val label: String, val icon: ImageVector? = null)

@Composable
fun <T> SegmentedControl(
    value: T,
    onChange: (T) -> Unit,
    options: List<SegmentOption<T>>,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    val c = AppTheme.colors
    // Up to four short options share the full width equally so every option
    // is visible at once (no clipped "Rules" tab on narrow screens). Larger
    // sets fall back to a horizontal scroller.
    val fillWidth = options.size <= 4
    val rowModifier = if (fillWidth) {
        modifier.fillMaxWidth()
    } else {
        modifier.horizontalScroll(rememberScrollState())
    }
    Row(
        modifier = rowModifier
            .background(c.surface2, RoundedCornerShape(12.dp))
            .border(1.dp, c.line, RoundedCornerShape(12.dp))
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { opt ->
            val active = opt.value == value
            Surface(
                onClick = { onChange(opt.value) },
                shape = RoundedCornerShape(8.dp),
                color = if (active) c.surface else Color.Transparent,
                contentColor = if (active) c.accent else c.muted,
                shadowElevation = if (active) 1.dp else 0.dp,
                modifier = if (fillWidth) Modifier.weight(1f) else Modifier,
            ) {
                Row(
                    modifier = Modifier
                        .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                        .heightIn(min = if (small) 32.dp else 40.dp)
                        .padding(horizontal = if (small) 8.dp else if (fillWidth) 6.dp else 14.dp, vertical = 6.dp),
                    horizontalArrangement = if (fillWidth) Arrangement.Center else Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (opt.icon != null) {
                        Icon(opt.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        opt.label,
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (small) 12.sp else 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

data class SelectOption<T>(val value: T, val label: String)

@Composable
fun <T> AppSelect(
    selected: T,
    options: List<SelectOption<T>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Select…",
    enabled: Boolean = true,
) {
    val c = AppTheme.colors
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.value == selected }?.label ?: placeholder
    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = { if (enabled) expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.line),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    selectedLabel,
                    fontFamily = BodyFont,
                    fontSize = 16.sp,
                    color = if (options.any { it.value == selected }) c.ink else c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Outlined.ArrowDropDown, contentDescription = null, tint = c.muted)
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = c.surface,
            modifier = Modifier.heightIn(max = 360.dp),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            option.label,
                            fontFamily = BodyFont,
                            fontSize = 15.sp,
                            color = if (option.value == selected) c.accent else c.ink,
                            fontWeight = if (option.value == selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(option.value)
                    },
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    description: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val c = AppTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier.size(48.dp).background(c.accentSoft, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(12.dp))
        }
        Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = c.ink)
        if (description != null) {
            Text(description, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 21.sp, color = c.muted, modifier = Modifier.padding(top = 4.dp))
        }
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            action()
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    AppCard(modifier = modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("Something went wrong", fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = c.danger)
            Text(message, fontFamily = BodyFont, fontSize = 14.sp, color = c.ink2, modifier = Modifier.padding(top = 4.dp))
            if (onRetry != null) {
                Spacer(Modifier.height(12.dp))
                AppButton("Try again", onRetry, variant = ButtonVariant.SECONDARY, size = ButtonSize.SM)
            }
        }
    }
}

@Composable
fun LoadingCards(count: Int = 2) {
    val c = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(count) {
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                Box(Modifier.fillMaxWidth(0.35f).height(18.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(14.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth(0.7f).height(14.dp).background(c.surface2, RoundedCornerShape(8.dp)))
            }
        }
    }
}

@Composable
fun Logo(compact: Boolean = false, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(36.dp).background(c.accent, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = c.accentInk, modifier = Modifier.size(21.dp))
        }
        if (!compact) {
            Spacer(Modifier.width(10.dp))
            Row {
                Text("Student", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = c.ink)
                Text(" Attendance", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = c.accent)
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

@Composable
fun ConfirmDialog(
    open: Boolean,
    title: String,
    description: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    tone: String = "danger",
    loading: Boolean = false,
) {
    if (!open) return
    val c = AppTheme.colors
    AlertDialogStyled(
        title = title,
        onDismiss = { if (!loading) onDismiss() },
        content = {
            Text(description, fontFamily = BodyFont, fontSize = 15.sp, lineHeight = 23.sp, color = c.ink2)
        },
        footer = {
            AppButton("Cancel", onDismiss, variant = ButtonVariant.GHOST, enabled = !loading)
            Spacer(Modifier.width(8.dp))
            AppButton(
                confirmLabel,
                onConfirm,
                variant = if (tone == "danger") ButtonVariant.DANGER else ButtonVariant.PRIMARY,
                loading = loading,
            )
        },
    )
}

@Composable
fun AlertDialogStyled(
    title: String,
    onDismiss: () -> Unit,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit,
    footer: (@Composable () -> Unit)? = null,
    large: Boolean = false,
) {
    val c = AppTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true),
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 24.dp)
                .widthIn(max = if (large) 620.dp else 460.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.line),
            shadowElevation = 12.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 26.sp, color = c.ink)
                if (description != null) {
                    Text(description, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 21.sp, color = c.muted, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    content = content,
                )
                if (footer != null) {
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) { footer() }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsoDatePickerDialog(
    initialIso: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val initialMillis = try {
        if (isValidIso(initialIso)) LocalDate.parse(initialIso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else null
    } catch (_: Throwable) {
        null
    }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    val c = AppTheme.colors
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { millis ->
                    onSelect(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString())
                }
                onDismiss()
            }) { Text("Select", color = c.accent, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = c.ink2, fontWeight = FontWeight.SemiBold) }
        },
        colors = DatePickerDefaults.colors(containerColor = c.surface),
    ) {
        DatePicker(
            state = pickerState,
            colors = DatePickerDefaults.colors(
                containerColor = c.surface,
                titleContentColor = c.muted,
                headlineContentColor = c.ink,
                weekdayContentColor = c.muted,
                subheadContentColor = c.ink,
                navigationContentColor = c.ink2,
                selectedDayContainerColor = c.accent,
                selectedDayContentColor = c.accentInk,
                todayDateBorderColor = c.accent,
                todayContentColor = c.accent,
                dayContentColor = c.ink,
            ),
        )
    }
}

private fun isValidIso(value: String?): Boolean {
    if (value == null) return false
    return try {
        LocalDate.parse(value)
        true
    } catch (_: Throwable) {
        false
    }
}

@Composable
fun LabelValue(label: String, value: String, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Column(modifier = modifier) {
        Text(label.uppercase(), fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = c.muted)
        Text(value, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = c.ink, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun DividerLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(AppTheme.colors.line))
}
