package com.studentattendance.app.ui.screens

import com.studentattendance.app.data.SubjectAttendance
import com.studentattendance.app.ui.screens.student.orderedSubjects
import org.junit.Assert.assertEquals
import org.junit.Test

class SubjectOrderTest {
    private fun subject(code: String, total: Int, attended: Int = 0) = SubjectAttendance(
        subjectId = code,
        name = "Subject $code",
        code = code,
        total = total,
        attended = attended,
        missed = total - attended,
    )

    @Test
    fun subjectsWithHeldClassesComeFirst_busiestFirst() {
        val input = listOf(
            subject("CS304", total = 0),
            subject("CS301", total = 3, attended = 2),
            subject("CS302", total = 0),
            subject("CS303", total = 5, attended = 5),
            subject("CS305", total = 3, attended = 1),
        )
        val ordered = orderedSubjects(input).map { it.code }
        assertEquals(listOf("CS303", "CS301", "CS305", "CS302", "CS304"), ordered)
    }

    @Test
    fun emptyAndSingleListsAreUnchanged() {
        assertEquals(emptyList<SubjectAttendance>(), orderedSubjects(emptyList()))
        val one = listOf(subject("CS301", total = 0))
        assertEquals(one, orderedSubjects(one))
    }

    @Test
    fun orderingDoesNotDropOrDuplicateSubjects() {
        val input = listOf(
            subject("B", total = 0),
            subject("A", total = 2),
            subject("C", total = 2),
            subject("D", total = 0),
        )
        val ordered = orderedSubjects(input)
        assertEquals(input.size, ordered.size)
        assertEquals(input.map { it.code }.toSet(), ordered.map { it.code }.toSet())
    }
}
