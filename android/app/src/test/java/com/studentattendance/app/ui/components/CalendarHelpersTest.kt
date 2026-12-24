package com.studentattendance.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarHelpersTest {
    @Test
    fun monthBoundsHandlesLeapFebruaryAndNormalMonths() {
        assertEquals("2024-02-01" to "2024-02-29", monthBounds("2024-02"))
        assertEquals("2026-02-01" to "2026-02-28", monthBounds("2026-02"))
        assertEquals("2026-12-01" to "2026-12-31", monthBounds("2026-12"))
        assertEquals("2026-04-01" to "2026-04-30", monthBounds("2026-04"))
    }

    @Test
    fun addMonthsRollsAcrossYearBoundaries() {
        assertEquals("2026-01", addMonths("2025-12", 1))
        assertEquals("2025-12", addMonths("2026-01", -1))
        assertEquals("2027-03", addMonths("2026-12", 3))
        assertEquals("2026-07", addMonths("2024-07", 24))
        assertEquals("2026-12", addMonths("2026-12", 0))
    }

    @Test
    fun monthLabelFormatsMonthAndYear() {
        assertEquals("January 2026", monthLabel("2026-01"))
        assertEquals("December 2026", monthLabel("2026-12"))
        assertEquals("July 2024", monthLabel("2024-07"))
    }

    @Test
    fun invalidMonthFallsBackWithoutThrowing() {
        // Fallback is the current month; assert the shape rather than a fixed date.
        val label = monthLabel("not-a-month")
        assertEquals(true, Regex("^[A-Z][a-z]+ \\d{4}$").matches(label))
        val bounds = monthBounds("bad")
        assertEquals(true, bounds.first.endsWith("-01"))
        assertEquals(true, !bounds.second.endsWith("-01") || bounds.second.substringBeforeLast("-") != bounds.first.substringBeforeLast("-"))
    }
}
