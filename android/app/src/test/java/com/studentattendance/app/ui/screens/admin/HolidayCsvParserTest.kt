package com.studentattendance.app.ui.screens.admin

import com.studentattendance.app.data.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HolidayCsvParserTest {
    private val sections = listOf(
        Section(id = "sec-a", name = "CSE-A", year = 2, department = "CSE"),
        Section(id = "sec-b", name = "CSE-B", year = 2, department = "CSE"),
    )

    @Test
    fun parsesGlobalAndNamedSectionRows() {
        val csv = buildString {
            appendLine("date,title,section")
            appendLine("2026-01-26,Republic Day,")
            appendLine("2026-03-14,Holi,all")
            appendLine("2026-04-10,College closed,\"CSE-A\"")
            appendLine("2026-04-11,Global day,global")
            appendLine("2026-04-12,By id,sec-b")
        }
        val parsed = parseHolidayCsv(csv, sections)
        assertTrue(parsed is HolidayCsvParse.Ok)
        val rows = (parsed as HolidayCsvParse.Ok).rows
        assertEquals(5, rows.size)
        assertEquals(null, rows[0].sectionId)
        assertEquals("All sections", rows[0].sectionLabel)
        assertEquals(null, rows[1].sectionId)
        assertEquals("sec-a", rows[2].sectionId)
        assertEquals("CSE-A", rows[2].sectionLabel)
        assertEquals(4, rows[2].row)
        assertEquals(null, rows[3].sectionId)
        assertEquals("sec-b", rows[4].sectionId)
    }

    @Test
    fun supportsAlternativeHeadersAndQuotedCommas() {
        val csv = "Holiday Date,Holiday Name,Scope\n2026-05-01,\"May Day, campus closed\",CSE-B\n"
        val parsed = parseHolidayCsv(csv, sections)
        assertTrue(parsed is HolidayCsvParse.Ok)
        val row = (parsed as HolidayCsvParse.Ok).rows.single()
        assertEquals("2026-05-01", row.date)
        assertEquals("May Day, campus closed", row.title)
        assertEquals("sec-b", row.sectionId)
    }

    @Test
    fun unknownSectionNameReturnsErrorWithRowNumber() {
        val csv = "date,title,section\n2026-01-26,Republic Day,\n2026-02-01,Unknown day,No Such Section\n"
        val parsed = parseHolidayCsv(csv, sections)
        assertTrue(parsed is HolidayCsvParse.Error)
        val message = (parsed as HolidayCsvParse.Error).message
        assertTrue(message.contains("Row 3"))
        assertTrue(message.contains("No Such Section"))
    }

    @Test
    fun missingRequiredHeaderReturnsError() {
        val parsed = parseHolidayCsv("date,section\n2026-01-26,\n", sections)
        assertTrue(parsed is HolidayCsvParse.Error)
        assertTrue((parsed as HolidayCsvParse.Error).message.contains("date"))
    }

    @Test
    fun emptyCsvAndHeaderOnlyCsvReturnErrors() {
        assertTrue(parseHolidayCsv("   \n", sections) is HolidayCsvParse.Error)
        assertTrue(parseHolidayCsv("date,title,section\n", sections) is HolidayCsvParse.Error)
    }

    @Test
    fun skipsBlankRowsAndRejectsOverLimit() {
        val csv = "date,title,section\n\n2026-01-26,Republic Day,\n\n"
        val parsed = parseHolidayCsv(csv, sections)
        assertTrue(parsed is HolidayCsvParse.Ok)
        assertEquals(1, (parsed as HolidayCsvParse.Ok).rows.size)

        val huge = buildString {
            appendLine("date,title,section")
            repeat(1001) { appendLine("2026-01-${(it % 28) + 1},Day $it,") }
        }
        val over = parseHolidayCsv(huge, sections)
        assertTrue(over is HolidayCsvParse.Error)
    }

    @Test
    fun handlesBomAndCrlfLineEndings() {
        val csv = "\uFEFFdate,title,section\r\n2026-08-15,Independence Day,\r\n"
        val parsed = parseHolidayCsv(csv, sections)
        assertTrue(parsed is HolidayCsvParse.Ok)
        assertEquals(1, (parsed as HolidayCsvParse.Ok).rows.size)
    }
}
