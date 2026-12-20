package com.studentattendance.app.ui.screens.mark

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppIconButton
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.IsoDatePickerDialog
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.addDays
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.relativeDayLabel
import androidx.compose.runtime.MutableState

@Composable
internal fun MarkDateChooser(
    today: String,
    dateState: MutableState<String>,
    datePickerOpenState: MutableState<Boolean>,
) {
    val c = AppTheme.colors
    var date by dateState
    var datePickerOpen by datePickerOpenState

        // Date chooser
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconButton(
                    icon = Icons.Outlined.ChevronLeft,
                    contentDescription = "Previous day",
                    onClick = { date = addDays(date, -1) },
                )
                Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(
                        relativeDayLabel(date, today),
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = c.ink,
                    )
                    Text(formatDate(date, "weekday"), fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                }
                if (date != today) {
                    AppButton(
                        text = "Today",
                        onClick = { date = today },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Refresh,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                AppIconButton(
                    icon = Icons.Outlined.ChevronRight,
                    contentDescription = "Next day",
                    onClick = { if (date < today) date = addDays(date, 1) },
                    enabled = date < today,
                )
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                onClick = { datePickerOpen = true },
                shape = RoundedCornerShape(12.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.line),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(formatDate(date, "medium"), fontFamily = BodyFont, fontSize = 15.sp, color = c.ink)
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = "Choose a date", tint = c.muted)
                }
            }
        }

        if (datePickerOpen) {
            IsoDatePickerDialog(
                initialIso = date,
                onDismiss = { datePickerOpen = false },
                onSelect = { iso -> date = if (iso > today) today else iso },
            )
        }
}
