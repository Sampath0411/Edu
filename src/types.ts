import type { AttendanceStatus, RiskState, SessionStatus } from './lib/attendance';

export type Role = 'student' | 'cr' | 'lr' | 'admin';
export type RepType = 'CR' | 'LR';
export type DisputeStatus = 'pending' | 'approved' | 'rejected';
export type NotificationType =
  | 'attendance_warning'
  | 'attendance_danger'
  | 'daily_reminder'
  | 'dispute_approved'
  | 'dispute_rejected'
  | 'new_device'
  | 'general';

export interface Profile {
  id: string;
  reg_no: string;
  full_name: string;
  role: Role;
  section_id: string | null;
  contact_email: string | null;
  must_change_password: boolean;
  created_at: string;
  updated_at: string;
}

export interface Section {
  id: string;
  name: string;
  year: number;
  department: string;
  created_at: string;
  updated_at: string;
}

export interface SectionRep {
  section_id: string;
  profile_id: string;
  rep_type: RepType;
  created_at: string;
}

export interface Subject {
  id: string;
  section_id: string;
  name: string;
  code: string;
  faculty_name: string | null;
  is_active: boolean;
  created_at: string;
  updated_at: string;
}

export interface TimetableSlot {
  id: string;
  section_id: string;
  subject_id: string;
  day_of_week: number; // 1 = Monday … 7 = Sunday
  period_no: number;
  start_time: string;
  end_time: string;
  room: string | null;
}

export interface Holiday {
  id: string;
  section_id: string | null;
  date: string;
  title: string;
}

export interface SectionNotice {
  id: string;
  section_id: string;
  author_id: string | null;
  title: string;
  body: string;
  created_at: string;
}

export interface RepSavedSubject {
  id: string;
  section_id: string;
  name: string;
  code: string;
  faculty_name: string | null;
  is_active: boolean;
  created_at: string;
}

export interface RepSavedSlot {
  slot_id: string;
  section_id: string;
  subject_id: string;
  day_of_week: number;
  period_no: number;
  start_time: string;
  end_time: string;
  room: string | null;
}

export interface RepNoticeResult {
  notice_id: string;
  recipients: number;
  created_at: string;
}

export interface RepAddedStudent {
  profile_id: string;
  reg_no: string;
  full_name: string;
  contact_email: string | null;
  section_id: string;
}

export interface RepAddStudentResult {
  student: RepAddedStudent;
  temp_password: string;
}

export interface RepRemoveStudentResult {
  profile_id: string;
  reg_no: string;
  full_name: string;
  removed: boolean;
}

export interface BulkRemoveResult {
  removed: { profile_id: string; reg_no: string; full_name: string }[];
  failed: { profile_id: string; reg_no: string; full_name: string; error: string }[];
}

export interface AdminNotice {
  id: string;
  section_id: string | null;
  author_id: string | null;
  title: string;
  body: string;
  created_at: string;
}

export interface AdminNoticeResult {
  notice_id: string;
  recipients: number;
  section_id: string | null;
  created_at: string;
}

export interface RepMoveStudentResult {
  student_id: string;
  from_section_id: string | null;
  to_section_id: string;
  effective_on: string;
}

export interface ClassSession {
  id: string;
  section_id: string;
  subject_id: string;
  slot_id: string | null;
  date: string;
  period_no: number;
  start_time: string | null;
  end_time: string | null;
  room: string | null;
  status: SessionStatus;
  is_substitute: boolean;
  created_by: string | null;
  created_at: string;
  updated_at: string;
}

export interface AttendanceRecord {
  id: string;
  session_id: string;
  student_id: string;
  status: AttendanceStatus;
  marked_by: string | null;
  created_at: string;
  updated_at: string;
}

export interface AttendanceAuditEntry {
  id: number;
  record_id: string;
  session_id: string;
  student_id: string;
  old_status: AttendanceStatus | null;
  new_status: AttendanceStatus | null;
  changed_by: string | null;
  changed_at: string;
  reason: string | null;
}

export interface Dispute {
  id: string;
  record_id: string;
  student_id: string;
  message: string;
  status: DisputeStatus;
  resolved_by: string | null;
  resolved_at: string | null;
  created_at: string;
}

export interface Notification {
  id: string;
  profile_id: string;
  type: NotificationType;
  title: string;
  body: string;
  link: string | null;
  data: Record<string, unknown>;
  read_at: string | null;
  created_at: string;
}

export interface NotificationPreference {
  profile_id: string;
  daily_reminder: boolean;
  email_fallback: boolean;
}

export interface Passkey {
  id: string;
  profile_id: string;
  credential_id: string;
  transports: string[];
  device_label: string;
  backed_up: boolean;
  created_at: string;
  last_used_at: string | null;
}

export interface TrustedDevice {
  id: string;
  profile_id: string;
  visitor_hash: string;
  user_agent: string | null;
  first_seen: string;
  last_seen: string;
}

export interface AppSettings {
  attendance_threshold: number;
  warning_threshold: number;
  excused_counts_present: boolean;
  timezone: string;
  daily_reminder_time: string;
  suspicious_window_days: number;
  student_session_timeout_enabled: boolean;
}

// --- RPC payloads ----------------------------------------------------------

export interface SubjectAttendance {
  subject_id: string;
  name: string;
  code: string;
  is_current: boolean;
  total: number;
  attended: number;
  missed: number;
}

export interface Counts {
  total: number;
  attended: number;
  missed: number;
}

export interface MyAttendance {
  threshold: number;
  warning_threshold: number;
  excused_counts_present: boolean;
  overall: Counts;
  subjects: SubjectAttendance[];
}

export interface OverviewStudent extends Counts {
  student_id: string;
  reg_no: string;
  full_name: string;
  contact_email: string | null;
  must_change_password: boolean;
}

export interface SectionOverview {
  section_id: string;
  threshold: number;
  warning_threshold: number;
  students: OverviewStudent[];
}

export interface ReportStudent extends Counts {
  student_id: string;
  reg_no: string;
  full_name: string;
}

export interface ReportSubject {
  subject_id: string;
  code: string;
  name: string;
  held_classes: number;
  total_marks: number;
  attended_marks: number;
  average_percentage: number;
}

export interface ReportCell extends Counts {
  student_id: string;
  subject_id: string;
}

export interface SectionReport {
  section_id: string;
  from: string;
  to: string;
  threshold: number;
  warning_threshold: number;
  students: ReportStudent[];
  subjects: ReportSubject[];
  matrix: ReportCell[];
}

export interface SuspiciousDevice {
  device_ref: string;
  total_accounts: number;
  last_seen: string;
  accounts: {
    profile_id: string;
    reg_no: string;
    full_name: string;
    section_id: string | null;
    section_name: string | null;
    last_seen: string;
  }[];
}

export interface SuspiciousActivity {
  window_days: number;
  devices: SuspiciousDevice[];
}

export interface AttendanceRowInput {
  student_id: string;
  status: AttendanceStatus;
}

export interface SessionInput {
  subject_id: string;
  slot_id?: string | null;
  date: string;
  period_no: number;
  start_time?: string | null;
  end_time?: string | null;
  room?: string | null;
  is_substitute?: boolean;
}

export interface SaveBatchResult {
  session_id: string;
  status: 'held';
  changed_records: number;
}

export interface TempCredentials {
  reg_no: string;
  full_name: string;
  temp_password: string;
}

export interface ImportResult {
  section: { id: string; name: string };
  created: (TempCredentials & { profile_id: string })[];
  failed: { reg_no: string; full_name: string; error: string }[];
}

export type { AttendanceStatus, RiskState, SessionStatus };

// --- Calendar, audit, delivery and bulk admin payloads ---------------------

export interface CalendarSession {
  id: string;
  date: string;
  period_no: number;
  start_time: string | null;
  end_time: string | null;
  room: string | null;
  status: 'held' | 'cancelled' | 'holiday';
  is_substitute: boolean;
  subject_id: string;
  section_id: string;
  subject_name: string | null;
  subject_code: string | null;
  attendance_status: AttendanceStatus | null;
  record_id: string | null;
}

export interface HolidayUpsertInput {
  holidayId?: string | null;
  sectionId?: string | null;
  date: string;
  title: string;
}

export interface HolidayUpsertResult {
  id: string;
  section_id: string | null;
  date: string;
  title: string;
  created: boolean;
}

export interface HolidayImportRow {
  date: string;
  title: string;
  section_id?: string | null;
}

export interface HolidayImportResult {
  imported: number;
  updated: number;
  skipped: number;
  errors: { row: number; date: string; title: string; error: string }[];
}

export interface HolidayDeleteResult {
  deleted: number;
  holidays: Holiday[];
}

export interface BulkMoveResult {
  moved: RepMoveStudentResult[];
  failed: { student_id: string; reg_no: string; full_name: string; error: string }[];
  target_section: { id: string; name: string };
  effective_on: string;
}

export interface AuditLogEntry {
  id: string;
  source_id: number;
  kind: 'attendance' | 'session' | 'admin';
  occurred_at: string;
  actor_id: string | null;
  actor_reg_no: string | null;
  actor_name: string | null;
  section_id: string | null;
  section_name: string | null;
  student_id: string | null;
  student_reg_no: string | null;
  student_name: string | null;
  subject_name: string | null;
  subject_code: string | null;
  session_date: string | null;
  period_no: number | null;
  old_status: string | null;
  new_status: string | null;
  reason: string | null;
  details: Record<string, unknown>;
}

export interface AuditLogResult {
  total: number;
  rows: AuditLogEntry[];
  limit: number;
  offset: number;
}

export type DeliveryStatus = 'pending' | 'sent' | 'failed' | 'skipped';
export type DeliveryChannel = 'push' | 'email';

export interface NotificationDelivery {
  id: number;
  notification_id: string;
  channel: DeliveryChannel;
  status: DeliveryStatus;
  attempted_at: string;
  error: string | null;
  attempts: number;
  locked_until: string | null;
  notification_type: string;
  title: string;
  body: string;
  link: string | null;
  notification_created_at: string;
  profile_id: string;
  reg_no: string;
  full_name: string;
  contact_email: string | null;
  section_name: string | null;
}

export interface NotificationDeliveryResult {
  total: number;
  rows: NotificationDelivery[];
  counts: Record<DeliveryStatus, number>;
  limit: number;
  offset: number;
}

export interface DeliveryRetryResult {
  retried: number;
  skipped: number;
  retried_ids: number[];
}

export interface BulkResetRow {
  profile_id: string;
  reg_no?: string;
  full_name?: string;
  temp_password?: string;
  error?: string;
}

export interface BulkResetResult {
  results: BulkResetRow[];
  reset: number;
  failed: number;
}

export interface RepBulkRemoveResult {
  removed: { profile_id: string; reg_no: string; full_name: string }[];
  failed: { profile_id: string; reg_no?: string; full_name?: string; error: string }[];
}
