package com.studentattendance.app.ui.screens.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.AuditLogEntry
import com.studentattendance.app.data.Section
import com.studentattendance.app.export.exportAuditLogCsv
import com.studentattendance.app.export.shareFile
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
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatTimestamp
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val AUDIT_PAGE_SIZE = 50

private fun auditKindTone(kind: String): String = when (kind) {
    "attendance" -> "accent"
    "session" -> "warning"
    else -> "neutral"
}

private fun auditKindLabel(kind: String): String = when (kind) {
    "attendance" -> "Attendance"
    "session" -> "Session"
    else -> "Admin"
}

@Composable
internal fun AdminAuditTab(
    vm: AppViewModel,
    state: AppUiState,
    sections: List<Section>,
) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = todayIn(state.settings.timezone)

    var kind by remember { mutableStateOf("all") }
    var sectionId by remember { mutableStateOf("") }
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var searchInput by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(0) }
    var refreshTick by remember { mutableStateOf(0) }
    var exporting by remember { mutableStateOf(false) }

    val handle = useAsync(
        "admin-audit-log",
        kind,
        sectionId,
        from,
        to,
        search,
        refreshTick,
        page,
        state.dataVersion,
    ) {
        vm.api.adminListAuditLog(
            kind = kind,
            sectionId = sectionId.ifEmpty { null },
            from = from.ifEmpty { null },
            to = to.ifEmpty { null },
            search = search.trim().ifEmpty { null },
            limit = AUDIT_PAGE_SIZE,
            offset = page * AUDIT_PAGE_SIZE,
        )
    }
    val result = handle.dataOrNull
    val rows = result?.rows ?: emptyList()
    val total = result?.total ?: 0
    val pageCount = maxOf(1, (total + AUDIT_PAGE_SIZE - 1) / AUDIT_PAGE_SIZE)

    fun exportCsv() {
        if (exporting) return
        exporting = true
        scope.launch {
            try {
                val all = mutableListOf<AuditLogEntry>()
                var offset = 0
                val limit = 200
                while (all.size < 10_000) {
                    val chunk = vm.api.adminListAuditLog(
                        kind = kind,
                        sectionId = sectionId.ifEmpty { null },
                        from = from.ifEmpty { null },
                        to = to.ifEmpty { null },
                        search = search.trim().ifEmpty { null },
                        limit = limit,
                        offset = offset,
                    )
                    all.addAll(chunk.rows)
                    offset += chunk.rows.size
                    if (chunk.rows.size < limit || offset >= chunk.total) break
                }
                val file = withContext(Dispatchers.IO) {
                    exportAuditLogCsv(context, all, "audit-log-$today")
                }
                shareFile(context, file, "text/csv")
                vm.toast("Exported ${all.size} audit ${if (all.size == 1) "entry" else "entries"}.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not export the audit log."))
            } finally {
                exporting = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            SectionTitle(
                title = "Unified audit log",
                subtitle = "Attendance changes, session changes and admin actions in one timeline. Admin tools are online-only.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(
                    text = "Refresh",
                    onClick = { handle.reload() },
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.Refresh,
                    loading = handle.state is Async.Loading && result != null,
                )
                AppButton(
                    text = "Export CSV",
                    onClick = { exportCsv() },
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.Download,
                    loading = exporting,
                    enabled = total > 0,
                )
            }
            Spacer(Modifier.height(14.dp))
            Field(label = "Kind") {
                AppSelect(
                    selected = kind,
                    options = listOf(
                        SelectOption("all", "All"),
                        SelectOption("attendance", "Attendance"),
                        SelectOption("session", "Session"),
                        SelectOption("admin", "Admin"),
                    ),
                    onSelect = {
                        kind = it
                        page = 0
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Field(label = "Section") {
                AppSelect(
                    selected = sectionId,
                    options = listOf(SelectOption("", "All sections")) +
                        sections.map { SelectOption(it.id, it.name) },
                    onSelect = {
                        sectionId = it
                        page = 0
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminFilterDateField(
                    label = "From",
                    iso = from,
                    today = today,
                    onChange = {
                        from = it
                        page = 0
                    },
                    modifier = Modifier.weight(1f),
                )
                AdminFilterDateField(
                    label = "To",
                    iso = to,
                    today = today,
                    onChange = {
                        to = it
                        page = 0
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Field(label = "Search") {
                AppInput(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    placeholder = "Student, actor, subject, reason…",
                )
            }
            Spacer(Modifier.height(10.dp))
            AppButton(
                text = "Apply",
                onClick = {
                    page = 0
                    search = searchInput
                    refreshTick += 1
                },
                size = ButtonSize.SM,
                fullWidth = true,
            )
        }

        when {
            handle.state is Async.Loading && result == null -> LoadingCards(2)
            handle.state is Async.Failure && result == null -> ErrorState(
                message = "The audit log could not be loaded.",
                onRetry = { handle.reload() },
            )
            rows.isEmpty() -> AppCard(modifier = Modifier.fillMaxWidth()) {
                EmptyState(
                    icon = Icons.Outlined.Shield,
                    title = "No audit entries match",
                    description = "Try a wider date range or clear the filters.",
                )
            }
            else -> AppCard(modifier = Modifier.fillMaxWidth()) {
                rows.forEachIndexed { index, row ->
                    if (index > 0) DividerLine()
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                formatTimestamp(row.occurredAt, state.settings.timezone),
                                fontFamily = MonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = c.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Badge(text = auditKindLabel(row.kind), tone = auditKindTone(row.kind))
                        }
                        Spacer(Modifier.height(6.dp))
                        val actorName = row.actorName ?: "System"
                        Text(
                            actorName + if (!row.actorRegNo.isNullOrBlank()) " · ${row.actorRegNo}" else "",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = c.ink,
                        )
                        if (!row.sectionName.isNullOrBlank()) {
                            Text(
                                row.sectionName ?: "",
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = c.muted,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        if (row.kind == "admin") {
                            Text(
                                "Admin action",
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                color = c.muted,
                            )
                        } else {
                            if (!row.studentName.isNullOrBlank()) {
                                Text(
                                    row.studentName.orEmpty() +
                                        if (!row.studentRegNo.isNullOrBlank()) " · ${row.studentRegNo}" else "",
                                    fontFamily = BodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = c.ink,
                                )
                            }
                            val subjectLine = buildString {
                                append(row.subjectName ?: "Class")
                                if (!row.subjectCode.isNullOrBlank()) append(" · ${row.subjectCode}")
                                if (!row.sessionDate.isNullOrBlank()) {
                                    append(" · ${row.sessionDate}")
                                    if ((row.periodNo ?: 0) > 0) append(" P${row.periodNo}")
                                }
                            }
                            Text(
                                subjectLine,
                                fontFamily = BodyFont,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = c.ink2,
                            )
                            if (row.oldStatus != row.newStatus) {
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Badge(text = row.oldStatus ?: "none", tone = "neutral")
                                    Spacer(Modifier.width(5.dp))
                                    Text("→", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                                    Spacer(Modifier.width(5.dp))
                                    Badge(text = row.newStatus ?: "none", tone = "accent")
                                }
                            }
                        }
                        val summary = if (row.kind == "admin") {
                            listOfNotNull(row.newStatus, row.reason).joinToString(" ")
                        } else {
                            row.reason.orEmpty()
                        }
                        if (summary.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                summary,
                                fontFamily = BodyFont,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = c.muted,
                            )
                        }
                    }
                }
                DividerLine()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Showing ${page * AUDIT_PAGE_SIZE + 1}–${minOf(total, (page + 1) * AUDIT_PAGE_SIZE)} of $total",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        color = c.muted,
                        modifier = Modifier.weight(1f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppButton(
                            text = "Previous",
                            onClick = { page = maxOf(0, page - 1) },
                            variant = ButtonVariant.SECONDARY,
                            size = ButtonSize.SM,
                            enabled = page > 0,
                        )
                        Text(
                            "  ${page + 1} / $pageCount  ",
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                        AppButton(
                            text = "Next",
                            onClick = { page += 1 },
                            variant = ButtonVariant.SECONDARY,
                            size = ButtonSize.SM,
                            enabled = page + 1 < pageCount,
                        )
                    }
                }
            }
        }
    }
}
