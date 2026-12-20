package com.studentattendance.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// --- Attendance maths (mirrors src/lib/attendance.ts and DB formulas) --------

enum class RiskState { NEUTRAL, SAFE, WARNING, DANGER }

data class Thresholds(val danger: Double = 75.0, val warning: Double = 80.0)

fun clampThreshold(value: Double, min: Double, max: Double): Double =
    if (!value.isFinite()) min else min(max, max(min, value))

fun canSkip(attended: Int, total: Int, thresholdPercent: Int): Int {
    val a = max(0, attended)
    val t = max(0, total)
    val threshold = thresholdPercent.coerceIn(1, 100)
    if (t <= 0 || a <= 0) return 0
    val numerator = a * 100 - threshold * t
    if (numerator <= 0) return 0
    return floor(numerator.toDouble() / threshold).toInt()
}

fun mustAttend(attended: Int, total: Int, thresholdPercent: Int): Int {
    val a = max(0, attended)
    val t = max(0, total)
    val threshold = thresholdPercent.coerceIn(1, 100)
    if (t <= 0) return 0
    if (a >= t) return 0
    if (threshold >= 100) return t - a
    val numerator = threshold * t - a * 100
    if (numerator <= 0) return 0
    val denominator = 100 - threshold
    return ceil(numerator.toDouble() / denominator).toInt()
}

fun attendancePercent(attended: Int, total: Int): Double? =
    if (total <= 0) null else (attended.toDouble() / total) * 100.0

fun attendancePercentRounded(attended: Int, total: Int): Double? =
    if (total <= 0) null else (attended * 1000.0 / total).roundToInt() / 10.0

fun riskState(attended: Int, total: Int, thresholds: Thresholds = Thresholds()): RiskState {
    val a = max(0, attended)
    val t = max(0, total)
    if (t <= 0) return RiskState.NEUTRAL
    val danger = clampThreshold(thresholds.danger, 0.0, 100.0)
    val warning = max(danger, clampThreshold(thresholds.warning, 0.0, 100.0))
    if (a * 100.0 < danger * t) return RiskState.DANGER
    if (a * 100.0 < warning * t) return RiskState.WARNING
    return RiskState.SAFE
}

fun riskStateForSession(status: String, excusedCountsPresent: Boolean = true): RiskState {
    if (status == "present") return RiskState.SAFE
    if (excusedCountsPresent && (status == "od" || status == "medical")) return RiskState.SAFE
    return RiskState.DANGER
}

fun countsAsAttended(status: String, excusedCountsPresent: Boolean = true): Boolean =
    status == "present" || (excusedCountsPresent && (status == "od" || status == "medical"))

data class AttendanceSummary(
    val attended: Int,
    val total: Int,
    val missed: Int,
    val percent: Double?,
    val state: RiskState,
    val canSkip: Int,
    val mustAttend: Int,
    val toSafe: Int,
)

fun summarise(attended: Int, total: Int, thresholds: Thresholds = Thresholds()): AttendanceSummary {
    val a = max(0, attended)
    val t = max(0, total)
    val state = riskState(a, t, thresholds)
    val dangerInt = thresholds.danger.roundToInt().coerceIn(1, 100)
    val warningInt = thresholds.warning.roundToInt().coerceIn(1, 100)
    return AttendanceSummary(
        attended = a,
        total = t,
        missed = max(0, t - a),
        percent = attendancePercentRounded(a, t),
        state = state,
        canSkip = if (state == RiskState.NEUTRAL) 0 else canSkip(a, t, dangerInt),
        mustAttend = if (state == RiskState.DANGER) mustAttend(a, t, dangerInt) else 0,
        toSafe = if (state == RiskState.WARNING) mustAttend(a, t, warningInt) else 0,
    )
}

fun formatPercent(percent: Double?): String {
    if (percent == null) return "-"
    val rounded = (percent * 10).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) "${rounded.toInt()}%" else String.format(Locale.US, "%.1f%%", rounded)
}

fun statusHeadline(summary: AttendanceSummary, danger: Int = 75, warning: Int = 80): String = when (summary.state) {
    RiskState.NEUTRAL -> "No classes held yet"
    RiskState.SAFE -> if (summary.canSkip > 0)
        "You can skip ${summary.canSkip} more ${if (summary.canSkip == 1) "class" else "classes"}"
    else "You're safe, but don't skip the next class"
    RiskState.WARNING ->
        "You're above $danger% - attend the next ${summary.toSafe} ${if (summary.toSafe == 1) "class" else "classes"} to reach the safe band ($warning%)"
    RiskState.DANGER ->
        "Attend the next ${summary.mustAttend} ${if (summary.mustAttend == 1) "class" else "classes"} to reach $danger%"
}

fun statusLabel(status: String): String = when (status) {
    "present" -> "Present"
    "absent" -> "Absent"
    "od" -> "On duty"
    "medical" -> "Medical"
    else -> status.replaceFirstChar { it.uppercase() }
}

// --- Dates (college timezone aware) -----------------------------------------

val WEEKDAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
val WEEKDAYS_SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
val MONTHS = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
val ISO_DATE_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

fun zoneOf(timezone: String): ZoneId = try {
    ZoneId.of(timezone)
} catch (_: Throwable) {
    ZoneId.systemDefault()
}

fun todayIn(timezone: String, at: Instant = Instant.now()): String =
    at.atZone(zoneOf(timezone)).toLocalDate().toString()

fun timeIn(timezone: String, at: Instant = Instant.now()): String {
    val t = at.atZone(zoneOf(timezone)).toLocalTime()
    return String.format(Locale.US, "%02d:%02d", t.hour, t.minute)
}

fun isValidIsoDate(value: String?): Boolean {
    if (value == null || !ISO_DATE_RE.matches(value)) return false
    return try {
        LocalDate.parse(value).toString() == value
    } catch (_: DateTimeParseException) {
        false
    }
}

fun parseIsoDate(iso: String): LocalDate = LocalDate.parse(iso)

fun addDays(iso: String, days: Long): String = parseIsoDate(iso).plusDays(days).toString()

fun isoDayOfWeek(iso: String): Int = parseIsoDate(iso).dayOfWeek.value // Monday=1 .. Sunday=7

fun startOfWeek(iso: String): String = addDays(iso, -(isoDayOfWeek(iso) - 1).toLong())

fun endOfWeek(iso: String): String = addDays(startOfWeek(iso), 6)

fun dateRange(from: String, to: String): List<String> {
    val out = mutableListOf<String>()
    var cursor = from
    var guard = 0
    while (cursor <= to && guard < 400) {
        out.add(cursor)
        cursor = addDays(cursor, 1)
        guard++
    }
    return out
}

fun formatDate(iso: String, style: String = "medium"): String {
    if (!isValidIsoDate(iso)) return iso
    val date = parseIsoDate(iso)
    val day = date.dayOfMonth
    val month = date.monthValue - 1
    val dow = date.dayOfWeek.value - 1
    return when (style) {
        "short" -> "$day ${MONTHS[month].take(3)}"
        "long" -> "${WEEKDAYS[dow]}, $day ${MONTHS[month]} ${date.year}"
        "weekday" -> "${WEEKDAYS_SHORT[dow]}, $day ${MONTHS[month].take(3)}"
        else -> "$day ${MONTHS[month].take(3)} ${date.year}"
    }
}

fun relativeDayLabel(iso: String, today: String): String = when (iso) {
    today -> "Today"
    addDays(today, 1) -> "Tomorrow"
    addDays(today, -1) -> "Yesterday"
    else -> formatDate(iso, "short")
}

fun formatTime(time: String?): String {
    if (time.isNullOrBlank()) return ""
    val parts = time.split(":")
    val hours = parts.getOrNull(0)?.toIntOrNull() ?: return time
    val minutes = parts.getOrNull(1)?.toIntOrNull() ?: return time
    val suffix = if (hours >= 12) "pm" else "am"
    val h12 = if (hours % 12 == 0) 12 else hours % 12
    return "$h12:${String.format(Locale.US, "%02d", minutes)} $suffix"
}

fun toTimeInput(time: String?): String = time?.take(5) ?: ""

fun formatTimeRange(start: String?, end: String?): String =
    if (start.isNullOrBlank() || end.isNullOrBlank()) "" else "${formatTime(start)} - ${formatTime(end)}"

fun greetingFor(timezone: String, at: Instant = Instant.now()): String {
    val hour = timeIn(timezone, at).take(2).toIntOrNull() ?: 0
    return when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}

fun formatTimestamp(ts: String, timezone: String): String {
    val instant = parseTimestamp(ts) ?: return ts
    return try {
        val zdt = instant.atZone(zoneOf(timezone))
        val fmt = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH)
        zdt.format(fmt).replace("AM", "am").replace("PM", "pm")
    } catch (_: Throwable) {
        ts
    }
}

fun timeAgo(ts: String, now: Instant = Instant.now()): String {
    val then = parseTimestamp(ts) ?: return ""
    val diff = max(0L, now.toEpochMilli() - then.toEpochMilli())
    val minutes = diff / 60000
    if (minutes < 1) return "just now"
    if (minutes < 60) return "$minutes min ago"
    val hours = minutes / 60
    if (hours < 24) return "$hours hr ago"
    val days = hours / 24
    if (days < 7) return "$days day${if (days == 1L) "" else "s"} ago"
    return formatDate(then.atZone(ZoneOffset.UTC).toLocalDate().toString(), "short")
}

fun parseTimestamp(value: String?): Instant? {
    if (value.isNullOrBlank()) return null
    return try {
        Instant.parse(value)
    } catch (_: Throwable) {
        try {
            OffsetDateTime.parse(value).toInstant()
        } catch (_: Throwable) {
            try {
                ZonedDateTime.parse(value).toInstant()
            } catch (_: Throwable) {
                null
            }
        }
    }
}

data class MonthCell(val iso: String?, val day: Int?)

fun monthGrid(year: Int, monthIndex: Int): List<MonthCell> {
    val first = LocalDate.of(year, monthIndex + 1, 1)
    val firstDow = first.dayOfWeek.value // Mon=1
    val daysInMonth = first.lengthOfMonth()
    val cells = mutableListOf<MonthCell>()
    repeat(firstDow - 1) { cells.add(MonthCell(null, null)) }
    for (d in 1..daysInMonth) {
        val iso = String.format(Locale.US, "%04d-%02d-%02d", year, monthIndex + 1, d)
        cells.add(MonthCell(iso, d))
    }
    while (cells.size % 7 != 0) cells.add(MonthCell(null, null))
    return cells
}

// --- Validation (mirrors src/lib/validation.ts) -----------------------------

val REG_NO_RE = Regex("^[A-Z0-9][A-Z0-9._-]{2,31}$")
val EMAIL_RE = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
val TIME_RE = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

fun normalizeRegNo(input: String): String = input.trim().uppercase(Locale.US)
fun formatRegNo(input: String): String = input.trim().uppercase(Locale.US)
fun normalizeName(input: String): String = input.trim().replace(Regex("\\s+"), " ")
fun normalizeEmail(input: String): String = input.trim().lowercase(Locale.US)

fun loginEmail(regNo: String): String = "${normalizeRegNo(regNo).lowercase(Locale.US)}@students.student-attendance.local"

fun validateRegNo(input: String): String? {
    val regNo = normalizeRegNo(input)
    if (regNo.isEmpty()) return "Enter your register number."
    if (!REG_NO_RE.matches(regNo)) {
        return "Register numbers are 3-32 characters: letters, digits, dot, underscore or hyphen."
    }
    return null
}

data class PasswordCheck(
    val minLength: Boolean,
    val lower: Boolean,
    val upper: Boolean,
    val digit: Boolean,
    val symbol: Boolean,
) {
    val allOk: Boolean get() = minLength && lower && upper && digit && symbol
}

fun checkPassword(password: String): PasswordCheck = PasswordCheck(
    minLength = password.length >= 12,
    lower = password.any { it in 'a'..'z' },
    upper = password.any { it in 'A'..'Z' },
    digit = password.any { it.isDigit() },
    symbol = password.any { !it.isLetterOrDigit() },
)

fun validateNewPassword(password: String): String? {
    val checks = checkPassword(password)
    if (!checks.minLength) return "Use at least 12 characters."
    if (!checks.lower || !checks.upper) return "Include both uppercase and lowercase letters."
    if (!checks.digit) return "Include at least one number."
    if (!checks.symbol) return "Include at least one symbol (for example ! or #)."
    return null
}

data class PasswordStrength(val score: Int, val label: String)

fun passwordStrength(password: String): PasswordStrength {
    val checks = checkPassword(password)
    if (password.isEmpty()) return PasswordStrength(0, "Empty")
    var score = 0
    if (checks.minLength) score += 1
    if (checks.lower && checks.upper) score += 1
    if (checks.digit) score += 1
    if (checks.symbol && password.length >= 14) score += 1
    val labels = listOf("Too weak", "Weak", "Fair", "Good", "Strong")
    return PasswordStrength(score, labels[score])
}

fun validateEmail(input: String, required: Boolean = false): String? {
    val email = normalizeEmail(input)
    if (email.isEmpty()) return if (required) "Enter an email address." else null
    if (email.length > 254 || !EMAIL_RE.matches(email)) return "That email address does not look right."
    return null
}

fun validateReason(input: String, min: Int = 3): String? {
    val value = input.trim()
    if (value.length < min) return "Give a short reason (at least $min characters)."
    if (value.length > 500) return "Keep the reason under 500 characters."
    return null
}

fun validateTimeRange(start: String, end: String): String? {
    if (start.isEmpty() && end.isEmpty()) return null
    if (start.isEmpty() || end.isEmpty()) return "Enter both the start and end time, or leave both empty."
    if (!TIME_RE.matches(start) || !TIME_RE.matches(end)) return "Use HH:MM for times."
    if (end <= start) return "The end time must be after the start time."
    return null
}

fun validateImportRow(regNoRaw: String, fullNameRaw: String, contactEmailRaw: String): String? {
    val regNo = normalizeRegNo(regNoRaw)
    val name = normalizeName(fullNameRaw)
    if (regNo.isEmpty()) return "Register number is missing."
    if (!REG_NO_RE.matches(regNo)) return "Register number must be 3-32 characters (A-Z, 0-9, . _ -)."
    if (name.length < 2 || name.length > 120) return "Full name must be 2-120 characters."
    return validateEmail(contactEmailRaw)
}

fun friendlyAuthError(error: Throwable): String {
    val raw = (error.message ?: "").trim()
    if (raw.isEmpty()) return "Sign-in failed. Please try again."
    val lower = raw.lowercase(Locale.US)
    return when {
        "invalid login credentials" in lower || "invalid_credentials" in lower -> "Incorrect register number or password."
        "too many" in lower || "locked" in lower || "try again in" in lower -> raw
        "email not confirmed" in lower || "not confirmed" in lower -> "Your account is not active yet. Ask your admin to check it."
        "rate limit" in lower || "too many requests" in lower -> "Too many attempts right now. Wait a minute and try again."
        "failed to fetch" in lower || "network" in lower || "fetch failed" in lower || "could not reach" in lower ->
            "Could not reach the server. Check your connection and try again."
        else -> raw
    }
}

fun errorMessage(error: Throwable?, fallback: String = "Something went wrong. Please try again."): String {
    val msg = error?.message?.trim()
    return if (!msg.isNullOrEmpty()) msg else fallback
}

// Student sessions last 3 minutes after sign-in.
const val STUDENT_SESSION_MS = 3 * 60 * 1000L

fun formatSessionRemaining(ms: Long): String {
    val totalSeconds = max(0L, ceil(ms / 1000.0).toLong())
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "$minutes:${String.format(Locale.US, "%02d", seconds)}"
}

fun initialsOf(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2).map { it.first().uppercaseChar() }.joinToString("")
