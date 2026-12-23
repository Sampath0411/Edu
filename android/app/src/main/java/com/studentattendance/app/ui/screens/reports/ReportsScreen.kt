package com.studentattendance.app.ui.screens.reports

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridOn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.IsoDatePickerDialog
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.util.addDays
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.isValidIsoDate
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit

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
                    fontSize = 16.sp,
                    color = c.ink,
                )
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = c.muted)
            }
        }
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
        to > today -> "The end date cannot be in the future."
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
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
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
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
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
                "Date range",
                fontFamily = BodyFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                lineHeight = 16.sp,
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
                Text(rangeError, fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, color = c.danger)
            }
        }

        Spacer(Modifier.height(24.dp))

        when {
            rangeError != null -> Unit
            reportHandle.state is Async.Loading -> LoadingCards(3)
            reportHandle.state is Async.Failure -> ErrorState(
                message = "The report could not be generated.",
                onRetry = reportHandle.reload,
            )
            report == null -> Unit
            else -> ReportBody(
                report = report,
                from = from,
                to = to,
                search = search,
                onSearchChange = { search = it },
                excusedCountsPresent = state.settings.excusedCountsPresent,
            )
        }
    }
}
