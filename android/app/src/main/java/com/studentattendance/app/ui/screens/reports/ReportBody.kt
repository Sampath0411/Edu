package com.studentattendance.app.ui.screens.reports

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
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.SectionReport
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.LegendDot
import com.studentattendance.app.ui.components.ProgressBar
import com.studentattendance.app.ui.components.RiskPill
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.ui.theme.riskColorFor
import com.studentattendance.app.ui.theme.riskSoftFor
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.riskState
import kotlin.math.roundToInt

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
            label,
            fontFamily = BodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = c.muted,
        )
        Text(
            value,
            fontFamily = DisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 34.sp,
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
internal fun ReportBody(
    report: SectionReport,
    from: String,
    to: String,
    search: String,
    onSearchChange: (String) -> Unit,
    excusedCountsPresent: Boolean,
) {
    val c = AppTheme.colors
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
                        .clip(RoundedCornerShape(12.dp))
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
                            if (excusedCountsPresent) "count as present." else "do not count as present.",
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
                                            fontSize = 16.sp,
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
                                            fontSize = 22.sp,
                                            lineHeight = 28.sp,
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
                    onValueChange = { onSearchChange(it) },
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
                                        "Student",
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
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
                                                fontFamily = MonoFont,
                                                fontWeight = FontWeight.Medium,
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

