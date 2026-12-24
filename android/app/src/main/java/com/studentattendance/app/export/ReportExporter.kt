package com.studentattendance.app.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.studentattendance.app.data.AuditLogEntry
import com.studentattendance.app.data.SectionReport
import com.studentattendance.app.data.TempCredentials
import com.studentattendance.app.util.RiskState
import com.studentattendance.app.util.Thresholds
import com.studentattendance.app.util.attendancePercentRounded
import com.studentattendance.app.util.formatDate
import com.studentattendance.app.util.formatPercent
import com.studentattendance.app.util.riskState
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ReportExportMeta(
    val sectionName: String,
    val from: String,
    val to: String,
    val threshold: Int,
    val warningThreshold: Int,
    val generatedBy: String? = null,
)

data class ReportCellView(
    val subjectId: String,
    val attended: Int,
    val total: Int,
    val percent: Double?,
    val state: RiskState,
)

data class ReportRowView(
    val regNo: String,
    val fullName: String,
    val attended: Int,
    val total: Int,
    val percent: Double?,
    val state: RiskState,
    val cells: List<ReportCellView>,
)

data class ReportMatrixView(
    val subjects: List<com.studentattendance.app.data.ReportSubject>,
    val rows: List<ReportRowView>,
)

fun reportMatrix(report: SectionReport, meta: ReportExportMeta): ReportMatrixView {
    val thresholds = Thresholds(meta.threshold.toDouble(), meta.warningThreshold.toDouble())
    val cellByKey = report.matrix.associateBy { "${it.studentId}:${it.subjectId}" }
    val rows = report.students.map { student ->
        val overallPct = attendancePercentRounded(student.attended, student.total)
        val cells = report.subjects.map { subject ->
            val cell = cellByKey["${student.studentId}:${subject.subjectId}"]
            val attended = cell?.attended ?: 0
            val total = cell?.total ?: 0
            ReportCellView(
                subjectId = subject.subjectId,
                attended = attended,
                total = total,
                percent = attendancePercentRounded(attended, total),
                state = riskState(attended, total, thresholds),
            )
        }
        ReportRowView(
            regNo = student.regNo,
            fullName = student.fullName,
            attended = student.attended,
            total = student.total,
            percent = overallPct,
            state = riskState(student.attended, student.total, thresholds),
            cells = cells,
        )
    }
    return ReportMatrixView(report.subjects, rows)
}

fun safeFilename(input: String): String = input.trim()
    .replace(Regex("[^a-zA-Z0-9._-]+"), "-")
    .replace(Regex("-+"), "-")
    .trim('-')
    .lowercase(Locale.US)

fun exportsDir(context: Context): File {
    val base = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
    val dir = File(base, "exports")
    if (!dir.exists()) dir.mkdirs()
    return dir
}

fun shareFile(context: Context, file: File, mime: String) {
    val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = android.content.ClipData.newRawUri(file.name, uri)
    }
    val chooser = Intent.createChooser(intent, "Share ${file.name}").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}

/** Temporary credentials live in the cache so the OS can reclaim them and they stay short-lived. */
private fun credentialsDir(context: Context): File {
    val dir = File(context.cacheDir, "exports")
    if (!dir.exists()) dir.mkdirs()
    val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
    try {
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.contains("credentials", ignoreCase = true) && f.lastModified() < cutoff) {
                f.delete()
            }
        }
    } catch (_: Throwable) {
    }
    return dir
}

fun exportCredentialsCsv(context: Context, rows: List<TempCredentials>, filenameBase: String): File {
    val escaped = rows.map { r ->
        listOf(
            r.regNo,
            r.fullName,
            r.tempPassword,
            "${r.regNo.lowercase(Locale.US)}@students.student-attendance.local",
        ).joinToString(",") { csvEscape(it) }
    }
    val csv = "\uFEFF" + (listOf("Register number,Full name,Temporary password,Sign-in email") + escaped).joinToString("\r\n") + "\r\n"
    val file = File(credentialsDir(context), "${safeFilename(filenameBase).ifEmpty { "credentials" }}.csv")
    file.writeText(csv, Charsets.UTF_8)
    return file
}

fun exportAuditLogCsv(context: Context, rows: List<AuditLogEntry>, filenameBase: String): File {
    val header = listOf(
        "Time", "Kind", "Actor reg no", "Actor", "Section", "Student reg no", "Student",
        "Subject", "Session date", "Period", "Old", "New", "Reason", "Details",
    )
    val lines = mutableListOf(header.joinToString(",") { csvEscape(it) })
    rows.forEach { row ->
        val cells = listOf(
            row.occurredAt,
            row.kind,
            row.actorRegNo ?: "",
            row.actorName ?: "",
            row.sectionName ?: "",
            row.studentRegNo ?: "",
            row.studentName ?: "",
            row.subjectName ?: "",
            row.sessionDate ?: "",
            row.periodNo?.toString() ?: "",
            row.oldStatus ?: "",
            row.newStatus ?: "",
            row.reason ?: "",
            row.details?.toString() ?: "{}",
        )
        lines.add(cells.joinToString(",") { csvEscape(it) })
    }
    val csv = "\uFEFF" + lines.joinToString("\r\n") + "\r\n"
    val file = File(exportsDir(context), "${safeFilename(filenameBase).ifEmpty { "audit-log" }}.csv")
    file.writeText(csv, Charsets.UTF_8)
    return file
}

fun templateCsv(context: Context): File {
    val file = File(exportsDir(context), "student-attendance-import-template.csv")
    file.writeText(
        "\uFEFFreg_no,full_name,contact_email\r\n22CS001,Aarav Mehta,aarav.mehta@example.com\r\n22CS002,Diya Sharma,diya.sharma@example.com\r\n",
        Charsets.UTF_8,
    )
    return file
}

private fun csvEscape(value: String): String {
    // Neutralize spreadsheet formula injection: cells starting with = + - @ (or tab/CR)
    // are prefixed with an apostrophe so Excel/Sheets treat them as plain text.
    val first = value.firstOrNull()
    val safe = if (first != null && first in "=+-@\t\r") "'$value" else value
    return if (safe.any { it == ',' || it == '"' || it == '\r' || it == '\n' } || safe != safe.trim()) {
        "\"" + safe.replace("\"", "\"\"") + "\""
    } else safe
}

// --- Excel (.xlsx) writer ---------------------------------------------------

private sealed interface XCell {
    data class Str(val value: String) : XCell
    data class Num(val value: Double) : XCell
}

private class XlsxBuilder {
    private data class Sheet(val name: String, val rows: List<List<XCell>>, val widths: List<Double>)

    private val sheets = mutableListOf<Sheet>()
    fun sheet(name: String, rows: List<List<XCell>>, widths: List<Double> = emptyList()) {
        sheets.add(Sheet(name, rows, widths))
    }

    private fun colName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = n / 26 - 1
        }
        return sb.toString()
    }

    private fun xmlEscape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
        .filter { it == '\n' || it == '\t' || it == '\r' || it.code >= 0x20 }

    private fun sheetXml(sheet: Sheet): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        if (sheet.widths.isNotEmpty()) {
            sb.append("<cols>")
            sheet.widths.forEachIndexed { i, w ->
                sb.append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>")
            }
            sb.append("</cols>")
        }
        sb.append("<sheetData>")
        sheet.rows.forEachIndexed { r, row ->
            sb.append("<row r=\"${r + 1}\">")
            row.forEachIndexed { c, cell ->
                val ref = "${colName(c)}${r + 1}"
                when (cell) {
                    is XCell.Str -> {
                        if (cell.value.isNotEmpty()) {
                            sb.append("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlEscape(cell.value)}</t></is></c>")
                        }
                    }
                    is XCell.Num -> sb.append("<c r=\"$ref\"><v>${cell.value}</v></c>")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    fun write(file: File) {
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val sheetOverrides = sheets.indices.joinToString("") { i ->
                "<Override PartName=\"/xl/worksheets/sheet${i + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
            }
            put(
                "[Content_Types].xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                    sheetOverrides +
                    "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
                    "</Types>",
            )
            put(
                "_rels/.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
                    "</Relationships>",
            )
            val sheetEntries = sheets.mapIndexed { i, s -> "<sheet name=\"${xmlEscape(s.name.take(31))}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("")
            put(
                "xl/workbook.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                    "<sheets>$sheetEntries</sheets></workbook>",
            )
            val relEntries = sheets.indices.joinToString("") { i ->
                "<Relationship Id=\"rId${i + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${i + 1}.xml\"/>"
            } + "<Relationship Id=\"rId${sheets.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
            put(
                "xl/_rels/workbook.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">$relEntries</Relationships>",
            )
            put(
                "xl/styles.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                    "<fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
                    "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>" +
                    "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
                    "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
                    "<cellXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/></cellXfs>" +
                    "</styleSheet>",
            )
            sheets.forEachIndexed { i, s -> put("xl/worksheets/sheet${i + 1}.xml", sheetXml(s)) }
        }
    }
}

fun exportReportExcel(context: Context, report: SectionReport, meta: ReportExportMeta): File {
    val matrix = reportMatrix(report, meta)
    val wb = XlsxBuilder()
    val header = listOf(
        XCell.Str("Reg no"),
        XCell.Str("Name"),
    ) + matrix.subjects.map { XCell.Str(it.code) } + listOf(
        XCell.Str("Attended / held"),
        XCell.Str("Overall"),
        XCell.Str("Status"),
    )
    val rows = mutableListOf<List<XCell>>()
    rows.add(listOf(XCell.Str("Attendance report - ${meta.sectionName}")))
    rows.add(
        listOf(
            XCell.Str(
                "${formatDate(meta.from, "medium")} to ${formatDate(meta.to, "medium")} · Minimum ${meta.threshold}% · Warning below ${meta.warningThreshold}% · OD/medical counted as present",
            ),
        ),
    )
    rows.add(emptyList())
    rows.add(header)
    matrix.rows.forEach { row ->
        rows.add(
            listOf(XCell.Str(row.regNo), XCell.Str(row.fullName)) +
                row.cells.map { cell ->
                    XCell.Str(if (cell.total > 0) "${cell.attended}/${cell.total} (${formatPercent(cell.percent)})" else "-")
                } +
                listOf(
                    XCell.Str("${row.attended}/${row.total}"),
                    XCell.Str(if (row.total > 0) formatPercent(row.percent) else "-"),
                    XCell.Str(statusOf(row.state)),
                ),
        )
    }
    val widths = mutableListOf(14.0, 30.0)
    repeat(matrix.subjects.size) { widths.add(16.0) }
    widths.add(15.0); widths.add(11.0); widths.add(11.0)
    // Pad rows so each column exists.
    wb.sheet("Attendance", rows, widths)

    val summaryRows = mutableListOf<List<XCell>>(
        listOf(
            XCell.Str("Subject"), XCell.Str("Code"), XCell.Str("Held classes"),
            XCell.Str("Marks counted"), XCell.Str("Attended marks"), XCell.Str("Average %"),
        ),
    )
    matrix.subjects.forEach { s ->
        summaryRows.add(
            listOf(
                XCell.Str(s.name), XCell.Str(s.code), XCell.Num(s.heldClasses.toDouble()),
                XCell.Num(s.totalMarks.toDouble()), XCell.Num(s.attendedMarks.toDouble()),
                XCell.Num(s.averagePercentage),
            ),
        )
    }
    wb.sheet("Subjects", summaryRows, listOf(36.0, 12.0, 15.0, 16.0, 16.0, 12.0))
    val file = File(exportsDir(context), "attendance-${safeFilename(meta.sectionName).ifEmpty { "section" }}-${meta.from}-to-${meta.to}.xlsx")
    wb.write(file)
    return file
}

private fun statusOf(state: RiskState): String = when (state) {
    RiskState.SAFE -> "Safe"
    RiskState.WARNING -> "Warning"
    RiskState.DANGER -> "At risk"
    RiskState.NEUTRAL -> "No data"
}

fun exportReportPdf(context: Context, report: SectionReport, meta: ReportExportMeta): File {
    val matrix = reportMatrix(report, meta)
    val doc = PdfDocument()
    val pageW = 842
    val pageH = 595
    val margin = 30f
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(23, 33, 31); textSize = 8.5f }
    val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(23, 33, 31); textSize = 8.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val gray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(90, 102, 99); textSize = 9.5f }
    val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 8.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(23, 33, 31); textSize = 16f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 128, 125); textSize = 8f }
    val headerBg = Paint().apply { color = Color.rgb(14, 114, 104) }
    val linePaint = Paint().apply { color = Color.rgb(216, 208, 191); strokeWidth = 0.5f }
    val dangerPaint = Paint(bold).apply { color = Color.rgb(168, 36, 26) }
    val warningPaint = Paint(body).apply { color = Color.rgb(143, 82, 5) }
    val neutralPaint = Paint(body).apply { color = Color.rgb(120, 128, 125) }

    val subjects = matrix.subjects
    val fixedLeft = 64f
    val overallW = 96f
    val contentWidth = pageW - margin * 2
    var nameW = 150f
    var subjectW = if (subjects.isEmpty()) {
        0f
    } else {
        (contentWidth - fixedLeft - nameW - overallW) / subjects.size
    }
    // With many subjects, give up some width from the name column first, then clamp
    // subject columns so the table never runs past the right margin.
    if (subjects.isNotEmpty() && subjectW < 36f) {
        nameW = 100f
        subjectW = (contentWidth - fixedLeft - nameW - overallW) / subjects.size
    }
    val widths = mutableListOf(fixedLeft, nameW)
    repeat(subjects.size) { widths.add(subjectW.coerceAtLeast(12f)) }
    widths.add(overallW)
    val overflow = widths.sum()
    if (overflow > contentWidth) {
        val scale = contentWidth / overflow
        for (i in widths.indices) widths[i] = widths[i] * scale
    }
    val headers = mutableListOf("Reg no", "Name")
    subjects.forEach { headers.add(it.code) }
    headers.add("Overall")

    var page: PdfDocument.Page? = null
    var canvas: Canvas? = null
    var pageNumber = 0
    var y = 0f

    fun finishCurrentPage() {
        val p = page ?: return
        p.canvas.drawText("Page $pageNumber", pageW - margin - 36f, pageH - 16f, footer)
        p.canvas.drawText("Student Attendance", margin, pageH - 16f, footer)
        doc.finishPage(p)
        page = null
    }

    fun startPage() {
        finishCurrentPage()
        val p = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNumber).create())
        page = p
        canvas = p.canvas
        val c = p.canvas
        if (pageNumber == 1) {
            c.drawText("Attendance report - ${meta.sectionName}", margin, 38f, titlePaint)
            c.drawText(
                "${formatDate(meta.from, "medium")} to ${formatDate(meta.to, "medium")}  ·  Minimum ${meta.threshold}%  ·  Warning below ${meta.warningThreshold}%  ·  OD and medical leave count as present",
                margin, 54f, gray,
            )
            val generated = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.ENGLISH).format(Date()) + (meta.generatedBy?.let { " by $it" } ?: "")
            c.drawText("Generated $generated", margin, 68f, gray)
            y = 84f
        } else {
            c.drawText("Attendance report - ${meta.sectionName} (continued)", margin, 34f, titlePaint)
            y = 50f
        }
        drawHeaderRow(c, headers, widths, margin, y, headerBg, whiteBold)
        y += 22f
    }

    fun newPageIfNeeded(rowHeight: Float = 20f) {
        if (y + rowHeight > pageH - 36f) startPage()
    }

    startPage()
    matrix.rows.forEachIndexed { index, row ->
        newPageIfNeeded()
        val c = canvas!!
        if (index % 2 == 1) {
            val bg = Paint().apply { color = Color.rgb(248, 245, 238) }
            c.drawRect(margin, y - 2f, pageW - margin, y + 16f, bg)
        }
        var x = margin
        c.drawText(ellipsize(row.regNo, bold, widths[0] - 8f), x + 4f, y + 10f, bold)
        x += widths[0]
        c.drawText(ellipsize(row.fullName, body, widths[1] - 8f), x + 4f, y + 10f, body)
        x += widths[1]
        row.cells.forEachIndexed { i, cell ->
            val text = if (cell.total > 0) "${cell.attended}/${cell.total} (${formatPercent(cell.percent)})" else "-"
            val paint = when (cell.state) {
                RiskState.DANGER -> dangerPaint
                RiskState.WARNING -> warningPaint
                RiskState.NEUTRAL -> neutralPaint
                else -> body
            }
            c.drawText(ellipsize(text, paint, widths[2 + i] - 6f), x + 3f, y + 10f, paint)
            x += widths[2 + i]
        }
        val overallText = if (row.total > 0) "${formatPercent(row.percent)} (${row.attended}/${row.total})" else "-"
        val overallPaint = when (row.state) {
            RiskState.DANGER -> dangerPaint
            RiskState.WARNING -> warningPaint
            RiskState.NEUTRAL -> neutralPaint
            else -> bold
        }
        c.drawText(ellipsize(overallText, overallPaint, widths.last() - 6f), x + 3f, y + 10f, overallPaint)
        c.drawLine(margin, y + 17f, pageW - margin, y + 17f, linePaint)
        y += 19f
    }
    finishCurrentPage()

    val file = File(exportsDir(context), "attendance-${safeFilename(meta.sectionName).ifEmpty { "section" }}-${meta.from}-to-${meta.to}.pdf")
    FileOutputStream(file).use { out -> doc.writeTo(out) }
    doc.close()
    return file
}

private fun drawHeaderRow(c: Canvas, headers: List<String>, widths: List<Float>, margin: Float, y: Float, bg: Paint, textPaint: Paint) {
    var x = margin
    val totalW = widths.sum()
    c.drawRect(margin, y, margin + totalW, y + 20f, bg)
    headers.forEachIndexed { i, header ->
        c.drawText(ellipsize(header, textPaint, widths[i] - 8f), x + 4f, y + 13.5f, textPaint)
        x += widths[i]
    }
}

private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
    return text.substring(0, end) + "…"
}
