package com.studentattendance.app.ui.screens.section

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.CalendarSessionItem
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.MonthCalendar
import com.studentattendance.app.ui.components.SessionMarkSummary
import com.studentattendance.app.ui.components.monthBounds
import com.studentattendance.app.ui.components.useCachedAsync
import com.studentattendance.app.ui.components.useCachedAsyncOr
import com.studentattendance.app.util.todayIn

@Composable
internal fun SectionCalendarTab(vm: AppViewModel, state: AppUiState, sectionId: String) {
    val today = todayIn(state.settings.timezone)
    var month by remember { mutableStateOf(today.take(7)) }
    val bounds = remember(month) { monthBounds(month) }

    val sessionsHandle = useCachedAsync(
        vm,
        "sessions:$sectionId:${bounds.first}:${bounds.second}",
        sectionId,
        bounds.first,
        bounds.second,
        state.dataVersion,
    ) { vm.api.fetchSectionSessions(sectionId, bounds.first, bounds.second) }
    val recordsHandle = useCachedAsyncOr(
        vm,
        "records:$sectionId:${bounds.first}:${bounds.second}",
        emptyList(),
        sectionId,
        bounds.first,
        bounds.second,
        state.dataVersion,
    ) { vm.api.fetchSectionRecords(sectionId, bounds.first, bounds.second) }
    val holidaysHandle = useCachedAsyncOr(vm, "holidays", emptyList(), state.dataVersion) { vm.api.fetchHolidays() }
    val timetableHandle = useCachedAsyncOr(vm, "timetable:$sectionId", emptyList(), sectionId, state.dataVersion) {
        vm.api.fetchTimetable(sectionId)
    }
    val subjectsHandle = useCachedAsyncOr(vm, "subjects:$sectionId:false", emptyList(), sectionId, state.dataVersion) {
        vm.api.fetchSubjects(sectionId, false)
    }

    val subjects = subjectsHandle.dataOrNull ?: emptyList()
    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }

    val sessions = remember(sessionsHandle.dataOrNull, subjectMap) {
        (sessionsHandle.dataOrNull ?: emptyList()).map { session ->
            val subject = subjectMap[session.subjectId]
            CalendarSessionItem(
                id = session.id,
                date = session.date,
                periodNo = session.periodNo,
                startTime = session.startTime,
                endTime = session.endTime,
                room = session.room,
                status = session.status,
                isSubstitute = session.isSubstitute,
                subjectId = session.subjectId,
                sectionId = session.sectionId,
                subjectName = subject?.name ?: "Class",
                subjectCode = subject?.code,
            )
        }
    }

    val sessionMarks = remember(recordsHandle.dataOrNull) {
        val map = mutableMapOf<String, SessionMarkSummary>()
        for (record in recordsHandle.dataOrNull ?: emptyList()) {
            val current = map[record.sessionId] ?: SessionMarkSummary()
            val next = when (record.status) {
                "present" -> current.copy(present = current.present + 1, total = current.total + 1)
                "absent" -> current.copy(absent = current.absent + 1, total = current.total + 1)
                "od" -> current.copy(od = current.od + 1, total = current.total + 1)
                "medical" -> current.copy(medical = current.medical + 1, total = current.total + 1)
                else -> current.copy(total = current.total + 1)
            }
            map[record.sessionId] = next
        }
        map
    }

    if (sessionsHandle.state is Async.Failure) {
        ErrorState(message = "Your section calendar could not be loaded.", onRetry = sessionsHandle.reload)
        return
    }

    MonthCalendar(
        month = month,
        onMonthChange = { month = it },
        today = today,
        sessions = sessions,
        timetable = timetableHandle.dataOrNull ?: emptyList(),
        subjects = subjects,
        holidays = (holidaysHandle.dataOrNull ?: emptyList()).filter { it.sectionId == null || it.sectionId == sectionId },
        sessionMarks = sessionMarks,
        loading = sessionsHandle.state is Async.Loading,
    )
}
