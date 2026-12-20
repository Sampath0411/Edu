package com.studentattendance.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont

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
