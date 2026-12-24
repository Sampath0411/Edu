package com.studentattendance.app.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

@kotlinx.serialization.Serializable
data class RepWithProfile(val rep: SectionRep, val profile: RepProfile?)

/** Typed wrappers around every PostgREST table query, RPC and Edge Function. */
class AttendanceApi(private val api: SupabaseService) {
    private val json get() = api.json

    private fun jp(value: String?): JsonElement = if (value == null) JsonNull else JsonPrimitive(value)

    private suspend inline fun <reified T> rpc(name: String, payload: JsonObject = JsonObject(emptyMap())): T =
        api.rpc(name, payload)

    private suspend fun rpcVoid(name: String, payload: JsonObject = JsonObject(emptyMap())) {
        api.rpcRaw(name, payload)
    }

    // --- Profile & auth helpers -------------------------------------------

    suspend fun fetchProfile(userId: String): Profile? = api.selectMaybe(
        "profiles",
        listOf("select" to "*", "id" to "eq.$userId"),
    )

    suspend fun fetchMyAttendance(): MyAttendance = rpc("get_my_attendance")
    suspend fun completePasswordChange() = rpcVoid("complete_password_change")

    suspend fun claimActiveSession(sessionId: String, force: Boolean): Boolean =
        rpc<JsonElement>("claim_active_session", SupabaseService.buildJsonObject {
            put("p_session_id", JsonPrimitive(sessionId))
            put("p_force", JsonPrimitive(force))
        }).jsonPrimitive.booleanOrNull ?: false

    suspend fun checkActiveSession(sessionId: String): Boolean =
        rpc<JsonElement>("check_active_session", SupabaseService.buildJsonObject {
            put("p_session_id", JsonPrimitive(sessionId))
        }).jsonPrimitive.booleanOrNull ?: false

    suspend fun releaseActiveSession(sessionId: String): Boolean =
        rpc<JsonElement>("release_active_session", SupabaseService.buildJsonObject {
            put("p_session_id", JsonPrimitive(sessionId))
        }).jsonPrimitive.booleanOrNull ?: false

    // --- Attendance mutations ---------------------------------------------

    suspend fun saveAttendanceBatch(
        sectionId: String,
        session: SessionInput,
        records: List<AttendanceRowInput>,
        reason: String?,
    ): SaveBatchResult = rpc("save_attendance_batch", SupabaseService.buildJsonObject {
        put("p_section_id", JsonPrimitive(sectionId))
        put("p_session", json.encodeToJsonElement(SessionInput.serializer(), session))
        put("p_records", json.encodeToJsonElement(ListSerializer(AttendanceRowInput.serializer()), records))
        put("p_reason", jp(reason))
    })

    suspend fun setSessionState(
        sectionId: String,
        session: SessionInput,
        status: String,
        reason: String,
    ): SetSessionStateResult = rpc("set_session_state", SupabaseService.buildJsonObject {
        put("p_section_id", JsonPrimitive(sectionId))
        put("p_session", json.encodeToJsonElement(SessionInput.serializer(), session))
        put("p_status", JsonPrimitive(status))
        put("p_reason", JsonPrimitive(reason))
    })

    suspend fun updateAttendanceRecord(recordId: String, status: String, reason: String): UpdateRecordResult =
        rpc("update_attendance_record", SupabaseService.buildJsonObject {
            put("p_record_id", JsonPrimitive(recordId))
            put("p_status", JsonPrimitive(status))
            put("p_reason", JsonPrimitive(reason))
        })

    suspend fun submitDispute(recordId: String, message: String): DisputeResult =
        rpc("submit_dispute", SupabaseService.buildJsonObject {
            put("p_record_id", JsonPrimitive(recordId))
            put("p_message", JsonPrimitive(message))
        })

    suspend fun resolveDispute(disputeId: String, approve: Boolean): DisputeResult =
        rpc("resolve_dispute", SupabaseService.buildJsonObject {
            put("p_dispute_id", JsonPrimitive(disputeId))
            put("p_approve", JsonPrimitive(approve))
        })

    // --- Notifications -----------------------------------------------------

    suspend fun markNotificationsRead(ids: List<String>? = null): Int {
        val payload = SupabaseService.buildJsonObject {
            if (ids.isNullOrEmpty()) put("p_ids", JsonNull)
            else put("p_ids", JsonArray(ids.map { JsonPrimitive(it) }))
        }
        return try {
            rpc<JsonElement>("mark_notifications_read", payload).jsonPrimitive.intOrNull ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    suspend fun updateNotificationPreferences(dailyReminder: Boolean, emailFallback: Boolean): NotificationPreference =
        rpc("update_notification_preferences", SupabaseService.buildJsonObject {
            put("p_daily_reminder", JsonPrimitive(dailyReminder))
            put("p_email_fallback", JsonPrimitive(emailFallback))
        })

    // --- Reports & admin ---------------------------------------------------

    suspend fun getSectionOverview(sectionId: String): SectionOverview =
        rpc("get_section_overview", SupabaseService.buildJsonObject {
            put("p_section_id", JsonPrimitive(sectionId))
        })

    suspend fun getSectionReport(sectionId: String, from: String, to: String): SectionReport =
        rpc("get_section_report", SupabaseService.buildJsonObject {
            put("p_section_id", JsonPrimitive(sectionId))
            put("p_from", JsonPrimitive(from))
            put("p_to", JsonPrimitive(to))
        })

    suspend fun getSuspiciousActivity(days: Int? = null): SuspiciousActivity =
        rpc("get_suspicious_activity", SupabaseService.buildJsonObject {
            if (days == null) put("p_days", JsonNull) else put("p_days", JsonPrimitive(days))
        })

    suspend fun adminCreateSection(name: String, year: Int, department: String): CreatedSection =
        rpc("admin_create_section", SupabaseService.buildJsonObject {
            put("p_name", JsonPrimitive(name))
            put("p_year", JsonPrimitive(year))
            put("p_department", JsonPrimitive(department))
        })

    suspend fun adminMoveStudent(studentId: String, sectionId: String, effectiveOn: String?): MoveStudentResult =
        rpc("admin_move_student", SupabaseService.buildJsonObject {
            put("p_student_id", JsonPrimitive(studentId))
            put("p_section_id", JsonPrimitive(sectionId))
            put("p_effective_on", jp(effectiveOn))
        })

    suspend fun adminUpdateSettings(
        attendanceThreshold: Int,
        warningThreshold: Int,
        excusedCountsPresent: Boolean,
        timezone: String,
        studentSessionTimeoutEnabled: Boolean = true,
    ): AppSettings = rpc("admin_update_settings", SupabaseService.buildJsonObject {
        put("p_attendance_threshold", JsonPrimitive(attendanceThreshold))
        put("p_warning_threshold", JsonPrimitive(warningThreshold))
        put("p_excused_counts_present", JsonPrimitive(excusedCountsPresent))
        put("p_timezone", JsonPrimitive(timezone))
        put("p_student_session_timeout_enabled", JsonPrimitive(studentSessionTimeoutEnabled))
    })

    suspend fun adminSendNotice(title: String, body: String, sectionId: String?): AdminNoticeResult =
        rpc("admin_send_notice", SupabaseService.buildJsonObject {
            put("p_title", JsonPrimitive(title))
            put("p_body", JsonPrimitive(body))
            put("p_section_id", jp(sectionId))
        })

    suspend fun fetchAdminNotices(): List<AdminNotice> = api.selectList(
        "admin_notices",
        listOf(
            "select" to "*",
            "order" to "created_at.desc",
            "limit" to "50",
        ),
    )

    // --- Representatives: timetable & notices -----------------------------

    suspend fun repSaveSubject(subjectId: String?, name: String, code: String, facultyName: String?): RepSavedSubject =
        rpc("rep_save_subject", SupabaseService.buildJsonObject {
            put("p_subject_id", jp(subjectId))
            put("p_name", JsonPrimitive(name))
            put("p_code", JsonPrimitive(code))
            put("p_faculty_name", jp(facultyName))
        })

    suspend fun repSaveTimetableSlot(
        slotId: String?,
        subjectId: String,
        dayOfWeek: Int,
        periodNo: Int,
        startTime: String,
        endTime: String,
        room: String?,
    ): RepSavedSlot = rpc("rep_save_timetable_slot", SupabaseService.buildJsonObject {
        put("p_slot_id", jp(slotId))
        put("p_subject_id", JsonPrimitive(subjectId))
        put("p_day_of_week", JsonPrimitive(dayOfWeek))
        put("p_period_no", JsonPrimitive(periodNo))
        put("p_start_time", JsonPrimitive(startTime))
        put("p_end_time", JsonPrimitive(endTime))
        put("p_room", jp(room))
    })

    suspend fun repDeleteTimetableSlot(slotId: String): JsonElement =
        rpc("rep_delete_timetable_slot", SupabaseService.buildJsonObject {
            put("p_slot_id", JsonPrimitive(slotId))
        })

    suspend fun repSendNotice(title: String, body: String): RepNoticeResult =
        rpc("rep_send_notice", SupabaseService.buildJsonObject {
            put("p_title", JsonPrimitive(title))
            put("p_body", JsonPrimitive(body))
        })

    // --- Representatives: student management ------------------------------

    suspend fun repMoveStudent(studentId: String, sectionId: String, effectiveOn: String? = null): MoveStudentResult =
        rpc("rep_move_student", SupabaseService.buildJsonObject {
            put("p_student_id", JsonPrimitive(studentId))
            put("p_section_id", JsonPrimitive(sectionId))
            put("p_effective_on", jp(effectiveOn))
        })

    suspend fun repAddStudent(regNo: String, fullName: String, contactEmail: String?): RepAddStudentResult {
        val payload = SupabaseService.buildJsonObject {
            put("action", JsonPrimitive("add"))
            put("reg_no", JsonPrimitive(regNo))
            put("full_name", JsonPrimitive(fullName))
            put("contact_email", jp(contactEmail))
        }
        return json.decodeFromString(api.edgeRaw("rep-manage-students", payload, null))
    }

    suspend fun repRemoveStudent(profileId: String): RepRemoveStudentResult {
        val payload = SupabaseService.buildJsonObject {
            put("action", JsonPrimitive("remove"))
            put("profile_id", JsonPrimitive(profileId))
        }
        return json.decodeFromString(api.edgeRaw("rep-manage-students", payload, null))
    }

    suspend fun repRemoveStudentsBulk(profileIds: List<String>): BulkRemoveResult {
        val payload = SupabaseService.buildJsonObject {
            put("action", JsonPrimitive("remove_bulk"))
            put("profile_ids", JsonArray(profileIds.map { JsonPrimitive(it) }))
        }
        return json.decodeFromString(api.edgeRaw("rep-manage-students", payload, null))
    }

    suspend fun adminRemoveStudentsBulk(profileIds: List<String>): BulkRemoveResult {
        val payload = SupabaseService.buildJsonObject {
            put("action", JsonPrimitive("remove_bulk"))
            put("profile_ids", JsonArray(profileIds.map { JsonPrimitive(it) }))
        }
        return json.decodeFromString(api.edgeRaw("admin-manage-students", payload, null))
    }

    // --- Edge Functions ----------------------------------------------------

    suspend fun importStudents(sectionId: String, rows: List<ImportRowPayload>): ImportResult {
        val payload = SupabaseService.buildJsonObject {
            put("section_id", JsonPrimitive(sectionId))
            put("rows", json.encodeToJsonElement(ListSerializer(ImportRowPayload.serializer()), rows))
        }
        return json.decodeFromString(api.edgeRaw("admin-import-students", payload, null))
    }

    suspend fun resetPassword(profileId: String): ResetPasswordResult {
        val payload = SupabaseService.buildJsonObject { put("profile_id", JsonPrimitive(profileId)) }
        return json.decodeFromString(api.edgeRaw("admin-reset-password", payload, null))
    }

    suspend fun manageRepsCreate(
        sectionId: String,
        repType: String,
        regNo: String,
        fullName: String,
        contactEmail: String?,
    ): RepResult {
        val payload = SupabaseService.buildJsonObject {
            put("action", JsonPrimitive("create"))
            put("section_id", JsonPrimitive(sectionId))
            put("rep_type", JsonPrimitive(repType))
            put("reg_no", JsonPrimitive(regNo))
            put("full_name", JsonPrimitive(fullName))
            put("contact_email", jp(contactEmail))
        }
        return json.decodeFromString(api.edgeRaw("admin-manage-reps", payload, null))
    }

    suspend fun manageRepsAssign(sectionId: String, repType: String, profileId: String): RepResult {
        val payload = SupabaseService.buildJsonObject {
            put("action", JsonPrimitive("assign"))
            put("section_id", JsonPrimitive(sectionId))
            put("rep_type", JsonPrimitive(repType))
            put("profile_id", JsonPrimitive(profileId))
        }
        return json.decodeFromString(api.edgeRaw("admin-manage-reps", payload, null))
    }

    suspend fun manageRepsRemove(profileId: String): RepResult {
        val payload = SupabaseService.buildJsonObject {
            put("action", JsonPrimitive("remove"))
            put("profile_id", JsonPrimitive(profileId))
        }
        return json.decodeFromString(api.edgeRaw("admin-manage-reps", payload, null))
    }

    // --- Table reads -------------------------------------------------------

    suspend fun fetchNotifications(): List<NotificationItem> = api.selectList(
        "notifications",
        listOf("select" to "*", "order" to "created_at.desc", "limit" to "100"),
    )

    suspend fun fetchNotificationPreferences(): NotificationPreference =
        api.selectMaybe<NotificationPreference>(
            "notification_preferences",
            listOf("select" to "profile_id,daily_reminder,email_fallback"),
        ) ?: NotificationPreference()

    suspend fun fetchSections(): List<Section> = api.selectList(
        "sections",
        listOf("select" to "*", "order" to "year.asc", "order" to "name.asc"),
    )

    suspend fun fetchSection(sectionId: String): Section? = api.selectMaybe(
        "sections",
        listOf("select" to "*", "id" to "eq.$sectionId"),
    )

    suspend fun fetchSectionRoster(sectionId: String, includeReps: Boolean = false): List<Profile> {
        val params = mutableListOf("select" to "*", "section_id" to "eq.$sectionId")
        // CR/LR accounts are students too, so marking rosters include them. Admin
        // lists keep students only (representatives have their own management UI).
        if (includeReps) {
            params.add("role" to "in.(student,cr,lr)")
        } else {
            params.add("role" to "eq.student")
        }
        params.add("order" to "reg_no.asc")
        return api.selectList("profiles", params)
    }

    suspend fun fetchSectionReps(sectionId: String): List<RepWithProfile> {
        val reps = api.selectList<SectionRep>(
            "section_reps",
            listOf("select" to "*", "section_id" to "eq.$sectionId"),
        )
        if (reps.isEmpty()) return emptyList()
        val idList = reps.joinToString(",") { it.profileId }
        val profiles = api.selectList<RepProfile>(
            "profiles",
            listOf(
                "select" to "id,reg_no,full_name,contact_email,must_change_password",
                "id" to "in.($idList)",
            ),
        )
        val map = profiles.associateBy { it.id }
        return reps.map { RepWithProfile(it, map[it.profileId]) }
    }

    suspend fun fetchSubjects(sectionId: String, activeOnly: Boolean = true): List<Subject> {
        val params = mutableListOf(
            "select" to "*",
            "section_id" to "eq.$sectionId",
            "order" to "code.asc",
        )
        if (activeOnly) params.add("is_active" to "eq.true")
        return api.selectList("subjects", params)
    }

    suspend fun fetchTimetable(sectionId: String): List<TimetableSlot> = api.selectList(
        "timetable_slots",
        listOf(
            "select" to "*",
            "section_id" to "eq.$sectionId",
            "order" to "day_of_week.asc",
            "order" to "period_no.asc",
        ),
    )

    suspend fun fetchSectionNotices(sectionId: String): List<SectionNotice> = api.selectList(
        "section_notices",
        listOf(
            "select" to "*",
            "section_id" to "eq.$sectionId",
            "order" to "created_at.desc",
            "limit" to "30",
        ),
    )

    suspend fun fetchHolidays(): List<Holiday> = api.selectList(
        "holidays",
        listOf("select" to "id,section_id,date,title", "order" to "date.asc"),
    )

    suspend fun fetchSectionSessions(sectionId: String, from: String, to: String): List<ClassSession> = api.selectList(
        "class_sessions",
        listOf(
            "select" to "*",
            "section_id" to "eq.$sectionId",
            "date" to "gte.$from",
            "date" to "lte.$to",
            "order" to "date.desc",
            "order" to "period_no.desc",
        ),
    )

    suspend fun fetchSectionEnrollments(sectionId: String): List<EnrollmentRow> = api.selectList(
        "section_enrollments",
        listOf(
            "select" to "profile_id,section_id,started_on,ended_on",
            "section_id" to "eq.$sectionId",
        ),
    )

    suspend fun fetchSectionRecords(sectionId: String, from: String, to: String): List<SectionRecord> = api.selectList(
        "attendance_records",
        listOf(
            "select" to "id,session_id,student_id,status,updated_at,marked_by,class_sessions!inner(id,date,period_no,status,section_id,subject_id)",
            "class_sessions.section_id" to "eq.$sectionId",
            "class_sessions.date" to "gte.$from",
            "class_sessions.date" to "lte.$to",
        ),
    )

    suspend fun fetchMyHistory(studentId: String? = null): List<HistorySession> = api.selectList(
        "class_sessions",
        buildList {
            add("select" to "id,date,period_no,start_time,end_time,room,status,subject_id,section_id,subjects!class_sessions_subject_id_section_id_fkey(name,code),attendance_records(id,status,updated_at)")
            if (studentId != null) add("attendance_records.student_id" to "eq.$studentId")
            add("order" to "date.desc")
            add("order" to "period_no.desc")
            add("limit" to "240")
        },
    )

    suspend fun fetchMyDisputes(studentId: String? = null): List<StudentDisputeRow> = api.selectList(
        "disputes",
        buildList {
            add("select" to "id,record_id,student_id,message,status,resolved_at,created_at,attendance_records!disputes_record_id_fkey(id,class_sessions!attendance_records_session_id_fkey(id,date,period_no,subject_id,subjects!class_sessions_subject_id_section_id_fkey(name,code)))")
            if (studentId != null) add("student_id" to "eq.$studentId")
            add("order" to "created_at.desc")
            add("limit" to "60")
        },
    )

    suspend fun fetchRepDisputes(): List<StudentDisputeRow> = api.selectList(
        "disputes",
        listOf(
            "select" to "id,record_id,student_id,message,status,created_at,resolved_at,attendance_records!disputes_record_id_fkey(id,status,class_sessions!attendance_records_session_id_fkey(id,date,period_no,status,section_id,subjects!class_sessions_subject_id_section_id_fkey(name,code)),profiles!attendance_records_student_id_fkey(full_name,reg_no))",
            "order" to "created_at.desc",
            "limit" to "100",
        ),
    )

    // --- Calendar, audit, deliveries and admin bulk tools ------------------

    suspend fun getMyCalendar(from: String, to: String): List<CalendarSession> =
        rpc("get_my_calendar", SupabaseService.buildJsonObject {
            put("p_from", JsonPrimitive(from))
            put("p_to", JsonPrimitive(to))
        })

    suspend fun adminUpsertHoliday(
        holidayId: String?,
        sectionId: String?,
        date: String,
        title: String,
    ): HolidayUpsertResult = rpc("admin_upsert_holiday", SupabaseService.buildJsonObject {
        put("p_holiday_id", jp(holidayId))
        put("p_section_id", jp(sectionId))
        put("p_date", JsonPrimitive(date))
        put("p_title", JsonPrimitive(title))
    })

    suspend fun adminDeleteHolidays(holidayIds: List<String>): HolidayDeleteResult =
        rpc("admin_delete_holidays", SupabaseService.buildJsonObject {
            put("p_holiday_ids", JsonArray(holidayIds.map { JsonPrimitive(it) }))
        })

    suspend fun adminImportHolidays(rows: List<HolidayImportRow>): HolidayImportResult =
        rpc("admin_import_holidays", SupabaseService.buildJsonObject {
            put("p_rows", json.encodeToJsonElement(ListSerializer(HolidayImportRow.serializer()), rows))
        })

    suspend fun adminMoveStudentsBulk(
        studentIds: List<String>,
        sectionId: String,
        effectiveOn: String?,
    ): BulkMoveResult = rpc("admin_move_students_bulk", SupabaseService.buildJsonObject {
        put("p_student_ids", JsonArray(studentIds.map { JsonPrimitive(it) }))
        put("p_section_id", JsonPrimitive(sectionId))
        put("p_effective_on", jp(effectiveOn))
    })

    suspend fun adminListAuditLog(
        kind: String = "all",
        sectionId: String? = null,
        from: String? = null,
        to: String? = null,
        search: String? = null,
        limit: Int = 50,
        offset: Int = 0,
    ): AuditLogResult = rpc("admin_list_audit_log", SupabaseService.buildJsonObject {
        put("p_kind", JsonPrimitive(kind))
        put("p_section_id", jp(sectionId))
        put("p_from", jp(from))
        put("p_to", jp(to))
        put("p_search", jp(search))
        put("p_limit", JsonPrimitive(limit))
        put("p_offset", JsonPrimitive(offset))
    })

    suspend fun adminListNotificationDeliveries(
        status: String? = null,
        channel: String? = null,
        from: String? = null,
        to: String? = null,
        search: String? = null,
        limit: Int = 50,
        offset: Int = 0,
    ): NotificationDeliveryResult = rpc("admin_list_notification_deliveries", SupabaseService.buildJsonObject {
        put("p_status", jp(status))
        put("p_channel", jp(channel))
        put("p_from", jp(from))
        put("p_to", jp(to))
        put("p_search", jp(search))
        put("p_limit", JsonPrimitive(limit))
        put("p_offset", JsonPrimitive(offset))
    })

    suspend fun adminRetryNotificationDeliveries(deliveryIds: List<Long>): DeliveryRetryResult =
        rpc("admin_retry_notification_deliveries", SupabaseService.buildJsonObject {
            put("p_delivery_ids", JsonArray(deliveryIds.map { JsonPrimitive(it) }))
        })

    suspend fun resetPasswordsBulk(profileIds: List<String>): BulkResetResult {
        val payload = SupabaseService.buildJsonObject {
            put("profile_ids", JsonArray(profileIds.map { JsonPrimitive(it) }))
        }
        return json.decodeFromString(api.edgeRaw("admin-reset-password", payload, null))
    }

    suspend fun adminRemoveRepsBulk(profileIds: List<String>): RepBulkRemoveResult {
        val payload = SupabaseService.buildJsonObject {
            put("action", JsonPrimitive("remove_bulk"))
            put("profile_ids", JsonArray(profileIds.map { JsonPrimitive(it) }))
        }
        return json.decodeFromString(api.edgeRaw("admin-manage-reps", payload, null))
    }
}

@kotlinx.serialization.Serializable
data class ImportRowPayload(
    @kotlinx.serialization.SerialName("reg_no") val regNo: String,
    @kotlinx.serialization.SerialName("full_name") val fullName: String,
    @kotlinx.serialization.SerialName("contact_email") val contactEmail: String? = null,
)
