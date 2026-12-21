package com.studentattendance.app.ui.screens.mark

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.ClassSession
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.SessionInput
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.riskState
import java.util.Locale
import com.studentattendance.app.data.OverviewStudent

@Composable
internal fun MarkEditor(
    date: String,
    sessionInput: SessionInput?,
    rosterForDate: List<Profile>,
    subjectLabel: (String?) -> String,
    existingSession: ClassSession?,
    existingHeld: Boolean,
    missingRecordsOnHeld: Boolean,
    marks: Map<String, String>,
    onMarkChange: (String, String) -> Unit,
    baselineFor: (String) -> String,
    overviewByStudent: Map<String, OverviewStudent>,
    thresholds: Thresholds,
    search: String,
    onSearchChange: (String) -> Unit,
    visibleRoster: List<Profile>,
    saving: Boolean,
    presentCount: Int,
    absentCount: Int,
    excusedCount: Int,
    dirty: Boolean,
    hasQueuedBatch: Boolean,
    formError: String?,
    reasonNote: String,
    onReasonNoteChange: (String) -> Unit,
    canSave: Boolean,
    onSetAllVisible: (String) -> Unit,
    onOpenStateDialog: (String) -> Unit,
    onSave: () -> Unit,
) {
    val c = AppTheme.colors

            // Editor
            if (sessionInput == null) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(
                        icon = Icons.Outlined.People,
                        title = "Choose a class to start",
                        description = "Pick a timetable period above, or add an extra class.",
                    )
                }
            } else if (rosterForDate.isEmpty()) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(
                        icon = Icons.Outlined.People,
                        title = "No students enrolled on this date",
                        description = "Nobody was enrolled in your section on ${formatDate(date, "medium")}. Pick another date or ask the admin to check the roster.",
                    )
                }
            } else {
                val sessionStatus = existingSession?.status
                val closed = sessionStatus == "cancelled" || sessionStatus == "holiday"

                AppCard(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Column(Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "PERIOD ${sessionInput.periodNo} · ${formatDate(date, "weekday").uppercase(Locale.US)}",
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.0.sp,
                                    color = c.muted,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    subjectLabel(sessionInput.subjectId),
                                    fontFamily = DisplayFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 20.sp,
                                    lineHeight = 25.sp,
                                    color = c.ink,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (!sessionInput.startTime.isNullOrBlank() && !sessionInput.endTime.isNullOrBlank()) {
                                        Text(
                                            formatTimeRange(sessionInput.startTime, sessionInput.endTime),
                                            fontFamily = BodyFont,
                                            fontSize = 13.sp,
                                            color = c.muted,
                                        )
                                    }
                                    if (!sessionInput.room.isNullOrBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = c.muted, modifier = Modifier.size(13.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text(sessionInput.room ?: "", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                                        }
                                    }
                                    if (sessionInput.isSubstitute) {
                                        Badge("Substitute", tone = "accent")
                                    }
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            when (sessionStatus) {
                                "held" -> Badge(if (missingRecordsOnHeld) "Held · not marked" else "Held · saved", tone = "safe", dot = true)
                                "cancelled" -> Badge("Cancelled", tone = "warning", dot = true)
                                "holiday" -> Badge("Holiday", tone = "warning", dot = true)
                                else -> Badge("Not marked yet", tone = "accent", dot = true)
                            }
                        }

                        if (existingSession != null && existingSession.subjectId != sessionInput.subjectId) {
                            Spacer(Modifier.height(12.dp))
                            Notice(
                                "Period ${sessionInput.periodNo} already has a session for ${subjectLabel(existingSession.subjectId)}. Saving will replace it with ${subjectLabel(sessionInput.subjectId)}.",
                                tone = "warning",
                            )
                        }
                    }

                    if (closed) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.warningSoft.copy(alpha = 0.5f))
                                .padding(16.dp),
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Outlined.Block, contentDescription = null, tint = c.warning, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "This class is marked as ${if (sessionStatus == "holiday") "a holiday" else "cancelled"}.",
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = c.ink,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            "It is not counted as held, so nobody’s attendance is affected. Reopen it if the class actually happened.",
                                            fontFamily = BodyFont,
                                            fontSize = 13.sp,
                                            lineHeight = 19.sp,
                                            color = c.ink2,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                AppButton(
                                    text = "Reopen class",
                                    onClick = { onOpenStateDialog("held") },
                                    variant = ButtonVariant.SECONDARY,
                                    size = ButtonSize.SM,
                                    icon = Icons.Outlined.Refresh,
                                )
                            }
                        }
                    } else {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            if (hasQueuedBatch) {
                                Notice(
                                    "This batch is saved on this device and waiting to sync. It will be sent automatically when you are back online.",
                                    tone = "warning",
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            if (formError != null) {
                                Notice(formError ?: "", tone = "danger")
                                Spacer(Modifier.height(10.dp))
                            }
                            if (missingRecordsOnHeld) {
                                Notice(
                                    "This class is held but has no marks yet. Everyone starts as present — change anyone who was absent, then save.",
                                    tone = "accent",
                                )
                                Spacer(Modifier.height(10.dp))
                            }

                            // Tools
                            AppInput(
                                value = search,
                                onValueChange = onSearchChange,
                                placeholder = "Search name or register number",
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AppButton(
                                    text = "All present",
                                    onClick = { onSetAllVisible("present") },
                                    variant = ButtonVariant.SECONDARY,
                                    size = ButtonSize.SM,
                                    enabled = visibleRoster.isNotEmpty() && !saving,
                                )
                                AppButton(
                                    text = "All absent",
                                    onClick = { onSetAllVisible("absent") },
                                    variant = ButtonVariant.SECONDARY,
                                    size = ButtonSize.SM,
                                    enabled = visibleRoster.isNotEmpty() && !saving,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("$presentCount present", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = c.safe)
                                Text("$absentCount absent", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = c.danger)
                                Text("$excusedCount OD / medical", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = c.accent)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${rosterForDate.size} students" + if (search.trim().isNotEmpty()) " · showing ${visibleRoster.size}" else "",
                                fontFamily = BodyFont,
                                fontSize = 13.sp,
                                color = c.muted,
                            )
                            if (search.trim().isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "“All present” and “All absent” only change the ${visibleRoster.size} students shown. Saving still records everyone.",
                                    fontFamily = BodyFont,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = c.muted,
                                )
                            }
                        }

                        DividerLine()

                        if (visibleRoster.isEmpty()) {
                            Text(
                                "No student matches “${search.trim()}”.",
                                fontFamily = BodyFont,
                                fontSize = 14.sp,
                                color = c.muted,
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                            )
                        } else {
                            visibleRoster.forEachIndexed { index, student ->
                                if (index > 0) DividerLine()
                                val status = marks[student.id] ?: "present"
                                val base = baselineFor(student.id)
                                val changed = status != base
                                val rowNumber = rosterForDate.indexOfFirst { it.id == student.id } + 1
                                val ov = overviewByStudent[student.id]
                                val percent = if (ov != null) attendancePercentRounded(ov.attended, ov.total) else null
                                val risk = if (ov != null) riskState(ov.attended, ov.total, thresholds) else RiskState.NEUTRAL

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (changed) c.accentSoft.copy(alpha = 0.25f) else Color.Transparent)
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            rowNumber.toString(),
                                            fontFamily = BodyFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            color = c.muted,
                                            modifier = Modifier.width(26.dp),
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    student.fullName,
                                                    fontFamily = BodyFont,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 15.sp,
                                                    color = c.ink,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (student.isRep) {
                                                    Spacer(Modifier.width(8.dp))
                                                    Badge(
                                                        if (student.role == "lr") "LR" else "CR",
                                                        tone = "accent",
                                                    )
                                                }
                                                if (changed) {
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        "CHANGED",
                                                        fontFamily = BodyFont,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 10.sp,
                                                        letterSpacing = 0.6.sp,
                                                        color = c.accent,
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(3.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(student.regNo, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                                if (ov != null && ov.total > 0) {
                                                    RiskPill(state = risk, percent = percent, showLabel = false, small = true)
                                                } else {
                                                    Text("No classes held yet", fontFamily = BodyFont, fontSize = 11.sp, color = c.muted)
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    MarkPicker(
                                        value = status,
                                        onChange = { next -> onMarkChange(student.id, next) },
                                        enabled = !saving,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!closed) {
                    Spacer(Modifier.height(14.dp))
                    if (existingHeld && dirty && !hasQueuedBatch) {
                        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                            Field(
                                label = "Reason for changing saved attendance (optional)",
                                hint = "Goes into the audit log so everyone can see why a saved mark changed.",
                            ) {
                                AppInput(
                                    value = reasonNote,
                                    onValueChange = onReasonNoteChange,
                                    placeholder = "e.g. Roll number skipped by mistake",
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }

                    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                        Text(
                            buildString {
                                append("$presentCount/${rosterForDate.size} present")
                                when {
                                    dirty -> append(" · unsaved changes")
                                    existingHeld && !missingRecordsOnHeld -> append(" · all saved")
                                }
                            },
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = c.ink,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            when {
                                dirty -> "Save to update percentages and alerts."
                                existingHeld && !missingRecordsOnHeld -> "Change a mark to enable saving."
                                else -> "Everyone is marked present. Save to record this class."
                            },
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppButton(
                                text = "Cancel class",
                                onClick = { onOpenStateDialog("cancelled") },
                                variant = ButtonVariant.GHOST,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Block,
                                enabled = !saving,
                            )
                            AppButton(
                                text = "Holiday",
                                onClick = { onOpenStateDialog("holiday") },
                                variant = ButtonVariant.GHOST,
                                size = ButtonSize.SM,
                                enabled = !saving,
                            )
                            Spacer(Modifier.weight(1f))
                            AppButton(
                                text = if (existingHeld && !missingRecordsOnHeld) "Save changes" else "Save attendance",
                                onClick = { onSave() },
                                icon = Icons.Outlined.Save,
                                loading = saving,
                                enabled = canSave,
                            )
                        }
                    }
                }
            }
}
