package com.studentattendance.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentIdCardTest {
    @Test
    fun qrPayloadKeepsTheExistingPrefixAndRegisterNumber() {
        assertEquals("student-attendance:student:325506402123", studentIdQrPayload("325506402123"))
        assertEquals("student-attendance:student:", studentIdQrPayload(""))
    }

    @Test
    fun fileNameIsSafeAndStable() {
        assertEquals("student-id-325506402123.png", studentIdFileName("325506402123"))
        assertEquals("student-id-3255-0640-2123.png", studentIdFileName(" 3255/0640 2123 "))
        assertEquals("student-id-student.png", studentIdFileName(""))
    }

    @Test
    fun photoFileNameIsStableAndSafe() {
        assertEquals("photo-profile-1.jpg", studentIdPhotoFileName("profile-1"))
        assertEquals("photo-student.jpg", studentIdPhotoFileName(""))
        assertTrue(studentIdPhotoFileName("a/b:c").matches(Regex("photo-[a-z0-9._-]+\\.jpg")))
    }

    @Test
    fun initialsFallBackWhenTheNameIsEmpty() {
        assertEquals("AM", studentIdInitials("Aarav Mehta"))
        assertEquals("S", studentIdInitials("Sampath"))
        assertEquals("?", studentIdInitials("   "))
    }

    @Test
    fun exportedImageIsPortrait() {
        assertTrue(STUDENT_ID_IMAGE_HEIGHT > STUDENT_ID_IMAGE_WIDTH)
        assertEquals(1200, STUDENT_ID_IMAGE_WIDTH)
    }
}
