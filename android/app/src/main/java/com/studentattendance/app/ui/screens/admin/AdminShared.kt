package com.studentattendance.app.ui.screens.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.IsoDatePickerDialog
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.isValidIsoDate

@Composable
internal fun AdminDateField(
    label: String,
    iso: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Choose a date",
    enabled: Boolean = true,
) {
    val c = AppTheme.colors
    Field(label = label, modifier = modifier) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (isValidIsoDate(iso)) formatDate(iso, "medium") else placeholder,
                    fontFamily = BodyFont,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = if (isValidIsoDate(iso)) c.ink else c.muted,
                )
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = c.muted)
            }
        }
    }
}

/** Date filter field with an optional clear button. Cannot pick dates after [today]. */
@Composable
internal fun AdminFilterDateField(
    label: String,
    iso: String,
    today: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerOpen by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        AdminDateField(
            label = label,
            iso = iso,
            placeholder = "Any date",
            onClick = { pickerOpen = true },
        )
        if (iso.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            AppButton(
                text = "Clear",
                onClick = { onChange("") },
                variant = ButtonVariant.GHOST,
                size = ButtonSize.SM,
            )
        }
    }
    if (pickerOpen) {
        IsoDatePickerDialog(
            initialIso = iso.ifEmpty { today },
            onDismiss = { pickerOpen = false },
            onSelect = {
                pickerOpen = false
                onChange(if (it > today) today else it)
            },
        )
    }
}
