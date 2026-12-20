package com.studentattendance.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.SectionReport
import com.studentattendance.app.export.ReportExportMeta
import com.studentattendance.app.export.exportReportExcel
import com.studentattendance.app.export.exportReportPdf
import com.studentattendance.app.export.shareFile
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.ActionChip
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.IsoDatePickerDialog
import com.studentattendance.app.ui.components.LegendDot
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.ProgressBar
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.riskColorFor
import com.studentattendance.app.ui.theme.riskSoftFor
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.addDays
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.isValidIsoDate
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private fun isoOf(year: Int, monthIndex: Int, day: Int): String =
    String.format(java.util.Locale.US, "%04d-%02d-%02d", year, monthIndex + 1, day)

private fun presetRange(preset: String, today: String): Pair<String, String> {
    val date = LocalDate.parse(today)
    val year = date.year
    val monthIndex = date.monthValue - 1
    return when (preset) {
        "7d" -> addDays(today, -6) to today
        "30d" -> addDays(today, -29) to today
        "month" -> isoOf(year, monthIndex, 1) to today
        "last-month" -> {
            val prev = LocalDate.of(year, date.monthValue, 1).minusMonths(1)
            isoOf(prev.year, prev.monthValue - 1, 1) to isoOf(prev.year, prev.monthValue - 1, prev.lengthOfMonth())
        }
        else -> addDays(today, -29) to today
    }
}

private fun rangeDays(from: String, to: String): Long =
    ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to))

@Composable
private fun DateField(label: String, iso: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Field(label = label, modifier = modifier) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            color = c.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, c.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (isValidIsoDate(iso)) formatDate(iso, "medium") else iso.ifEmpty { "Choose a date" },
                    fontFamily = BodyFont,
                    fontSize = 15.sp,
                    color = c.ink,
                )
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = c.muted)
            }
        }
    }
}

@Composable
private fun SummaryCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    hint: String? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val c = AppTheme.colors
    AppCard(modifier = modifier, contentPadding = 16.dp) {
        Text(
            label.uppercase(),
            fontFamily = BodyFont,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.1.sp,
            color = c.muted,
        )
        Text(
            value,
            fontFamily = DisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
            lineHeight = 36.sp,
            color = valueColor ?: c.ink,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (content != null) {
            Spacer(Modifier.height(8.dp))
            content()
        }
        if (hint != null) {
            Text(hint, fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 17.sp, color = c.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun PercentCell(attended: Int, total: Int, thresholds: Thresholds) {
    val c = AppTheme.colors
    if (total <= 0) {
        Text("—", fontFamily = BodyFont, fontSize = 14.sp, color = c.muted)
        return
    }
    val percent = attendancePercentRounded(attended, total)
    val state = riskState(attended, total, thresholds)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(riskSoftFor(state))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                formatPercent(percent),
                fontFamily = BodyFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = riskColorFor(state),
            )
        }
        Text(
            "$attended/$total",
            fontFamily = BodyFont,
            fontSize = 11.sp,
            color = c.muted,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
fun ReportsScreen(vm: AppViewModel, state: AppUiState, go: (String) -> Unit) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = state.profile ?: return
    val isAdmin = profile.role == "admin"
    val today = todayIn(state.settings.timezone)

    val sectionsHandle = useAsync("report-sections", isAdmin, state.dataVersion) {
        if (isAdmin) vm.api.fetchSections() else emptyList()
    }
    val sections = sectionsHandle.dataOrNull ?: emptyList()

    var adminSectionId by remember { mutableStateOf("") }
    val sectionId: String? = if (isAdmin) {
        adminSectionId.ifBlank { sections.firstOrNull()?.id ?: "" }.ifBlank { null }
    } else {
        profile.sectionId
    }

    val sectionHandle = useAsync("report-section-name", sectionId, state.dataVersion) {
        if (sectionId == null) null else vm.api.fetchSection(sectionId)
    }
    val sectionName = sectionHandle.dataOrNull?.name
        ?: sections.firstOrNull { it.id == sectionId }?.name
        ?: "Section"

    val initial = remember(today) { presetRange("30d", today) }
    var preset by remember { mutableStateOf("30d") }
    var from by remember { mutableStateOf(initial.first) }
    var to by remember { mutableStateOf(initial.second) }
    var search by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf<String?>(null) }
    var pickerTarget by remember { mutableStateOf<String?>(null) }

    val rangeError: String? = when {
        !isValidIsoDate(from) || !isValidIsoDate(to) -> "Choose a valid start and end date."
        from > to -> "The start date must be on or before the end date."
        rangeDays(from, to) > 366 -> "Reports can cover at most one year at a time."
        to > addDays(today, 1) -> "The end date cannot be in the future."
        else -> null
    }

    val reportHandle = useAsync("report", sectionId, from, to, state.dataVersion) {
        if (sectionId == null || rangeError != null) null else vm.api.getSectionReport(sectionId, from, to)
    }
    val report: SectionReport? = reportHandle.dataOrNull

    fun choosePreset(next: String) {
        preset = next
        val range = presetRange(next, today)
        from = range.first
        to = range.second
    }

    fun export(kind: String) {
        val data = report ?: return
        if (exporting != null) return
        exporting = kind
        scope.launch {
            try {
                val meta = ReportExportMeta(
                    sectionName = sectionName,
                    from = data.from,
                    to = data.to,
                    threshold = data.threshold,
                    warningThreshold = data.warningThreshold,
                    generatedBy = profile.fullName,
                )
                val file = withContext(Dispatchers.IO) {
                    if (kind == "excel") exportReportExcel(context, data, meta) else exportReportPdf(context, data, meta)
                }
                shareFile(
                    context,
                    file,
                    if (kind == "excel") "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" else "application/pdf",
                )
                vm.toast(if (kind == "excel") "Excel report is ready to share." else "PDF report is ready to share.")
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not create the export. Please try again."))
            } finally {
                exporting = null
            }
        }
        return
    }

    if (pickerTarget != null) {
        val target = pickerTarget
        IsoDatePickerDialog(
            initialIso = if (target == "from") from else to,
            onDismiss = { pickerTarget = null },
            onSelect = { iso ->
                if (target == "from") from = iso else to = iso
                preset = "custom"
            },
        )
    }

    val sectionsLoaded = sectionsHandle.state is Async.Success
    if (isAdmin && sectionsLoaded && sections.isEmpty()) {
        ScreenColumn {
            PageHeading(eyebrow = "Reports", title = "Attendance reports")
            AppCard(modifier = Modifier.fillMaxWidth()) {
                EmptyState(
                    icon = Icons.Outlined.CalendarMonth,
                    title = "No sections to report on yet",
                    description = "Create a section and import students from the Admin page, then come back here to generate reports.",
                    action = {
                        AppButton(text = "Go to Admin", onClick = { go("admin") }, size = ButtonSize.SM)
                    },
                )
            }
        }
        return
    }

    if (!isAdmin && profile.sectionId == null) {
        ScreenColumn {
            PageHeading(eyebrow = "Reports", title = "Attendance reports")
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                Notice(
                    "Your account is not attached to a section yet. Ask the admin to assign you before viewing reports.",
                    tone = "warning",
                )
            }
        }
        return
    }

    ScreenColumn {
        PageHeading(
            eyebrow = "Reports",
            title = "Attendance reports",
            subtitle = "Per-student and per-subject percentages for any date range, ready to share with faculty.",
            action = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton(
                        text = "Excel",
                        onClick = { export("excel") },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.GridOn,
                        loading = exporting == "excel",
                        enabled = report != null && exporting == null && rangeError == null,
                    )
                    AppButton(
                        text = "PDF",
                        onClick = { export("pdf") },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Description,
                        loading = exporting == "pdf",
                        enabled = report != null && exporting == null && rangeError == null,
                    )
                }
            },
        )

        // Filters
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            if (isAdmin) {
                Field(label = "Section") {
                    AppSelect(
                        selected = sectionId ?: "",
                        options = sections.map { SelectOption(it.id, "${it.name} · Year ${it.year} · ${it.department}") },
                        onSelect = { adminSectionId = it },
                        placeholder = if (sectionsHandle.state is Async.Loading) "Loading sections…" else "Select…",
                    )
                }
                Spacer(Modifier.height(14.dp))
            }

            Text(
                "DATE RANGE",
                fontFamily = BodyFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.1.sp,
                color = c.muted,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionChip(text = "Last 7 days", active = preset == "7d", onClick = { choosePreset("7d") })
                ActionChip(text = "Last 30 days", active = preset == "30d", onClick = { choosePreset("30d") })
                ActionChip(text = "This month", active = preset == "month", onClick = { choosePreset("month") })
                ActionChip(text = "Last month", active = preset == "last-month", onClick = { choosePreset("last-month") })
                if (preset == "custom") {
                    Badge("Custom range", tone = "accent")
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DateField(
                    label = "From",
                    iso = from,
                    onClick = { pickerTarget = "from" },
                    modifier = Modifier.weight(1f),
                )
                DateField(
                    label = "To",
                    iso = to,
                    onClick = { pickerTarget = "to" },
                    modifier = Modifier.weight(1f),
                )
            }
            if (rangeError != null) {
                Spacer(Modifier.height(10.dp))
                Text(rangeError, fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = c.danger)
            }
        }

        Spacer(Modifier.height(20.dp))

        when {
            rangeError != null -> Unit
            reportHandle.state is Async.Loading -> LoadingCards(3)
            reportHandle.state is Async.Failure -> ErrorState(
                message = "The report could not be generated.",
                onRetry = reportHandle.reload,
            )
            report == null -> Unit
            else -> {
                val thresholds = Thresholds(
                    danger = report.threshold.toDouble(),
                    warning = report.warningThreshold.toDouble(),
                )
                val students = report.students
                val subjects = report.subjects
                var attendedSum = 0
                var totalSum = 0
                var atRisk = 0
                var onWatch = 0
                students.forEach { student ->
                    attendedSum += student.attended
                    totalSum += student.total
                    when (riskState(student.attended, student.total, thresholds)) {
                        RiskState.DANGER -> atRisk += 1
                        RiskState.WARNING -> onWatch += 1
                        else -> Unit
                    }
                }
                val heldClasses = subjects.sumOf { it.heldClasses }
                val percent = attendancePercentRounded(attendedSum, totalSum)
                val overallState = riskState(attendedSum, totalSum, thresholds)
                val rangeLabel = "${formatDate(from, "medium")} – ${formatDate(to, "medium")}"

                // Summary
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SummaryCard(
                            label = "Section average",
                            value = formatPercent(percent),
                            valueColor = riskColorFor(overallState),
                            modifier = Modifier.weight(1f),
                            content = { RiskPill(state = overallState, percent = percent) },
                        )
                        SummaryCard(
                            label = "Classes held",
                            value = heldClasses.toString(),
                            hint = "across ${subjects.size} ${if (subjects.size == 1) "subject" else "subjects"}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SummaryCard(
                            label = "Students",
                            value = students.size.toString(),
                            hint = "$attendedSum of $totalSum marks counted",
                            modifier = Modifier.weight(1f),
                        )
                        SummaryCard(
                            label = "Below ${report.warningThreshold}%",
                            value = (atRisk + onWatch).toString(),
                            valueColor = if (atRisk + onWatch > 0) c.danger else c.safe,
                            hint = "$atRisk at risk (<${report.threshold}%) · $onWatch on warning",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Legend / notes
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.bgTint.copy(alpha = 0.55f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = c.muted, modifier = Modifier.width(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(rangeLabel, fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(c.safe, "Safe ≥${report.warningThreshold}%")
                        LegendDot(c.warning, "Warning")
                        LegendDot(c.danger, "At risk <${report.threshold}%")
                    }
                    Text(
                        "Warning ${report.threshold}% to just below ${report.warningThreshold}%. Only held classes in this range are counted; OD and medical " +
                            if (state.settings.excusedCountsPresent) "count as present." else "do not count as present.",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = c.muted,
                    )
                }

                Spacer(Modifier.height(24.dp))

                // Subject averages
                SectionTitle(
                    title = "Subjects",
                    subtitle = "How the whole section is doing in each subject.",
                )
                if (subjects.isEmpty()) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyState(
                            icon = Icons.Outlined.Book,
                            title = "No subjects yet",
                            description = "Add subjects to this section to see per-subject averages.",
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        subjects.forEach { subject ->
                            val average = subject.averagePercentage
                            val state = riskState((average * 10).roundToInt(), 1000, thresholds)
                            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Badge(subject.code, tone = "outline")
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            subject.name,
                                            fontFamily = DisplayFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 17.sp,
                                            lineHeight = 22.sp,
                                            color = c.ink,
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    if (subject.totalMarks > 0) {
                                        Text(
                                            formatPercent(average),
                                            fontFamily = DisplayFont,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 23.sp,
                                            color = riskColorFor(state),
                                        )
                                    } else {
                                        Text("No data", fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = c.muted)
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                ProgressBar(state = state, percent = average)
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    buildAnnotatedString {
                                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.ink)) {
                                            append(subject.heldClasses.toString())
                                        }
                                        append(" held · ")
                                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.ink)) {
                                            append(subject.attendedMarks.toString())
                                        }
                                        append(" of ${subject.totalMarks} marks attended")
                                    },
                                    fontFamily = BodyFont,
                                    fontSize = 14.sp,
                                    color = c.muted,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                // Matrix
                SectionTitle(
                    title = "Student matrix",
                    subtitle = "Each cell shows attended/held and the percentage. Scroll sideways to see every subject.",
                )
                AppInput(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = "Search students",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))

                val cellByKey = report.matrix.associateBy { "${it.studentId}:${it.subjectId}" }
                val query = search.trim().lowercase()
                val visibleStudents = if (query.isEmpty()) students else students.filter {
                    it.fullName.lowercase().contains(query) || it.regNo.lowercase().contains(query)
                }

                AppCard(modifier = Modifier.fillMaxWidth()) {
                    when {
                        students.isEmpty() -> EmptyState(
                            icon = Icons.Outlined.People,
                            title = "No students in this section",
                            description = "Import students from the Admin page to see their attendance here.",
                        )
                        subjects.isEmpty() -> EmptyState(
                            icon = Icons.Outlined.Book,
                            title = "No subjects yet",
                            description = "Add subjects to this section to build the report.",
                        )
                        visibleStudents.isEmpty() -> EmptyState(
                            icon = Icons.Outlined.Search,
                            title = "No students match",
                            description = "Nobody matches “${search.trim()}”.",
                        )
                        else -> {
                            val studentColWidth = 168.dp
                            val subjectColWidth = 84.dp
                            val overallColWidth = 92.dp
                            val scroll = rememberScrollState()
                            Column(modifier = Modifier.fillMaxWidth().horizontalScroll(scroll)) {
                                // Header
                                Row(
                                    modifier = Modifier
                                        .background(c.bgTint)
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    Text(
                                        "STUDENT",
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        letterSpacing = 0.8.sp,
                                        color = c.muted,
                                        modifier = Modifier.width(studentColWidth).padding(horizontal = 12.dp),
                                    )
                                    subjects.forEach { subject ->
                                        Column(
                                            modifier = Modifier.width(subjectColWidth).padding(horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                subject.code,
                                                fontFamily = BodyFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = c.ink,
                                                maxLines = 1,
                                            )
                                            Text(
                                                "${subject.heldClasses} held",
                                                fontFamily = BodyFont,
                                                fontSize = 11.sp,
                                                color = c.muted,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.width(overallColWidth).padding(horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text("Overall", fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = c.ink)
                                        Text("all subjects", fontFamily = BodyFont, fontSize = 11.sp, color = c.muted)
                                    }
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))

                                visibleStudents.forEachIndexed { index, student ->
                                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                                    Row(
                                        modifier = Modifier.padding(vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(
                                            modifier = Modifier.width(studentColWidth).padding(horizontal = 12.dp),
                                        ) {
                                            Text(
                                                student.fullName,
                                                fontFamily = BodyFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = c.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                student.regNo,
                                                fontFamily = BodyFont,
                                                fontSize = 11.sp,
                                                color = c.muted,
                                                maxLines = 1,
                                            )
                                        }
                                        subjects.forEach { subject ->
                                            val cell = cellByKey["${student.studentId}:${subject.subjectId}"]
                                            Box(
                                                modifier = Modifier.width(subjectColWidth).padding(horizontal = 3.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                PercentCell(cell?.attended ?: 0, cell?.total ?: 0, thresholds)
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .width(overallColWidth)
                                                .padding(horizontal = 3.dp)
                                                .border(1.dp, c.line, RoundedCornerShape(10.dp))
                                                .padding(vertical = 6.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            PercentCell(student.attended, student.total, thresholds)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (students.isNotEmpty() && subjects.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Outlined.Warning,
                            contentDescription = null,
                            tint = c.warning,
                            modifier = Modifier.padding(top = 2.dp).width(14.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Percentages use exact counts, not rounded values. A student at ${report.threshold}% is in the warning band until they reach ${report.warningThreshold}%. Export to Excel or PDF to share this report.",
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = c.muted,
                        )
                    }
                }
            }
        }
    }
}
