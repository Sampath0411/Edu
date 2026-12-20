import { describe, expect, it, vi } from 'vitest';
import { createAppQueryClient } from './queryClient';
import {
  ATTENDANCE_SYNC_ROOTS,
  QUERY_STALE_TIME_MS,
  STATIC_QUERY_ROOTS,
  STATIC_QUERY_STALE_TIME_MS,
  SYNC_POLL_INTERVAL_IN_BACKGROUND,
  SYNC_POLL_INTERVAL_MS,
  invalidateAttendanceQueries,
  isStaticQueryKey,
  queryRoot,
  refetchIntervalForQueryKey,
  staleTimeForQueryKey,
} from './sync';

describe('web auto-sync policy', () => {
  it('polls active data queries every 15 seconds', () => {
    expect(SYNC_POLL_INTERVAL_MS).toBe(15_000);
    expect(SYNC_POLL_INTERVAL_IN_BACKGROUND).toBe(false);
  });

  it('configures the app QueryClient for foreground polling, focus refresh and fresh mounts', () => {
    const client = createAppQueryClient();
    const queries = client.getDefaultOptions().queries!;
    expect(queries.refetchInterval).toBe(15_000);
    expect(queries.refetchIntervalInBackground).toBe(false);
    expect(queries.refetchOnWindowFocus).toBe(true);
    expect(queries.refetchOnMount).toBe(true);
    expect(queries.refetchOnReconnect).toBe(true);
    expect(queries.staleTime).toBe(QUERY_STALE_TIME_MS);
    // Data is stale immediately so navigation/mount and focus refetch instantly,
    // while polling handles the "time to time" sync with the Android app.
    expect(QUERY_STALE_TIME_MS).toBe(0);
    expect(client.getDefaultOptions().mutations?.retry).toBe(0);
  });

  it('polls live data keys such as attendance, notifications, sessions and records', () => {
    for (const key of [
      ['my-attendance'],
      ['my-history'],
      ['notifications'],
      ['overview', 'section-1'],
      ['sessions', 'section-1', '2026-12-20', '2026-12-20'],
      ['records', 'section-1', '2026-12-20', '2026-12-20'],
      ['disputes', 'section'],
      ['suspicious'],
    ]) {
      expect(isStaticQueryKey(key)).toBe(false);
      expect(refetchIntervalForQueryKey(key)).toBe(15_000);
      expect(staleTimeForQueryKey(key)).toBe(0);
    }
  });

  it('disables polling for static keys only, while still refreshing on focus/mount', () => {
    expect([...STATIC_QUERY_ROOTS].sort()).toEqual(['holidays', 'passkeys', 'sections', 'trusted-devices']);
    for (const root of STATIC_QUERY_ROOTS) {
      expect(isStaticQueryKey([root])).toBe(true);
      expect(refetchIntervalForQueryKey([root])).toBe(false);
      expect(staleTimeForQueryKey([root])).toBe(STATIC_QUERY_STALE_TIME_MS);
    }
    expect(isStaticQueryKey(['sections'])).toBe(true);
    expect(isStaticQueryKey(['sessions', 'section-1'])).toBe(false);
    expect(queryRoot([])).toBe('');
  });

  it('invalidates every attendance-related root after writes and offline sync', async () => {
    const invalidateQueries = vi.fn().mockResolvedValue(undefined);
    await invalidateAttendanceQueries({ invalidateQueries });
    const keys = invalidateQueries.mock.calls.map((call) => call[0].queryKey);
    for (const root of ATTENDANCE_SYNC_ROOTS) {
      expect(keys).toContainEqual([root]);
    }
    expect(ATTENDANCE_SYNC_ROOTS).toContain('sessions');
    expect(ATTENDANCE_SYNC_ROOTS).toContain('records');
    expect(ATTENDANCE_SYNC_ROOTS).toContain('overview');
    expect(ATTENDANCE_SYNC_ROOTS).toContain('my-attendance');
    expect(ATTENDANCE_SYNC_ROOTS).toContain('pending-marks');
  });
});
