package com.studentattendance.app.ui.screens.admin

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import com.studentattendance.app.data.Holiday
import com.studentattendance.app.data.HolidayImportRow
import com.studentattendance.app.data.HolidayImportResult
import com.studentattendance.app.data.Section
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.CalendarSessionItem
import com.studentattendance.app.ui.components.ConfirmDialog
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.IsoDatePickerDialog
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.MonthCalendar
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.SessionMarkSummary
import com.studentattendance.app.ui.components.monthBounds
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.isValidIsoDate
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val MAX_HOLIDAY_CSV_BYTES = 512 * 1024
private const val MAX_HOLIDAY_CSV_ROWS = 1000

internal data class ParsedHolidayRow(
    val row: Int,
    val date: String,
    val title: String,
    val sectionId: String?,
    val sectionLabel: String,
)

internal sealed interface HolidayCsvParse {
    data class Ok(val rows: List<ParsedHolidayRow>) : HolidayCsvParse
    data class Error(val message: String) : HolidayCsvParse
}

private fun splitCsvLine(line: String): List<String> {
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val ch = line[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < line.length && line[i + 1] == '"') {
                    current.append('"')
                    i += 1
                } else {
                    inQuotes = false
                }
            } else {
                current.append(ch)
            }
        } else {
            when (ch) {
                '"' -> inQuotes = true
                ',' -> {
                    cells.add(current.toString())
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
        }
        i += 1
    }
    cells.add(current.toString())
    return cells
}

private fun splitCsvRecords(text: String): List<List<String>> {
    val normalized = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
    return normalized.split('\n').map { splitCsvLine(it) }
}

/**
 * Parses a holiday CSV with a header row containing at least `date` and
 * `title` columns, plus an optional `section` / `scope` / `section_id` /
 * `section_name` column. Matches the web importer's validation rules.
 */
internal fun parseHolidayCsv(text: String, sections: List<Section>): HolidayCsvParse {
    val records = splitCsvRecords(text).filter { line -> line.any { it.isNotBlank() } }
    if (records.isEmpty()) return HolidayCsvParse.Error("The CSV file is empty.")
    val header = records.first()
    val headers = header.map { it.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }
    val dateIdx = headers.indexOfFirst { it == "date" || it == "holidaydate" }
    val titleIdx = headers.indexOfFirst { it == "title" || it == "name" || it == "holiday" || it == "holidayname" }
    val sectionIdx = headers.indexOfFirst {
        it == "section" || it == "sectionname" || it == "scope" || it == "sectionid"
    }
    if (dateIdx < 0 || titleIdx < 0) {
        return HolidayCsvParse.Error(
            "CSV needs a header row with at least \"date\" and \"title\" columns (optional \"section\").",
        )
    }
    val dataRows = records.drop(1)
    if (dataRows.isEmpty()) return HolidayCsvParse.Error("The CSV has no data rows.")
    if (dataRows.size > MAX_HOLIDAY_CSV_ROWS) {
        return HolidayCsvParse.Error("You can import at most $MAX_HOLIDAY_CSV_ROWS holidays at once.")
    }
    val rows = mutableListOf<ParsedHolidayRow>()
    dataRows.forEachIndexed { index, cells ->
        val rowNumber = index + 2
        val rawDate = cells.getOrNull(dateIdx)?.trim() ?: ""
        val rawTitle = cells.getOrNull(titleIdx)?.trim() ?: ""
        val rawSection = if (sectionIdx >= 0) cells.getOrNull(sectionIdx)?.trim() ?: "" else ""
        if (rawDate.isEmpty() && rawTitle.isEmpty() && rawSection.isEmpty()) return@forEachIndexed
        val resolved = resolveHolidaySection(rawSection, sections)
        if (resolved == null) {
            return HolidayCsvParse.Error(
                "Row $rowNumber: section \"$rawSection\" was not found. Use a section name or leave blank for all sections.",
            )
        }
        rows.add(
            ParsedHolidayRow(
                row = rowNumber,
                date = rawDate,
                title = rawTitle,
                sectionId = resolved.first,
                sectionLabel = resolved.second,
            ),
        )
    }
    if (rows.isEmpty()) return HolidayCsvParse.Error("The CSV has no holiday rows.")
    return HolidayCsvParse.Ok(rows)
}

private fun resolveHolidaySection(raw: String, sections: List<Section>): Pair<String?, String>? {
    val text = raw.trim()
    if (text.isEmpty() || text.equals("all", ignoreCase = true) || text.equals("global", ignoreCase = true) ||
        text.equals("none", ignoreCase = true)
    ) {
        return null to "All sections"
    }
    sections.firstOrNull { it.id.equals(text, ignoreCase = true) }?.let { return it.id to it.name }
    sections.firstOrNull { it.name.trim().equals(text, ignoreCase = true) }?.let { return it.id to it.name }
    return null
}

private fun holidayFileName(context: Context, uri: Uri): String {
    try {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        val name = cursor.getString(index)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
    } catch (_: Throwable) {
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "holidays.csv"
}

@Composable
internal fun AdminCalendarTab(
    vm: AppViewModel,
    state: AppUiState,
    section: Section,
    sections: List<Section>,
) {
    val c = AppTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val today = todayIn(state.settings.timezone)
    var month by remember { mutableStateOf(today.take(7)) }
    val bounds = remember(month) { monthBounds(month) }

    val sessionsHandle = useAsync(
        "admin-calendar-sessions",
        section.id,
        bounds.first,
        bounds.second,
        state.dataVersion,
    ) { vm.api.fetchSectionSessions(section.id, bounds.first, bounds.second) }
    val recordsHandle = useAsync(
        "admin-calendar-records",
        section.id,
        bounds.first,
        bounds.second,
        state.dataVersion,
    ) { vm.api.fetchSectionRecords(section.id, bounds.first, bounds.second) }
    val holidaysHandle = useAsync("admin-calendar-holidays", state.dataVersion) {
        vm.api.fetchHolidays()
    }
    val timetableHandle = useAsync("admin-calendar-timetable", section.id, state.dataVersion) {
        vm.api.fetchTimetable(section.id)
    }
    val subjectsHandle = useAsync("admin-calendar-subjects", section.id, state.dataVersion) {
        vm.api.fetchSubjects(section.id, false)
    }

    val subjects = subjectsHandle.dataOrNull ?: emptyList()
    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }
    val allHolidays = holidaysHandle.dataOrNull ?: emptyList()
    val visibleHolidays = remember(allHolidays, section.id) {
        allHolidays.filter { it.sectionId == null || it.sectionId == section.id }
    }
    val sectionNameMap = remember(sections) { sections.associate { it.id to it.name } }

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

    // --- Single holiday add/edit ---------------------------------------------
    var editing by remember { mutableStateOf<Holiday?>(null) }
    var holidayDate by remember { mutableStateOf(today) }
    var holidayTitle by remember { mutableStateOf("") }
    var holidayScope by remember { mutableStateOf("section") }
    var holidayError by remember { mutableStateOf<String?>(null) }
    var holidayDatePickerOpen by remember { mutableStateOf(false) }
    var savingHoliday by remember { mutableStateOf(false) }

    fun resetHolidayForm() {
        editing = null
        holidayDate = today
        holidayTitle = ""
        holidayScope = "section"
        holidayError = null
    }

    fun startEdit(holiday: Holiday) {
        editing = holiday
        holidayDate = holiday.date
        holidayTitle = holiday.title
        holidayScope = if (holiday.sectionId != null) "section" else "global"
        holidayError = null
    }

    fun submitHoliday() {
        if (savingHoliday) return
        if (!isValidIsoDate(holidayDate)) {
            holidayError = "Choose a holiday date."
            return
        }
        val title = holidayTitle.trim()
        if (title.length !in 1..120) {
            holidayError = "Holiday title must be 1-120 characters."
            return
        }
        holidayError = null
        savingHoliday = true
        val currentEditing = editing
        scope.launch {
            try {
                val result = vm.api.adminUpsertHoliday(
                    holidayId = currentEditing?.id,
                    sectionId = if (holidayScope == "section") section.id else null,
                    date = holidayDate,
                    title = title,
                )
                vm.toast(
                    "${if (result.created) "Added" else "Updated"} holiday \"${result.title}\" on ${formatDate(result.date, "medium")}.",
                )
                resetHolidayForm()
                vm.bumpDataVersion()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                holidayError = errorMessage(e, "Could not save the holiday.")
            } finally {
                savingHoliday = false
            }
        }
    }

    // --- Delete selected holidays --------------------------------------------
    var selectedHolidayIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteConfirmOpen by remember { mutableStateOf(false) }
    var deletingHolidays by remember { mutableStateOf(false) }
    var showAllHolidays by remember { mutableStateOf(false) }
    val managedHolidays = if (showAllHolidays) allHolidays else visibleHolidays
    val activeHolidaySelection = remember(selectedHolidayIds, allHolidays) {
        val valid = allHolidays.map { it.id }.toSet()
        selectedHolidayIds.filter { it in valid }.toSet()
    }

    fun deleteSelectedHolidays() {
        if (deletingHolidays) return
        val ids = activeHolidaySelection.toList()
        if (ids.isEmpty()) return
        deletingHolidays = true
        scope.launch {
            try {
                val result = vm.api.adminDeleteHolidays(ids)
                deleteConfirmOpen = false
                selectedHolidayIds = emptySet()
                vm.toast("Deleted ${result.deleted} ${if (result.deleted == 1) "holiday" else "holidays"}.")
                vm.bumpDataVersion()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                deleteConfirmOpen = false
                vm.toast(errorMessage(e, "Could not delete the selected holidays."))
            } finally {
                deletingHolidays = false
            }
        }
    }

    // --- Bulk CSV import -----------------------------------------------------
    var importError by remember { mutableStateOf<String?>(null) }
    var importResult by remember { mutableStateOf<HolidayImportResult?>(null) }
    var pendingImportRows by remember { mutableStateOf<List<ParsedHolidayRow>>(emptyList()) }
    var csvName by remember { mutableStateOf("") }
    var readingCsv by remember { mutableStateOf(false) }
    var importingHolidays by remember { mutableStateOf(false) }

    fun handleCsvUri(uri: Uri?) {
        if (uri == null || readingCsv) return
        importError = null
        importResult = null
        pendingImportRows = emptyList()
        readingCsv = true
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) { holidayFileName(context, uri) }
                val text = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw Exception("That CSV file could not be read.")
                    stream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(32 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_HOLIDAY_CSV_BYTES) {
                                throw Exception("CSV file is too large. Keep it under 512 KB (max 1000 rows).")
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                }
                csvName = name
                when (val parsed = parseHolidayCsv(text, sections)) {
                    is HolidayCsvParse.Error -> {
                        pendingImportRows = emptyList()
                        importError = parsed.message
                    }
                    is HolidayCsvParse.Ok -> {
                        pendingImportRows = parsed.rows
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                pendingImportRows = emptyList()
                importError = errorMessage(e, "Could not read the CSV file.")
            } finally {
                readingCsv = false
            }
        }
    }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        handleCsvUri(uri)
    }

    fun submitImport() {
        if (importingHolidays || pendingImportRows.isEmpty()) return
        importingHolidays = true
        importError = null
        scope.launch {
            try {
                val result = vm.api.adminImportHolidays(
                    pendingImportRows.map {
                        HolidayImportRow(date = it.date, title = it.title, sectionId = it.sectionId)
                    },
                )
                importResult = result
                pendingImportRows = emptyList()
                vm.toast(
                    "Imported ${result.imported}, updated ${result.updated}" +
                        if (result.skipped > 0) ", skipped ${result.skipped}." else ".",
                )
                vm.bumpDataVersion()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                importError = errorMessage(e, "Could not import the holidays.")
            } finally {
                importingHolidays = false
            }
        }
    }

    val checkboxColors = CheckboxDefaults.colors(
        checkedColor = c.accent,
        uncheckedColor = c.lineStrong,
        checkmarkColor = c.accentInk,
    )

    ConfirmDialog(
        open = deleteConfirmOpen,
        title = "Delete ${activeHolidaySelection.size} selected ${if (activeHolidaySelection.size == 1) "holiday" else "holidays"}?",
        description = "Holiday dates are removed from the calendar for everyone in scope. Attendance already recorded is not affected.",
        confirmLabel = "Delete ${activeHolidaySelection.size} ${if (activeHolidaySelection.size == 1) "holiday" else "holidays"}",
        onConfirm = { deleteSelectedHolidays() },
        onDismiss = { if (!deletingHolidays) deleteConfirmOpen = false },
        tone = "danger",
        loading = deletingHolidays,
    )

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        MonthCalendar(
            month = month,
            onMonthChange = { month = it },
            today = today,
            sessions = sessions,
            timetable = timetableHandle.dataOrNull ?: emptyList(),
            subjects = subjects,
            holidays = visibleHolidays,
            sessionMarks = sessionMarks,
            loading = sessionsHandle.state is Async.Loading || recordsHandle.state is Async.Loading,
        )

        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            SectionTitle(
                title = if (editing != null) "Edit holiday" else "Add a holiday",
                subtitle = "Holidays apply to all sections, or only to the working section. Adding the same date and scope again updates the title.",
            )
            if (holidayError != null) {
                Notice(holidayError ?: "", tone = "danger")
                Spacer(Modifier.height(12.dp))
            }
            AdminDateField(
                label = "Date",
                iso = holidayDate,
                onClick = { if (!savingHoliday) holidayDatePickerOpen = true },
                placeholder = "Choose a date",
            )
            if (holidayDatePickerOpen) {
                IsoDatePickerDialog(
                    initialIso = holidayDate,
                    onDismiss = { holidayDatePickerOpen = false },
                    onSelect = {
                        holidayDatePickerOpen = false
                        holidayDate = it
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
            Field(
                label = "Title",
                hint = "For example: Independence Day, College closed.",
            ) {
                AppInput(
                    value = holidayTitle,
                    onValueChange = { if (it.length <= 120) holidayTitle = it },
                    placeholder = "Holiday name",
                    enabled = !savingHoliday,
                )
            }
            Spacer(Modifier.height(12.dp))
            Field(label = "Applies to") {
                AppSelect(
                    selected = holidayScope,
                    options = listOf(
                        SelectOption("section", "${section.name} only"),
                        SelectOption("global", "All sections"),
                    ),
                    onSelect = { holidayScope = it },
                    enabled = !savingHoliday,
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (editing != null) {
                    AppButton(
                        text = "Cancel edit",
                        onClick = { resetHolidayForm() },
                        variant = ButtonVariant.GHOST,
                        enabled = !savingHoliday,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                AppButton(
                    text = if (editing != null) "Save holiday" else "Add holiday",
                    onClick = { submitHoliday() },
                    icon = if (editing != null) Icons.Outlined.Check else Icons.Outlined.CalendarMonth,
                    loading = savingHoliday,
                )
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                SectionTitle(
                    title = "Manage holidays",
                    subtitle = "Showing ${if (showAllHolidays) "all sections" else "${section.name} and shared holidays"}. Select holidays to delete in bulk.",
                )
                AppButton(
                    text = if (showAllHolidays) "Show ${section.name} only" else "Show all sections",
                    onClick = { showAllHolidays = !showAllHolidays },
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SM,
                )
            }
            if (activeHolidaySelection.isNotEmpty()) {
                DividerLine()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${activeHolidaySelection.size} selected",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = c.ink2,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppButton(
                            text = "Clear",
                            onClick = { selectedHolidayIds = emptySet() },
                            variant = ButtonVariant.GHOST,
                            size = ButtonSize.SM,
                            enabled = !deletingHolidays,
                        )
                        AppButton(
                            text = "Delete selected",
                            onClick = { deleteConfirmOpen = true },
                            variant = ButtonVariant.DANGER,
                            size = ButtonSize.SM,
                            icon = Icons.Outlined.Delete,
                            enabled = !deletingHolidays,
                        )
                    }
                }
            }
            when {
                holidaysHandle.state is Async.Loading -> LoadingCards(1)
                managedHolidays.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.CalendarMonth,
                    title = "No holidays yet",
                    description = "Add a holiday above or import a CSV list.",
                )
                else -> {
                    val sorted = managedHolidays.sortedWith(
                        compareBy<Holiday> { it.date }.thenBy { it.title.lowercase(Locale.US) },
                    )
                    sorted.forEachIndexed { index, holiday ->
                        if (index > 0) DividerLine()
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = holiday.id in activeHolidaySelection,
                                onCheckedChange = {
                                    selectedHolidayIds = if (holiday.id in selectedHolidayIds) {
                                        selectedHolidayIds - holiday.id
                                    } else {
                                        selectedHolidayIds + holiday.id
                                    }
                                },
                                colors = checkboxColors,
                            )
                            Spacer(Modifier.width(4.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    holiday.title,
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    color = c.ink,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        formatDate(holiday.date, "medium"),
                                        fontFamily = MonoFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = c.muted,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Badge(
                                        text = if (holiday.sectionId != null) {
                                            sectionNameMap[holiday.sectionId] ?: "Section"
                                        } else {
                                            "All sections"
                                        },
                                        tone = if (holiday.sectionId != null) "accent" else "neutral",
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            AppButton(
                                text = "Edit",
                                onClick = { startEdit(holiday) },
                                variant = ButtonVariant.SECONDARY,
                                size = ButtonSize.SM,
                                icon = Icons.Outlined.Edit,
                            )
                        }
                    }
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                SectionTitle(
                    title = "Bulk import holidays",
                    subtitle = "Upload a CSV with columns date,title,section. Use YYYY-MM-DD dates. Leave section blank or write \"all\" for every section; a matching section name scopes it. Existing date + scope rows are updated.",
                )
                if (importError != null) {
                    Notice(importError ?: "", tone = "danger")
                    Spacer(Modifier.height(10.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppButton(
                        text = if (readingCsv) "Reading CSV…" else "Choose CSV file",
                        onClick = {
                            if (!readingCsv) {
                                try {
                                    csvPicker.launch(arrayOf("*/*"))
                                } catch (_: Throwable) {
                                }
                            }
                        },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Upload,
                        enabled = !readingCsv && !importingHolidays,
                    )
                    if (csvName.isNotEmpty()) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            csvName,
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            color = c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (pendingImportRows.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    DividerLine()
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Date · Title · Section",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                        pendingImportRows.take(100).forEach { row ->
                            Column {
                                Text(
                                    row.date.ifEmpty { "—" },
                                    fontFamily = MonoFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = c.ink,
                                )
                                Text(
                                    "${row.title.ifEmpty { "—" }} · ${row.sectionLabel}",
                                    fontFamily = BodyFont,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = c.ink2,
                                )
                            }
                        }
                        if (pendingImportRows.size > 100) {
                            Text(
                                "Showing first 100 of ${pendingImportRows.size} rows.",
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                color = c.muted,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${pendingImportRows.size} ${if (pendingImportRows.size == 1) "row" else "rows"} ready. Invalid rows are reported after import.",
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = c.muted,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AppButton(
                                    text = "Clear",
                                    onClick = {
                                        pendingImportRows = emptyList()
                                        csvName = ""
                                    },
                                    variant = ButtonVariant.GHOST,
                                    size = ButtonSize.SM,
                                    enabled = !importingHolidays,
                                )
                                AppButton(
                                    text = "Import ${pendingImportRows.size} ${if (pendingImportRows.size == 1) "holiday" else "holidays"}",
                                    onClick = { submitImport() },
                                    size = ButtonSize.SM,
                                    icon = Icons.Outlined.Upload,
                                    loading = importingHolidays,
                                )
                            }
                        }
                    }
                }
                val result = importResult
                if (result != null) {
                    Spacer(Modifier.height(12.dp))
                    Notice(
                        text = "Imported ${result.imported}, updated ${result.updated}, skipped ${result.skipped}.",
                        tone = if (result.imported + result.updated > 0) "accent" else "warning",
                    )
                    if (result.errors.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        result.errors.forEach { item ->
                            Text(
                                "Row ${item.row} (${item.date.ifEmpty { "no date" }} — ${item.title.ifEmpty { "no title" }}): ${item.error}",
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = c.danger,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
