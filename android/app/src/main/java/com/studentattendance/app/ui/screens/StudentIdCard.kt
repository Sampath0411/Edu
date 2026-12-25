package com.studentattendance.app.ui.screens

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.studentattendance.app.data.Profile
import com.studentattendance.app.data.Section
import com.studentattendance.app.export.StudentIdCardRenderData
import com.studentattendance.app.export.importStudentIdPhoto
import com.studentattendance.app.export.loadStudentIdPhoto
import com.studentattendance.app.export.removeStudentIdPhoto
import com.studentattendance.app.export.renderStudentIdCard
import com.studentattendance.app.export.saveStudentIdCardToAppStorage
import com.studentattendance.app.export.saveStudentIdCardToGallery
import com.studentattendance.app.export.shareFile
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.Async
import com.studentattendance.app.ui.components.Badge
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.components.key
import com.studentattendance.app.ui.components.useCachedAsync
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.ui.theme.riskColorFor
import com.studentattendance.app.ui.theme.riskSoftFor
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.riskState
import com.studentattendance.app.util.studentIdInitials
import com.studentattendance.app.util.studentIdQrPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SaveOutcome(val gallery: Boolean, val fileName: String?)

private fun studentQrBitmap(payload: String, size: Int = 512): Bitmap? = try {
    val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val offset = y * size
        for (x in 0 until size) {
            pixels[offset + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, size, 0, 0, size, size)
    }
} catch (_: Throwable) {
    null
}

private fun riskLabelOf(state: RiskState): String = when (state) {
    RiskState.SAFE -> "Safe"
    RiskState.WARNING -> "Warning"
    RiskState.DANGER -> "At risk"
    RiskState.NEUTRAL -> "No data"
}

/**
 * Each student's flippable student ID card. The front shows their photo (or
 * initials), name, register number, section and overall attendance; the back
 * holds their personal QR code (`student-attendance:student:<reg_no>`).
 * Students can flip the card, add a local-only photo, and save or share a
 * two-sided PNG.
 */
@Composable
internal fun StudentIdCard(vm: AppViewModel, profile: Profile, section: Section?, state: AppUiState) {
    val c = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localDensity = LocalDensity.current
    val tz = state.settings.timezone

    val attendanceHandle = useCachedAsync(vm, "my-attendance", profile.id, state.dataVersion, tz) {
        vm.api.fetchMyAttendance()
    }
    val att = attendanceHandle.dataOrNull
    val attendanceLoading = attendanceHandle.state is Async.Loading
    val attended = att?.overall?.attended ?: 0
    val total = att?.overall?.total ?: 0
    val thresholds = Thresholds(
        (att?.threshold ?: state.settings.attendanceThreshold).toDouble(),
        (att?.warningThreshold ?: state.settings.warningThreshold).toDouble(),
    )
    val percent = if (att != null) attendancePercentRounded(attended, total) else null
    val risk = if (att != null) riskState(attended, total, thresholds) else RiskState.NEUTRAL
    val percentText = if (percent == null) "\u2014" else formatPercent(percent)
    val riskLabel = riskLabelOf(risk)

    val sectionName = section?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "No section"
    val department = section?.department?.trim()?.takeIf { it.isNotEmpty() }
    val initials = studentIdInitials(profile.fullName)

    val payload = remember(profile.regNo) { studentIdQrPayload(profile.regNo) }
    val qrBitmap by produceState<Bitmap?>(initialValue = null, payload) {
        value = withContext(Dispatchers.Default) { studentQrBitmap(payload) }
    }

    var flipped by remember(profile.id) { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(durationMillis = 520),
        label = "studentIdCardFlip",
    )

    var photoBitmap by remember(profile.id) { mutableStateOf(loadStudentIdPhoto(context, profile.id)) }
    var photoBusy by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || photoBusy) return@rememberLauncherForActivityResult
        photoBusy = true
        scope.launch {
            try {
                val ok = withContext(Dispatchers.IO) { importStudentIdPhoto(context, profile.id, uri) }
                if (ok) {
                    photoBitmap = withContext(Dispatchers.IO) { loadStudentIdPhoto(context, profile.id) }
                    vm.toast("Photo added to your ID card.")
                } else {
                    vm.toast("Could not use that image. Choose a JPG or PNG photo.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                vm.toast("Could not use that image. Choose a JPG or PNG photo.")
            } finally {
                photoBusy = false
            }
        }
    }

    fun renderData(qr: Bitmap, photo: Bitmap?): StudentIdCardRenderData = StudentIdCardRenderData(
        fullName = profile.fullName,
        regNo = profile.regNo,
        sectionName = section?.name?.trim()?.takeIf { it.isNotEmpty() },
        department = department,
        attended = attended,
        total = total,
        percent = percent,
        state = risk,
        qrBitmap = qr,
        photoBitmap = photo,
    )

    fun handleSave() {
        if (busy != null) return
        val qr = qrBitmap
        if (qr == null) {
            vm.toast("QR code is not ready yet. Try again in a moment.")
            return
        }
        busy = "save"
        scope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val bitmap = renderStudentIdCard(context, renderData(qr, photoBitmap))
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        saveStudentIdCardToGallery(context, bitmap, profile.regNo)
                    ) {
                        SaveOutcome(gallery = true, fileName = null)
                    } else {
                        val file = saveStudentIdCardToAppStorage(context, bitmap, profile.regNo)
                        SaveOutcome(gallery = false, fileName = file.name)
                    }
                }
                if (outcome.gallery) {
                    vm.toast("Student ID image saved to Pictures/Student Attendance.")
                } else {
                    vm.toast("Student ID image saved to app storage (${outcome.fileName ?: "student-id.png"}).")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                vm.toast("Could not create the ID card image.")
            } finally {
                busy = null
            }
        }
    }

    fun handleShare() {
        if (busy != null) return
        val qr = qrBitmap
        if (qr == null) {
            vm.toast("QR code is not ready yet. Try again in a moment.")
            return
        }
        busy = "share"
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val bitmap = renderStudentIdCard(context, renderData(qr, photoBitmap))
                    saveStudentIdCardToAppStorage(context, bitmap, profile.regNo)
                }
                shareFile(context, file, "image/png")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                vm.toast("Could not share the ID card image.")
            } finally {
                busy = null
            }
        }
    }

    fun handleRemovePhoto() {
        if (photoBusy) return
        removeStudentIdPhoto(context, profile.id)
        photoBitmap = null
        vm.toast("Photo removed.")
    }

    Column(Modifier.fillMaxWidth()) {
        SectionTitle(
            title = "Student ID card",
            subtitle = "Tap the card to flip between your details and personal QR.",
        )
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            val shape = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.5f)
                    .graphicsLayer {
                        rotationY = rotation
                        cameraDistance = 12f * localDensity.density
                    }
                    .clip(shape)
                    .background(
                        Brush.linearGradient(
                            listOf(c.surface, c.surface, c.accentSoft.copy(alpha = 0.38f)),
                        ),
                    )
                    .border(1.dp, c.line, shape)
                    .clickable(
                        onClickLabel = if (flipped) "Show ID details" else "Show personal QR",
                        role = Role.Button,
                    ) { flipped = !flipped },
            ) {
                if (rotation <= 90f) {
                    IdCardFront(
                        fullName = profile.fullName,
                        regNo = profile.regNo,
                        sectionName = sectionName,
                        department = department,
                        initials = initials,
                        photoBitmap = photoBitmap,
                        percentText = percentText,
                        risk = risk,
                        riskLabel = riskLabel,
                        attendanceLoading = attendanceLoading,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationY = 180f },
                    ) {
                        IdCardBack(
                            fullName = profile.fullName,
                            regNo = profile.regNo,
                            qrBitmap = qrBitmap,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppButton(
                    text = if (flipped) "Show front" else "Show QR",
                    onClick = { flipped = !flipped },
                    modifier = Modifier.weight(1f),
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.Refresh,
                )
                AppButton(
                    text = "Save image",
                    onClick = ::handleSave,
                    modifier = Modifier.weight(1f),
                    variant = ButtonVariant.SOFT,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.Download,
                    loading = busy == "save",
                    enabled = busy == null,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppButton(
                    text = "Share",
                    onClick = ::handleShare,
                    modifier = Modifier.weight(1f),
                    variant = ButtonVariant.SOFT,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.Share,
                    loading = busy == "share",
                    enabled = busy == null,
                )
                AppButton(
                    text = if (photoBitmap != null) "Change photo" else "Add photo",
                    onClick = { if (!photoBusy) photoPicker.launch("image/*") },
                    modifier = Modifier.weight(1f),
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.CameraAlt,
                    loading = photoBusy,
                    enabled = !photoBusy,
                )
            }
            if (photoBitmap != null) {
                Spacer(Modifier.height(4.dp))
                AppButton(
                    text = "Remove photo",
                    onClick = ::handleRemovePhoto,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ButtonVariant.GHOST,
                    size = ButtonSize.SM,
                    icon = Icons.Outlined.Delete,
                    enabled = !photoBusy,
                )
            }

            Spacer(Modifier.height(14.dp))
            DividerLine()
            Spacer(Modifier.height(10.dp))
            Text(
                "Saves or shares a two-sided PNG with your details and personal QR. Your photo stays on this device.",
                fontFamily = BodyFont,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = c.muted,
            )
            if (att != null && att.overall.total > 0) {
                Spacer(Modifier.height(8.dp))
                Badge(
                    text = "${att.overall.attended} / ${att.overall.total} classes",
                    tone = risk.key(),
                    dot = true,
                )
            }
        }
    }
}

@Composable
private fun CardBrandHeader(icon: ImageVector, subtitle: String, pill: String) {
    val c = AppTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(c.accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.accentInk, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Student Attendance",
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                fontFamily = BodyFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 7.sp,
                lineHeight = 10.sp,
                letterSpacing = 0.7.sp,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(c.accentSoft)
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(
                pill,
                fontFamily = BodyFont,
                fontWeight = FontWeight.Bold,
                fontSize = 7.sp,
                lineHeight = 9.sp,
                letterSpacing = 0.6.sp,
                color = c.accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun IdCardFront(
    fullName: String,
    regNo: String,
    sectionName: String,
    department: String?,
    initials: String,
    photoBitmap: Bitmap?,
    percentText: String,
    risk: RiskState,
    riskLabel: String,
    attendanceLoading: Boolean,
) {
    val c = AppTheme.colors
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(150.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 36.dp, y = 44.dp)
                .clip(CircleShape)
                .background(c.accentSoft.copy(alpha = 0.28f)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .align(Alignment.TopCenter)
                .background(c.accent),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 14.dp, top = 13.dp, bottom = 11.dp),
        ) {
            CardBrandHeader(icon = Icons.Outlined.School, subtitle = "STUDENT ID CARD", pill = "STUDENT")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val avatarShape = RoundedCornerShape(15.dp)
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(avatarShape)
                        .background(c.accentSoft)
                        .border(1.dp, c.line, avatarShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (photoBitmap != null) {
                        Image(
                            bitmap = photoBitmap.asImageBitmap(),
                            contentDescription = "Student photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(avatarShape),
                        )
                    } else {
                        Text(
                            text = initials,
                            fontFamily = DisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = c.accent,
                        )
                    }
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = fullName,
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        lineHeight = 18.sp,
                        color = c.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = regNo,
                        fontFamily = MonoFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.School,
                            contentDescription = null,
                            tint = c.accent,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = sectionName,
                            fontFamily = BodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            color = c.ink2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!department.isNullOrBlank()) {
                        Text(
                            text = department,
                            fontFamily = BodyFont,
                            fontSize = 8.sp,
                            lineHeight = 11.sp,
                            color = c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "OVERALL ATTENDANCE",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        letterSpacing = 0.6.sp,
                        color = c.muted,
                    )
                    Spacer(Modifier.height(2.dp))
                    if (attendanceLoading) {
                        Box(
                            modifier = Modifier
                                .width(62.dp)
                                .height(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(c.surface2),
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = percentText,
                                fontFamily = DisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp,
                                lineHeight = 26.sp,
                                color = riskColorFor(risk),
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(riskSoftFor(risk))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(riskColorFor(risk)),
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = riskLabel,
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 8.sp,
                                        lineHeight = 10.sp,
                                        color = riskColorFor(risk),
                                    )
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = c.muted,
                        modifier = Modifier.size(10.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        "Tap to flip",
                        fontFamily = BodyFont,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        color = c.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun IdCardBack(fullName: String, regNo: String, qrBitmap: Bitmap?) {
    val c = AppTheme.colors
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(150.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 36.dp, y = 44.dp)
                .clip(CircleShape)
                .background(c.accentSoft.copy(alpha = 0.28f)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .align(Alignment.TopCenter)
                .background(c.accent),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 14.dp, top = 13.dp, bottom = 11.dp),
        ) {
            CardBrandHeader(icon = Icons.Outlined.QrCode2, subtitle = "PERSONAL QR", pill = "SCAN TO VERIFY")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val qrShape = RoundedCornerShape(15.dp)
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(qrShape)
                        .background(Color.White)
                        .border(1.dp, c.line, qrShape)
                        .padding(6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR code for $regNo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = c.accent,
                        )
                    }
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = fullName,
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        lineHeight = 18.sp,
                        color = c.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = regNo,
                        fontFamily = MonoFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Show this QR to your CR, LR or faculty to verify your registration number.",
                        fontFamily = BodyFont,
                        fontSize = 9.sp,
                        lineHeight = 12.sp,
                        color = c.ink2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Contains only your register number.",
                        fontFamily = BodyFont,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Personal QR",
                    fontFamily = BodyFont,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    color = c.muted,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = c.muted,
                        modifier = Modifier.size(10.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        "Flip back",
                        fontFamily = BodyFont,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        color = c.muted,
                    )
                }
            }
        }
    }
}
