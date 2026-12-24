package com.studentattendance.app.ui.screens.section

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.useCachedAsync

@Composable
fun SectionScreen(vm: AppViewModel, state: AppUiState) {
    val profile = state.profile ?: return
    val sectionId = profile.sectionId

    if (sectionId == null) {
        ScreenColumn {
            PageHeading(eyebrow = "Representative", title = "My section")
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Notice(
                    "Your representative account is not attached to a section yet. Ask the admin to assign you before viewing your section.",
                    tone = "warning",
                )
            }
        }
        return
    }

    val sectionHandle = useCachedAsync(vm, "section:$sectionId", sectionId, state.dataVersion) {
        vm.api.fetchSection(sectionId)
    }
    val section = sectionHandle.dataOrNull
    var tab by remember { mutableStateOf("overview") }

    ScreenColumn {
        PageHeading(
            eyebrow = "Representative",
            title = section?.name ?: "My section",
            subtitle = if (section != null) {
                "Year ${section.year} · ${section.department}. Students, timetable and notices for your section."
            } else {
                "Students, timetable and notices for your section."
            },
        )

        SegmentedControl(
            value = tab,
            onChange = { tab = it },
            options = listOf(
                SegmentOption("overview", "Overview", Icons.Outlined.Person),
                SegmentOption("calendar", "Calendar", Icons.Outlined.CalendarToday),
                SegmentOption("timetable", "Timetable", Icons.Outlined.CalendarMonth),
                SegmentOption("notices", "Notices", Icons.Outlined.Campaign),
            ),
        )
        Spacer(Modifier.height(24.dp))

        when (tab) {
            "calendar" -> SectionCalendarTab(vm, state, sectionId)
            "timetable" -> SectionTimetableTab(vm, state, sectionId)
            "notices" -> SectionNoticesTab(vm, state, sectionId, profile)
            else -> SectionOverviewTab(vm, state, sectionId)
        }
    }
}
