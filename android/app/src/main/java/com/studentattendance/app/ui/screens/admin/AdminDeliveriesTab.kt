package com.studentattendance.app.ui.screens.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.NotificationDelivery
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
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.SelectOption
import com.studentattendance.app.ui.components.useAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatTimestamp
import com.studentattendance.app.util.todayIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val DELIVERY_PAGE_SIZE = 50

private fun deliveryStatusTone(status: String): String = when (status) {
    "sent" -> "safe"
    "failed" -> "danger"
    "skipped" -> "warning"
    else -> "neutral"
}

@Composable
internal fun AdminDeliveriesTab(
    vm: AppViewModel,
    state: AppUiState,
) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()
    val today = todayIn(state.settings.timezone)

    var status by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("") }
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var searchInput by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(0) }
    var refreshTick by remember { mutableStateOf(0) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var retrying by remember { mutableStateOf(false) }

    val handle = useAsync(
        "admin-deliveries",
        status,
        channel,
        from,
        to,
        search,
        page,
        refreshTick,
        state.dataVersion,
    ) {
        vm.api.adminListNotificationDeliveries(
            status = status.ifEmpty { null },
            channel = channel.ifEmpty { null },
            from = from.ifEmpty { null },
            to = to.ifEmpty { null },
            search = search.trim().ifEmpty { null },
            limit = DELIVERY_PAGE_SIZE,
            offset = page * DELIVERY_PAGE_SIZE,
        )
    }
    val result = handle.dataOrNull
    val rows = result?.rows ?: emptyList()
    val total = result?.total ?: 0
    val counts = result?.counts
    val pageCount = maxOf(1, (total + DELIVERY_PAGE_SIZE - 1) / DELIVERY_PAGE_SIZE)

    val retryableVisible = remember(rows) { rows.filter { it.status == "failed" || it.status == "skipped" } }
    val activeSelection = remember(selectedIds, rows) {
        val retryable = rows.filter { it.status == "failed" || it.status == "skipped" }.map { it.id }.toSet()
        selectedIds.filter { it in retryable }.toSet()
    }
    val selectedRetryable = remember(activeSelection, rows) {
        rows.filter { it.id in activeSelection }
    }
    val allRetryableSelected = retryableVisible.isNotEmpty() && retryableVisible.all { it.id in activeSelection }

    fun retry(ids: List<Long>) {
        if (ids.isEmpty() || retrying) return
        retrying = true
        scope.launch {
            try {
                val res = vm.api.adminRetryNotificationDeliveries(ids)
                selectedIds = emptySet()
                vm.toast(
                    "Queued ${res.retried} ${if (res.retried == 1) "delivery" else "deliveries"} for retry" +
                        if (res.skipped > 0) ", skipped ${res.skipped}" else "" +
                        ". The dispatcher will pick them up shortly.",
                )
                refreshTick += 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not retry the selected deliveries."))
            } finally {
                retrying = false
            }
        }
    }

    val checkboxColors = CheckboxDefaults.colors(
        checkedColor = c.accent,
        uncheckedColor = c.lineStrong,
        checkmarkColor = c.accentInk,
    )

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            SectionTitle(
                title = "Notification delivery history",
                subtitle = "Push and email delivery attempts with failure reasons. Retrying resets failed or skipped rows to pending so the dispatcher picks them up again.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(
                    text = "Refresh",
                    onClick = { refreshTick += 1 },
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.Refresh,
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeliveryCountCard("Pending", counts?.pending ?: 0, Modifier.weight(1f))
                DeliveryCountCard("Sent", counts?.sent ?: 0, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeliveryCountCard("Failed", counts?.failed ?: 0, Modifier.weight(1f))
                DeliveryCountCard("Skipped", counts?.skipped ?: 0, Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            Field(label = "Status") {
                AppSelect(
                    selected = status,
                    options = listOf(
                        SelectOption("", "All statuses"),
                        SelectOption("pending", "Pending"),
                        SelectOption("sent", "Sent"),
                        SelectOption("failed", "Failed"),
                        SelectOption("skipped", "Skipped"),
                    ),
                    onSelect = {
                        status = it
                        page = 0
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Field(label = "Channel") {
                AppSelect(
                    selected = channel,
                    options = listOf(
                        SelectOption("", "All channels"),
                        SelectOption("push", "Push"),
                        SelectOption("email", "Email"),
                    ),
                    onSelect = {
                        channel = it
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
                    placeholder = "Student, reg no, title, error…",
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

        if (rows.isNotEmpty()) {
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = allRetryableSelected,
                        onCheckedChange = {
                            selectedIds = if (allRetryableSelected) {
                                selectedIds - retryableVisible.map { it.id }.toSet()
                            } else {
                                selectedIds + retryableVisible.map { it.id }.toSet()
                            }
                        },
                        enabled = retryableVisible.isNotEmpty(),
                        colors = checkboxColors,
                    )
                    Text(
                        "Select retryable on this page (${retryableVisible.size})",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = c.ink2,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (activeSelection.isNotEmpty()) {
                        Text(
                            "${activeSelection.size} selected",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    AppButton(
                        text = "Clear",
                        onClick = { selectedIds = emptySet() },
                        variant = ButtonVariant.GHOST,
                        size = ButtonSize.SM,
                        enabled = activeSelection.isNotEmpty() && !retrying,
                    )
                    Spacer(Modifier.width(4.dp))
                    AppButton(
                        text = "Retry selected (${selectedRetryable.size})",
                        onClick = { retry(selectedRetryable.map { it.id }) },
                        variant = ButtonVariant.PRIMARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.RotateLeft,
                        loading = retrying,
                        enabled = selectedRetryable.isNotEmpty(),
                    )
                }
            }
        }

        when {
            handle.state is Async.Loading && result == null -> LoadingCards(2)
            handle.state is Async.Failure && result == null -> ErrorState(
                message = "Notification deliveries could not be loaded.",
                onRetry = { refreshTick += 1 },
            )
            rows.isEmpty() -> AppCard(modifier = Modifier.fillMaxWidth()) {
                EmptyState(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "No deliveries match",
                    description = "Delivery records appear here as notifications are sent by push or email.",
                )
            }
            else -> AppCard(modifier = Modifier.fillMaxWidth()) {
                rows.forEachIndexed { index, row ->
                    if (index > 0) DividerLine()
                    DeliveryRow(
                        row = row,
                        timezone = state.settings.timezone,
                        selected = row.id in activeSelection,
                        retrying = retrying,
                        checkboxColors = checkboxColors,
                        onToggleSelected = {
                            selectedIds = if (row.id in selectedIds) selectedIds - row.id else selectedIds + row.id
                        },
                        onRetry = { retry(listOf(row.id)) },
                    )
                }
                DividerLine()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Showing ${page * DELIVERY_PAGE_SIZE + 1}–${minOf(total, (page + 1) * DELIVERY_PAGE_SIZE)} of $total",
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

@Composable
private fun DeliveryCountCard(label: String, value: Int, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Surface(
        color = c.surface2,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, c.line),
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                label,
                fontFamily = BodyFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = c.muted,
            )
            Text(
                value.toString(),
                fontFamily = DisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                color = c.ink,
            )
        }
    }
}

@Composable
private fun DeliveryRow(
    row: NotificationDelivery,
    timezone: String,
    selected: Boolean,
    retrying: Boolean,
    checkboxColors: androidx.compose.material3.CheckboxColors,
    onToggleSelected: () -> Unit,
    onRetry: () -> Unit,
) {
    val c = AppTheme.colors
    val retryable = row.status == "failed" || row.status == "skipped"
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            if (retryable) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelected() },
                    colors = checkboxColors,
                )
                Spacer(Modifier.width(2.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Badge(text = row.status, tone = deliveryStatusTone(row.status), dot = true)
                    Badge(text = row.channel, tone = "neutral")
                    Badge(text = row.notificationType, tone = "outline")
                    Text(
                        "${row.attempts} ${if (row.attempts == 1) "attempt" else "attempts"}",
                        fontFamily = MonoFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = c.muted,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    row.title,
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = c.ink,
                )
                if (row.body.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        row.body,
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = c.muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(5.dp))
                val person = buildString {
                    append(row.fullName)
                    if (row.regNo.isNotBlank()) append(" · ${row.regNo}")
                    if (!row.sectionName.isNullOrBlank()) append(" · ${row.sectionName}")
                    if (!row.contactEmail.isNullOrBlank()) append(" · ${row.contactEmail}")
                }
                Text(
                    person,
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = c.ink2,
                )
                val timing = buildString {
                    append("Last attempt ${formatTimestamp(row.attemptedAt, timezone)}")
                    if (!row.lockedUntil.isNullOrBlank()) {
                        append(" · locked until ${formatTimestamp(row.lockedUntil ?: "", timezone)}")
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    timing,
                    fontFamily = MonoFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = c.muted,
                )
                if (!row.error.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Notice(row.error ?: "", tone = "danger")
                }
            }
        }
        if (retryable) {
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                AppButton(
                    text = "Retry",
                    onClick = onRetry,
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SM,
                    enabled = !retrying,
                )
            }
        }
    }
}
