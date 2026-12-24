// TanStack Query hooks for everything the UI reads. Mutations live in the pages
// that trigger them and invalidate the keys defined here.

import { useQuery } from '@tanstack/react-query';
import { supabase } from '../lib/supabase';
import { ApiError, fetchAdminNotices, getMyAttendance, getMyCalendar, getSectionOverview, getSectionReport, getSuspiciousActivity } from '../lib/api';
import { getCachedRead, isOfflineLikeError, markCacheFallback, markCacheFresh, putCachedRead } from '../lib/offline';
import { STATIC_QUERY_STALE_TIME_MS } from '../lib/sync';
import type {
  AttendanceStatus,
  CalendarSession,
  ClassSession,
  Dispute,
  Notification,
  NotificationPreference,
  Profile,
  Section,
  SectionNotice,
  SectionOverview,
  SectionRep,
  SectionReport,
  Subject,
  SuspiciousActivity,
  TimetableSlot,
} from '../types';

export const queryKeys = {
  myAttendance: ['my-attendance'] as const,
  myCalendar: (from: string, to: string) => ['my-calendar', from, to] as const,
  notifications: ['notifications'] as const,
  preferences: ['notification-preferences'] as const,
  sections: ['sections'] as const,
  section: (id: string | null | undefined) => ['section', id] as const,
  profiles: (sectionId: string | null | undefined) => ['profiles', 'section', sectionId] as const,
  reps: (sectionId: string | null | undefined) => ['reps', sectionId] as const,
  subjects: (sectionId: string | null | undefined) => ['subjects', sectionId] as const,
  timetable: (sectionId: string | null | undefined) => ['timetable', sectionId] as const,
  notices: (sectionId: string | null | undefined) => ['notices', sectionId] as const,
  adminNotices: ['admin-notices'] as const,
  holidays: ['holidays'] as const,
  sessions: (sectionId: string | null | undefined, from: string, to: string) => ['sessions', sectionId, from, to] as const,
  records: (sectionId: string | null | undefined, from: string, to: string) => ['records', sectionId, from, to] as const,
  overview: (sectionId: string | null | undefined) => ['overview', sectionId] as const,
  report: (sectionId: string | null | undefined, from: string, to: string) => ['report', sectionId, from, to] as const,
  disputes: (scope: string) => ['disputes', scope] as const,
  myHistory: ['my-history'] as const,
  suspicious: ['suspicious'] as const,
};

// --- Offline read cache -----------------------------------------------------

// Set by AuthContext to the signed-in student/representative profile id (null
// for admins, so admin tools and reports always require a live connection).
let readCacheUserId: string | null = null;

export function setReadCacheUser(userId: string | null): void {
  readCacheUserId = userId;
}

async function cachedRead<T>(cacheKey: string, fetcher: () => Promise<T>): Promise<T> {
  const userId = readCacheUserId;
  try {
    const data = await fetcher();
    markCacheFresh();
    if (userId) void putCachedRead(userId, cacheKey, data);
    return data;
  } catch (error) {
    if (userId && isOfflineLikeError(error)) {
      const cached = await getCachedRead(userId, cacheKey);
      if (cached) {
        markCacheFallback(cached.savedAt);
        return cached.data as T;
      }
    }
    throw error;
  }
}

function readKey(key: unknown, scope?: string): string {
  return JSON.stringify(scope ? [key, scope] : key);
}

// --- Student ----------------------------------------------------------------

export function useMyAttendance() {
  return useQuery({
    queryKey: queryKeys.myAttendance,
    queryFn: () => cachedRead(readKey(queryKeys.myAttendance), getMyAttendance),
  });
}

export function useMyCalendar(from: string, to: string) {
  return useQuery({
    queryKey: queryKeys.myCalendar(from, to),
    queryFn: () => cachedRead(readKey(queryKeys.myCalendar(from, to)), () => getMyCalendar(from, to)),
  });
}

export type { CalendarSession };

export interface HistoryRecord {
  id: string;
  status: AttendanceStatus;
  updated_at: string;
}

export interface HistorySession {
  id: string;
  date: string;
  period_no: number;
  start_time: string | null;
  end_time: string | null;
  room: string | null;
  status: 'held' | 'cancelled' | 'holiday';
  subject_id: string;
  section_id: string;
  subjects: { name: string; code: string } | null;
  attendance_records: HistoryRecord[];
}

/** Held/cancelled classes across every section the student has been enrolled in.
 *  Passing the signed-in profile id keeps a CR/LR's own record separate from
 *  the other students' records they are allowed to see for their section. */
export function useMyHistory(profileId?: string | null) {
  return useQuery({
    queryKey: queryKeys.myHistory,
    queryFn: () => cachedRead(readKey(queryKeys.myHistory, profileId ?? 'self'), async () => {
      let query = supabase
        .from('class_sessions')
        .select(
          'id, date, period_no, start_time, end_time, room, status, subject_id, section_id, subjects!class_sessions_subject_id_section_id_fkey(name, code), attendance_records(id, status, updated_at)',
        )
        .order('date', { ascending: false })
        .order('period_no', { ascending: false })
        .limit(240);
      if (profileId) query = query.eq('attendance_records.student_id', profileId);
      const { data, error } = await query;
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as unknown as HistorySession[];
    }),
  });
}

export interface StudentDisputeRow {
  id: string;
  record_id: string;
  student_id: string;
  message: string;
  status: 'pending' | 'approved' | 'rejected';
  resolved_at: string | null;
  created_at: string;
  attendance_records: {
    id: string;
    class_sessions: {
      id: string;
      date: string;
      period_no: number;
      subject_id: string;
      subjects: { name: string; code: string } | null;
    } | null;
  } | null;
}

export function useMyDisputes(enabled: boolean, studentId?: string | null) {
  return useQuery({
    queryKey: queryKeys.disputes('mine'),
    enabled,
    queryFn: () => cachedRead(readKey(queryKeys.disputes('mine'), studentId ?? 'self'), async () => {
      let query = supabase
        .from('disputes')
        .select(
          'id, record_id, student_id, message, status, resolved_at, created_at, attendance_records!disputes_record_id_fkey(id, class_sessions!attendance_records_session_id_fkey(id, date, period_no, subject_id, subjects!class_sessions_subject_id_section_id_fkey(name, code)))',
        )
        .order('created_at', { ascending: false })
        .limit(60);
      if (studentId) query = query.eq('student_id', studentId);
      const { data, error } = await query;
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as unknown as StudentDisputeRow[];
    }),
  });
}

// --- Notifications ----------------------------------------------------------

export function useNotifications(enabled = true) {
  return useQuery({
    queryKey: queryKeys.notifications,
    enabled,
    queryFn: () => cachedRead(readKey(queryKeys.notifications), async () => {
      const { data, error } = await supabase
        .from('notifications')
        .select('*')
        .order('created_at', { ascending: false })
        .limit(100);
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as Notification[];
    }),
  });
}

export function useNotificationPreferences(enabled = true) {
  return useQuery({
    queryKey: queryKeys.preferences,
    enabled,
    queryFn: async () => {
      const { data, error } = await supabase
        .from('notification_preferences')
        .select('profile_id, daily_reminder, email_fallback')
        .maybeSingle();
      if (error) throw new ApiError(error.message, error.code);
      const fallback: NotificationPreference = { profile_id: '', daily_reminder: false, email_fallback: true };
      return (data as NotificationPreference | null) ?? fallback;
    },
  });
}

// --- Sections & rosters -----------------------------------------------------

export function useSections() {
  return useQuery({
    queryKey: queryKeys.sections,
    refetchInterval: false,
    staleTime: STATIC_QUERY_STALE_TIME_MS,
    queryFn: async () => {
      const { data, error } = await supabase.from('sections').select('*').order('year').order('name');
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as Section[];
    },
  });
}

export function useSection(sectionId: string | null | undefined) {
  return useQuery({
    queryKey: queryKeys.section(sectionId),
    enabled: Boolean(sectionId),
    queryFn: () => cachedRead(readKey(queryKeys.section(sectionId)), async () => {
      const { data, error } = await supabase.from('sections').select('*').eq('id', sectionId as string).maybeSingle();
      if (error) throw new ApiError(error.message, error.code);
      return data as Section | null;
    }),
  });
}

export function useSectionRoster(sectionId: string | null | undefined, enabled = true, includeReps = false) {
  return useQuery({
    queryKey: [...queryKeys.profiles(sectionId), includeReps ? 'with-reps' : 'students'],
    enabled: enabled && Boolean(sectionId),
    queryFn: () => cachedRead(readKey([...queryKeys.profiles(sectionId), includeReps ? 'with-reps' : 'students']), async () => {
      // CR/LR accounts are students too, so marking rosters include them. Admin
      // lists keep students only (representatives have their own management UI).
      const roles = includeReps ? ['student', 'cr', 'lr'] : ['student'];
      const { data, error } = await supabase
        .from('profiles')
        .select('*')
        .eq('section_id', sectionId as string)
        .in('role', roles)
        .order('reg_no');
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as Profile[];
    }),
  });
}

export interface RepWithProfile extends SectionRep {
  profile: Pick<Profile, 'id' | 'reg_no' | 'full_name' | 'contact_email' | 'must_change_password'> | null;
}

export function useSectionReps(sectionId: string | null | undefined, enabled = true) {
  return useQuery({
    queryKey: queryKeys.reps(sectionId),
    enabled: enabled && Boolean(sectionId),
    queryFn: () => cachedRead(readKey(queryKeys.reps(sectionId)), async () => {
      const { data, error } = await supabase.from('section_reps').select('*').eq('section_id', sectionId as string);
      if (error) throw new ApiError(error.message, error.code);
      const reps = (data ?? []) as SectionRep[];
      if (reps.length === 0) return [] as RepWithProfile[];
      const { data: profiles, error: profileError } = await supabase
        .from('profiles')
        .select('id, reg_no, full_name, contact_email, must_change_password')
        .in('id', reps.map((r) => r.profile_id));
      if (profileError) throw new ApiError(profileError.message, profileError.code);
      const map = new Map((profiles ?? []).map((p) => [(p as Profile).id, p as Pick<Profile, 'id' | 'reg_no' | 'full_name' | 'contact_email' | 'must_change_password'>]));
      return reps.map((rep) => ({ ...rep, profile: map.get(rep.profile_id) ?? null })) as RepWithProfile[];
    }),
  });
}

export function useSectionSubjects(sectionId: string | null | undefined, activeOnly = true) {
  return useQuery({
    queryKey: [...queryKeys.subjects(sectionId), activeOnly] as const,
    enabled: Boolean(sectionId),
    queryFn: () => cachedRead(readKey([...queryKeys.subjects(sectionId), activeOnly]), async () => {
      let query = supabase.from('subjects').select('*').eq('section_id', sectionId as string).order('code');
      if (activeOnly) query = query.eq('is_active', true);
      const { data, error } = await query;
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as Subject[];
    }),
  });
}

export function useTimetable(sectionId: string | null | undefined) {
  return useQuery({
    queryKey: queryKeys.timetable(sectionId),
    enabled: Boolean(sectionId),
    queryFn: () => cachedRead(readKey(queryKeys.timetable(sectionId)), async () => {
      const { data, error } = await supabase
        .from('timetable_slots')
        .select('*')
        .eq('section_id', sectionId as string)
        .order('day_of_week')
        .order('period_no');
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as TimetableSlot[];
    }),
  });
}

export function useSectionNotices(sectionId: string | null | undefined, enabled = true) {
  return useQuery({
    queryKey: queryKeys.notices(sectionId),
    enabled: enabled && Boolean(sectionId),
    queryFn: () => cachedRead(readKey(queryKeys.notices(sectionId)), async () => {
      const { data, error } = await supabase
        .from('section_notices')
        .select('*')
        .eq('section_id', sectionId as string)
        .order('created_at', { ascending: false })
        .limit(30);
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as SectionNotice[];
    }),
  });
}

export function useAdminNotices(enabled = true) {
  return useQuery({
    queryKey: queryKeys.adminNotices,
    enabled,
    queryFn: fetchAdminNotices,
  });
}

export function useHolidays() {
  return useQuery({
    queryKey: queryKeys.holidays,
    refetchInterval: false,
    staleTime: STATIC_QUERY_STALE_TIME_MS,
    queryFn: () => cachedRead(readKey(queryKeys.holidays), async () => {
      const { data, error } = await supabase.from('holidays').select('id, section_id, date, title').order('date');
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as { id: string; section_id: string | null; date: string; title: string }[];
    }),
  });
}

export function useSectionSessions(sectionId: string | null | undefined, from: string, to: string) {
  return useQuery({
    queryKey: queryKeys.sessions(sectionId, from, to),
    enabled: Boolean(sectionId),
    queryFn: () => cachedRead(readKey(queryKeys.sessions(sectionId, from, to)), async () => {
      const { data, error } = await supabase
        .from('class_sessions')
        .select('*')
        .eq('section_id', sectionId as string)
        .gte('date', from)
        .lte('date', to)
        .order('date', { ascending: false })
        .order('period_no', { ascending: false });
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as ClassSession[];
    }),
  });
}

export interface RecordWithSession {
  id: string;
  session_id: string;
  student_id: string;
  status: AttendanceStatus;
  updated_at: string;
  marked_by: string | null;
  class_sessions: { id: string; date: string; period_no: number; status: 'held' | 'cancelled' | 'holiday'; section_id: string; subject_id: string } | null;
}

export function useSectionRecords(sectionId: string | null | undefined, from: string, to: string) {
  return useQuery({
    queryKey: queryKeys.records(sectionId, from, to),
    enabled: Boolean(sectionId),
    queryFn: () => cachedRead(readKey(queryKeys.records(sectionId, from, to)), async () => {
      const { data, error } = await supabase
        .from('attendance_records')
        .select('id, session_id, student_id, status, updated_at, marked_by, class_sessions!inner(id, date, period_no, status, section_id, subject_id)')
        .eq('class_sessions.section_id', sectionId as string)
        .gte('class_sessions.date', from)
        .lte('class_sessions.date', to);
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as unknown as RecordWithSession[];
    }),
  });
}

// --- Rep / admin views ------------------------------------------------------

export function useSectionOverview(sectionId: string | null | undefined, enabled = true) {
  return useQuery({
    queryKey: queryKeys.overview(sectionId),
    enabled: enabled && Boolean(sectionId),
    queryFn: () => cachedRead(readKey(queryKeys.overview(sectionId)), () => getSectionOverview(sectionId as string)),
  });
}

export function useSectionReport(sectionId: string | null | undefined, from: string, to: string, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.report(sectionId, from, to),
    enabled: enabled && Boolean(sectionId),
    queryFn: () => getSectionReport(sectionId as string, from, to),
  });
}

export interface RepDisputeRow {
  id: string;
  record_id: string;
  student_id: string;
  message: string;
  status: 'pending' | 'approved' | 'rejected';
  created_at: string;
  resolved_at: string | null;
  attendance_records: {
    id: string;
    status: AttendanceStatus;
    class_sessions: {
      id: string;
      date: string;
      period_no: number;
      status: string;
      section_id: string;
      subjects: { name: string; code: string } | null;
    } | null;
    profiles: { full_name: string; reg_no: string } | null;
  } | null;
}

export function useRepDisputes(enabled = true) {
  return useQuery({
    queryKey: queryKeys.disputes('section'),
    enabled,
    queryFn: () => cachedRead(readKey(queryKeys.disputes('section')), async () => {
      const { data, error } = await supabase
        .from('disputes')
        .select(
          'id, record_id, student_id, message, status, created_at, resolved_at, attendance_records!disputes_record_id_fkey(id, status, class_sessions!attendance_records_session_id_fkey(id, date, period_no, status, section_id, subjects!class_sessions_subject_id_section_id_fkey(name, code)), profiles!attendance_records_student_id_fkey(full_name, reg_no))',
        )
        .order('created_at', { ascending: false })
        .limit(100);
      if (error) throw new ApiError(error.message, error.code);
      return (data ?? []) as unknown as RepDisputeRow[];
    }),
  });
}

export function useSuspiciousActivity(enabled = true) {
  return useQuery({
    queryKey: queryKeys.suspicious,
    enabled,
    queryFn: () => getSuspiciousActivity(),
  });
}

export type { SectionOverview, SectionReport, SuspiciousActivity, Dispute };
