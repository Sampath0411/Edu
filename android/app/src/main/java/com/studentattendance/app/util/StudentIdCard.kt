package com.studentattendance.app.util

import java.util.Locale

/** Prefix encoded in every student's personal QR code. */
const val STUDENT_ID_QR_PREFIX = "student-attendance:student:"

/** Shared dimensions (px) for the exported two-sided student ID PNG. */
const val STUDENT_ID_IMAGE_WIDTH = 1200
const val STUDENT_ID_IMAGE_HEIGHT = 1540

/** Payload for a student's personal QR code: `student-attendance:student:<reg_no>`. */
fun studentIdQrPayload(regNo: String): String = "$STUDENT_ID_QR_PREFIX$regNo"

private fun safeCardFilePart(input: String): String = input.trim()
    .replace(Regex("[^a-zA-Z0-9._-]+"), "-")
    .replace(Regex("-+"), "-")
    .trim('-')
    .lowercase(Locale.US)

/** File name used when saving or sharing the two-sided student ID PNG. */
fun studentIdFileName(regNo: String): String {
    val safe = safeCardFilePart(regNo)
    return "student-id-${safe.ifEmpty { "student" }}.png"
}

/** Per-profile file name for the optional, local-only ID card photo. */
fun studentIdPhotoFileName(profileId: String): String {
    val safe = safeCardFilePart(profileId)
    return "photo-${safe.ifEmpty { "student" }}.jpg"
}

/** First letters of the first two names for the ID card initials tile. */
fun studentIdInitials(fullName: String): String = initialsOf(fullName).ifEmpty { "?" }
