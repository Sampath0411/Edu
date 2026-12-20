// Shared web auto-sync policy. The web app stays in step with the Android app
// "time to time" by polling active data queries every 15 seconds while the
// tab is visible and refreshing immediately on focus/visibility change, on
// navigation/mount (staleTime 0) and right after any write (invalidation).

export const SYNC_POLL_INTERVAL_MS = 15_000;
export const SYNC_POLL_INTERVAL_IN_BACKGROUND = false;
export const QUERY_STALE_TIME_MS = 0;
export const STATIC_QUERY_STALE_TIME_MS = 60_000;

// Query-key roots that change rarely. They still refresh on mount/navigation,
// on focus/visibility, after reconnect and after their own mutations, but do
// not spend battery/network polling every 15 seconds.
export const STATIC_QUERY_ROOTS: ReadonlySet<string> = new Set([
  'sections',
  'holidays',
  'passkeys',
  'trusted-devices',
]);

export function queryRoot(queryKey: readonly unknown[]): string {
  return typeof queryKey[0] === 'string' ? queryKey[0] : '';
}

export function isStaticQueryKey(queryKey: readonly unknown[]): boolean {
  return STATIC_QUERY_ROOTS.has(queryRoot(queryKey));
}

export function refetchIntervalForQueryKey(queryKey: readonly unknown[]): number | false {
  return isStaticQueryKey(queryKey) ? false : SYNC_POLL_INTERVAL_MS;
}

export function staleTimeForQueryKey(queryKey: readonly unknown[]): number {
  return isStaticQueryKey(queryKey) ? STATIC_QUERY_STALE_TIME_MS : QUERY_STALE_TIME_MS;
}

// Query roots affected by attendance writes (marking, cancelling, disputes,
// offline queue flush). Mutations and the offline sync invalidate all of them.
export const ATTENDANCE_SYNC_ROOTS = [
  'sessions',
  'records',
  'overview',
  'report',
  'my-attendance',
  'my-history',
  'notifications',
  'pending-marks',
] as const;

export interface QueryInvalidator {
  invalidateQueries(filters: { queryKey: readonly unknown[] }): Promise<unknown> | unknown;
}

export function invalidateAttendanceQueries(queryClient: QueryInvalidator): Promise<unknown> {
  return Promise.all(
    ATTENDANCE_SYNC_ROOTS.map((root) => queryClient.invalidateQueries({ queryKey: [root] })),
  );
}
