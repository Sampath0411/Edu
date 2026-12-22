package com.studentattendance.app.ui.screens.mark

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import java.util.Locale

internal data class CustomFormState(
    val subjectId: String = "",
    val periodNo: String = "1",
    val startTime: String = "",
    val endTime: String = "",
    val room: String = "",
    val isSubstitute: Boolean = false,
)

internal data class StateDialogInfo(
    val status: String,
    val title: String,
    val description: String,
    val confirmLabel: String,
)

internal val MARK_STATUS_OPTIONS = listOf(
    Triple("present", "Present", "P"),
    Triple("absent", "Absent", "A"),
    Triple("od", "OD", "OD"),
    Triple("medical", "Medical", "Med"),
)

internal fun isNetworkError(error: Throwable): Boolean {
    val message = (error.message ?: "").lowercase(Locale.US)
    return Regex("failed to fetch|networkerror|network request failed|load failed|fetch failed|internet connection|unable to resolve host|failed to connect|timeout")
        .containsMatchIn(message)
}

@Composable
internal fun MarkPicker(
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.surface2, RoundedCornerShape(12.dp))
            .border(1.dp, c.line, RoundedCornerShape(12.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MARK_STATUS_OPTIONS.forEach { (status, label, _) ->
            val active = status == value
            val bg = when {
                !active -> Color.Transparent
                status == "present" -> c.safeSoft
                status == "absent" -> c.dangerSoft
                status == "od" -> c.warningSoft
                else -> c.accentSoft
            }
            val fg = when {
                !active -> c.muted
                status == "present" -> c.safe
                status == "absent" -> c.danger
                status == "od" -> c.warning
                else -> c.accent
            }
            Surface(
                onClick = { if (enabled) onChange(status) },
                enabled = enabled,
                shape = RoundedCornerShape(9.dp),
                color = bg,
                contentColor = fg,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier.height(44.dp).padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = fg,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
