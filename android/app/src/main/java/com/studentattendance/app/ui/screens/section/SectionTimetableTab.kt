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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.ConfirmDialog
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.useCachedAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.TIME_RE
import com.studentattendance.app.util.WEEKDAYS
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.toTimeInput
import kotlinx.coroutines.launch
import java.util.Locale

// --- Timetable --------------------------------------------------------------

@Composable
internal fun SectionTimetableTab(vm: AppViewModel, state: AppUiState, sectionId: String) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()

    val subjectsHandle = useCachedAsync(vm, "subjects:$sectionId:false", sectionId, state.dataVersion) {
        vm.api.fetchSubjects(sectionId, false)
    }
    val timetableHandle = useCachedAsync(vm, "timetable:$sectionId", sectionId, state.dataVersion) {
        vm.api.fetchTimetable(sectionId)
    }

    val subjects = subjectsHandle.dataOrNull ?: emptyList()
    val activeSubjects = subjects.filter { it.isActive }
    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }
    val slots = timetableHandle.dataOrNull ?: emptyList()

    var subjectDraft by remember { mutableStateOf<SubjectDraft?>(null) }
    var subjectError by remember { mutableStateOf<String?>(null) }
    var subjectSaving by remember { mutableStateOf(false) }
    var slotDraft by remember { mutableStateOf<SlotDraft?>(null) }
    var slotError by remember { mutableStateOf<String?>(null) }
    var slotSaving by remember { mutableStateOf(false) }
    var slotToDelete by remember { mutableStateOf<TimetableSlot?>(null) }
    var deleting by remember { mutableStateOf(false) }

    fun openAddSlot(day: Int? = null) {
        if (activeSubjects.isEmpty()) {
            vm.toast("Add a subject first, then add periods to the timetable.")
            return
        }
        slotError = null
        slotDraft = SlotDraft(subjectId = activeSubjects.first().id, dayOfWeek = day ?: 1)
    }

    fun openEditSlot(slot: TimetableSlot) {
        slotError = null
        slotDraft = SlotDraft(
            slotId = slot.id,
            subjectId = slot.subjectId,
            dayOfWeek = slot.dayOfWeek,
            periodNo = slot.periodNo,
            startTime = toTimeInput(slot.startTime),
            endTime = toTimeInput(slot.endTime),
            room = slot.room ?: "",
        )
    }

    fun submitSubject() {
        val draft = subjectDraft ?: return
        if (subjectSaving) return
        subjectError = null
        val name = draft.name.trim()
        val code = draft.code.trim().uppercase(Locale.US)
        if (name.length !in 1..120) {
            subjectError = "Subject name must be 1-120 characters."
            return
        }
        if (!Regex("^[A-Z0-9][A-Z0-9._-]{1,15}$").matches(code)) {
            subjectError = "Subject code must be 2-16 characters using letters, numbers, dot, underscore or hyphen."
            return
        }
        if (draft.faculty.trim().length > 120) {
            subjectError = "Faculty name must be 120 characters or fewer."
            return
        }
        subjectSaving = true
        scope.launch {
            try {
                vm.api.repSaveSubject(draft.id, name, code, draft.faculty.trim().ifEmpty { null })
                vm.toast(if (draft.id != null) "Subject updated." else "Subject added.")
                subjectDraft = null
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                subjectError = errorMessage(e, "Could not save the subject.")
            } finally {
                subjectSaving = false
            }
        }
    }

    fun submitSlot() {
        val draft = slotDraft ?: return
        if (slotSaving) return
        slotError = null
        if (draft.subjectId.isEmpty()) {
            slotError = "Choose a subject."
            return
        }
        if (!TIME_RE.matches(draft.startTime) || !TIME_RE.matches(draft.endTime)) {
            slotError = "Enter a valid start and end time."
            return
        }
        if (draft.endTime <= draft.startTime) {
            slotError = "The end time must be after the start time."
            return
        }
        if (draft.room.trim().length > 40) {
            slotError = "Room must be 40 characters or fewer."
            return
        }
        slotSaving = true
        scope.launch {
            try {
                vm.api.repSaveTimetableSlot(
                    slotId = draft.slotId,
                    subjectId = draft.subjectId,
                    dayOfWeek = draft.dayOfWeek,
                    periodNo = draft.periodNo,
                    startTime = draft.startTime,
                    endTime = draft.endTime,
                    room = draft.room.trim().ifEmpty { null },
                )
                vm.toast(if (draft.slotId != null) "Class updated." else "Class added to the timetable.")
                slotDraft = null
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                slotError = errorMessage(e, "Could not save this class.")
            } finally {
                slotSaving = false
            }
        }
    }

    val loading = subjectsHandle.state is Async.Loading || timetableHandle.state is Async.Loading
    val loadError = subjectsHandle.state is Async.Failure || timetableHandle.state is Async.Failure

    if (loadError) {
        ErrorState(
            message = "Your section timetable could not be loaded.",
            onRetry = {
                subjectsHandle.reload()
                timetableHandle.reload()
            },
        )
        return
    }
    if (loading) {
        LoadingCards(2)
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Notice(
            "Changes apply to your section's timetable right away. Past attendance records stay exactly as they are.",
            tone = "accent",
        )

        // Subjects
        Column {
            SectionTitle(
                title = "Subjects",
                subtitle = "Courses taught in your section. Add one before scheduling its classes.",
                action = {
                    AppButton(
                        text = "Add subject",
                        onClick = {
                            subjectError = null
                            subjectDraft = SubjectDraft()
                        },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Add,
                    )
                },
            )
            AppCard(modifier = Modifier.fillMaxWidth()) {
                if (subjects.isEmpty()) {
                    EmptyState(
                        icon = Icons.Outlined.Book,
                        title = "No subjects yet",
                        description = "Add your first subject, then add its periods to the weekly timetable.",
                        action = {
                            AppButton(
                                text = "Add subject",
                                onClick = {
                                    subjectError = null
                                    subjectDraft = SubjectDraft()
                                },
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Add,
                            )
                        },
                    )
                } else {
                    subjects.forEachIndexed { index, subject ->
                        if (index > 0) DividerLine()
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        subject.name,
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 16.sp,
                                        lineHeight = 22.sp,
                                        color = c.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Badge(subject.code, tone = "outline")
                                    if (!subject.isActive) {
                                        Spacer(Modifier.width(6.dp))
                                        Badge("Inactive", tone = "neutral")
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    subject.facultyName ?: "No faculty added",
                                    fontFamily = BodyFont,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = c.muted,
                                )
                            }
                            AppButton(
                                text = "Edit",
                                onClick = {
                                    subjectError = null
                                    subjectDraft = SubjectDraft(
                                        id = subject.id,
                                        name = subject.name,
                                        code = subject.code,
                                        faculty = subject.facultyName ?: "",
                                    )
                                },
                                variant = ButtonVariant.GHOST,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Edit,
                            )
                        }
                    }
                }
            }
        }

        // Weekly timetable
        Column {
            SectionTitle(
                title = "Weekly timetable",
                subtitle = "Periods for Monday to Sunday. Changes show up for every student in your section.",
                action = {
                    AppButton(
                        text = "Add class",
                        onClick = { openAddSlot() },
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Add,
                        enabled = activeSubjects.isNotEmpty(),
                    )
                },
            )
            when {
                activeSubjects.isEmpty() -> Notice(
                    "Add a subject above first, then you can schedule classes.",
                    tone = "warning",
                )
                slots.isEmpty() -> {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyState(
                            icon = Icons.Outlined.CalendarMonth,
                            title = "No classes scheduled yet",
                            description = "Add periods to build your section's weekly timetable.",
                            action = {
                                AppButton(
                                    text = "Add class",
                                    onClick = { openAddSlot() },
                                    size = ButtonSize.SM,
                                    icon = Icons.Outlined.Add,
                                )
                            },
                        )
                    }
                }
                else -> {
                    val daysWithSlots = (1..7).filter { day -> slots.any { it.dayOfWeek == day } }
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        daysWithSlots.forEach { day ->
                            val daySlots = slots.filter { it.dayOfWeek == day }.sortedWith(
                                compareBy<TimetableSlot> { it.periodNo }.thenBy { it.startTime },
                            )
                            val dayName = WEEKDAYS.getOrElse(day - 1) { "Day $day" }
                            AppCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(dayName, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                                        Text(
                                            "${daySlots.size} ${if (daySlots.size == 1) "class" else "classes"}",
                                            fontFamily = BodyFont,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            color = c.muted,
                                        )
                                    }
                                    AppButton(
                                        text = "Add class",
                                        onClick = { openAddSlot(day) },
                                        variant = ButtonVariant.SECONDARY,
                                        size = ButtonSize.SM,
                                        icon = Icons.Outlined.Add,
                                    )
                                }
                                DividerLine()
                                daySlots.forEachIndexed { index, slot ->
                                    if (index > 0) DividerLine()
                                    val subject = subjectMap[slot.subjectId]
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .width(56.dp)
                                                .background(c.surface2, RoundedCornerShape(12.dp))
                                                .padding(vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                "Period",
                                                fontFamily = BodyFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                color = c.muted,
                                            )
                                            Text(
                                                slot.periodNo.toString(),
                                                fontFamily = DisplayFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp,
                                                lineHeight = 20.sp,
                                                color = c.ink,
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    subject?.name ?: "Class",
                                                    fontFamily = BodyFont,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 16.sp,
                                                    lineHeight = 22.sp,
                                                    color = c.ink,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (subject != null) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Badge(subject.code, tone = "outline")
                                                }
                                            }
                                            Spacer(Modifier.height(3.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Outlined.Schedule, contentDescription = null, tint = c.muted, modifier = Modifier.size(13.dp))
                                                Spacer(Modifier.width(3.dp))
                                                Text(
                                                    formatTimeRange(slot.startTime, slot.endTime),
                                                    fontFamily = BodyFont,
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    color = c.muted,
                                                )
                                                if (!slot.room.isNullOrBlank()) {
                                                    Spacer(Modifier.width(10.dp))
                                                    Icon(Icons.Outlined.Place, contentDescription = null, tint = c.muted, modifier = Modifier.size(13.dp))
                                                    Spacer(Modifier.width(2.dp))
                                                    Text(slot.room ?: "", fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                                                }
                                            }
                                            if (!subject?.facultyName.isNullOrBlank()) {
                                                Spacer(Modifier.height(2.dp))
                                                Text(subject?.facultyName ?: "", fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                                            }
                                        }
                                        AppButton(
                                            text = "Edit",
                                            onClick = { openEditSlot(slot) },
                                            variant = ButtonVariant.GHOST,
                                            size = ButtonSize.SM,
                                            icon = Icons.Outlined.Edit,
                                        )
                                        AppButton(
                                            text = "Remove",
                                            onClick = { slotToDelete = slot },
                                            variant = ButtonVariant.GHOST,
                                            size = ButtonSize.SM,
                                            icon = Icons.Outlined.Delete,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    SectionSubjectDialog(
        draft = subjectDraft,
        error = subjectError,
        saving = subjectSaving,
        onDraftChange = { subjectDraft = it },
        onSubmit = { submitSubject() },
    )

    SectionSlotDialog(
        draft = slotDraft,
        error = slotError,
        saving = slotSaving,
        activeSubjects = activeSubjects,
        subjectMap = subjectMap,
        onDraftChange = { slotDraft = it },
        onSubmit = { submitSlot() },
    )

    // Delete confirm
    val deleteSlot = slotToDelete
    ConfirmDialog(
        open = deleteSlot != null,
        title = "Remove this class?",
        description = if (deleteSlot != null) {
            val subject = subjectMap[deleteSlot.subjectId]
            val dayName = WEEKDAYS.getOrElse(deleteSlot.dayOfWeek - 1) { "Day ${deleteSlot.dayOfWeek}" }
            "${subject?.name ?: "Class"} on $dayName, period ${deleteSlot.periodNo} will be removed from your section timetable."
        } else {
            ""
        },
        confirmLabel = "Remove class",
        onConfirm = {
            val target = deleteSlot ?: return@ConfirmDialog
            if (deleting) return@ConfirmDialog
            deleting = true
            scope.launch {
                try {
                    vm.api.repDeleteTimetableSlot(target.id)
                    vm.toast("Class removed from the timetable.")
                    slotToDelete = null
                    vm.bumpDataVersion()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    vm.toast(errorMessage(e, "Could not remove the class."))
                    slotToDelete = null
                } finally {
                    deleting = false
                }
            }
        },
        onDismiss = { if (!deleting) slotToDelete = null },
        tone = "danger",
        loading = deleting,
    )
}
