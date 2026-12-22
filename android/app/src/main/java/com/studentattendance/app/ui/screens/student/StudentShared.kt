package com.studentattendance.app.ui.screens.student

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.MyAttendance
import com.studentattendance.app.data.SubjectAttendance
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.Thresholds

@Composable
internal fun LinkAction(text: String, icon: ImageVector? = null, onClick: () -> Unit) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = c.accent)
        if (icon != null) {
            Spacer(Modifier.width(3.dp))
            Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
internal fun PeriodBadge(period: Int) {
    val c = AppTheme.colors
    Column(
        modifier = Modifier.width(54.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Period", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, color = c.muted)
        Text(period.toString(), fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 20.sp, color = c.ink)
    }
}

@Composable
internal fun MetaLine(icon: ImageVector, text: String) {
    val c = AppTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = c.muted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
    }
}

internal fun thresholdOf(att: MyAttendance?, state: AppUiState): Thresholds = Thresholds(
    danger = (att?.threshold ?: state.settings.attendanceThreshold).toDouble(),
    warning = (att?.warningThreshold ?: state.settings.warningThreshold).toDouble(),
)

/**
 * Subjects that actually have held classes come first (busiest first), so the
 * subjects a student cares about are not pushed below untouched ones.
 */
internal fun orderedSubjects(list: List<SubjectAttendance>): List<SubjectAttendance> =
    list.sortedWith(
        compareByDescending<SubjectAttendance> { it.total > 0 }
            .thenByDescending { it.total }
            .thenBy { it.code },
    )
