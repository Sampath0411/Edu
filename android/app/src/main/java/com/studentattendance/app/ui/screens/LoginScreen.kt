package com.studentattendance.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.rememberBiometricLauncher
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.AppIconButton
import com.studentattendance.app.ui.components.AppInput
import com.studentattendance.app.ui.components.AppPasswordField
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.Field
import com.studentattendance.app.ui.components.Logo
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.normalizeRegNo
import kotlinx.coroutines.launch

@Composable
private fun RegisterPaperBackdrop() {
    val c = AppTheme.colors
    Canvas(Modifier.fillMaxSize()) {
        drawRect(c.bg)
        val rule = c.line.copy(alpha = 0.55f)
        var y = 24.dp.toPx()
        while (y < size.height) {
            drawLine(rule, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            y += 30.dp.toPx()
        }
        val marginX = 44.dp.toPx()
        drawLine(
            c.accent.copy(alpha = 0.22f),
            Offset(marginX, 0f),
            Offset(marginX, size.height),
            strokeWidth = 1.5.dp.toPx(),
        )
        drawRect(
            Brush.linearGradient(
                colors = listOf(Color.Transparent, c.accent.copy(alpha = 0.05f), Color.Transparent),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height * 0.7f),
            ),
        )
    }
}

@Composable
fun LoginScreen(vm: AppViewModel, state: AppUiState) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var regNo by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val quick = state.quickLogin
    val themeIsDark = state.theme == "dark"

    val quickPrompt = rememberBiometricLauncher(
        title = "Quick sign-in",
        subtitle = quick?.let { "Confirm it's you to continue as ${it.regNo}" } ?: "Confirm it's you",
        onSuccess = {
            error = null
            scope.launch {
                try {
                    vm.signInWithQuickLogin()
                } catch (e: Throwable) {
                    error = errorMessage(e, "Quick sign-in failed. Sign in with your password instead.")
                }
            }
        },
        onFailure = { message ->
            if (message != null) error = message
        },
    )

    fun submitPassword() {
        error = null
        if (regNo.trim().isEmpty()) {
            error = "Enter your register number."
            return
        }
        if (password.isEmpty()) {
            error = "Enter your password."
            return
        }
        scope.launch {
            try {
                vm.signInWithPassword(regNo, password)
            } catch (e: Throwable) {
                error = errorMessage(e, "Sign-in failed. Please try again.")
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        RegisterPaperBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp, bottom = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Logo()
                AppIconButton(
                    icon = if (themeIsDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                    contentDescription = if (themeIsDark) "Switch to light theme" else "Switch to dark theme",
                    onClick = { vm.setTheme(if (themeIsDark) "light" else "dark") },
                )
            }

            Spacer(Modifier.height(16.dp))

            // Session notices must be visible immediately on landing (above the
            // hero) - previously they lived inside the sign-in card far below the
            // fold, so signed-out users never saw why they were signed out.
            if (state.sessionReplacedNotice) {
                Notice(
                    "You were signed out because this account signed in on another device. Only one device can be signed in at a time - sign in here again if you want to use this device instead.",
                    tone = "warning",
                )
            } else if (state.sessionExpiredNotice) {
                Notice(
                    "You were signed out automatically because the 3-minute session limit ended. Sign in again to continue.",
                    tone = "warning",
                )
            }

            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Notice(error ?: "", tone = "danger")
            }

            Spacer(Modifier.height(24.dp))

            // Kicker
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(28.dp).height(1.5.dp).background(c.accent))
                Spacer(Modifier.width(10.dp))
                Text(
                    "ATTENDANCE REGISTER",
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 2.sp,
                    color = c.accent,
                )
            }

            Spacer(Modifier.height(14.dp))

            Column {
                Text(
                    "Know where",
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 46.sp,
                    lineHeight = 46.sp,
                    letterSpacing = (-1.5).sp,
                    color = c.ink,
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "you ",
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 46.sp,
                        lineHeight = 46.sp,
                        letterSpacing = (-1.5).sp,
                        color = c.ink,
                    )
                    Column {
                        Text(
                            "stand.",
                            fontFamily = DisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 46.sp,
                            lineHeight = 46.sp,
                            letterSpacing = (-1.5).sp,
                            color = c.accent,
                        )
                        Canvas(Modifier.width(132.dp).height(8.dp)) {
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(2f, size.height * 0.65f)
                                cubicTo(size.width * 0.22f, size.height * 0.2f, size.width * 0.5f, size.height * 0.15f, size.width * 0.66f, size.height * 0.55f)
                                cubicTo(size.width * 0.8f, size.height * 0.85f, size.width * 0.9f, size.height * 0.7f, size.width - 2f, size.height * 0.35f)
                            }
                            drawPath(path, c.accent, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "Mark attendance, see your percentage at a glance, and know exactly how many classes you can skip — or must attend.",
                fontFamily = BodyFont,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = c.ink2,
            )

            Spacer(Modifier.height(22.dp))

            // Sample roll slip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(c.surface)
                    .border(1.dp, c.line, RoundedCornerShape(22.dp)),
            ) {
                Box(Modifier.fillMaxWidth().height(4.dp).background(c.accent))
                Column(Modifier.padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "EXAMPLE PERIOD",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 1.8.sp,
                                color = c.accent,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text("Data Structures", fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, color = c.ink)
                            Spacer(Modifier.height(3.dp))
                            Text("CSE A · Period 3 · LH-101", fontFamily = BodyFont, fontSize = 13.sp, color = c.muted)
                        }
                        Box(
                            modifier = Modifier
                                .border(2.dp, c.safe, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text("Present", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = c.safe)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                        Column {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("86", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 46.sp, color = c.ink)
                                Text("%", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = c.muted, modifier = Modifier.padding(bottom = 5.dp))
                            }
                            Text(
                                "ATTENDANCE",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                letterSpacing = 1.7.sp,
                                color = c.muted,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text("ATTENDED", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = 1.4.sp, color = c.muted)
                                Text("12/14", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = c.ink)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("CAN SKIP", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = 1.4.sp, color = c.muted)
                                Text("2", fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = c.accent)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        repeat(14) { index ->
                            val on = index < 12
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (on) c.accent else c.surface2)
                                    .border(1.dp, if (on) c.accent else c.line, RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on) {
                                    Icon(
                                        Icons.Outlined.Shield,
                                        contentDescription = null,
                                        tint = c.accentInk,
                                        modifier = Modifier.size(11.dp),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Every class is one tick. OD and medical leave count as present; the safe line is 80%.",
                        fontFamily = BodyFont,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = c.muted,
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            // Sign-in card
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                Text(
                    "ROLL CALL",
                    fontFamily = BodyFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.8.sp,
                    color = c.accent,
                )
                Spacer(Modifier.height(4.dp))
                Text("Open your register", fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = c.ink)
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                Spacer(Modifier.height(16.dp))

                if (quick != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.accentSoft.copy(alpha = 0.75f))
                            .border(1.dp, c.accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.size(60.dp).clip(CircleShape).background(c.surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = c.accent, modifier = Modifier.size(32.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("FINGERPRINT SIGN-IN", fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.6.sp, color = c.accent)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            quick.fullName.ifBlank { quick.regNo },
                            fontFamily = DisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 21.sp,
                            color = c.ink,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text("${quick.regNo} · remembered on this device", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                        Spacer(Modifier.height(14.dp))
                        AppButton(
                            text = "Continue as ${quick.regNo}",
                            onClick = quickPrompt,
                            modifier = Modifier.fillMaxWidth(),
                            size = ButtonSize.LG,
                            icon = Icons.Outlined.Fingerprint,
                            loading = state.signingIn,
                            fullWidth = true,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Text("Not you? ", fontFamily = BodyFont, fontSize = 12.sp, color = c.muted)
                            Text(
                                "Sign in with your password instead",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = c.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = !state.signingIn) {
                                        vm.forgetQuickSignIn()
                                        error = null
                                    }
                                    .padding(horizontal = 2.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(1.dp).background(c.line))
                        Text(
                            "OR SIGN IN ANOTHER WAY",
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp,
                            color = c.muted,
                            modifier = Modifier.padding(horizontal = 10.dp),
                        )
                        Box(Modifier.weight(1f).height(1.dp).background(c.line))
                    }
                    Spacer(Modifier.height(18.dp))
                }

                Field(
                    label = "Register number",
                    hint = "For example 23CS101 — find it on your ID card.",
                ) {
                    AppInput(
                        value = regNo,
                        onValueChange = { if (it.length <= 32) regNo = normalizeRegNo(it) },
                        placeholder = "23CS101",
                        enabled = !state.signingIn,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                        isError = error != null,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Field(label = "Password") {
                    AppPasswordField(
                        value = password,
                        onValueChange = { if (it.length <= 128) password = it },
                        enabled = !state.signingIn,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitPassword() }),
                        isError = error != null,
                    )
                }
                Spacer(Modifier.height(16.dp))
                AppButton(
                    text = "Sign in",
                    onClick = { submitPassword() },
                    modifier = Modifier.fillMaxWidth(),
                    size = ButtonSize.LG,
                    loading = state.signingIn,
                    fullWidth = true,
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = c.accent, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Accounts are created by your college admin. If you forgot your password, ask your CR, LR or admin to reset it - you will get a new temporary password. Five wrong attempts lock sign-in for 10 minutes. Only one device can be signed in to an account at a time; signing in elsewhere signs this device out.",
                    fontFamily = BodyFont,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = c.muted,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Quick sign-in on this app uses your device's fingerprint, face or screen lock to unlock a private device token.",
                fontFamily = BodyFont,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = c.muted,
                textAlign = TextAlign.Start,
            )
        }
    }
}
