package com.studentattendance.app.ui.screens.mark

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import com.studentattendance.app.data.ClassSession
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.SwitchRow
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatTimeRange
import androidx.compose.runtime.MutableState

@Composable
internal fun MarkClassChooser(
    date: String,
    slotsForDay: List<TimetableSlot>,
    activeSlot: TimetableSlot?,
    daySessions: List<ClassSession>,
    subjectById: Map<String, Subject>,
    onSelectSlot: (TimetableSlot) -> Unit,
    usingCustom: Boolean,
    onSelectCustom: () -> Unit,
    customState: MutableState<CustomFormState>,
    customEffective: CustomFormState,
    customError: String?,
    subjects: List<Subject>,
    suggestedPeriod: String,
) {
    val c = AppTheme.colors
    var custom by customState

            // Class chooser
            SectionTitle(
                title = "Which class?",
                subtitle = "Timetable periods for ${formatDate(date, "weekday")}.",
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                slotsForDay.forEach { slot ->
                    val active = activeSlot?.id == slot.id
                    val existing = daySessions.firstOrNull { it.periodNo == slot.periodNo }
                    val subject = subjectById[slot.subjectId]
                    val borderColor = if (active) c.accent else c.line
                    Surface(
                        onClick = { onSelectSlot(slot) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (active) c.accentSoft else c.surface,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier.width(174.dp),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "PERIOD ${slot.periodNo}",
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 0.6.sp,
                                    color = if (active) c.accent else c.muted,
                                )
                                when (existing?.status) {
                                    "held" -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = c.safe,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text("Saved", fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = c.safe)
                                    }
                                    "cancelled", "holiday" -> Text(
                                        if (existing.status == "holiday") "Holiday" else "Cancelled",
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = c.warning,
                                    )
                                    else -> Unit
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                subject?.name ?: "Archived subject",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(5.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    formatTimeRange(slot.startTime, slot.endTime),
                                    fontFamily = BodyFont,
                                    fontSize = 11.sp,
                                    color = c.muted,
                                )
                                if (!slot.room.isNullOrBlank()) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = c.muted, modifier = Modifier.size(11.dp))
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        slot.room ?: "",
                                        fontFamily = BodyFont,
                                        fontSize = 11.sp,
                                        color = c.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Extra / substitute card
                val activeCustom = usingCustom
                Surface(
                    onClick = { onSelectCustom() },
                    shape = RoundedCornerShape(16.dp),
                    color = if (activeCustom) c.accentSoft else c.surface,
                    border = BorderStroke(1.dp, if (activeCustom) c.accent else c.lineStrong),
                    modifier = Modifier.width(166.dp),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
                        Text(
                            "NOT ON TIMETABLE",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.6.sp,
                            color = if (activeCustom) c.accent else c.muted,
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "Extra / substitute class",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = c.ink,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text("Pick subject & period", fontFamily = BodyFont, fontSize = 11.sp, color = c.muted)
                    }
                }
            }

            if (slotsForDay.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "No timetable periods on ${formatDate(date, "weekday")}. Use “Extra / substitute class” if a class was held.",
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
                    color = c.muted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            if (usingCustom) {
                Spacer(Modifier.height(14.dp))
                AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Field(label = "Subject") {
                            AppSelect(
                                selected = customEffective.subjectId,
                                options = subjects.map { SelectOption(it.id, "${it.code} — ${it.name}") },
                                onSelect = { newId ->
                                    val wasValid = custom.subjectId in subjectById
                                    custom = custom.copy(
                                        subjectId = newId,
                                        periodNo = if (wasValid) custom.periodNo else suggestedPeriod,
                                    )
                                },
                                placeholder = if (subjects.isEmpty()) "No active subjects" else "Select subject",
                                enabled = subjects.isNotEmpty(),
                            )
                        }
                        Field(label = "Period") {
                            AppSelect(
                                selected = customEffective.periodNo,
                                options = (1..12).map { SelectOption(it.toString(), "Period $it") },
                                onSelect = { newPeriod ->
                                    val wasValid = custom.subjectId in subjectById
                                    custom = custom.copy(
                                        subjectId = if (wasValid) custom.subjectId else (subjects.firstOrNull()?.id ?: ""),
                                        periodNo = newPeriod,
                                    )
                                },
                            )
                        }
                        Field(label = "Room (optional)") {
                            AppInput(
                                value = customEffective.room,
                                onValueChange = { if (it.length <= 40) custom = custom.copy(room = it) },
                                placeholder = "e.g. B-204",
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Field(label = "Start time (optional)", modifier = Modifier.weight(1f)) {
                                AppInput(
                                    value = customEffective.startTime,
                                    onValueChange = { if (it.length <= 5) custom = custom.copy(startTime = it) },
                                    placeholder = "HH:MM",
                                )
                            }
                            Field(label = "End time (optional)", modifier = Modifier.weight(1f)) {
                                AppInput(
                                    value = customEffective.endTime,
                                    onValueChange = { if (it.length <= 5) custom = custom.copy(endTime = it) },
                                    placeholder = "HH:MM",
                                )
                            }
                        }
                        SwitchRow(
                            label = "Substitute class",
                            description = "Tick if this class replaced another period or teacher.",
                            checked = customEffective.isSubstitute,
                            onChange = { custom = custom.copy(isSubstitute = it) },
                        )
                    }
                    if (customError != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(customError, fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = c.danger)
                    }
                }
            }
}
