package com.studentattendance.app.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.res.ResourcesCompat
import com.studentattendance.app.R
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.STUDENT_ID_IMAGE_HEIGHT
import com.studentattendance.app.util.STUDENT_ID_IMAGE_WIDTH
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.studentIdFileName
import com.studentattendance.app.util.studentIdInitials
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Everything needed to draw the two-sided student ID card PNG. */
data class StudentIdCardRenderData(
    val fullName: String,
    val regNo: String,
    val sectionName: String?,
    val department: String?,
    val attended: Int,
    val total: Int,
    val percent: Double?,
    val state: RiskState,
    val qrBitmap: Bitmap?,
    val photoBitmap: Bitmap?,
)

private val PAPER = 0xFFF5F1E8.toInt()
private val SURFACE = 0xFFFFFDF8.toInt()
private val LINE = 0xFFD8D0BF.toInt()
private val INK = 0xFF17211F.toInt()
private val INK_2 = 0xFF33403D.toInt()
private val MUTED = 0xFF5A6663.toInt()
private val ACCENT = 0xFF0E7268.toInt()
private val ACCENT_SOFT = 0xFFCFE8E3.toInt()
private val ACCENT_GLOW = 0x120E7268

private data class CardFonts(
    val displayBold: Typeface,
    val displaySemi: Typeface,
    val body: Typeface,
    val bodyMedium: Typeface,
    val bodySemi: Typeface,
    val mono: Typeface,
)

private data class StateStyle(val fill: Int, val text: Int, val label: String)

private fun stateStyle(state: RiskState): StateStyle = when (state) {
    RiskState.SAFE -> StateStyle(0xFFD5EEDE.toInt(), 0xFF1A7448.toInt(), "Safe")
    RiskState.WARNING -> StateStyle(0xFFF8E5BF.toInt(), 0xFF8F5205.toInt(), "Warning")
    RiskState.DANGER -> StateStyle(0xFFF8D9D4.toInt(), 0xFFA8241A.toInt(), "At risk")
    RiskState.NEUTRAL -> StateStyle(0xFFE6E1D5.toInt(), MUTED, "No classes yet")
}

private fun loadFonts(context: Context): CardFonts = CardFonts(
    displayBold = ResourcesCompat.getFont(context, R.font.red_hat_display_bold) ?: Typeface.DEFAULT_BOLD,
    displaySemi = ResourcesCompat.getFont(context, R.font.red_hat_display_semibold) ?: Typeface.DEFAULT_BOLD,
    body = ResourcesCompat.getFont(context, R.font.commissioner_regular) ?: Typeface.DEFAULT,
    bodyMedium = ResourcesCompat.getFont(context, R.font.commissioner_medium) ?: Typeface.DEFAULT,
    bodySemi = ResourcesCompat.getFont(context, R.font.commissioner_semibold) ?: Typeface.DEFAULT_BOLD,
    mono = ResourcesCompat.getFont(context, R.font.red_hat_mono_medium) ?: Typeface.MONOSPACE,
)

private fun textPaint(color: Int, size: Float, typeface: Typeface): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color
    textSize = size
    this.typeface = typeface
}

private fun roundedPath(x: Float, y: Float, w: Float, h: Float, r: Float): Path = Path().apply {
    addRoundRect(RectF(x, y, x + w, y + h), r, r, Path.Direction.CW)
}

private fun drawRoundedRect(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    canvas.drawRoundRect(RectF(x, y, x + w, y + h), r, r, paint)
}

private fun drawTextCenteredY(canvas: Canvas, text: String, x: Float, centerY: Float, paint: Paint) {
    val fm = paint.fontMetrics
    val baseline = centerY - (fm.ascent + fm.descent) / 2f
    canvas.drawText(text, x, baseline, paint)
}

private fun truncateText(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var cut = text
    while (cut.length > 1 && paint.measureText("$cut\u2026") > maxWidth) cut = cut.dropLast(1)
    return cut.trimEnd() + "\u2026"
}

private fun wrapTextLines(text: String, paint: Paint, maxWidth: Float): List<String> {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return listOf("")
    val lines = mutableListOf<String>()
    var line = ""
    for (word in words) {
        val candidate = if (line.isEmpty()) word else "$line $word"
        if (line.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
            lines.add(line)
            line = ""
        }
        if (line.isEmpty() && paint.measureText(word) > maxWidth) {
            lines.add(truncateText(word, paint, maxWidth))
        } else {
            line = if (line.isEmpty()) word else "$line $word"
        }
    }
    if (line.isNotEmpty()) lines.add(line)
    return lines
}

private fun fitLines(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
    val lines = wrapTextLines(text, paint, maxWidth)
    if (lines.size <= maxLines) return lines
    val kept = lines.take(maxLines).toMutableList()
    kept[maxLines - 1] = truncateText(kept[maxLines - 1], paint, maxWidth)
    return kept
}

private fun drawImageCover(canvas: Canvas, image: Bitmap, x: Float, y: Float, w: Float, h: Float, r: Float) {
    val iw = image.width.toFloat()
    val ih = image.height.toFloat()
    if (iw <= 0f || ih <= 0f) return
    canvas.save()
    canvas.clipPath(roundedPath(x, y, w, h, r))
    val scale = maxOf(w / iw, h / ih)
    val dw = iw * scale
    val dh = ih * scale
    val dst = RectF(x + (w - dw) / 2f, y + (h - dh) / 2f, x + (w + dw) / 2f, y + (h + dh) / 2f)
    canvas.drawBitmap(image, null, dst, Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
    canvas.restore()
}

private fun drawNameBlock(
    canvas: Canvas,
    text: String,
    x: Float,
    topY: Float,
    maxWidth: Float,
    maxLines: Int,
    maxSize: Float,
    minSize: Float,
    color: Int,
    typeface: Typeface,
): Float {
    val clean = text.trim().ifEmpty { "Student" }
    var size = maxSize
    var paint = textPaint(color, size, typeface)
    var lines = wrapTextLines(clean, paint, maxWidth)
    while (lines.size > maxLines && size > minSize) {
        size = (size - 2f).coerceAtLeast(minSize)
        paint = textPaint(color, size, typeface)
        lines = wrapTextLines(clean, paint, maxWidth)
    }
    if (lines.size > maxLines) {
        paint = textPaint(color, size, typeface)
        lines = fitLines(clean, paint, maxWidth, maxLines)
    }
    val lineHeight = size * 1.08f
    val firstBaseline = topY + size * 0.82f
    lines.forEachIndexed { index, line ->
        canvas.drawText(line, x, firstBaseline + index * lineHeight, paint)
    }
    return firstBaseline + (lines.size - 1).coerceAtLeast(0) * lineHeight
}

private fun drawHeader(
    canvas: Canvas,
    ox: Float,
    oy: Float,
    right: Float,
    subtitle: String,
    pill: String,
    fonts: CardFonts,
) {
    val left = ox + 56f
    val logoX = left
    val logoY = oy + 46f
    val logoSize = 54f
    drawRoundedRect(canvas, logoX, logoY, logoSize, logoSize, 15f, ACCENT)
    val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val check = Path().apply {
        moveTo(logoX + 14f, logoY + 28f)
        lineTo(logoX + 24f, logoY + 38f)
        lineTo(logoX + 41f, logoY + 18f)
    }
    canvas.drawPath(check, checkPaint)

    val titlePaint = textPaint(INK, 30f, fonts.displaySemi)
    canvas.drawText("Student Attendance", left + 72f, oy + 78f, titlePaint)
    val subtitlePaint = textPaint(MUTED, 15f, fonts.bodySemi)
    canvas.drawText(subtitle, left + 72f, oy + 101f, subtitlePaint)

    val pillPaint = textPaint(ACCENT, 15f, fonts.bodySemi)
    val pillW = pillPaint.measureText(pill) + 34f
    val pillH = 42f
    val pillX = right - pillW
    val pillY = oy + 52f
    drawRoundedRect(canvas, pillX, pillY, pillW, pillH, 21f, ACCENT_SOFT)
    pillPaint.textAlign = Paint.Align.CENTER
    drawTextCenteredY(canvas, pill, pillX + pillW / 2f, pillY + pillH / 2f, pillPaint)

    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LINE
        strokeWidth = 2f
    }
    canvas.drawLine(left, oy + 128f, right, oy + 128f, linePaint)
}

private fun drawCardBase(canvas: Canvas, x: Float, y: Float, w: Float, h: Float) {
    val radius = 46f
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = SURFACE
        setShadowLayer(36f, 0f, 14f, 0x2917211F)
    }
    canvas.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, shadow)

    canvas.save()
    canvas.clipPath(roundedPath(x, y, w, h, radius))
    canvas.drawCircle(x + w - 80f, y + h - 10f, 235f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT_GLOW })
    canvas.drawRect(x, y, x + w, y + 10f, Paint().apply { color = ACCENT })
    canvas.restore()

    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LINE
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    canvas.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, border)
}

private fun drawFrontCard(
    canvas: Canvas,
    oy: Float,
    data: StudentIdCardRenderData,
    photo: Bitmap?,
    fonts: CardFonts,
) {
    val ox = 60f
    val w = 1080f
    val h = 660f
    val left = ox + 56f
    val right = ox + w - 56f
    drawCardBase(canvas, ox, oy, w, h)
    drawHeader(canvas, ox, oy, right, "STUDENT ID CARD", "STUDENT", fonts)

    val avatarSize = 196f
    val avatarX = left
    val avatarY = oy + 162f
    if (photo != null) {
        drawImageCover(canvas, photo, avatarX, avatarY, avatarSize, avatarSize, 36f)
    } else {
        drawRoundedRect(canvas, avatarX, avatarY, avatarSize, avatarSize, 36f, ACCENT_SOFT)
        val initialsPaint = textPaint(ACCENT, 82f, fonts.displayBold).apply { textAlign = Paint.Align.CENTER }
        drawTextCenteredY(
            canvas,
            studentIdInitials(data.fullName),
            avatarX + avatarSize / 2f,
            avatarY + avatarSize / 2f,
            initialsPaint,
        )
    }
    val avatarBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LINE
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    canvas.drawRoundRect(RectF(avatarX, avatarY, avatarX + avatarSize, avatarY + avatarSize), 36f, 36f, avatarBorder)

    val colX = left + avatarSize + 36f
    val colW = right - colX
    val lastBaseline = drawNameBlock(canvas, data.fullName, colX, oy + 162f, colW, 2, 52f, 32f, INK, fonts.displayBold)
    val regBase = lastBaseline + 46f
    val regPaint = textPaint(MUTED, 28f, fonts.mono)
    canvas.drawText(truncateText(data.regNo, regPaint, colW), colX, regBase, regPaint)

    val sectionText = listOf(data.sectionName?.trim().orEmpty().ifEmpty { "No section" }, data.department?.trim().orEmpty())
        .filter { it.isNotEmpty() }
        .joinToString(" \u00B7 ")
    val sectionPaint = textPaint(ACCENT, 22f, fonts.bodySemi)
    val sectionLabel = truncateText(sectionText, sectionPaint, colW - 32f)
    val sectionW = minOf(colW, sectionPaint.measureText(sectionLabel) + 32f)
    val sectionY = regBase + 18f
    drawRoundedRect(canvas, colX, sectionY, sectionW, 42f, 12f, ACCENT_SOFT)
    canvas.drawText(sectionLabel, colX + 16f, sectionY + 28f, sectionPaint)

    val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LINE
        strokeWidth = 2f
    }
    canvas.drawLine(left, oy + 474f, right, oy + 474f, divider)

    val labelPaint = textPaint(MUTED, 16f, fonts.bodySemi)
    canvas.drawText("OVERALL ATTENDANCE", left, oy + 520f, labelPaint)

    val state = stateStyle(data.state)
    val percentText = if (data.percent == null) "\u2014" else formatPercent(data.percent)
    val percentPaint = textPaint(state.text, 68f, fonts.displayBold)
    canvas.drawText(percentText, left, oy + 600f, percentPaint)
    val percentW = percentPaint.measureText(percentText)

    val pillPaint = textPaint(state.text, 17f, fonts.bodySemi)
    val pillX = left + percentW + 22f
    val pillY = oy + 556f
    val pillH = 42f
    val pillW = 28f + pillPaint.measureText(state.label) + 14f
    drawRoundedRect(canvas, pillX, pillY, pillW, pillH, 12f, state.fill)
    canvas.drawCircle(pillX + 17f, pillY + pillH / 2f, 4.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = state.text })
    drawTextCenteredY(canvas, state.label, pillX + 28f, pillY + pillH / 2f, pillPaint)

    val rightLabel = textPaint(MUTED, 15f, fonts.bodySemi).apply { textAlign = Paint.Align.RIGHT }
    canvas.drawText("CLASSES ATTENDED", right, oy + 520f, rightLabel)
    val countPaint = textPaint(INK, 34f, fonts.displayBold).apply { textAlign = Paint.Align.RIGHT }
    canvas.drawText(if (data.total > 0) "${data.attended} of ${data.total}" else "No classes yet", right, oy + 570f, countPaint)
    val hintPaint = textPaint(MUTED, 16f, fonts.bodyMedium).apply { textAlign = Paint.Align.RIGHT }
    canvas.drawText("Scan the QR on the back to verify", right, oy + 606f, hintPaint)
}

private fun drawBackCard(
    canvas: Canvas,
    oy: Float,
    data: StudentIdCardRenderData,
    qr: Bitmap?,
    fonts: CardFonts,
) {
    val ox = 60f
    val w = 1080f
    val h = 660f
    val left = ox + 56f
    val right = ox + w - 56f
    drawCardBase(canvas, ox, oy, w, h)
    drawHeader(canvas, ox, oy, right, "PERSONAL QR", "SCAN TO VERIFY", fonts)

    val qrBoxSize = 356f
    val qrBoxX = left
    val qrBoxY = oy + 158f
    drawRoundedRect(canvas, qrBoxX, qrBoxY, qrBoxSize, qrBoxSize, 30f, 0xFFFFFFFF.toInt())
    val qrBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LINE
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    canvas.drawRoundRect(RectF(qrBoxX, qrBoxY, qrBoxX + qrBoxSize, qrBoxY + qrBoxSize), 30f, 30f, qrBorder)

    val pad = 24f
    if (qr != null) {
        canvas.save()
        canvas.clipPath(roundedPath(qrBoxX + pad, qrBoxY + pad, qrBoxSize - pad * 2f, qrBoxSize - pad * 2f, 20f))
        val qrPaint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }
        canvas.drawBitmap(
            qr,
            null,
            RectF(qrBoxX + pad, qrBoxY + pad, qrBoxX + qrBoxSize - pad, qrBoxY + qrBoxSize - pad),
            qrPaint,
        )
        canvas.restore()
    } else {
        val missingPaint = textPaint(MUTED, 22f, fonts.bodySemi).apply { textAlign = Paint.Align.CENTER }
        drawTextCenteredY(canvas, "QR unavailable", qrBoxX + qrBoxSize / 2f, qrBoxY + qrBoxSize / 2f, missingPaint)
    }

    val colX = left + qrBoxSize + 36f
    val colW = right - colX
    val lastBaseline = drawNameBlock(canvas, data.fullName, colX, oy + 162f, colW, 2, 44f, 30f, INK, fonts.displayBold)
    val regBase = lastBaseline + 42f
    val regPaint = textPaint(MUTED, 26f, fonts.mono)
    canvas.drawText(truncateText(data.regNo, regPaint, colW), colX, regBase, regPaint)

    val descPaint = textPaint(INK_2, 23f, fonts.body)
    val description = fitLines(
        "Show this code to your CR, LR or faculty to verify your registration number.",
        descPaint,
        colW,
        4,
    )
    var cursorY = regBase + 46f
    description.forEach { line ->
        canvas.drawText(line, colX, cursorY, descPaint)
        cursorY += 33f
    }

    val notePaint = textPaint(MUTED, 18f, fonts.body)
    val note = fitLines(
        "Contains only your register number and updates automatically if it changes.",
        notePaint,
        colW,
        2,
    )
    cursorY += 8f
    note.forEach { line ->
        canvas.drawText(line, colX, cursorY, notePaint)
        cursorY += 26f
    }
}

/** Render both sides of the student ID card into one portrait PNG bitmap. */
fun renderStudentIdCard(context: Context, data: StudentIdCardRenderData): Bitmap {
    val fonts = loadFonts(context)
    val bitmap = Bitmap.createBitmap(STUDENT_ID_IMAGE_WIDTH, STUDENT_ID_IMAGE_HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(PAPER)

    drawFrontCard(canvas, 70f, data, data.photoBitmap, fonts)
    drawBackCard(canvas, 770f, data, data.qrBitmap, fonts)

    val footerPaint = textPaint(MUTED, 20f, fonts.bodyMedium).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText(
        "Student Attendance  \u00B7  Student ID card  \u00B7  ${data.regNo}",
        STUDENT_ID_IMAGE_WIDTH / 2f,
        1496f,
        footerPaint,
    )
    return bitmap
}

/** Save the PNG into the app's shareable Documents/exports folder and return it. */
fun saveStudentIdCardToAppStorage(context: Context, bitmap: Bitmap, regNo: String): File {
    val file = File(exportsDir(context), studentIdFileName(regNo))
    FileOutputStream(file).use { out ->
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
            throw IOException("Could not create the image.")
        }
    }
    return file
}

/**
 * Save the PNG into the shared Pictures collection on Android 10+. Returns false
 * on older versions (callers fall back to app storage) or if the insert fails.
 */
fun saveStudentIdCardToGallery(context: Context, bitmap: Bitmap, regNo: String): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, studentIdFileName(regNo))
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Student Attendance")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = try {
        resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    } catch (_: Throwable) {
        null
    } ?: return false
    return try {
        val stream = resolver.openOutputStream(uri) ?: throw IOException("Could not open the image destination.")
        stream.use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw IOException("Could not encode the image.")
            }
        }
        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
        true
    } catch (_: Throwable) {
        try {
            resolver.delete(uri, null, null)
        } catch (_: Throwable) {
        }
        false
    }
}
