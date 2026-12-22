package com.studentattendance.app.ui.screens.section

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.StudentDisputeRow
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatTimestamp

// --- Overview ---------------------------------------------------------------

@Composable
internal fun DisputeCard(
    dispute: StudentDisputeRow,
    timezone: String,
    busy: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val c = AppTheme.colors
    val record = dispute.attendanceRecords
    val session = record?.classSessions
    val student = record?.profiles
    val subject = session?.subjects?.name ?: "Class"

    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        student?.fullName ?: "Student",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!student?.regNo.isNullOrBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            student?.regNo ?: "",
                            fontFamily = MonoFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = c.muted,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    subject + if (session != null) " · ${formatDate(session.date, "medium")}, period ${session.periodNo}" else "",
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            when (dispute.status) {
                "pending" -> Badge("Needs review", tone = "warning", dot = true)
                "approved" -> Badge("Approved", tone = "safe", dot = true)
                else -> Badge("Rejected", tone = "danger", dot = true)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "“${dispute.message}”",
            fontFamily = BodyFont,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = c.ink2,
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface2, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Sent ${formatTimestamp(dispute.createdAt, timezone)}" +
                    if (dispute.resolvedAt != null) " · reviewed ${formatTimestamp(dispute.resolvedAt, timezone)}" else "",
                fontFamily = MonoFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = c.muted,
                modifier = Modifier.weight(1f),
            )
            if (dispute.status == "pending") {
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton(
                        text = "Reject",
                        onClick = onReject,
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Close,
                        enabled = !busy,
                    )
                    AppButton(
                        text = "Approve",
                        onClick = onApprove,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Check,
                        enabled = !busy,
                    )
                }
            }
        }
    }
}
