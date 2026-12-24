package com.studentattendance.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.studentattendance.app.data.FlushResult
import com.studentattendance.app.notifications.BackgroundScheduler
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppIconButton
import com.studentattendance.app.ui.components.BootLoading
import com.studentattendance.app.ui.components.Logo
import com.studentattendance.app.ui.components.STARTUP_SPLASH_MIN_MS
import com.studentattendance.app.ui.components.StartupSplash
import com.studentattendance.app.ui.components.homeRouteFor
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.isCurrentlyOnline
import com.studentattendance.app.ui.components.rememberOnline
import com.studentattendance.app.ui.screens.ChangePasswordScreen
import com.studentattendance.app.ui.screens.LoginScreen
import com.studentattendance.app.ui.screens.NotificationsScreen
import com.studentattendance.app.ui.screens.SettingsScreen
import com.studentattendance.app.ui.screens.openNotificationSettings
import com.studentattendance.app.ui.screens.admin.AdminScreen
import com.studentattendance.app.ui.screens.mark.MarkScreen
import com.studentattendance.app.ui.screens.reports.ReportsScreen
import com.studentattendance.app.ui.screens.section.SectionScreen
import com.studentattendance.app.ui.screens.student.StudentAttendanceScreen
import com.studentattendance.app.ui.screens.student.StudentHomeScreen
import com.studentattendance.app.ui.screens.student.StudentTimetableScreen
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.ui.theme.appBackground
import com.studentattendance.app.update.UpdateBannerHost
import com.studentattendance.app.util.formatSessionRemaining
import com.studentattendance.app.util.formatTimestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

data class NavItem(val route: String, val label: String, val shortLabel: String, val icon: ImageVector)

fun navFor(role: String?): List<NavItem> {
    if (role == "student") {
        return listOf(
            NavItem("home", "Home", "Home", Icons.Rounded.Home),
            NavItem("attendance", "Attendance", "Attendance", Icons.Rounded.EventAvailable),
            NavItem("timetable", "Timetable", "Timetable", Icons.Rounded.CalendarMonth),
            NavItem("notifications", "Alerts", "Alerts", Icons.Rounded.Notifications),
            NavItem("settings", "Settings", "Settings", Icons.Rounded.Settings),
        )
    }
    if (role == "cr" || role == "lr") {
        return listOf(
            NavItem("mark", "Mark attendance", "Mark", Icons.Rounded.Edit),
            NavItem("attendance", "My attendance", "Mine", Icons.Rounded.EventAvailable),
            NavItem("section", "My section", "Section", Icons.Rounded.Groups),
            NavItem("reports", "Reports", "Reports", Icons.Rounded.BarChart),
            NavItem("notifications", "Alerts", "Alerts", Icons.Rounded.Notifications),
            NavItem("settings", "Settings", "Settings", Icons.Rounded.Settings),
        )
    }
    return listOf(
        NavItem("admin", "Admin", "Admin", Icons.Rounded.AdminPanelSettings),
        NavItem("reports", "Reports", "Reports", Icons.Rounded.BarChart),
        NavItem("notifications", "Alerts", "Alerts", Icons.Rounded.Notifications),
        NavItem("settings", "Settings", "Settings", Icons.Rounded.Settings),
    )
}

/** Translate links stored on notifications (web paths) to native routes. */
fun resolveNativeRoute(link: String?, role: String?): String? {
    if (link.isNullOrBlank()) return null
    val trimmed = link.trim().substringBefore('?').substringBefore('#')
    if (!trimmed.startsWith("/")) return null
    val mapped = when (trimmed) {
        "/" -> homeRouteFor(role)
        "/calendar" -> "attendance"
        "/attendance" -> "attendance"
        "/timetable" -> "timetable"
        "/notifications" -> "notifications"
        "/alerts" -> "notifications"
        "/settings" -> "settings"
        "/mark" -> "mark"
        "/section" -> "section"
        "/reports" -> "reports"
        "/admin" -> "admin"
        else -> null
    }
    if (mapped == null) return null
    val allowed = navFor(role).map { it.route }
    return if (mapped in allowed) mapped else null
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        vm.events.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    // Show the animated startup splash on cold start: keep it until booting has
    // finished AND the animation has had its minimum time on screen.
    var splashMinElapsed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!splashMinElapsed) {
            delay(STARTUP_SPLASH_MIN_MS)
            splashMinElapsed = true
        }
    }

    when {
        state.booting || !splashMinElapsed -> StartupSplash()
        !state.signedIn && state.bootError != null -> BootErrorScreen(
            message = state.bootError ?: "Could not reach the server.",
            onRetry = { vm.boot() },
            onForget = { vm.forgetDeviceFromBoot() },
        )
        !state.signedIn -> LoginScreen(vm, state)
        state.mustChangePassword || state.profile?.mustChangePassword == true -> ChangePasswordScreen(vm, state)
        else -> SignedInShell(vm, state)
    }
}

@Composable
private fun BootErrorScreen(message: String, onRetry: () -> Unit, onForget: () -> Unit) {
    val c = AppTheme.colors
    Box(Modifier.fillMaxSize().background(c.bg).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Logo()
            Spacer(Modifier.height(20.dp))
            Notice(message, tone = "danger")
            Spacer(Modifier.height(16.dp))
            AppButton(text = "Try again", onClick = onRetry)
            Spacer(Modifier.height(10.dp))
            AppButton(
                text = "Sign out / Forget this device",
                onClick = onForget,
                variant = com.studentattendance.app.ui.components.ButtonVariant.GHOST,
                size = com.studentattendance.app.ui.components.ButtonSize.SM,
            )
        }
    }
}

@Composable
fun SessionTimerChip(deadline: Long?) {
    if (deadline == null) return
    val c = AppTheme.colors
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(deadline) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val remaining = (deadline - now).coerceAtLeast(0L)
    val urgent = remaining <= 30_000
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (urgent) c.dangerSoft else c.surface)
            .border(1.dp, if (urgent) c.danger.copy(alpha = 0.5f) else c.line, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Timer,
            contentDescription = null,
            tint = if (urgent) c.danger else c.ink2,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            formatSessionRemaining(remaining),
            fontFamily = MonoFont,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = if (urgent) c.danger else c.ink2,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignedInShell(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val narrowTopBar = LocalConfiguration.current.screenWidthDp < 380
    val online = rememberOnline()
    val nav = rememberNavController()
    val refreshScope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val role = state.profile?.role
    val items = navFor(role)
    val home = homeRouteFor(role)
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: home
    var calendarRequest by remember { mutableIntStateOf(0) }

    // Instant refresh when switching tabs (on top of the 15s foreground poll).
    LaunchedEffect(currentRoute) {
        if (state.profile != null) vm.bumpDataVersion()
    }

    // Ask for POST_NOTIFICATIONS on Android 13+ once signed in, and only once.
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(state.profile?.id) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted && !vm.store.notificationPermissionAsked) {
                vm.store.notificationPermissionAsked = true
                try {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } catch (_: Throwable) {
                    openNotificationSettings(context)
                }
            }
        }
        BackgroundScheduler.scheduleOfflineSync(context)
    }

    // Flush the offline queue whenever online and the app bumps dataVersion.
    LaunchedEffect(online, state.dataVersion, state.profile?.id) {
        val userId = state.profile?.id
        if (!online || userId == null) return@LaunchedEffect
        try {
            val result: FlushResult = withContext(Dispatchers.IO) { vm.container.offlineQueue.flush(userId) }
            if (result.synced > 0) {
                val word = if (result.synced == 1) "batch" else "batches"
                vm.toast("Synced ${result.synced} saved attendance $word.")
                vm.bumpDataVersion()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    val go: (String) -> Unit = { route ->
        if (route != currentRoute) {
            nav.navigate(route) {
                popUpTo(home)
                launchSingleTop = true
            }
        }
    }

    // Open the route carried by a tapped system notification (or Alerts by default).
    LaunchedEffect(state.pendingNotificationLink, state.profile?.id) {
        val link = state.pendingNotificationLink ?: return@LaunchedEffect
        val roleValue = state.profile?.role
        val target = resolveNativeRoute(link, roleValue) ?: "notifications"
        if (target == "attendance" && link.trim().substringBefore('?').substringBefore('#') == "/calendar") {
            calendarRequest++
        }
        if (target != currentRoute) {
            nav.navigate(target) {
                popUpTo(home)
                launchSingleTop = true
            }
        }
        vm.consumePendingNotificationLink()
    }

    Column(Modifier.fillMaxSize().appBackground()) {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (c.isLiquidGlass) Color.Transparent else c.bg)
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .height(60.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)),
            ) {
                Logo(compact = narrowTopBar)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SessionTimerChip(state.sessionDeadline)
                AppIconButton(
                    icon = Icons.Rounded.Notifications,
                    contentDescription = if (state.unreadCount > 0) "Alerts, ${state.unreadCount} unread" else "Alerts",
                    onClick = { go("notifications") },
                    badge = if (state.unreadCount > 0) (if (state.unreadCount > 9) "9+" else state.unreadCount.toString()) else null,
                )
                AppIconButton(
                    icon = if (state.theme == "dark") Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (state.theme == "dark") "Switch to light theme" else "Switch to dark theme",
                    onClick = { vm.setTheme(if (state.theme == "dark") "light" else "dark") },
                )
            }
        }

        if (!online) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = c.warning, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.cacheUsing && state.cacheSavedAt != null) {
                        "Offline — showing data saved ${formatTimestamp(Instant.ofEpochMilli(state.cacheSavedAt).toString(), state.settings.timezone)}"
                    } else {
                        "You're offline. Saved attendance will sync when you're back online."
                    },
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.warning,
                )
            }
        }

        // In-app update banner + dialog (student attendance updater).
        UpdateBannerHost()

        Box(Modifier.weight(1f).fillMaxWidth()) {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    if (refreshing) return@PullToRefreshBox
                    refreshing = true
                    refreshScope.launch {
                        try {
                            vm.bumpDataVersion()
                            vm.refreshSettings()
                            vm.refreshUnreadCount()
                            // Keep the spinner visible briefly so the gesture
                            // feels acknowledged even on a fast connection.
                            delay(450)
                        } finally {
                            refreshing = false
                        }
                    }
                },
            ) {
                NavHost(navController = nav, startDestination = home) {
                    composable("home") { StudentHomeScreen(vm, state, go) }
                    composable("attendance") { StudentAttendanceScreen(vm, state, calendarRequest) }
                    composable("timetable") { StudentTimetableScreen(vm, state) }
                    composable("notifications") { NotificationsScreen(vm, state, go) }
                    composable("settings") { SettingsScreen(vm, state) }
                    composable("mark") { MarkScreen(vm, state) }
                    composable("section") { SectionScreen(vm, state) }
                    composable("reports") { ReportsScreen(vm, state, go) }
                    composable("admin") { AdminScreen(vm, state) }
                }
            }
        }

        // Floating curved pill bottom navigation
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Transparent)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(32.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.line),
                shadowElevation = 10.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items.forEach { item ->
                        val active = currentRoute == item.route
                        val weight by animateFloatAsState(
                            targetValue = if (active) 2.4f else 1f,
                            animationSpec = tween(durationMillis = 220),
                            label = "navItemWeight",
                        )
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .clip(RoundedCornerShape(26.dp))
                                .selectable(
                                    selected = active,
                                    onClick = { go(item.route) },
                                    role = Role.Tab,
                                )
                                .semantics {
                                    selected = active
                                    contentDescription = item.label
                                }
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (active) c.accent else Color.Transparent)
                                    .padding(
                                        horizontal = if (active) 10.dp else 7.dp,
                                        vertical = 7.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    item.icon,
                                    contentDescription = null,
                                    tint = if (active) c.accentInk else c.muted,
                                    modifier = Modifier.size(22.dp),
                                )
                                if (active) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        item.shortLabel,
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = c.accentInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Standard scrollable page container used by every screen. */
@Composable
fun ScreenColumn(content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 32.dp),
    ) {
        content()
    }
}
