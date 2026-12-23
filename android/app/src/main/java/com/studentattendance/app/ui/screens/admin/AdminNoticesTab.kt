package com.studentattendance.app.ui.screens.admin

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.AdminNotice
import com.studentattendance.app.data.Section
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppSelect
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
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
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.formatTimestamp
import kotlinx.coroutines.launch

@Composable
internal fun AdminNoticesTab(
    vm: AppViewModel,
    state: AppUiState,
    section: Section,
    sections: List<Section>,
) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()
    val noticesHandle = useAsync("admin-notices", state.dataVersion) {
        vm.api.fetchAdminNotices()
    }
    val notices = noticesHandle.dataOrNull ?: emptyList()
    val sectionNames = remember(sections) { sections.associate { it.id to it.name } }

    var target by remember(section.id) { mutableStateOf(section.id) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lastResult by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var sending by remember { mutableStateOf(false) }

    fun send() {
        if (sending) return
        error = null
        lastResult = null
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.length !in 3..120) {
            error = "Notice title must be 3-120 characters."
            return
        }
        if (cleanBody.length !in 3..1000) {
            error = "Notice message must be 3-1000 characters."
            return
        }
        sending = true
        scope.launch {
            try {
                val result = vm.api.adminSendNotice(cleanTitle, cleanBody, target.ifBlank { null })
                val targetLabel = result.sectionId?.let { sectionNames[it] ?: "the selected section" } ?: "all students"
                title = ""
                body = ""
                error = null
                lastResult = result.recipients to targetLabel
                vm.toast(
                    if (result.recipients > 0) {
                        "Notice sent to ${result.recipients} ${if (result.recipients == 1) "student" else "students"} in $targetLabel."
                    } else {
                        "Notice saved, but there are no students in $targetLabel yet."
                    },
                )
                vm.bumpDataVersion()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastResult = null
                error = errorMessage(e, "Could not send the notice.")
            } finally {
                sending = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column {
            SectionTitle(
                title = "Send a notice",
                subtitle = "Students get it in Alerts right away - and on their devices if push is on. Choose one section or every student.",
            )
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(40.dp).background(c.accentSoft, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Campaign, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("New admin notice", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, color = c.ink)
                        Text("Sent from the admin console to student accounts only.", fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted)
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    Notice(error ?: "", tone = "danger")
                }
                val result = lastResult
                if (result != null) {
                    Spacer(Modifier.height(12.dp))
                    Notice(
                        if (result.first > 0) "Notice delivered to ${result.first} ${if (result.first == 1) "student" else "students"} in ${result.second}. It is now in their Alerts."
                        else "Notice saved, but there are no students in ${result.second} to notify yet.",
                        tone = "accent",
                    )
                }
                Spacer(Modifier.height(14.dp))
                Field(
                    label = "Send to",
                    hint = "A section notice reaches students in that section; all students reaches everyone with a student account.",
                ) {
                    AppSelect(
                        selected = target,
                        options = listOf(SelectOption("", "All students (every section)")) +
                            sections.map { SelectOption(it.id, "${it.name} - Year ${it.year} - ${it.department}") },
                        onSelect = { target = it },
                        enabled = !sending,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(label = "Title") {
                    AppInput(
                        value = title,
                        onValueChange = { if (it.length <= 120) title = it },
                        placeholder = "College closed tomorrow",
                        enabled = !sending,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Field(
                    label = "Message",
                    hint = "${body.trim().length}/1000 characters. Include the date, period or room if it matters.",
                ) {
                    AppInput(
                        value = body,
                        onValueChange = { if (it.length <= 1000) body = it },
                        placeholder = "Classes are cancelled tomorrow because of the college holiday. Regular classes resume on Wednesday.",
                        enabled = !sending,
                        singleLine = false,
                        minLines = 4,
                        maxLines = 7,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Delivered as an in-app notification; representative accounts are not notified.",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        color = c.muted,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    AppButton(
                        text = "Send notice",
                        onClick = { send() },
                        icon = Icons.Outlined.Send,
                        loading = sending,
                        enabled = title.trim().length >= 3 && body.trim().length >= 3,
                    )
                }
            }
        }

        Column {
            SectionTitle(
                title = "Sent notices",
                subtitle = "Every notice sent from the admin console, newest first.",
            )
            when {
                noticesHandle.state is Async.Loading -> LoadingCards(1)
                noticesHandle.state is Async.Failure -> ErrorState(
                    message = "Notice history could not be loaded.",
                    onRetry = noticesHandle.reload,
                )
                notices.isEmpty() -> AppCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyState(
                        icon = Icons.Outlined.Campaign,
                        title = "No admin notices sent yet",
                        description = "Your first notice will appear here and in every targeted student's Alerts.",
                    )
                }
                else -> AppCard(modifier = Modifier.fillMaxWidth()) {
                    notices.forEachIndexed { index, notice ->
                        if (index > 0) DividerLine()
                        AdminNoticeRow(notice, sectionNames, state.settings.timezone)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminNoticeRow(notice: AdminNotice, sectionNames: Map<String, String>, timezone: String) {
    val c = AppTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    notice.title,
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = c.ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    formatTimestamp(notice.createdAt, timezone),
                    fontFamily = MonoFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = c.muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            Badge(
                notice.sectionId?.let { sectionNames[it] ?: "Section" } ?: "All students",
                tone = if (notice.sectionId != null) "accent" else "neutral",
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            notice.body,
            fontFamily = BodyFont,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = c.ink2,
        )
    }
}
