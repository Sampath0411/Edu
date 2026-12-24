package com.studentattendance.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class Profile(
    val id: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    val role: String = "student",
    @SerialName("section_id") val sectionId: String? = null,
    @SerialName("contact_email") val contactEmail: String? = null,
    @SerialName("must_change_password") val mustChangePassword: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
) {
    val isStudent: Boolean get() = role == "student"
    val isRep: Boolean get() = role == "cr" || role == "lr"
    val isAdmin: Boolean get() = role == "admin"
}

@Serializable
data class Section(
    val id: String = "",
    val name: String = "",
    val year: Int = 1,
    val department: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class SectionRep(
    @SerialName("section_id") val sectionId: String = "",
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("rep_type") val repType: String = "CR",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class RepProfile(
    val id: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    @SerialName("contact_email") val contactEmail: String? = null,
    @SerialName("must_change_password") val mustChangePassword: Boolean = false,
)

@Serializable
data class Subject(
    val id: String = "",
    @SerialName("section_id") val sectionId: String = "",
    val name: String = "",
    val code: String = "",
    @SerialName("faculty_name") val facultyName: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class TimetableSlot(
    val id: String = "",
    @SerialName("section_id") val sectionId: String = "",
    @SerialName("subject_id") val subjectId: String = "",
    @SerialName("day_of_week") val dayOfWeek: Int = 1,
    @SerialName("period_no") val periodNo: Int = 1,
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    val room: String? = null,
)

@Serializable
data class Holiday(
    val id: String = "",
    @SerialName("section_id") val sectionId: String? = null,
    val date: String = "",
    val title: String = "",
)

@Serializable
data class SectionNotice(
    val id: String = "",
    @SerialName("section_id") val sectionId: String = "",
    @SerialName("author_id") val authorId: String? = null,
    val title: String = "",
    val body: String = "",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class RepSavedSubject(
    val id: String = "",
    @SerialName("section_id") val sectionId: String = "",
    val name: String = "",
    val code: String = "",
    @SerialName("faculty_name") val facultyName: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class RepSavedSlot(
    @SerialName("slot_id") val slotId: String = "",
    @SerialName("section_id") val sectionId: String = "",
    @SerialName("subject_id") val subjectId: String = "",
    @SerialName("day_of_week") val dayOfWeek: Int = 1,
    @SerialName("period_no") val periodNo: Int = 1,
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    val room: String? = null,
)

@Serializable
data class RepNoticeResult(
    @SerialName("notice_id") val noticeId: String = "",
    val recipients: Int = 0,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AdminNotice(
    val id: String = "",
    @SerialName("section_id") val sectionId: String? = null,
    @SerialName("author_id") val authorId: String? = null,
    val title: String = "",
    val body: String = "",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AdminNoticeResult(
    @SerialName("notice_id") val noticeId: String = "",
    val recipients: Int = 0,
    @SerialName("section_id") val sectionId: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class ClassSession(
    val id: String = "",
    @SerialName("section_id") val sectionId: String = "",
    @SerialName("subject_id") val subjectId: String = "",
    @SerialName("slot_id") val slotId: String? = null,
    val date: String = "",
    @SerialName("period_no") val periodNo: Int = 1,
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("end_time") val endTime: String? = null,
    val room: String? = null,
    val status: String = "held",
    @SerialName("is_substitute") val isSubstitute: Boolean = false,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class AttendanceRecord(
    val id: String = "",
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("student_id") val studentId: String = "",
    val status: String = "present",
    @SerialName("marked_by") val markedBy: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class Dispute(
    val id: String = "",
    @SerialName("record_id") val recordId: String = "",
    @SerialName("student_id") val studentId: String = "",
    val message: String = "",
    val status: String = "pending",
    @SerialName("resolved_by") val resolvedBy: String? = null,
    @SerialName("resolved_at") val resolvedAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class NotificationItem(
    val id: String = "",
    @SerialName("profile_id") val profileId: String = "",
    val type: String = "general",
    val title: String = "",
    val body: String = "",
    val link: String? = null,
    val data: JsonElement? = null,
    @SerialName("read_at") val readAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class NotificationPreference(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("daily_reminder") val dailyReminder: Boolean = false,
    @SerialName("email_fallback") val emailFallback: Boolean = true,
)

@Serializable
data class AppSettings(
    @SerialName("attendance_threshold") val attendanceThreshold: Int = 75,
    @SerialName("warning_threshold") val warningThreshold: Int = 80,
    @SerialName("excused_counts_present") val excusedCountsPresent: Boolean = true,
    val timezone: String = "Asia/Kolkata",
    @SerialName("daily_reminder_time") val dailyReminderTime: String = "07:00",
    @SerialName("suspicious_window_days") val suspiciousWindowDays: Int = 30,
    @SerialName("student_session_timeout_enabled") val studentSessionTimeoutEnabled: Boolean = true,
)

@Serializable
data class SettingRow(val key: String = "", val value: JsonElement? = null)

// --- RPC payloads ----------------------------------------------------------

@Serializable
data class SubjectAttendance(
    @SerialName("subject_id") val subjectId: String = "",
    val name: String = "",
    val code: String = "",
    @SerialName("is_current") val isCurrent: Boolean = true,
    val total: Int = 0,
    val attended: Int = 0,
    val missed: Int = 0,
)

@Serializable
data class Counts(val total: Int = 0, val attended: Int = 0, val missed: Int = 0)

@Serializable
data class MyAttendance(
    val threshold: Int = 75,
    @SerialName("warning_threshold") val warningThreshold: Int = 80,
    @SerialName("excused_counts_present") val excusedCountsPresent: Boolean = true,
    val overall: Counts = Counts(),
    val subjects: List<SubjectAttendance> = emptyList(),
)

@Serializable
data class OverviewStudent(
    @SerialName("student_id") val studentId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    @SerialName("contact_email") val contactEmail: String? = null,
    @SerialName("must_change_password") val mustChangePassword: Boolean = false,
    val total: Int = 0,
    val attended: Int = 0,
    val missed: Int = 0,
)

@Serializable
data class SectionOverview(
    @SerialName("section_id") val sectionId: String = "",
    val threshold: Int = 75,
    @SerialName("warning_threshold") val warningThreshold: Int = 80,
    val students: List<OverviewStudent> = emptyList(),
)

@Serializable
data class ReportStudent(
    @SerialName("student_id") val studentId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    val total: Int = 0,
    val attended: Int = 0,
    val missed: Int = 0,
)

@Serializable
data class ReportSubject(
    @SerialName("subject_id") val subjectId: String = "",
    val code: String = "",
    val name: String = "",
    @SerialName("held_classes") val heldClasses: Int = 0,
    @SerialName("total_marks") val totalMarks: Int = 0,
    @SerialName("attended_marks") val attendedMarks: Int = 0,
    @SerialName("average_percentage") val averagePercentage: Double = 0.0,
)

@Serializable
data class ReportCell(
    @SerialName("student_id") val studentId: String = "",
    @SerialName("subject_id") val subjectId: String = "",
    val total: Int = 0,
    val attended: Int = 0,
    val missed: Int = 0,
)

@Serializable
data class SectionReport(
    @SerialName("section_id") val sectionId: String = "",
    val from: String = "",
    val to: String = "",
    val threshold: Int = 75,
    @SerialName("warning_threshold") val warningThreshold: Int = 80,
    val students: List<ReportStudent> = emptyList(),
    val subjects: List<ReportSubject> = emptyList(),
    val matrix: List<ReportCell> = emptyList(),
)

@Serializable
data class SuspiciousAccount(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    @SerialName("section_id") val sectionId: String? = null,
    @SerialName("section_name") val sectionName: String? = null,
    @SerialName("last_seen") val lastSeen: String = "",
)

@Serializable
data class SuspiciousDevice(
    @SerialName("device_ref") val deviceRef: String = "",
    @SerialName("total_accounts") val totalAccounts: Int = 0,
    @SerialName("last_seen") val lastSeen: String = "",
    val accounts: List<SuspiciousAccount> = emptyList(),
)

@Serializable
data class SuspiciousActivity(
    @SerialName("window_days") val windowDays: Int = 30,
    val devices: List<SuspiciousDevice> = emptyList(),
)

@Serializable
data class AttendanceRowInput(
    @SerialName("student_id") val studentId: String,
    val status: String,
)

@Serializable
data class SessionInput(
    @SerialName("subject_id") val subjectId: String,
    @SerialName("slot_id") val slotId: String? = null,
    val date: String,
    @SerialName("period_no") val periodNo: Int,
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("end_time") val endTime: String? = null,
    val room: String? = null,
    @SerialName("is_substitute") val isSubstitute: Boolean = false,
)

@Serializable
data class SaveBatchResult(
    @SerialName("session_id") val sessionId: String = "",
    val status: String = "held",
    @SerialName("changed_records") val changedRecords: Int = 0,
)

@Serializable
data class SetSessionStateResult(
    @SerialName("session_id") val sessionId: String = "",
    val status: String = "",
)

@Serializable
data class UpdateRecordResult(
    val updated: Boolean = false,
    @SerialName("record_id") val recordId: String = "",
    val status: String = "",
)

@Serializable
data class DisputeResult(
    @SerialName("dispute_id") val disputeId: String = "",
    val status: String = "pending",
)

@Serializable
data class TempCredentials(
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    @SerialName("temp_password") val tempPassword: String = "",
)

@Serializable
data class ImportCreated(
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    @SerialName("temp_password") val tempPassword: String = "",
    @SerialName("profile_id") val profileId: String = "",
)

@Serializable
data class ImportFailed(
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    val error: String = "",
)

@Serializable
data class SectionLite(val id: String = "", val name: String = "")

@Serializable
data class EnrollmentRow(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("section_id") val sectionId: String = "",
    @SerialName("started_on") val startedOn: String = "",
    @SerialName("ended_on") val endedOn: String? = null,
)

@Serializable
data class ImportResult(
    val section: SectionLite = SectionLite(),
    val created: List<ImportCreated> = emptyList(),
    val failed: List<ImportFailed> = emptyList(),
)

@Serializable
data class RepResult(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String? = null,
    val role: String = "",
    @SerialName("rep_type") val repType: String? = null,
    val section: SectionLite? = null,
    @SerialName("temp_password") val tempPassword: String? = null,
    @SerialName("replaced_profile_id") val replacedProfileId: String? = null,
    val changed: Boolean? = null,
)

@Serializable
data class RepAddedStudent(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    @SerialName("contact_email") val contactEmail: String? = null,
    @SerialName("section_id") val sectionId: String = "",
)

@Serializable
data class RepAddStudentResult(
    val student: RepAddedStudent = RepAddedStudent(),
    @SerialName("temp_password") val tempPassword: String = "",
)

@Serializable
data class RepRemoveStudentResult(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    val removed: Boolean = true,
)

@Serializable
data class BulkRemoveItem(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
)

@Serializable
data class BulkRemoveFailure(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    val error: String = "",
)

@Serializable
data class BulkRemoveResult(
    val removed: List<BulkRemoveItem> = emptyList(),
    val failed: List<BulkRemoveFailure> = emptyList(),
)

@Serializable
data class MoveStudentResult(
    @SerialName("student_id") val studentId: String = "",
    @SerialName("from_section_id") val fromSectionId: String? = null,
    @SerialName("to_section_id") val toSectionId: String = "",
    @SerialName("effective_on") val effectiveOn: String = "",
)

@Serializable
data class ResetPasswordResult(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    @SerialName("temp_password") val tempPassword: String = "",
)

@Serializable
data class CreatedSection(
    val id: String = "",
    val name: String = "",
    val year: Int = 1,
    val department: String = "",
)

// --- Nested select shapes --------------------------------------------------

@Serializable
data class HistoryRecord(
    val id: String = "",
    val status: String = "present",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class SubjectRef(val name: String = "", val code: String = "")

@Serializable
data class HistorySession(
    val id: String = "",
    val date: String = "",
    @SerialName("period_no") val periodNo: Int = 1,
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("end_time") val endTime: String? = null,
    val room: String? = null,
    val status: String = "held",
    @SerialName("subject_id") val subjectId: String = "",
    @SerialName("section_id") val sectionId: String = "",
    val subjects: SubjectRef? = null,
    @SerialName("attendance_records") val attendanceRecords: List<HistoryRecord> = emptyList(),
)

@Serializable
data class DisputeSession(
    val id: String = "",
    val date: String = "",
    @SerialName("period_no") val periodNo: Int = 1,
    @SerialName("subject_id") val subjectId: String = "",
    val subjects: SubjectRef? = null,
)

@Serializable
data class DisputeRecord(
    val id: String = "",
    val status: String = "absent",
    @SerialName("class_sessions") val classSessions: DisputeSession? = null,
    val profiles: StudentRef? = null,
)

@Serializable
data class StudentRef(
    @SerialName("full_name") val fullName: String = "",
    @SerialName("reg_no") val regNo: String = "",
)

@Serializable
data class StudentDisputeRow(
    val id: String = "",
    @SerialName("record_id") val recordId: String = "",
    @SerialName("student_id") val studentId: String = "",
    val message: String = "",
    val status: String = "pending",
    @SerialName("resolved_at") val resolvedAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("attendance_records") val attendanceRecords: DisputeRecord? = null,
)

@Serializable
data class RecordSessionRef(
    val id: String = "",
    val date: String = "",
    @SerialName("period_no") val periodNo: Int = 1,
    val status: String = "held",
    @SerialName("section_id") val sectionId: String = "",
    @SerialName("subject_id") val subjectId: String = "",
)

@Serializable
data class SectionRecord(
    val id: String = "",
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("student_id") val studentId: String = "",
    val status: String = "present",
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("marked_by") val markedBy: String? = null,
    @SerialName("class_sessions") val classSessions: RecordSessionRef? = null,
)

@Serializable
data class AuthUser(
    val id: String = "",
    val email: String? = null,
)

@Serializable
data class AuthSession(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("expires_at") val expiresAt: Long? = null,
    @SerialName("token_type") val tokenType: String = "bearer",
)

@Serializable
data class AuthResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("expires_at") val expiresAt: Long? = null,
    @SerialName("token_type") val tokenType: String = "bearer",
    val user: AuthUser? = null,
)

@Serializable
data class ErrorPayload(
    val message: String? = null,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
    val code: String? = null,
)

// --- Clean JSON models for exports / queue ---------------------------------

@Serializable
data class PendingMarkPayload(
    val sectionId: String,
    val session: SessionInput,
    val records: List<AttendanceRowInput>,
    val reason: String? = null,
    val markedBy: String = "",
)

@Serializable
data class QuickLoginEnrollResponse(
    val token: String = "",
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("device_ref") val deviceRef: String = "",
    val error: String? = null,
)

@Serializable
data class QuickLoginSessionResponse(
    val session: AuthSession? = null,
    val user: AuthUser? = null,
    val error: String? = null,
)

@Serializable
data class StoredQuickLogin(
    val token: String = "",
    val regNo: String = "",
    val fullName: String = "",
    val deviceRef: String = "",
    val expiresAt: String? = null,
)

// --- Calendar, audit, delivery and bulk admin payloads ---------------------

@Serializable
data class CalendarSession(
    val id: String = "",
    val date: String = "",
    @SerialName("period_no") val periodNo: Int = 1,
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("end_time") val endTime: String? = null,
    val room: String? = null,
    val status: String = "held",
    @SerialName("is_substitute") val isSubstitute: Boolean = false,
    @SerialName("subject_id") val subjectId: String = "",
    @SerialName("section_id") val sectionId: String = "",
    @SerialName("subject_name") val subjectName: String? = null,
    @SerialName("subject_code") val subjectCode: String? = null,
    @SerialName("attendance_status") val attendanceStatus: String? = null,
    @SerialName("record_id") val recordId: String? = null,
)

@Serializable
data class HolidayUpsertResult(
    val id: String = "",
    @SerialName("section_id") val sectionId: String? = null,
    val date: String = "",
    val title: String = "",
    val created: Boolean = false,
)

@Serializable
data class HolidayDeleteResult(
    val deleted: Int = 0,
    val holidays: List<Holiday> = emptyList(),
)

@Serializable
data class HolidayImportRow(
    val date: String,
    val title: String,
    @SerialName("section_id") val sectionId: String? = null,
)

@Serializable
data class HolidayImportError(
    val row: Int = 0,
    val date: String = "",
    val title: String = "",
    val error: String = "",
)

@Serializable
data class HolidayImportResult(
    val imported: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
    val errors: List<HolidayImportError> = emptyList(),
)

@Serializable
data class BulkMoveFailure(
    @SerialName("student_id") val studentId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    val error: String = "",
)

@Serializable
data class BulkMoveResult(
    val moved: List<MoveStudentResult> = emptyList(),
    val failed: List<BulkMoveFailure> = emptyList(),
    @SerialName("target_section") val targetSection: SectionLite = SectionLite(),
    @SerialName("effective_on") val effectiveOn: String = "",
)

@Serializable
data class AuditLogEntry(
    val id: String = "",
    @SerialName("source_id") val sourceId: Long = 0,
    val kind: String = "admin",
    @SerialName("occurred_at") val occurredAt: String = "",
    @SerialName("actor_id") val actorId: String? = null,
    @SerialName("actor_reg_no") val actorRegNo: String? = null,
    @SerialName("actor_name") val actorName: String? = null,
    @SerialName("section_id") val sectionId: String? = null,
    @SerialName("section_name") val sectionName: String? = null,
    @SerialName("student_id") val studentId: String? = null,
    @SerialName("student_reg_no") val studentRegNo: String? = null,
    @SerialName("student_name") val studentName: String? = null,
    @SerialName("subject_name") val subjectName: String? = null,
    @SerialName("subject_code") val subjectCode: String? = null,
    @SerialName("session_date") val sessionDate: String? = null,
    @SerialName("period_no") val periodNo: Int? = null,
    @SerialName("old_status") val oldStatus: String? = null,
    @SerialName("new_status") val newStatus: String? = null,
    val reason: String? = null,
    val details: JsonElement? = null,
)

@Serializable
data class AuditLogResult(
    val total: Int = 0,
    val rows: List<AuditLogEntry> = emptyList(),
    val limit: Int = 50,
    val offset: Int = 0,
)

@Serializable
data class DeliveryCounts(
    val pending: Int = 0,
    val sent: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0,
)

@Serializable
data class NotificationDelivery(
    val id: Long = 0,
    @SerialName("notification_id") val notificationId: String = "",
    val channel: String = "push",
    val status: String = "pending",
    @SerialName("attempted_at") val attemptedAt: String = "",
    val error: String? = null,
    val attempts: Int = 0,
    @SerialName("locked_until") val lockedUntil: String? = null,
    @SerialName("notification_type") val notificationType: String = "general",
    val title: String = "",
    val body: String = "",
    val link: String? = null,
    @SerialName("notification_created_at") val notificationCreatedAt: String = "",
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String = "",
    @SerialName("full_name") val fullName: String = "",
    @SerialName("contact_email") val contactEmail: String? = null,
    @SerialName("section_name") val sectionName: String? = null,
)

@Serializable
data class NotificationDeliveryResult(
    val total: Int = 0,
    val rows: List<NotificationDelivery> = emptyList(),
    val counts: DeliveryCounts = DeliveryCounts(),
    val limit: Int = 50,
    val offset: Int = 0,
)

@Serializable
data class DeliveryRetryResult(
    val retried: Int = 0,
    val skipped: Int = 0,
    @SerialName("retried_ids") val retriedIds: List<Long> = emptyList(),
)

@Serializable
data class BulkResetRow(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("reg_no") val regNo: String? = null,
    @SerialName("full_name") val fullName: String? = null,
    @SerialName("temp_password") val tempPassword: String? = null,
    val error: String? = null,
)

@Serializable
data class BulkResetResult(
    val results: List<BulkResetRow> = emptyList(),
    val reset: Int = 0,
    val failed: Int = 0,
)

@Serializable
data class RepBulkRemoveResult(
    val removed: List<BulkRemoveItem> = emptyList(),
    val failed: List<BulkRemoveFailure> = emptyList(),
)
