package com.studentattendance.app.update

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studentattendance.app.BuildConfig
import com.studentattendance.app.ui.components.AlertDialogStyled
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import kotlinx.coroutines.launch

/**
 * Hosts the dismissible "Update available" banner and its detail dialog.
 * Called once from the signed-in shell (AppRoot.kt).
 */
@Composable
fun UpdateBannerHost() {
    val context = LocalContext.current
    val state by UpdateManager.state.collectAsStateWithLifecycle()
    val dismissed by UpdateManager.dismissedVersion.collectAsStateWithLifecycle()
    var dialogOpen by remember { mutableStateOf(false) }

    val info = state.infoOrNull
    val showBanner = info != null && when (val s = state) {
        is UpdateState.Available -> dismissed != info.versionCode
        is UpdateState.Downloading, is UpdateState.Verifying, is UpdateState.ReadyToInstall,
        is UpdateState.NeedsPermission, is UpdateState.Installing -> true
        is UpdateState.Error -> s.info != null
        else -> false
    }

    LaunchedEffect(state) {
        if (dialogOpen && (state is UpdateState.UpToDate || state is UpdateState.Idle || state is UpdateState.Checking)) {
            dialogOpen = false
        }
    }

    val bannerInfo = if (showBanner) info else null
    if (bannerInfo != null) {
        UpdateBanner(
            state = state,
            info = bannerInfo,
            onUpdate = {
                dialogOpen = true
                if (state is UpdateState.Available) UpdateManager.downloadUpdate(context)
            },
            onDismiss = { UpdateManager.dismissBanner(context, bannerInfo.versionCode) },
        )
    }

    if (dialogOpen && info != null) {
        UpdateDialog(state = state, info = info, onClose = { dialogOpen = false })
    }
}

@Composable
private fun UpdateBanner(
    state: UpdateState,
    info: UpdateInfo,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = AppTheme.colors
    val isError = state is UpdateState.Error
    val title = if (isError) "Update failed — v${info.versionName}" else "Update available — v${info.versionName}"
    val subtitle = when (state) {
        is UpdateState.Available -> "v${info.versionName}" + if (info.sizeBytes > 0L) " · ${UpdateFormat.formatBytes(info.sizeBytes)} · tap Update to install" else " · tap Update to install"
        is UpdateState.Downloading -> if (state.progress >= 0f) "Downloading… ${(state.progress * 100).toInt()}%" else "Downloading…"
        is UpdateState.Verifying -> "Verifying the download…"
        is UpdateState.ReadyToInstall -> "Downloaded and verified — ready to install"
        is UpdateState.NeedsPermission -> "Allow installs from this app to continue"
        is UpdateState.Installing -> "Opening the Android installer…"
        is UpdateState.Error -> state.message
        else -> ""
    }
    val actionLabel = when (state) {
        is UpdateState.Available -> "Update"
        is UpdateState.ReadyToInstall, is UpdateState.NeedsPermission -> "Install"
        is UpdateState.Error -> "Retry"
        else -> "View"
    }
    val canDismiss = state is UpdateState.Available || (state is UpdateState.Error && state.info != null)

    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.accentSoft)
                .border(1.dp, (if (isError) c.danger else c.accent).copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = if (isError) c.danger else c.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    fontFamily = BodyFont,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = if (isError) c.danger else c.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state is UpdateState.Downloading && state.progress >= 0f) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                        color = c.accent,
                        trackColor = c.surface,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            AppButton(
                text = actionLabel,
                onClick = onUpdate,
                variant = ButtonVariant.PRIMARY,
                size = ButtonSize.SM,
            )
            if (canDismiss) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Dismiss update banner",
                        tint = c.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateDialog(state: UpdateState, info: UpdateInfo, onClose: () -> Unit) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy = state is UpdateState.Downloading || state is UpdateState.Verifying || state is UpdateState.Installing

    AlertDialogStyled(
        title = if (state is UpdateState.Error) "Update failed" else "Update available",
        description = "Student Attendance v${info.versionName} (build ${info.versionCode})",
        onDismiss = { if (!busy) onClose() },
        content = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Badge("v${info.versionName}", tone = "accent")
                if (info.sizeBytes > 0L) Badge(UpdateFormat.formatBytes(info.sizeBytes), tone = "outline")
                Badge("Installed: v${BuildConfig.VERSION_NAME}", tone = "outline")
            }
            if (info.notes.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text("What's new", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = c.ink2)
                Spacer(Modifier.height(4.dp))
                Text(
                    info.notes,
                    fontFamily = BodyFont,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = c.ink2,
                )
            }
            Spacer(Modifier.height(14.dp))
            when (state) {
                is UpdateState.Downloading -> {
                    val known = state.progress >= 0f
                    if (known) {
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                            color = c.accent,
                            trackColor = c.surface2,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                            color = c.accent,
                            trackColor = c.surface2,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (known) "Downloading… ${(state.progress * 100).toInt()}%" else "Downloading…",
                        fontFamily = BodyFont,
                        fontSize = 13.sp,
                        color = c.muted,
                    )
                }
                is UpdateState.Verifying -> {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                        color = c.accent,
                        trackColor = c.surface2,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Verifying the download…", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                }
                is UpdateState.Installing -> {
                    Text(
                        "Opening the Android installer. Confirm the install to finish updating.",
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = c.ink2,
                    )
                }
                is UpdateState.ReadyToInstall -> {
                    Notice("The update is downloaded and verified. Tap Install to continue.", tone = "accent")
                }
                is UpdateState.NeedsPermission -> {
                    Notice(
                        "Android needs your permission to install updates from Student Attendance. " +
                            "Turn on \"Allow from this source\", then come back to the app to finish.",
                        tone = "warning",
                    )
                }
                is UpdateState.Error -> {
                    Notice(state.message, tone = "danger")
                }
                else -> Unit
            }
        },
        footer = {
            when (state) {
                is UpdateState.Available -> {
                    AppButton("Later", onClose, variant = ButtonVariant.GHOST)
                    Spacer(Modifier.width(8.dp))
                    AppButton("Download & install", { UpdateManager.downloadUpdate(context) })
                }
                is UpdateState.Downloading, is UpdateState.Verifying, is UpdateState.Installing -> {
                    AppButton("Hide", onClose, variant = ButtonVariant.GHOST)
                }
                is UpdateState.ReadyToInstall -> {
                    AppButton("Later", onClose, variant = ButtonVariant.GHOST)
                    Spacer(Modifier.width(8.dp))
                    AppButton("Install", { UpdateManager.installReady(context) })
                }
                is UpdateState.NeedsPermission -> {
                    AppButton("Later", onClose, variant = ButtonVariant.GHOST)
                    Spacer(Modifier.width(8.dp))
                    AppButton("Allow installs", { UpdateManager.installReady(context) })
                }
                is UpdateState.Error -> {
                    AppButton("Close", onClose, variant = ButtonVariant.GHOST)
                    Spacer(Modifier.width(8.dp))
                    if (state.info == null) {
                        AppButton("Check again", { scope.launch { UpdateManager.checkNow(context, force = true) } })
                    } else {
                        AppButton("Retry", { UpdateManager.downloadUpdate(context) })
                    }
                }
                else -> {
                    AppButton("Close", onClose, variant = ButtonVariant.GHOST)
                }
            }
        },
    )
}

/**
 * "App updates" card shown in Settings: current version, live state and the manual
 * "Check for updates" button.
 */
@Composable
fun UpdateSettingsCard() {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by UpdateManager.state.collectAsStateWithLifecycle()
    val checking = state is UpdateState.Checking
    val busy = state is UpdateState.Downloading || state is UpdateState.Verifying || state is UpdateState.Installing
    val actionLabel = when (val s = state) {
        is UpdateState.Available -> "Update now"
        is UpdateState.ReadyToInstall -> "Install"
        is UpdateState.NeedsPermission -> "Allow installs"
        is UpdateState.Error -> if (s.info != null) "Retry" else null
        else -> null
    }
    val statusText = when (val s = state) {
        is UpdateState.Idle -> "Tap below to check for the newest version."
        is UpdateState.Checking -> "Checking for updates…"
        is UpdateState.UpToDate -> "You're on the latest version."
        is UpdateState.Available ->
            "Update available — v${s.info.versionName}" + if (s.info.sizeBytes > 0L) " (${UpdateFormat.formatBytes(s.info.sizeBytes)})" else ""
        is UpdateState.Downloading ->
            if (s.progress >= 0f) "Downloading update… ${(s.progress * 100).toInt()}%" else "Downloading update…"
        is UpdateState.Verifying -> "Verifying the update…"
        is UpdateState.ReadyToInstall -> "Update ready — tap Install to continue."
        is UpdateState.NeedsPermission -> "Allow installs from this app to finish updating."
        is UpdateState.Installing -> "Opening the Android installer…"
        is UpdateState.Error -> if (s.manual) s.message else "Update failed — ${s.message}"
    }
    val statusColor = when (state) {
        is UpdateState.Error -> c.danger
        is UpdateState.Available, is UpdateState.ReadyToInstall, is UpdateState.NeedsPermission -> c.accent
        is UpdateState.UpToDate -> c.safe
        else -> c.muted
    }

    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surface2),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (state is UpdateState.Error) Icons.Outlined.ErrorOutline else Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = if (state is UpdateState.Error) c.danger else c.ink2,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Student Attendance v${BuildConfig.VERSION_NAME}",
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = c.ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Build ${BuildConfig.VERSION_CODE} · installed on this device",
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
                    color = c.muted,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    statusText,
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = statusColor,
                )
            }
        }
        val downloading = state as? UpdateState.Downloading
        if (downloading != null && downloading.progress >= 0f) {
            LinearProgressIndicator(
                progress = { downloading.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(6.dp).clip(RoundedCornerShape(999.dp)),
                color = c.accent,
                trackColor = c.surface2,
            )
            Spacer(Modifier.height(12.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppButton(
                text = if (checking) "Checking…" else "Check for updates",
                onClick = { scope.launch { UpdateManager.checkNow(context, force = true) } },
                variant = ButtonVariant.SECONDARY,
                size = ButtonSize.SM,
                loading = checking,
                enabled = !busy && !checking,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null) {
                AppButton(
                    text = actionLabel,
                    onClick = {
                        when (state) {
                            is UpdateState.Available, is UpdateState.Error -> UpdateManager.downloadUpdate(context)
                            is UpdateState.ReadyToInstall, is UpdateState.NeedsPermission -> UpdateManager.installReady(context)
                            else -> Unit
                        }
                    },
                    variant = ButtonVariant.PRIMARY,
                    size = ButtonSize.SM,
                )
            }
        }
    }
}
