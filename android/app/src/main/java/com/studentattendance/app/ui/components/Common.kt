package com.studentattendance.app.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.riskColor
import com.studentattendance.app.ui.theme.riskSoft
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.statusLabel

fun RiskState.key(): String = when (this) {
    RiskState.SAFE -> "safe"
    RiskState.WARNING -> "warning"
    RiskState.DANGER -> "danger"
    RiskState.NEUTRAL -> "neutral"
}

fun roleLabel(role: String?): String = when (role) {
    "cr" -> "Class Representative"
    "lr" -> "Lady Representative"
    "admin" -> "Admin"
    "student" -> "Student"
    else -> ""
}

fun homeRouteFor(role: String?): String = when (role) {
    "cr", "lr" -> "mark"
    "admin" -> "admin"
    else -> "home"
}

@Composable
fun LoadingScreen(modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Box(modifier = modifier.fillMaxSize().background(c.bg), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = c.accent, strokeWidth = 3.dp)
    }
}

@Composable
fun BootLoading() {
    val c = AppTheme.colors
    Box(Modifier.fillMaxSize().background(c.bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Logo()
            Spacer(Modifier.height(20.dp))
            CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
fun NoSectionNotice(text: String) {
    val c = AppTheme.colors
    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Box(Modifier.padding(16.dp)) {
            Notice(text, tone = "warning")
        }
    }
}

@Composable
fun InlineLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Text(
        text,
        fontFamily = BodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        color = c.accent,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

@Composable
fun ActionChip(text: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (active) c.accentSoft else c.surface)
            .border(1.dp, if (active) c.accent else c.line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (active) c.accent else c.ink2)
    }
}

@Composable
fun StatusPill(status: String, mutedText: String? = null) {
    val c = AppTheme.colors
    val (bg, fg) = when (status) {
        "present" -> c.safeSoft to c.safe
        "absent" -> c.dangerSoft to c.danger
        else -> c.accentSoft to c.accent
    }
    Row(
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(fg, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(
            statusLabel(status).lowercase() + if (mutedText != null) " · $mutedText" else "",
            fontFamily = BodyFont,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = fg,
        )
    }
}

@Composable
fun StatBlock(label: String, value: String, hint: String? = null, valueColor: Color? = null, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Column(modifier = modifier) {
        Text(label, fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
        Text(value, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, color = valueColor ?: c.ink, modifier = Modifier.padding(top = 2.dp))
        if (hint != null) {
            Text(hint, fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun KeyValueRow(label: String, value: String) {
    val c = AppTheme.colors
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontFamily = BodyFont, fontSize = 14.sp, color = c.muted)
        Text(value, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = c.ink)
    }
}

@Composable
fun LegendDot(color: Color, text: String) {
    val c = AppTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
    }
}

@Composable
fun LockedHint(text: String) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = c.muted, modifier = Modifier.size(15.dp).padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 18.sp, color = c.muted)
    }
}

fun isCurrentlyOnline(context: Context): Boolean {
    return try {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Throwable) {
        true
    }
}

@Composable
fun rememberOnline(): Boolean {
    val context = LocalContext.current
    var online by remember { mutableStateOf(isCurrentlyOnline(context)) }
    DisposableEffect(Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val main = Handler(Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post { online = true }
            }

            override fun onLost(network: Network) {
                main.post { online = isCurrentlyOnline(context) }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val up = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                main.post { online = up }
            }
        }
        try {
            cm?.registerDefaultNetworkCallback(callback)
        } catch (_: Throwable) {
        }
        onDispose {
            try {
                cm?.unregisterNetworkCallback(callback)
            } catch (_: Throwable) {
            }
        }
    }
    return online
}

/** Small labelled section row used in modals/cards. */
@Composable
fun InlineNote(text: String, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Text(text, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted, modifier = modifier)
}

@Composable
fun RiskStateBadge(state: RiskState, percent: Double?, showLabel: Boolean = true, small: Boolean = false) {
    val key = state.key()
    if (state == RiskState.NEUTRAL) {
        Badge("No classes yet", tone = "neutral")
    } else {
        Row(
            modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(riskSoft(key)).padding(horizontal = if (small) 8.dp else 11.dp, vertical = if (small) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).background(riskColor(key), CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(
                com.studentattendance.app.util.formatPercent(percent) +
                    if (showLabel) " · " + when (state) {
                        RiskState.SAFE -> "Safe"
                        RiskState.WARNING -> "Warning"
                        RiskState.DANGER -> "At risk"
                        else -> ""
                    } else "",
                fontFamily = BodyFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (small) 12.sp else 14.sp,
                color = riskColor(key),
            )
        }
    }
}
