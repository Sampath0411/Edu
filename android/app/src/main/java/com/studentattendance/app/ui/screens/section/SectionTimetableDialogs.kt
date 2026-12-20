package com.studentattendance.app.ui.screens.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studentattendance.app.data.Subject
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.util.WEEKDAYS
import java.util.Locale

internal data class SubjectDraft(
    val id: String? = null,
    val name: String = "",
    val code: String = "",
    val faculty: String = "",
)

internal data class SlotDraft(
    val slotId: String? = null,
    val subjectId: String = "",
    val dayOfWeek: Int = 1,
    val periodNo: Int = 1,
    val startTime: String = "09:00",
    val endTime: String = "10:00",
    val room: String = "",
)

@Composable
internal fun SectionSubjectDialog(
    draft: SubjectDraft?,
    error: String?,
    saving: Boolean,
    onDraftChange: (SubjectDraft?) -> Unit,
    onSubmit: () -> Unit,
) {
    val c = AppTheme.colors
    val currentSubjectDraft = draft
    if (currentSubjectDraft != null) {

        AlertDialogStyled(
            title = if (currentSubjectDraft.id != null) "Edit subject" else "Add subject",
            onDismiss = { if (!saving) onDraftChange(null) },
            description = "This subject is shared by everyone in your section.",
            content = {
                if (error != null) {
                    Notice(error ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                Field(label = "Subject name") {
                    AppInput(
                        value = currentSubjectDraft.name,
                        onValueChange = { if (it.length <= 120) onDraftChange(currentSubjectDraft.copy(name = it)) },
                        placeholder = "Database Management Systems",
                        enabled = !saving,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Subject code", hint = "2-16 characters, for example CS302.") {
                    AppInput(
                        value = currentSubjectDraft.code,
                        onValueChange = {
                            if (it.length <= 16) onDraftChange(currentSubjectDraft.copy(code = it.uppercase(Locale.US)))
                        },
                        placeholder = "CS302",
                        enabled = !saving,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Faculty (optional)") {
                    AppInput(
                        value = currentSubjectDraft.faculty,
                        onValueChange = { if (it.length <= 120) onDraftChange(currentSubjectDraft.copy(faculty = it)) },
                        placeholder = "Prof. Suresh Babu",
                        enabled = !saving,
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { onDraftChange(null) },
                    variant = ButtonVariant.GHOST,
                    enabled = !saving,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = if (currentSubjectDraft.id != null) "Save subject" else "Add subject",
                    onClick = { onSubmit() },
                    loading = saving,
                )
            },
        )

    }
}

@Composable
internal fun SectionSlotDialog(
    draft: SlotDraft?,
    error: String?,
    saving: Boolean,
    activeSubjects: List<Subject>,
    subjectMap: Map<String, Subject>,
    onDraftChange: (SlotDraft?) -> Unit,
    onSubmit: () -> Unit,
) {
    val c = AppTheme.colors
    val currentSlotDraft = draft
    if (currentSlotDraft != null) {

        val subjectOptions = buildList {
            activeSubjects.forEach { add(SelectOption(it.id, "${it.code} - ${it.name}")) }
            if (currentSlotDraft.subjectId.isNotEmpty() && activeSubjects.none { it.id == currentSlotDraft.subjectId }) {
                val current = subjectMap[currentSlotDraft.subjectId]
                add(SelectOption(currentSlotDraft.subjectId, "${current?.code ?: "Current"} - ${current?.name ?: "subject"}"))
            }
        }
        AlertDialogStyled(
            title = if (currentSlotDraft.slotId != null) "Edit class" else "Add class",
            onDismiss = { if (!saving) onDraftChange(null) },
            description = "Pick the day, period and subject for this class.",
            content = {
                if (error != null) {
                    Notice(error ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                Field(label = "Subject") {
                    AppSelect(
                        selected = currentSlotDraft.subjectId,
                        options = subjectOptions,
                        onSelect = { onDraftChange(currentSlotDraft.copy(subjectId = it)) },
                        placeholder = "No active subjects",
                        enabled = !saving,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field(label = "Day", modifier = Modifier.weight(1f)) {
                        AppSelect(
                            selected = currentSlotDraft.dayOfWeek,
                            options = WEEKDAYS.mapIndexed { index, day -> SelectOption(index + 1, day) },
                            onSelect = { onDraftChange(currentSlotDraft.copy(dayOfWeek = it)) },
                            enabled = !saving,
                        )
                    }
                    Field(label = "Period", modifier = Modifier.weight(1f)) {
                        AppSelect(
                            selected = currentSlotDraft.periodNo,
                            options = (1..12).map { SelectOption(it, "Period $it") },
                            onSelect = { onDraftChange(currentSlotDraft.copy(periodNo = it)) },
                            enabled = !saving,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field(label = "Starts", modifier = Modifier.weight(1f)) {
                        AppInput(
                            value = currentSlotDraft.startTime,
                            onValueChange = { if (it.length <= 5) onDraftChange(currentSlotDraft.copy(startTime = it)) },
                            placeholder = "HH:MM",
                            enabled = !saving,
                        )
                    }
                    Field(label = "Ends", modifier = Modifier.weight(1f)) {
                        AppInput(
                            value = currentSlotDraft.endTime,
                            onValueChange = { if (it.length <= 5) onDraftChange(currentSlotDraft.copy(endTime = it)) },
                            placeholder = "HH:MM",
                            enabled = !saving,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Room (optional)") {
                    AppInput(
                        value = currentSlotDraft.room,
                        onValueChange = { if (it.length <= 40) onDraftChange(currentSlotDraft.copy(room = it)) },
                        placeholder = "LH-101",
                        enabled = !saving,
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Cancel",
                    onClick = { onDraftChange(null) },
                    variant = ButtonVariant.GHOST,
                    enabled = !saving,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = if (currentSlotDraft.slotId != null) "Save class" else "Add class",
                    onClick = { onSubmit() },
                    loading = saving,
                )
            },
        )

    }
}
