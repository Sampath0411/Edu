package com.studentattendance.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Warning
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.NotificationItem
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.ScreenColumn
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.EmptyState
import com.studentattendance.app.ui.components.ErrorState
import com.studentattendance.app.ui.components.LoadingCards
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.PageHeading
import com.studentattendance.app.ui.components.SegmentOption
import com.studentattendance.app.ui.components.SegmentedControl
import com.studentattendance.app.ui.components.useCachedAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.timeAgo
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private data class TypeMeta(val icon: ImageVector, val tone: String, val label: String)

private fun metaFor(type: String): TypeMeta = when (type) {
    "attendance_warning" -> TypeMeta(Icons.Outlined.Warning, "warning", "Attendance warning")
    "attendance_danger" -> TypeMeta(Icons.Outlined.Shield, "danger", "Attendance alert")
    "daily_reminder" -> TypeMeta(Icons.Outlined.Schedule, "accent", "Daily reminder")
    "dispute_approved" -> TypeMeta(Icons.Outlined.CheckCircle, "safe", "Dispute approved")
    "dispute_rejected" -> TypeMeta(Icons.Outlined.Close, "danger", "Dispute reviewed")
    "new_device" -> TypeMeta(Icons.Outlined.Smartphone, "accent", "New device")
    else -> TypeMeta(Icons.Outlined.Info, "neutral", "Notice")
}

@Composable
private fun toneColors(tone: String): Pair<Color, Color> {
    val c = AppTheme.colors
    return when (tone) {
        "warning" -> c.warningSoft to c.warning
        "danger" -> c.dangerSoft to c.danger
        "safe" -> c.safeSoft to c.safe
        "accent" -> c.accentSoft to c.accent
        else -> c.neutralSoft to c.neutral
    }
}

@Composable
fun NotificationsScreen(vm: AppViewModel, state: AppUiState, go: (String) -> Unit) {
    val c = AppTheme.colors
    val role = state.profile?.role
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("all") }
    var markingAll by remember { mutableStateOf(false) }
    var markedFeedback by remember { mutableStateOf(false) }
    var markError by remember { mutableStateOf<String?>(null) }

    val handle = useCachedAsync(vm, "notifications", state.profile?.id, state.dataVersion) { vm.api.fetchNotifications() }
    val notifications = handle.dataOrNull ?: emptyList()
    val unreadCount = notifications.count { it.readAt == null }
    val visible = if (filter == "unread") notifications.filter { it.readAt == null } else notifications

    val contextLine = if (role == "student") {
        "Warnings and alerts arrive here the moment your attendance drops into a new band."
    } else {
        "Attendance alerts, dispute updates and new-device notices appear here."
    }

    ScreenColumn {
        PageHeading(
            eyebrow = "Inbox",
            title = "Alerts",
            subtitle = contextLine,
            action = if (unreadCount > 0) {
                {
                    AppButton(
                        text = "Mark all read",
                        onClick = {
                            markingAll = true
                            markError = null
                            scope.launch {
                                try {
                                    vm.api.markNotificationsRead(null)
                                    markedFeedback = true
                                    vm.updateUnreadCount(0)
                                    handle.reload()
                                    vm.bumpDataVersion()
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    markError = errorMessage(e, "Could not update your alerts.")
                                } finally {
                                    markingAll = false
                                }
                            }
                        },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.CheckCircle,
                        loading = markingAll,
                    )
                }
            } else null,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SegmentedControl(
                value = filter,
                onChange = { filter = it },
                options = listOf(
                    SegmentOption("all", "All" + if (notifications.isNotEmpty()) " (${notifications.size})" else ""),
                    SegmentOption("unread", "Unread" + if (unreadCount > 0) " ($unreadCount)" else ""),
                ),
            )
            if (markedFeedback) {
                Text("Marked as read.", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
            }
        }

        Spacer(Modifier.height(16.dp))
        if (markError != null) {
            Notice(markError ?: "", tone = "danger")
            Spacer(Modifier.height(12.dp))
        }

        when (handle.state) {
            Async.Loading -> LoadingCards(3)
            is Async.Failure -> ErrorState(message = "Your alerts could not be loaded.", onRetry = handle.reload)
            is Async.Success -> {
                if (visible.isEmpty()) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        if (filter == "unread" && notifications.isNotEmpty()) {
                            EmptyState(
                                icon = Icons.Outlined.CheckCircle,
                                title = "You're all caught up",
                                description = "No unread alerts. Switch to All to look back at earlier ones.",
                                action = {
                                    AppButton(text = "Show all alerts", onClick = { filter = "all" }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SM)
                                },
                            )
                        } else {
                            EmptyState(
                                icon = Icons.Outlined.NotificationsOff,
                                title = "No alerts yet",
                                description = if (role == "student") "You'll be notified here if your attendance falls into the warning or at-risk band." else "When something needs your attention, it will show up here.",
                            )
                        }
                    }
                } else {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        visible.forEachIndexed { index, notification ->
                            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                            NotificationRow(
                                notification = notification,
                                onOpen = {
                                    scope.launch {
                                        if (notification.readAt == null) {
                                            try {
                                                vm.api.markNotificationsRead(listOf(notification.id))
                                                markedFeedback = true
                                                vm.refreshUnreadCount()
                                                handle.reload()
                                            } catch (e: kotlinx.coroutines.CancellationException) {
                                                throw e
                                            } catch (e: Throwable) {
                                                markError = errorMessage(e, "Could not update your alerts.")
                                            }
                                        }
                                        val target = resolveNotificationTarget(notification.link, role)
                                        if (target != null && target != "notifications") go(target)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (unreadCount > 0) {
            Spacer(Modifier.height(16.dp))
            Notice(
                "You have $unreadCount unread ${if (unreadCount == 1) "alert" else "alerts"}. Turn on local notifications and email fallback in Settings so you hear about them even when the app is closed.",
                tone = "neutral",
            )
        }
    }
}

private fun resolveNotificationTarget(link: String?, role: String?): String? {
    if (link.isNullOrBlank()) return null
    val trimmed = link.trim()
    if (!trimmed.startsWith("/")) return null
    val mapped = when (trimmed) {
        "/calendar" -> "attendance"
        "/" -> com.studentattendance.app.ui.components.homeRouteFor(role)
        "/attendance" -> "attendance"
        "/timetable" -> "timetable"
        "/notifications" -> "notifications"
        "/settings" -> "settings"
        "/mark" -> "mark"
        "/section" -> "section"
        "/reports" -> "reports"
        "/admin" -> "admin"
        else -> return null
    }
    val allowed = com.studentattendance.app.ui.navFor(role).map { it.route }
    return if (mapped in allowed) mapped else null
}

@Composable
private fun NotificationRow(notification: NotificationItem, onOpen: () -> Unit) {
    val c = AppTheme.colors
    val meta = metaFor(notification.type)
    val (bg, fg) = toneColors(meta.tone)
    val unread = notification.readAt == null
    val link = resolveNotificationTarget(notification.link, null)
    val interactive = link != null || unread
    val deviceRef = if (notification.type == "new_device") {
        val data = notification.data
        if (data is JsonObject) data["device_ref"]?.jsonPrimitive?.contentOrNull else null
    } else null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (unread) c.accentSoft.copy(alpha = 0.25f) else Color.Transparent)
            .clickable(enabled = interactive) { onOpen() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(meta.icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    notification.title,
                    fontFamily = BodyFont,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = if (unread) c.ink else c.ink2,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (unread) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(8.dp).background(c.accent, CircleShape))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(notification.body, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.ink2)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(timeAgo(notification.createdAt), fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = c.muted)
                Text("·", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                Text(meta.label, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                if (deviceRef != null) {
                    Text("·", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                    Badge("Device $deviceRef", tone = "outline")
                }
            }
        }
        if (link != null) {
            Spacer(Modifier.width(8.dp))
            Text("Open →", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = c.accent, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
