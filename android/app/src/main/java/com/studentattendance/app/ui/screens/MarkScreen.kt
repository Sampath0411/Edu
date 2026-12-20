package com.studentattendance.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.AttendanceRowInput
import com.studentattendance.app.data.ClassSession
import com.studentattendance.app.data.EnrollmentRow
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.SessionInput
import com.studentattendance.app.data.Subject
import com.studentattendance.app.data.TimetableSlot
import com.studentattendance.app.notifications.BackgroundScheduler
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppIconButton
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.IsoDatePickerDialog
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.SwitchRow
import com.studentattendance.app.ui.components.isCurrentlyOnline
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.addDays
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatTimeRange
import com.studentattendance.app.util.isoDayOfWeek
import com.studentattendance.app.util.relativeDayLabel
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.statusLabel
import com.studentattendance.app.util.toTimeInput
import com.studentattendance.app.util.todayIn
import com.studentattendance.app.util.validateTimeRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class CustomFormState(
    val subjectId: String = "",
    val periodNo: String = "1",
    val startTime: String = "",
    val endTime: String = "",
    val room: String = "",
    val isSubstitute: Boolean = false,
)

private data class StateDialogInfo(
    val status: String,
    val title: String,
    val description: String,
    val confirmLabel: String,
)

private val MARK_STATUS_OPTIONS = listOf(
    Triple("present", "Present", "P"),
    Triple("absent", "Absent", "A"),
    Triple("od", "On duty", "OD"),
    Triple("medical", "Medical", "Med"),
)

private fun isNetworkError(error: Throwable): Boolean {
    val message = (error.message ?: "").lowercase(Locale.US)
    return Regex("failed to fetch|networkerror|network request failed|load failed|fetch failed|internet connection|unable to resolve host|failed to connect|timeout")
        .containsMatchIn(message)
}

@Composable
private fun MarkPicker(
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
        MARK_STATUS_OPTIONS.forEach { (status, label, shortLabel) ->
            val active = status == value
            val bg = when {
                !active -> Color.Transparent
                status == "present" -> c.safe
                status == "absent" -> c.danger
                else -> c.accent
            }
            val fg = when {
                !active -> c.muted
                status == "present" -> if (c.isDark) Color(0xFF06200F) else Color.White
                status == "absent" -> if (c.isDark) Color(0xFF2A0C08) else Color.White
                else -> c.accentInk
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
                    modifier = Modifier.height(36.dp).padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = fg,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
fun MarkScreen(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = state.profile ?: return
    val sectionId = profile.sectionId

    if (sectionId == null) {
        ScreenColumn {
            PageHeading(eyebrow = "Representative", title = "Mark attendance")
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                Notice(
                    "Your representative account is not attached to a section yet. Ask the admin to assign you to your section before marking attendance.",
                    tone = "warning",
                )
            }
        }
        return
    }

    val today = todayIn(state.settings.timezone)
    var date by remember { mutableStateOf(today) }
    var customMode by remember { mutableStateOf(false) }
    var chosenSlotId by remember { mutableStateOf("") }
    var custom by remember { mutableStateOf(CustomFormState()) }
    var marks by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var queuedBaseline by remember { mutableStateOf<Map<String, String>?>(null) }
    var search by remember { mutableStateOf("") }
    var reasonNote by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var datePickerOpen by remember { mutableStateOf(false) }

    // Class-state dialog state
    var stateDialog by remember { mutableStateOf<StateDialogInfo?>(null) }
    var stateReason by remember { mutableStateOf("") }
    var stateError by remember { mutableStateOf<String?>(null) }
    var stateBusy by remember { mutableStateOf(false) }

    // Data loads ------------------------------------------------------------
    val subjectsHandle = useAsync("mark-subjects", sectionId, state.dataVersion) {
        vm.api.fetchSubjects(sectionId, true).sortedBy { it.code }
    }
    val timetableHandle = useAsync("mark-timetable", sectionId, state.dataVersion) {
        vm.api.fetchTimetable(sectionId)
    }
    val rosterHandle = useAsync("mark-roster", sectionId, state.dataVersion) {
        vm.api.fetchSectionRoster(sectionId)
    }
    val holidaysHandle = useAsync("mark-holidays", state.dataVersion) {
        try {
            vm.api.fetchHolidays()
        } catch (_: Throwable) {
            emptyList()
        }
    }
    val sessionsHandle = useAsync("mark-sessions", sectionId, date, state.dataVersion) {
        vm.api.fetchSectionSessions(sectionId, date, date)
    }
    val recordsHandle = useAsync("mark-records", sectionId, date, state.dataVersion) {
        vm.api.fetchSectionRecords(sectionId, date, date)
    }
    val overviewHandle = useAsync("mark-overview", sectionId, state.dataVersion) {
        try {
            vm.api.getSectionOverview(sectionId)
        } catch (_: Throwable) {
            null
        }
    }
    val enrollmentsHandle = useAsync("mark-enrollments", sectionId, state.dataVersion) {
        try {
            vm.api.fetchSectionEnrollments(sectionId)
        } catch (_: Throwable) {
            null
        }
    }

    val pendingCount by produceState(0, state.dataVersion) {
        while (true) {
            value = try {
                withContext(Dispatchers.IO) { vm.container.offlineQueue.count() }
            } catch (_: Throwable) {
                0
            }
            delay(5000)
        }
    }

    val subjects = subjectsHandle.dataOrNull ?: emptyList()
    val timetable = timetableHandle.dataOrNull ?: emptyList()
    val roster = rosterHandle.dataOrNull ?: emptyList()
    val holidays = holidaysHandle.dataOrNull ?: emptyList()
    val daySessions = sessionsHandle.dataOrNull ?: emptyList()
    val dayRecords = recordsHandle.dataOrNull ?: emptyList()
    val overview = overviewHandle.dataOrNull
    val enrollments: List<EnrollmentRow>? = enrollmentsHandle.dataOrNull

    val subjectById = remember(subjects) { subjects.associateBy { it.id } }

    val slotsForDay = remember(timetable, date) {
        val dow = isoDayOfWeek(date)
        timetable.filter { it.dayOfWeek == dow }.sortedBy { it.periodNo }
    }

    val activeSlot: TimetableSlot? = if (customMode) {
        null
    } else {
        slotsForDay.firstOrNull { it.id == chosenSlotId } ?: slotsForDay.firstOrNull()
    }
    val usingCustom = activeSlot == null

    val suggestedPeriod = remember(daySessions) {
        var next = 1
        while (daySessions.any { it.periodNo == next } && next < 12) next += 1
        next.toString()
    }

    val hasValidCustomSubject = custom.subjectId.isNotEmpty() && subjectById.containsKey(custom.subjectId)
    val customEffective = custom.copy(
        subjectId = if (hasValidCustomSubject) custom.subjectId else (subjects.firstOrNull()?.id ?: ""),
        periodNo = if (hasValidCustomSubject) custom.periodNo else suggestedPeriod,
    )
    val customSubject: Subject? = subjectById[customEffective.subjectId]

    val rosterForDate: List<Profile> = remember(roster, enrollments, date) {
        if (enrollments == null) {
            roster
        } else {
            val enrolledIds = enrollments
                .filter { it.startedOn <= date && (it.endedOn == null || it.endedOn >= date) }
                .map { it.profileId }
                .toSet()
            roster.filter { it.id in enrolledIds }
        }
    }

    val holiday = remember(holidays, date, sectionId) {
        holidays.firstOrNull { it.date == date && (it.sectionId == null || it.sectionId == sectionId) }
    }

    val sessionInput: SessionInput? = if (activeSlot != null) {
        SessionInput(
            subjectId = activeSlot.subjectId,
            slotId = activeSlot.id,
            date = date,
            periodNo = activeSlot.periodNo,
            startTime = toTimeInput(activeSlot.startTime).ifEmpty { null },
            endTime = toTimeInput(activeSlot.endTime).ifEmpty { null },
            room = activeSlot.room,
            isSubstitute = false,
        )
    } else {
        val period = customEffective.periodNo.toIntOrNull()
        if (customSubject == null || period == null || period < 1 || period > 12) {
            null
        } else {
            SessionInput(
                subjectId = customSubject.id,
                slotId = null,
                date = date,
                periodNo = period,
                startTime = customEffective.startTime.ifBlank { null },
                endTime = customEffective.endTime.ifBlank { null },
                room = customEffective.room.trim().take(40).ifBlank { null },
                isSubstitute = customEffective.isSubstitute,
            )
        }
    }

    val customError: String? = if (!usingCustom) {
        null
    } else {
        when {
            customSubject == null -> "Choose the subject that was taught."
            customEffective.periodNo.toIntOrNull()?.let { it in 1..12 } != true ->
                "Period must be a whole number from 1 to 12."
            else -> validateTimeRange(customEffective.startTime, customEffective.endTime)
        }
    }

    val existingSession: ClassSession? = if (sessionInput == null) null else daySessions.firstOrNull { it.periodNo == sessionInput.periodNo }
    val existingHeld = existingSession?.status == "held"

    val recordByStudent: Map<String, String> = remember(dayRecords, existingSession) {
        if (existingSession == null) emptyMap()
        else dayRecords.filter { it.sessionId == existingSession.id }.associate { it.studentId to it.status }
    }
    val recordSig = remember(recordByStudent) {
        recordByStudent.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }
    }

    val loadKey = listOf(
        date,
        if (activeSlot != null) "slot:${activeSlot.id}" else "custom:${customEffective.subjectId}:${customEffective.periodNo}:${customEffective.startTime}:${customEffective.endTime}:${customEffective.room}:${customEffective.isSubstitute}",
        existingSession?.id ?: "new",
        existingSession?.status ?: "none",
        rosterForDate.joinToString(",") { it.id },
        recordSig,
    ).joinToString("|")

    LaunchedEffect(loadKey) {
        if (sessionInput == null || rosterForDate.isEmpty()) return@LaunchedEffect
        val next = mutableMapOf<String, String>()
        for (student in rosterForDate) {
            next[student.id] = if (existingHeld) (recordByStudent[student.id] ?: "present") else "present"
        }
        marks = next
        queuedBaseline = null
        reasonNote = ""
        formError = null
    }

    val baselineFor: (String) -> String = { studentId ->
        val queued = queuedBaseline
        when {
            queued != null -> queued[studentId] ?: "present"
            existingHeld -> recordByStudent[studentId] ?: "present"
            else -> "present"
        }
    }

    val counts = remember(marks, rosterForDate) {
        var present = 0
        var absent = 0
        var excused = 0
        for (student in rosterForDate) {
            when (marks[student.id] ?: "present") {
                "present" -> present += 1
                "absent" -> absent += 1
                else -> excused += 1
            }
        }
        Triple(present, absent, excused)
    }
    val presentCount = counts.first
    val absentCount = counts.second
    val excusedCount = counts.third

    val dirty = rosterForDate.any { (marks[it.id] ?: "present") != baselineFor(it.id) }
    val hasAnyRecord = recordByStudent.isNotEmpty()
    val missingRecordsOnHeld = existingHeld && !hasAnyRecord
    val canSave = sessionInput != null &&
        customError == null &&
        rosterForDate.isNotEmpty() &&
        (dirty || !existingHeld || !hasAnyRecord)

    val overviewByStudent = remember(overview) {
        (overview?.students ?: emptyList()).associateBy { it.studentId }
    }
    val thresholds = Thresholds(
        danger = (overview?.threshold ?: state.settings.attendanceThreshold).toDouble(),
        warning = (overview?.warningThreshold ?: state.settings.warningThreshold).toDouble(),
    )

    val visibleRoster = remember(rosterForDate, search) {
        val q = search.trim().lowercase(Locale.US)
        if (q.isEmpty()) rosterForDate
        else rosterForDate.filter { it.fullName.lowercase(Locale.US).contains(q) || it.regNo.lowercase(Locale.US).contains(q) }
    }

    fun subjectLabel(subjectId: String?): String {
        if (subjectId == null) return "Class"
        val subject = subjectById[subjectId]
        return if (subject != null) "${subject.name} · ${subject.code}" else "Archived subject"
    }

    fun openStateDialog(status: String) {
        stateReason = ""
        stateError = null
        stateDialog = when (status) {
            "cancelled" -> StateDialogInfo(
                status = status,
                title = "Cancel this class?",
                description = "A cancelled class is not counted as held, so it never lowers anyone’s attendance. Students see it as cancelled in their history.",
                confirmLabel = "Cancel class",
            )
            "holiday" -> StateDialogInfo(
                status = status,
                title = "Mark this class as a holiday?",
                description = "Use this when the class was called off for a holiday. It is not counted as held.",
                confirmLabel = "Mark holiday",
            )
            else -> StateDialogInfo(
                status = status,
                title = "Reopen this class?",
                description = "The class will count as held again. You can then mark attendance as usual.",
                confirmLabel = "Reopen class",
            )
        }
    }

    fun submitStateChange() {
        val input = sessionInput ?: return
        val dialog = stateDialog ?: return
        if (stateReason.trim().length < 3) {
            stateError = "Give a short reason (at least 3 characters)."
            return
        }
        if (stateBusy) return
        stateBusy = true
        stateError = null
        scope.launch {
            try {
                vm.api.setSessionState(sectionId, input, dialog.status, stateReason.trim())
                vm.toast(
                    when (dialog.status) {
                        "cancelled" -> "Class cancelled. It no longer counts toward attendance."
                        "holiday" -> "Class marked as a holiday."
                        else -> "Class reopened. You can mark attendance now."
                    },
                )
                stateDialog = null
                queuedBaseline = null
                vm.bumpDataVersion()
            } catch (e: Throwable) {
                stateError = if (!isCurrentlyOnline(context)) {
                    "You appear to be offline. Connect to the internet and try again."
                } else {
                    errorMessage(e, "Could not update this class.")
                }
            } finally {
                stateBusy = false
            }
        }
    }

    fun setAllVisible(status: String) {
        marks = marks + visibleRoster.associate { it.id to status }
    }

    fun handleSave() {
        val input = sessionInput ?: return
        if (saving || !canSave) return
        if (customError != null) {
            formError = customError
            return
        }
        formError = null
        val records = rosterForDate.map { AttendanceRowInput(studentId = it.id, status = marks[it.id] ?: "present") }
        val reason = if (existingHeld && dirty) reasonNote.trim().ifEmpty { null } else null
        saving = true
        scope.launch {
            suspend fun queueForLater() {
                try {
                    withContext(Dispatchers.IO) {
                        vm.container.offlineQueue.enqueue(
                            sectionId = sectionId,
                            session = input,
                            records = records,
                            reason = reason,
                            markedBy = profile.id,
                        )
                    }
                    queuedBaseline = records.associate { it.studentId to it.status }
                    BackgroundScheduler.scheduleOfflineSync(context)
                    vm.toast("Saved on this device. It will sync automatically when you are back online.")
                } catch (queueError: Throwable) {
                    formError = errorMessage(queueError, "Could not save the attendance on this device.")
                }
            }

            try {
                if (!isCurrentlyOnline(context)) {
                    queueForLater()
                } else {
                    try {
                        val result = vm.api.saveAttendanceBatch(sectionId, input, records, reason)
                        vm.toast(
                            if (result.changedRecords > 0 || !existingHeld) {
                                "Attendance saved for ${formatDate(date, "short")}, period ${input.periodNo}."
                            } else {
                                "No changes to save."
                            },
                        )
                        queuedBaseline = null
                        reasonNote = ""
                        vm.bumpDataVersion()
                    } catch (error: Throwable) {
                        if (isNetworkError(error)) queueForLater()
                        else formError = errorMessage(error, "Could not save attendance.")
                    }
                }
            } finally {
                saving = false
            }
        }
    }

    // UI --------------------------------------------------------------------
    ScreenColumn {
        PageHeading(
            eyebrow = "Representative",
            title = "Mark attendance",
            subtitle = "Pick the class, adjust anyone who was absent, then save. Only held classes count.",
        )

        if (pendingCount > 0) {
            Notice(
                "$pendingCount attendance ${if (pendingCount == 1) "batch is" else "batches are"} saved on this device and waiting to sync. Keep the app open — they will be sent automatically when you are back online.",
                tone = "warning",
            )
            Spacer(Modifier.height(14.dp))
        }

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

        if (holiday != null) {
            Spacer(Modifier.height(14.dp))
            Notice(
                "${holiday.title} is marked as a holiday on ${formatDate(date, "medium")}. You can still mark a class if one was actually held.",
                tone = "warning",
            )
        }

        Spacer(Modifier.height(18.dp))

        val loadError = subjectsHandle.state is Async.Failure || rosterHandle.state is Async.Failure
        val loading = subjectsHandle.state is Async.Loading ||
            timetableHandle.state is Async.Loading ||
            rosterHandle.state is Async.Loading ||
            sessionsHandle.state is Async.Loading ||
            recordsHandle.state is Async.Loading

        if (loadError) {
            ErrorState(
                message = "Your section could not be loaded.",
                onRetry = {
                    subjectsHandle.reload()
                    rosterHandle.reload()
                    timetableHandle.reload()
                    sessionsHandle.reload()
                    recordsHandle.reload()
                },
            )
        } else if (loading) {
            LoadingCards(2)
        } else {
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
                        onClick = {
                            customMode = false
                            chosenSlotId = slot.id
                        },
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
                    onClick = {
                        customMode = true
                        chosenSlotId = ""
                    },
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

            Spacer(Modifier.height(18.dp))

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
                                    onClick = { openStateDialog("held") },
                                    variant = ButtonVariant.SECONDARY,
                                    size = ButtonSize.SM,
                                    icon = Icons.Outlined.Refresh,
                                )
                            }
                        }
                    } else {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            if (queuedBaseline != null) {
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
                                onValueChange = { search = it },
                                placeholder = "Search name or register number",
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AppButton(
                                    text = "All present",
                                    onClick = { setAllVisible("present") },
                                    variant = ButtonVariant.SECONDARY,
                                    size = ButtonSize.SM,
                                    enabled = visibleRoster.isNotEmpty() && !saving,
                                )
                                AppButton(
                                    text = "All absent",
                                    onClick = { setAllVisible("absent") },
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
                                        onChange = { next -> marks = marks + (student.id to next) },
                                        enabled = !saving,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!closed) {
                    Spacer(Modifier.height(14.dp))
                    if (existingHeld && dirty && queuedBaseline == null) {
                        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                            Field(
                                label = "Reason for changing saved attendance (optional)",
                                hint = "Goes into the audit log so everyone can see why a saved mark changed.",
                            ) {
                                AppInput(
                                    value = reasonNote,
                                    onValueChange = { if (it.length <= 200) reasonNote = it },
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
                                onClick = { openStateDialog("cancelled") },
                                variant = ButtonVariant.GHOST,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Block,
                                enabled = !saving,
                            )
                            AppButton(
                                text = "Holiday",
                                onClick = { openStateDialog("holiday") },
                                variant = ButtonVariant.GHOST,
                                size = ButtonSize.SM,
                                enabled = !saving,
                            )
                            Spacer(Modifier.weight(1f))
                            AppButton(
                                text = if (existingHeld && !missingRecordsOnHeld) "Save changes" else "Save attendance",
                                onClick = { handleSave() },
                                icon = Icons.Outlined.Save,
                                loading = saving,
                                enabled = canSave,
                            )
                        }
                    }
                }
            }
        }
    }

    // Cancel / holiday / reopen dialog
    val dialog = stateDialog
    if (dialog != null) {
        AlertDialogStyled(
            title = dialog.title,
            onDismiss = { if (!stateBusy) stateDialog = null },
            description = dialog.description,
            content = {
                if (stateError != null) {
                    Notice(stateError ?: "", tone = "danger")
                    Spacer(Modifier.height(12.dp))
                }
                Field(
                    label = "Reason",
                    hint = "Required. Saved in the audit log.",
                ) {
                    AppInput(
                        value = stateReason,
                        onValueChange = { if (it.length <= 300) stateReason = it },
                        placeholder = when (dialog.status) {
                            "held" -> "e.g. Class was held after all"
                            "holiday" -> "e.g. Public holiday declared by the college"
                            else -> "e.g. Faculty on duty leave"
                        },
                        singleLine = false,
                        minLines = 3,
                        maxLines = 4,
                    )
                }
            },
            footer = {
                AppButton(
                    text = "Never mind",
                    onClick = { stateDialog = null },
                    variant = ButtonVariant.GHOST,
                    enabled = !stateBusy,
                )
                Spacer(Modifier.width(8.dp))
                AppButton(
                    text = dialog.confirmLabel,
                    onClick = { submitStateChange() },
                    variant = if (dialog.status == "cancelled" || dialog.status == "holiday") ButtonVariant.DANGER else ButtonVariant.PRIMARY,
                    loading = stateBusy,
                )
            },
        )
    }
}
