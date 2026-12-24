// Typed wrappers around every database RPC and Edge Function the UI may call.
// Nothing here writes to tables directly: mutations only go through RPCs or
// admin Edge Functions, which enforce authorization on the server.

import { supabase } from './supabase';
import type {
  AdminNotice,
  AdminNoticeResult,
  AppSettings,
  AttendanceStatus,
  BulkRemoveResult,
  ImportResult,
  MyAttendance,
  RepAddStudentResult,
  RepMoveStudentResult,
  RepNoticeResult,
  RepRemoveStudentResult,
  RepSavedSlot,
  RepSavedSubject,
  SaveBatchResult,
  SectionOverview,
  SectionReport,
  SessionInput,
  SessionStatus,
  SuspiciousActivity,
  AttendanceRowInput,
  TempCredentials,
  NotificationPreference,
  CalendarSession,
  HolidayUpsertInput,
  HolidayUpsertResult,
  HolidayImportRow,
  HolidayImportResult,
  HolidayDeleteResult,
  BulkMoveResult,
  AuditLogResult,
  NotificationDeliveryResult,
  DeliveryRetryResult,
  DeliveryStatus,
  DeliveryChannel,
  BulkResetResult,
  RepBulkRemoveResult,
} from '../types';

export class ApiError extends Error {
  code?: string;
  constructor(message: string, code?: string) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
  }
}

export function errorMessage(error: unknown, fallback = 'Something went wrong. Please try again.'): string {
  if (error instanceof ApiError) return error.message;
  if (error instanceof Error && error.message) return error.message;
  if (typeof error === 'string' && error) return error;
  return fallback;
}

async function rpc<T>(fn: string, args: Record<string, unknown> = {}): Promise<T> {
  const { data, error } = await supabase.rpc(fn, args);
  if (error) throw new ApiError(error.message, error.code);
  return data as T;
}

async function edge<T>(name: string, body: Record<string, unknown>): Promise<T> {
  const { data, error } = await supabase.functions.invoke(name, { body });
  if (error) {
    let message = 'The request could not be completed.';
    let code: string | undefined;
    const context = (error as { context?: Response }).context;
    if (context && typeof context.json === 'function') {
      try {
        const payload = (await context.clone().json()) as { error?: string; code?: string };
        if (payload?.error) message = payload.error;
        code = payload?.code;
      } catch {
        // keep the generic message
      }
    }
    throw new ApiError(message, code);
  }
  if (data && typeof data === 'object' && 'error' in (data as Record<string, unknown>)) {
    throw new ApiError(String((data as { error: unknown }).error));
  }
  return data as T;
}

// --- Attendance & profile ---------------------------------------------------

export const completePasswordChange = () => rpc<void>('complete_password_change');
export const getMyAttendance = () => rpc<MyAttendance>('get_my_attendance');

// --- Single-device sessions -------------------------------------------------

export const claimActiveSession = (sessionId: string, force: boolean) =>
  rpc<boolean>('claim_active_session', { p_session_id: sessionId, p_force: force });

export const checkActiveSession = (sessionId: string) =>
  rpc<boolean>('check_active_session', { p_session_id: sessionId });

export const releaseActiveSession = (sessionId: string) =>
  rpc<boolean>('release_active_session', { p_session_id: sessionId });

export function saveAttendanceBatch(
  sectionId: string,
  session: SessionInput,
  records: AttendanceRowInput[],
  reason?: string | null,
): Promise<SaveBatchResult> {
  return rpc<SaveBatchResult>('save_attendance_batch', {
    p_section_id: sectionId,
    p_session: session,
    p_records: records,
    p_reason: reason ?? null,
  });
}

export function setSessionState(
  sectionId: string,
  session: SessionInput,
  status: SessionStatus,
  reason: string,
): Promise<{ session_id: string; status: SessionStatus }> {
  return rpc('set_session_state', {
    p_section_id: sectionId,
    p_session: session,
    p_status: status,
    p_reason: reason,
  });
}

export function updateAttendanceRecord(
  recordId: string,
  status: AttendanceStatus,
  reason: string,
): Promise<{ updated: boolean; record_id: string; status: AttendanceStatus }> {
  return rpc('update_attendance_record', { p_record_id: recordId, p_status: status, p_reason: reason });
}

export function submitDispute(recordId: string, message: string): Promise<{ dispute_id: string; status: 'pending' }> {
  return rpc('submit_dispute', { p_record_id: recordId, p_message: message });
}

export function resolveDispute(disputeId: string, approve: boolean): Promise<{ dispute_id: string; status: 'approved' | 'rejected' }> {
  return rpc('resolve_dispute', { p_dispute_id: disputeId, p_approve: approve });
}

// --- Notifications ----------------------------------------------------------

export const markNotificationsRead = (ids?: string[] | null) =>
  rpc<number>('mark_notifications_read', { p_ids: ids && ids.length > 0 ? ids : null });

export function updateNotificationPreferences(dailyReminder: boolean, emailFallback: boolean): Promise<NotificationPreference> {
  return rpc<NotificationPreference>('update_notification_preferences', {
    p_daily_reminder: dailyReminder,
    p_email_fallback: emailFallback,
  });
}

export function registerPushSubscription(
  endpoint: string,
  p256dh: string,
  auth: string,
  userAgent: string | null,
): Promise<{ endpoint: string }> {
  return rpc('register_push_subscription', {
    p_endpoint: endpoint,
    p_p256dh: p256dh,
    p_auth: auth,
    p_user_agent: userAgent,
  });
}

export const removePushSubscription = (endpoint: string) =>
  rpc<number>('remove_push_subscription', { p_endpoint: endpoint });

// --- Reports & admin --------------------------------------------------------

export const getSectionOverview = (sectionId: string) => rpc<SectionOverview>('get_section_overview', { p_section_id: sectionId });

export const getSectionReport = (sectionId: string, from: string, to: string) =>
  rpc<SectionReport>('get_section_report', { p_section_id: sectionId, p_from: from, p_to: to });

export const getSuspiciousActivity = (days?: number | null) =>
  rpc<SuspiciousActivity>('get_suspicious_activity', { p_days: days ?? null });

export const adminCreateSection = (name: string, year: number, department: string) =>
  rpc<{ id: string; name: string; year: number; department: string }>('admin_create_section', {
    p_name: name,
    p_year: year,
    p_department: department,
  });

export const adminMoveStudent = (studentId: string, sectionId: string, effectiveOn?: string) =>
  rpc<{ student_id: string; from_section_id: string | null; to_section_id: string; effective_on: string }>(
    'admin_move_student',
    { p_student_id: studentId, p_section_id: sectionId, p_effective_on: effectiveOn ?? null },
  );

export const adminUpdateSettings = (
  attendanceThreshold: number,
  warningThreshold: number,
  excusedCountsPresent: boolean,
  timezone: string,
  studentSessionTimeoutEnabled?: boolean,
) =>
  rpc<AppSettings>('admin_update_settings', {
    p_attendance_threshold: attendanceThreshold,
    p_warning_threshold: warningThreshold,
    p_excused_counts_present: excusedCountsPresent,
    p_timezone: timezone,
    ...(studentSessionTimeoutEnabled === undefined
      ? {}
      : { p_student_session_timeout_enabled: studentSessionTimeoutEnabled }),
  });

export function adminSendNotice(title: string, body: string, sectionId?: string | null): Promise<AdminNoticeResult> {
  return rpc<AdminNoticeResult>('admin_send_notice', {
    p_title: title,
    p_body: body,
    p_section_id: sectionId ?? null,
  });
}

export function fetchAdminNotices(): Promise<AdminNotice[]> {
  return (async () => {
    const { data, error } = await supabase
      .from('admin_notices')
      .select('*')
      .order('created_at', { ascending: false })
      .limit(50);
    if (error) throw new ApiError(error.message, error.code);
    return (data ?? []) as AdminNotice[];
  })();
}

// --- Edge Functions ---------------------------------------------------------

export interface ImportRow {
  reg_no: string;
  full_name: string;
  contact_email?: string | null;
}

export const importStudents = (sectionId: string, rows: ImportRow[]) =>
  edge<ImportResult>('admin-import-students', { section_id: sectionId, rows });

export const adminRemoveStudentsBulk = (profileIds: string[]) =>
  edge<BulkRemoveResult>('admin-manage-students', { action: 'remove_bulk', profile_ids: profileIds });

export function repRemoveStudentsBulk(profileIds: string[]): Promise<BulkRemoveResult> {
  return edge<BulkRemoveResult>('rep-manage-students', { action: 'remove_bulk', profile_ids: profileIds });
}

export const resetPassword = (profileId: string) =>
  edge<TempCredentials & { profile_id: string }>('admin-reset-password', { profile_id: profileId });

export type RepAction =
  | { action: 'create'; section_id: string; rep_type: 'cr' | 'lr'; reg_no: string; full_name: string; contact_email?: string | null }
  | { action: 'assign'; section_id: string; rep_type: 'cr' | 'lr'; profile_id: string }
  | { action: 'remove'; profile_id: string };

export interface RepResult {
  profile_id: string;
  reg_no: string;
  full_name?: string;
  role: string;
  rep_type?: string;
  section?: { id: string; name: string };
  temp_password?: string;
  replaced_profile_id?: string | null;
  changed?: boolean;
}

export const manageReps = (payload: RepAction) => edge<RepResult>('admin-manage-reps', payload);

export interface PasskeyActionPayload {
  action: 'register-options' | 'register-verify' | 'login-options' | 'login-verify';
  [key: string]: unknown;
}

export const passkeyRequest = <T>(payload: PasskeyActionPayload) => edge<T>('passkeys', payload);

export const recordDeviceSignal = (visitorId: string) =>
  edge<{ new_device: boolean; device_ref: string }>('device-signal', { visitor_id: visitorId });

// --- Section representatives: timetable & notices --------------------------

export function repSaveSubject(
  subjectId: string | null,
  name: string,
  code: string,
  facultyName: string | null,
): Promise<RepSavedSubject> {
  return rpc<RepSavedSubject>('rep_save_subject', {
    p_subject_id: subjectId,
    p_name: name,
    p_code: code,
    p_faculty_name: facultyName,
  });
}

export function repSaveTimetableSlot(input: {
  slotId: string | null;
  subjectId: string;
  dayOfWeek: number;
  periodNo: number;
  startTime: string;
  endTime: string;
  room: string | null;
}): Promise<RepSavedSlot> {
  return rpc<RepSavedSlot>('rep_save_timetable_slot', {
    p_slot_id: input.slotId,
    p_subject_id: input.subjectId,
    p_day_of_week: input.dayOfWeek,
    p_period_no: input.periodNo,
    p_start_time: input.startTime,
    p_end_time: input.endTime,
    p_room: input.room,
  });
}

export function repDeleteTimetableSlot(slotId: string): Promise<{ deleted: boolean; slot_id: string }> {
  return rpc('rep_delete_timetable_slot', { p_slot_id: slotId });
}

export function repSendNotice(title: string, body: string): Promise<RepNoticeResult> {
  return rpc<RepNoticeResult>('rep_send_notice', { p_title: title, p_body: body });
}

// --- Section representatives: student management ----------------------------

export function repAddStudent(input: { regNo: string; fullName: string; contactEmail?: string | null }): Promise<RepAddStudentResult> {
  return edge<RepAddStudentResult>('rep-manage-students', {
    action: 'add',
    reg_no: input.regNo,
    full_name: input.fullName,
    contact_email: input.contactEmail ?? null,
  });
}

export function repRemoveStudent(profileId: string): Promise<RepRemoveStudentResult> {
  return edge<RepRemoveStudentResult>('rep-manage-students', { action: 'remove', profile_id: profileId });
}

export function repMoveStudent(
  studentId: string,
  sectionId: string,
  effectiveOn?: string | null,
): Promise<RepMoveStudentResult> {
  return rpc<RepMoveStudentResult>('rep_move_student', {
    p_student_id: studentId,
    p_section_id: sectionId,
    p_effective_on: effectiveOn ?? null,
  });
}

// --- App settings -----------------------------------------------------------

export const DEFAULT_SETTINGS: AppSettings = {
  attendance_threshold: 75,
  warning_threshold: 80,
  excused_counts_present: true,
  timezone: 'Asia/Kolkata',
  daily_reminder_time: '07:00',
  suspicious_window_days: 30,
  student_session_timeout_enabled: true,
};

export async function fetchSettings(): Promise<AppSettings> {
  const { data, error } = await supabase.from('settings').select('key, value');
  if (error) throw new ApiError(error.message, error.code);
  const map = new Map<string, unknown>();
  for (const row of (data ?? []) as { key: string; value: unknown }[]) map.set(row.key, row.value);
  const num = (key: string, fallback: number) => {
    const v = map.get(key);
    return typeof v === 'number' && Number.isFinite(v) ? v : fallback;
  };
  const bool = (key: string, fallback: boolean) => {
    const v = map.get(key);
    return typeof v === 'boolean' ? v : fallback;
  };
  const str = (key: string, fallback: string) => {
    const v = map.get(key);
    return typeof v === 'string' && v ? v : fallback;
  };
  return {
    attendance_threshold: num('attendance_threshold', DEFAULT_SETTINGS.attendance_threshold),
    warning_threshold: num('warning_threshold', DEFAULT_SETTINGS.warning_threshold),
    excused_counts_present: bool('excused_counts_present', DEFAULT_SETTINGS.excused_counts_present),
    timezone: str('timezone', DEFAULT_SETTINGS.timezone),
    daily_reminder_time: str('daily_reminder_time', DEFAULT_SETTINGS.daily_reminder_time),
    suspicious_window_days: num('suspicious_window_days', DEFAULT_SETTINGS.suspicious_window_days),
    student_session_timeout_enabled: bool(
      'student_session_timeout_enabled',
      DEFAULT_SETTINGS.student_session_timeout_enabled,
    ),
  };
}

// --- Calendar, audit, deliveries and admin bulk tools ----------------------

export const getMyCalendar = (from: string, to: string) =>
  rpc<CalendarSession[]>('get_my_calendar', { p_from: from, p_to: to });

export const adminUpsertHoliday = (input: HolidayUpsertInput) =>
  rpc<HolidayUpsertResult>('admin_upsert_holiday', {
    p_holiday_id: input.holidayId ?? null,
    p_section_id: input.sectionId ?? null,
    p_date: input.date,
    p_title: input.title,
  });

export const adminDeleteHolidays = (holidayIds: string[]) =>
  rpc<HolidayDeleteResult>('admin_delete_holidays', { p_holiday_ids: holidayIds });

export const adminImportHolidays = (rows: HolidayImportRow[]) =>
  rpc<HolidayImportResult>('admin_import_holidays', { p_rows: rows });

export const adminMoveStudentsBulk = (studentIds: string[], sectionId: string, effectiveOn?: string | null) =>
  rpc<BulkMoveResult>('admin_move_students_bulk', {
    p_student_ids: studentIds,
    p_section_id: sectionId,
    p_effective_on: effectiveOn ?? null,
  });

export interface AuditLogFilters {
  kind?: 'all' | 'attendance' | 'session' | 'admin';
  sectionId?: string | null;
  from?: string | null;
  to?: string | null;
  search?: string | null;
  limit?: number;
  offset?: number;
}

export const adminListAuditLog = (filters: AuditLogFilters = {}) =>
  rpc<AuditLogResult>('admin_list_audit_log', {
    p_kind: filters.kind ?? 'all',
    p_section_id: filters.sectionId ?? null,
    p_from: filters.from ?? null,
    p_to: filters.to ?? null,
    p_search: filters.search ?? null,
    p_limit: filters.limit ?? 50,
    p_offset: filters.offset ?? 0,
  });

export interface DeliveryFilters {
  status?: DeliveryStatus | '' | null;
  channel?: DeliveryChannel | '' | null;
  from?: string | null;
  to?: string | null;
  search?: string | null;
  limit?: number;
  offset?: number;
}

export const adminListNotificationDeliveries = (filters: DeliveryFilters = {}) =>
  rpc<NotificationDeliveryResult>('admin_list_notification_deliveries', {
    p_status: filters.status || null,
    p_channel: filters.channel || null,
    p_from: filters.from ?? null,
    p_to: filters.to ?? null,
    p_search: filters.search ?? null,
    p_limit: filters.limit ?? 50,
    p_offset: filters.offset ?? 0,
  });

export const adminRetryNotificationDeliveries = (deliveryIds: number[]) =>
  rpc<DeliveryRetryResult>('admin_retry_notification_deliveries', { p_delivery_ids: deliveryIds });

export const resetPasswordsBulk = (profileIds: string[]) =>
  edge<BulkResetResult>('admin-reset-password', { profile_ids: profileIds });

export const adminRemoveRepsBulk = (profileIds: string[]) =>
  edge<RepBulkRemoveResult>('admin-manage-reps', { action: 'remove_bulk', profile_ids: profileIds });

export function toThresholds(settings: Pick<AppSettings, 'attendance_threshold' | 'warning_threshold'>) {
  return { danger: settings.attendance_threshold, warning: settings.warning_threshold };
}
