package com.studentattendance.app.util

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream

data class RawImportRow(
    val row: Int,
    val regNo: String,
    val fullName: String,
    val contactEmail: String,
)

data class PreviewImportRow(
    val row: Int,
    val regNo: String,
    val fullName: String,
    val contactEmail: String,
    val error: String?,
)

data class ParsedSheet(val rows: List<RawImportRow>, val truncated: Boolean)

private val HEADER_ALIASES = mapOf(
    "regno" to "reg_no",
    "regnumber" to "reg_no",
    "registrationnumber" to "reg_no",
    "registrationno" to "reg_no",
    "rollno" to "reg_no",
    "rollnumber" to "reg_no",
    "reg" to "reg_no",
    "regid" to "reg_no",
    "fullname" to "full_name",
    "studentname" to "full_name",
    "name" to "full_name",
    "student" to "full_name",
    "contactemail" to "contact_email",
    "email" to "contact_email",
    "emailaddress" to "contact_email",
    "mail" to "contact_email",
    "personalemail" to "contact_email",
)

private fun normalizeHeader(value: String): String = value.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

fun parseStudentSheet(fileName: String, bytes: ByteArray, maxRows: Int = 200): ParsedSheet {
    val lower = fileName.lowercase(Locale.US)
    val isZip = bytes.size > 3 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
    val table: List<List<String>> = when {
        lower.endsWith(".xlsx") || (isZip && !lower.endsWith(".csv") && !lower.endsWith(".txt")) -> parseXlsx(bytes)
        lower.endsWith(".csv") || lower.endsWith(".txt") -> parseCsv(String(bytes, Charsets.UTF_8).removePrefix("\uFEFF"))
        else -> throw Exception("Upload a .csv or .xlsx file. In Excel, use \"Save As\" to create one.")
    }
    return rowsFromTable(table, maxRows)
}

fun rowsFromTable(table: List<List<String>>, maxRows: Int = 200): ParsedSheet {
    val cleaned = table.map { row -> row.map { it.trim() } }
    var start = 0
    while (start < cleaned.size && cleaned[start].all { it.isEmpty() }) start++
    if (start >= cleaned.size) return ParsedSheet(emptyList(), false)

    val firstRow = cleaned[start]
    val mapped = mutableMapOf<String, Int>()
    firstRow.forEachIndexed { index, header ->
        val key = HEADER_ALIASES[normalizeHeader(header)]
        if (key != null && !mapped.containsKey(key)) mapped[key] = index
    }
    val hasHeader = mapped.isNotEmpty()
    val regIdx = if (hasHeader) mapped["reg_no"] ?: 0 else 0
    val nameIdx = if (hasHeader) mapped["full_name"] ?: 1 else 1
    var emailIdx = if (hasHeader) mapped["contact_email"] ?: -1 else 2
    val width = cleaned.maxOfOrNull { it.size } ?: 0
    if (!hasHeader && width <= 2) emailIdx = -1

    val dataRows = if (hasHeader) cleaned.drop(start + 1) else cleaned.drop(start)
    val rows = mutableListOf<RawImportRow>()
    var truncated = false
    dataRows.forEachIndexed { offset, cells ->
        if (cells.all { it.isEmpty() }) return@forEachIndexed
        val sheetRow = start + (if (hasHeader) 2 else 1) + offset
        if (rows.size >= maxRows) {
            truncated = true
            return@forEachIndexed
        }
        rows.add(
            RawImportRow(
                row = sheetRow,
                regNo = normalizeRegNo(cells.getOrElse(regIdx) { "" }),
                fullName = normalizeName(cells.getOrElse(nameIdx) { "" }),
                contactEmail = if (emailIdx >= 0) normalizeEmail(cells.getOrElse(emailIdx) { "" }) else "",
            ),
        )
    }
    return ParsedSheet(rows, truncated)
}

fun previewImportRows(rows: List<RawImportRow>): List<PreviewImportRow> {
    val seen = mutableMapOf<String, Int>()
    return rows.map { row ->
        var error: String? = null
        if (row.regNo.isEmpty()) error = "Register number is missing."
        else if (!REG_NO_RE.matches(row.regNo)) error = "Register number must be 3-32 characters (A-Z, 0-9, . _ -)."
        else if (row.fullName.length < 2 || row.fullName.length > 120) error = "Full name must be 2-120 characters."
        else if (row.contactEmail.isNotEmpty() && (row.contactEmail.length > 254 || !EMAIL_RE.matches(row.contactEmail))) {
            error = "That email address does not look right."
        } else if (seen.containsKey(row.regNo)) {
            error = "Same register number as row ${seen[row.regNo]}."
        }
        if (row.regNo.isNotEmpty() && !seen.containsKey(row.regNo)) seen[row.regNo] = row.row
        PreviewImportRow(row.row, row.regNo, row.fullName, row.contactEmail, error)
    }
}

private fun parseCsv(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var i = 0
    fun pushCell() {
        row.add(cell.toString())
        cell.setLength(0)
    }
    fun pushRow() {
        pushCell()
        // Skip fully empty rows (greedy skipEmptyLines).
        if (row.any { it.isNotBlank() }) rows.add(row)
        row = mutableListOf()
    }
    while (i < text.length) {
        val ch = text[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < text.length && text[i + 1] == '"') {
                    cell.append('"')
                    i++
                } else {
                    inQuotes = false
                }
            } else {
                cell.append(ch)
            }
        } else {
            when (ch) {
                '"' -> if (cell.isEmpty()) inQuotes = true else cell.append(ch)
                ',' -> pushCell()
                '\n' -> pushRow()
                '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    pushRow()
                }
                else -> cell.append(ch)
            }
        }
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) pushRow()
    return rows
}

private fun parseXlsx(bytes: ByteArray): List<List<String>> {
    val entries = mutableMapOf<String, ByteArray>()
    try {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                if (name.startsWith("xl/") && (name.endsWith(".xml") || name.endsWith(".rels"))) {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = zip.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > 12 * 1024 * 1024) throw Exception("That file is too large to import.")
                        out.write(buf, 0, read)
                    }
                    entries[name] = out.toByteArray()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    } catch (e: Exception) {
        throw Exception(e.message ?: "That file could not be read. Use a .csv or .xlsx file.")
    }
    val shared = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
    val sheetName = when {
        entries.containsKey("xl/worksheets/sheet1.xml") -> "xl/worksheets/sheet1.xml"
        else -> entries.keys.firstOrNull { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
    } ?: throw Exception("No worksheet was found in that Excel file.")
    return parseWorksheet(entries[sheetName]!!, shared)
}

private fun parseSharedStrings(bytes: ByteArray): List<String> {
    val result = mutableListOf<String>()
    try {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        val current = StringBuilder()
        var inSi = false
        var inT = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "si" -> { inSi = true; current.setLength(0) }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> if (inT) current.append(parser.text ?: "")
                XmlPullParser.END_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "t" -> inT = false
                        "si" -> { inSi = false; result.add(current.toString()) }
                    }
                }
            }
            event = parser.next()
        }
    } catch (e: Exception) {
        throw Exception("That Excel file could not be read.")
    }
    return result
}

private fun parseWorksheet(bytes: ByteArray, shared: List<String>): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    try {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var currentRow = mutableMapOf<Int, String>()
        var maxCol = -1
        var cellCol = 0
        var cellType = ""
        var inValue = false
        var inInlineText = false
        val cellText = StringBuilder()
        var inRow = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "row" -> {
                            inRow = true
                            currentRow = mutableMapOf()
                            maxCol = -1
                        }
                        "c" -> if (inRow) {
                            val ref = parser.getAttributeValue(null, "r") ?: ""
                            cellCol = columnIndexFromRef(ref)
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                            cellText.setLength(0)
                        }
                        "v" -> if (inRow) inValue = true
                        "t" -> if (inRow) inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineText) cellText.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "v" -> inValue = false
                        "t" -> inInlineText = false
                        "c" -> if (inRow) {
                            val raw = cellText.toString()
                            val value = when (cellType) {
                                "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                                "inlineStr", "str" -> raw
                                "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
                                else -> raw
                            }
                            if (cellCol >= 0) {
                                currentRow[cellCol] = value.trim()
                                if (cellCol > maxCol) maxCol = cellCol
                            }
                        }
                        "row" -> if (inRow) {
                            if (currentRow.isNotEmpty()) {
                                val list = MutableList(maxCol + 1) { "" }
                                currentRow.forEach { (k, v) -> if (k in list.indices) list[k] = v }
                                rows.add(list)
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
    } catch (e: Exception) {
        throw Exception("That Excel file could not be read.")
    }
    return rows
}

private fun columnIndexFromRef(ref: String): Int {
    var col = 0
    var found = false
    for (ch in ref) {
        if (ch in 'A'..'Z') {
            col = col * 26 + (ch - 'A' + 1)
            found = true
        } else if (ch in 'a'..'z') {
            col = col * 26 + (ch - 'a' + 1)
            found = true
        } else if (found) break
    }
    return col - 1
}
