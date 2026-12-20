import { QueryClient } from '@tanstack/react-query';
import {
  QUERY_STALE_TIME_MS,
  SYNC_POLL_INTERVAL_IN_BACKGROUND,
  SYNC_POLL_INTERVAL_MS,
} from './sync';

/**
 * App-wide TanStack Query client.
 *
 * - 15 s polling for active data queries, paused automatically while the tab
 *   is hidden (battery-friendly, `refetchIntervalInBackground: false`).
 * - Immediate refresh on window focus / tab visibility change.
 * - Immediate refresh on navigation/mount (`staleTime: 0`, `refetchOnMount`).
 * - Immediate refresh after reconnect and after writes (mutations invalidate).
 */
export function createAppQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: QUERY_STALE_TIME_MS,
        refetchInterval: SYNC_POLL_INTERVAL_MS,
        refetchIntervalInBackground: SYNC_POLL_INTERVAL_IN_BACKGROUND,
        refetchOnWindowFocus: true,
        refetchOnMount: true,
        refetchOnReconnect: true,
        retry: 1,
      },
      mutations: {
        retry: 0,
      },
    },
  });
}

export const queryClient = createAppQueryClient();
