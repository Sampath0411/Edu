package com.studentattendance.app.ui.components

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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont

@Composable
fun EmptyState(
    title: String,
    description: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val c = AppTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier.size(48.dp).background(c.accentSoft, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(12.dp))
        }
        Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, color = c.ink)
        if (description != null) {
            Text(description, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.muted, modifier = Modifier.padding(top = 4.dp))
        }
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            action()
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    AppCard(modifier = modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("Something went wrong", fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, color = c.danger)
            Text(message, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.ink2, modifier = Modifier.padding(top = 4.dp))
            if (onRetry != null) {
                Spacer(Modifier.height(12.dp))
                AppButton("Try again", onRetry, variant = ButtonVariant.SECONDARY, size = ButtonSize.SM)
            }
        }
    }
}

@Composable
fun LoadingCards(count: Int = 2) {
    val c = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(count) {
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Box(Modifier.fillMaxWidth(0.35f).height(18.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(14.dp).background(c.surface2, RoundedCornerShape(8.dp)))
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth(0.7f).height(14.dp).background(c.surface2, RoundedCornerShape(8.dp)))
            }
        }
    }
}

@Composable
fun Logo(compact: Boolean = false, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(36.dp).background(c.accent, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = c.accentInk, modifier = Modifier.size(21.dp))
        }
        if (!compact) {
            Spacer(Modifier.width(10.dp))
            Row {
                Text("Student", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = c.ink)
                Text(" Attendance", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = c.accent)
            }
        }
    }
}
