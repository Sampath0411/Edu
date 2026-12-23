package com.studentattendance.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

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
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = true,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 24.dp)
                .widthIn(max = if (large) 620.dp else 460.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.line),
            shadowElevation = 12.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, color = c.ink)
                if (description != null) {
                    Text(description, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted, modifier = Modifier.padding(top = 6.dp))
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
