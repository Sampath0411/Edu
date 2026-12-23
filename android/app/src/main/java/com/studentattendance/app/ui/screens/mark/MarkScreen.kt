package com.studentattendance.app.ui.screens.mark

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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val CustomFormSaver = listSaver<CustomFormState, String>(
    save = { listOf(it.subjectId, it.periodNo, it.startTime, it.endTime, it.room, it.isSubstitute.toString()) },
    restore = { parts ->
        if (parts.size < 6) CustomFormState()
        else CustomFormState(
            subjectId = parts[0],
            periodNo = parts[1],
            startTime = parts[2],
            endTime = parts[3],
            room = parts[4],
            isSubstitute = parts[5].toBoolean(),
        )
    },
)

private val MarksMapSaver = listSaver<Map<String, String>, String>(
    save = { marks -> marks.entries.flatMap { listOf(it.key, it.value) } },
    restore = { flat -> flat.chunked(2).mapNotNull { if (it.size < 2) null else it[0] to it[1] }.toMap() },
)

private val NullableMarksMapSaver = listSaver<Map<String, String>?, String>(
    save = { marks ->
        if (marks == null) listOf("null")
        else listOf("map") + marks.entries.flatMap { listOf(it.key, it.value) }
    },
    restore = { flat ->
        if (flat.firstOrNull() != "map") null
        else flat.drop(1).chunked(2).mapNotNull { if (it.size < 2) null else it[0] to it[1] }.toMap()
    },
)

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
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Notice(
                    "Your representative account is not attached to a section yet. Ask the admin to assign you to your section before marking attendance.",
                    tone = "warning",
                )
            }
        }
        return
    }

    val today = todayIn(state.settings.timezone)
    val dateState = rememberSaveable { mutableStateOf(today) }
    var date by dateState
    var customMode by rememberSaveable { mutableStateOf(false) }
    var chosenSlotId by rememberSaveable { mutableStateOf("") }
    val customState = rememberSaveable(stateSaver = CustomFormSaver) { mutableStateOf(CustomFormState()) }
    var custom by customState
    var marks by rememberSaveable(stateSaver = MarksMapSaver) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var queuedBaseline by rememberSaveable(stateSaver = NullableMarksMapSaver) { mutableStateOf<Map<String, String>?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var reasonNote by rememberSaveable { mutableStateOf("") }
    var initializedIdentity by rememberSaveable { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val datePickerOpenState = remember { mutableStateOf(false) }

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
        vm.api.fetchSectionRoster(sectionId, includeReps = true)
    }
    val holidaysHandle = useAsync("mark-holidays", state.dataVersion) {
        try {
            vm.api.fetchHolidays()
        } catch (e: CancellationException) {
            throw e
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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
    val enrollmentsHandle = useAsync("mark-enrollments", sectionId, state.dataVersion) {
        try {
            vm.api.fetchSectionEnrollments(sectionId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    val pendingCount by produceState(0, state.dataVersion, profile.id) {
        while (true) {
            value = try {
                withContext(Dispatchers.IO) { vm.container.offlineQueue.count(profile.id) }
            } catch (e: CancellationException) {
                throw e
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

    val existingSession: ClassSession? = if (sessionInput == null) {
        null
    } else {
        // Match the same class: same subject + period, and same timetable slot
        // when both the chosen slot and the stored session carry one.
        daySessions.firstOrNull { session ->
            session.subjectId == sessionInput.subjectId &&
                session.periodNo == sessionInput.periodNo &&
                (sessionInput.slotId == null || session.slotId == null || session.slotId == sessionInput.slotId)
        } ?: daySessions.firstOrNull { it.periodNo == sessionInput.periodNo && it.subjectId == sessionInput.subjectId }
    }
    val existingHeld = existingSession?.status == "held"

    val recordByStudent: Map<String, String> = remember(dayRecords, existingSession) {
        if (existingSession == null) emptyMap()
        else dayRecords.filter { it.sessionId == existingSession.id }.associate { it.studentId to it.status }
    }
    val recordSig = remember(recordByStudent) {
        recordByStudent.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }
    }

    val classKey = if (activeSlot != null) {
        "slot:${activeSlot.id}"
    } else {
        "custom:${customEffective.subjectId}:${customEffective.periodNo}:${customEffective.startTime}:${customEffective.endTime}:${customEffective.room}:${customEffective.isSubstitute}"
    }
    val rosterSig = rosterForDate.joinToString(",") { it.id }
    val identityKey = listOf(
        date,
        classKey,
        existingSession?.id ?: "new",
        existingSession?.status ?: "none",
        rosterSig,
    ).joinToString("|")
    val recordsReady = recordsHandle.state is Async.Success
    val sessionsReady = sessionsHandle.state is Async.Success

    val baselineFor: (String) -> String = { studentId ->
        val queued = queuedBaseline
        when {
            queued != null -> queued[studentId] ?: "present"
            existingHeld -> recordByStudent[studentId] ?: "present"
            else -> "present"
        }
    }
    val dirty = rosterForDate.any { (marks[it.id] ?: "present") != baselineFor(it.id) }

    LaunchedEffect(identityKey, recordSig, recordsReady, sessionsReady) {
        if (!recordsReady || !sessionsReady) return@LaunchedEffect
        if (sessionInput == null || rosterForDate.isEmpty()) return@LaunchedEffect
        val identityChanged = initializedIdentity != identityKey
        // Background refreshes (recordSig changes) must never wipe unsaved edits.
        if (!identityChanged && dirty) return@LaunchedEffect
        val next = mutableMapOf<String, String>()
        for (student in rosterForDate) {
            next[student.id] = if (existingHeld) (recordByStudent[student.id] ?: "present") else "present"
        }
        marks = next
        if (identityChanged) {
            queuedBaseline = null
            reasonNote = ""
            formError = null
            initializedIdentity = identityKey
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

    val hasAnyRecord = recordByStudent.isNotEmpty()
    val missingRecordsOnHeld = existingHeld && !hasAnyRecord
    val canSave = sessionInput != null &&
        recordsReady &&
        sessionsReady &&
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
            } catch (e: CancellationException) {
                throw e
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
                } catch (e: CancellationException) {
                    throw e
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
                    } catch (e: CancellationException) {
                        throw e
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
    val showDock = sessionInput != null && rosterForDate.isNotEmpty() &&
        existingSession?.status != "cancelled" && existingSession?.status != "holiday"
    Box(Modifier.fillMaxSize()) {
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


        MarkDateChooser(today = today, dateState = dateState, datePickerOpenState = datePickerOpenState)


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
        MarkClassChooser(
            date = date,
            slotsForDay = slotsForDay,
            activeSlot = activeSlot,
            daySessions = daySessions,
            subjectById = subjectById,
            onSelectSlot = { slot ->
                customMode = false
                chosenSlotId = slot.id
            },
            usingCustom = usingCustom,
            onSelectCustom = {
                customMode = true
                chosenSlotId = ""
            },
            customState = customState,
            customEffective = customEffective,
            customError = customError,
            subjects = subjects,
            suggestedPeriod = suggestedPeriod,
        )

        Spacer(Modifier.height(18.dp))
        MarkEditor(
            date = date,
            sessionInput = sessionInput,
            rosterForDate = rosterForDate,
            subjectLabel = { id -> subjectLabel(id) },
            existingSession = existingSession,
            existingHeld = existingHeld,
            missingRecordsOnHeld = missingRecordsOnHeld,
            marks = marks,
            onMarkChange = { id, next -> marks = marks + (id to next) },
            baselineFor = baselineFor,
            overviewByStudent = overviewByStudent,
            thresholds = thresholds,
            search = search,
            onSearchChange = { search = it },
            visibleRoster = visibleRoster,
            saving = saving,
            presentCount = presentCount,
            absentCount = absentCount,
            excusedCount = excusedCount,
            dirty = dirty,
            hasQueuedBatch = queuedBaseline != null,
            formError = formError,
            reasonNote = reasonNote,
            onReasonNoteChange = { if (it.length <= 200) reasonNote = it },
            canSave = canSave,
            onSetAllVisible = { status -> setAllVisible(status) },
            onOpenStateDialog = { status -> openStateDialog(status) },
            onSave = { handleSave() },
        )
        }
            if (showDock) Spacer(Modifier.height(104.dp))
        }

        if (showDock) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(16.dp),
                color = c.surface,
                border = BorderStroke(1.dp, if (dirty) c.warning else c.line),
                shadowElevation = 10.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                dirty -> "Unsaved changes"
                                existingHeld && !missingRecordsOnHeld -> "All changes saved"
                                else -> "$presentCount/${rosterForDate.size} present"
                            },
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = c.ink,
                        )
                        Text(
                            when {
                                dirty -> "$presentCount/${rosterForDate.size} present · Save to update percentages and alerts."
                                existingHeld && !missingRecordsOnHeld -> "Change a mark to enable saving."
                                else -> "Everyone is marked present. Save to record this class."
                            },
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = c.muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    AppButton(
                        text = if (existingHeld && !missingRecordsOnHeld) "Save changes" else "Save attendance",
                        onClick = { handleSave() },
                        icon = Icons.Outlined.Save,
                        loading = saving,
                        enabled = canSave,
                        size = ButtonSize.SM,
                    )
                }
            }
        }
    }

    MarkStateDialog(
        dialog = stateDialog,
        stateError = stateError,
        stateReason = stateReason,
        onStateReasonChange = { if (it.length <= 300) stateReason = it },
        stateBusy = stateBusy,
        onDismiss = { if (!stateBusy) stateDialog = null },
        onSubmit = { submitStateChange() },
    )
}