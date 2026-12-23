// Offline queue for attendance marking. When a CR/LR marks a class on a flaky
// connection, the batch is stored in IndexedDB and retried automatically.

import { openDB, type DBSchema, type IDBPDatabase } from 'idb';
import { ApiError, saveAttendanceBatch } from './api';
import type { AttendanceRowInput, SessionInput } from '../types';

export interface PendingMark {
  id?: number;
  sectionId: string;
  session: SessionInput;
  records: AttendanceRowInput[];
  reason: string | null;
  createdAt: number;
  markedBy: string;
  attempts?: number;
  lastError?: string | null;
}

interface QueueDB extends DBSchema {
  'pending-marks': {
    key: number;
    value: PendingMark;
    indexes: { 'by-created': number };
  };
}

const DB_NAME = 'student-attendance';
const MAX_SYNC_ATTEMPTS = 6;
let dbPromise: Promise<IDBPDatabase<QueueDB>> | null = null;

function getDb(): Promise<IDBPDatabase<QueueDB>> {
  if (!dbPromise) {
    dbPromise = openDB<QueueDB>(DB_NAME, 1, {
      upgrade(db) {
        if (!db.objectStoreNames.contains('pending-marks')) {
          const store = db.createObjectStore('pending-marks', { keyPath: 'id', autoIncrement: true });
          store.createIndex('by-created', 'createdAt');
        }
      },
    }).catch((error) => {
      // A failed open (private mode, blocked storage, transient browser error)
      // must not poison the cached promise forever.
      dbPromise = null;
      throw error;
    });
  }
  return dbPromise;
}

/** True when two queued batches describe the same class session. */
export function sameQueuedSession(
  item: Pick<PendingMark, 'sectionId' | 'session' | 'markedBy'>,
  sectionId: string,
  session: SessionInput,
  markedBy?: string,
): boolean {
  return (
    item.sectionId === sectionId &&
    (markedBy === undefined || item.markedBy === markedBy) &&
    item.session.date === session.date &&
    item.session.period_no === session.period_no &&
    item.session.subject_id === session.subject_id &&
    (item.session.slot_id ?? null) === (session.slot_id ?? null)
  );
}

export async function queuePendingMark(mark: Omit<PendingMark, 'id' | 'createdAt'>): Promise<number> {
  const db = await getDb();
  // One queued batch per class session: re-saving the same period replaces the
  // pending batch instead of stacking duplicates that would replay out of order.
  const existing = await db.getAllFromIndex('pending-marks', 'by-created');
  const duplicate = existing.find((item) => sameQueuedSession(item, mark.sectionId, mark.session, mark.markedBy));
  if (duplicate && duplicate.id !== undefined) {
    await db.put('pending-marks', {
      ...duplicate,
      ...mark,
      id: duplicate.id,
      createdAt: Date.now(),
      attempts: 0,
      lastError: null,
    });
    return duplicate.id;
  }
  return db.add('pending-marks', { ...mark, createdAt: Date.now(), attempts: 0, lastError: null });
}

export async function listPendingMarks(): Promise<PendingMark[]> {
  try {
    const db = await getDb();
    return await db.getAllFromIndex('pending-marks', 'by-created');
  } catch {
    return [];
  }
}

export async function findPendingMark(
  sectionId: string,
  session: SessionInput,
  markedBy?: string,
): Promise<PendingMark | null> {
  const pending = await listPendingMarks();
  return pending.find((item) => sameQueuedSession(item, sectionId, session, markedBy)) ?? null;
}

export async function removePendingMark(id: number): Promise<void> {
  const db = await getDb();
  await db.delete('pending-marks', id);
}

export async function pendingMarkCount(): Promise<number> {
  try {
    const db = await getDb();
    return await db.count('pending-marks');
  } catch {
    return 0;
  }
}

export interface FlushScope {
  userId: string;
  sectionId: string | null;
  role: string;
}

export interface FlushResult {
  synced: number;
  failed: number;
  dropped: number;
  lastError: string | null;
  droppedErrors: string[];
}

function isTransientSyncError(error: unknown): boolean {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) return true;
  const message = error instanceof Error ? error.message : String(error ?? '');
  if (/failed to fetch|networkerror|network request failed|load failed|fetch failed|internet connection|timeout|timed out|abort/i.test(message)) {
    return true;
  }
  if (error instanceof ApiError) {
    // PostgREST/Postgres authorization or validation failures will never
    // succeed by retrying the same payload.
    if (error.code && /^(22|23|42|PGRST|P0)/i.test(error.code)) return false;
    if (/session|signed in|permission|not enrolled|student not found|does not belong|must be|required|too many/i.test(error.message)) {
      return false;
    }
  }
  // Unknown errors are treated as transient so data is never dropped on a
  // blip; MAX_SYNC_ATTEMPTS still bounds how long a broken batch is retried.
  return true;
}

// Guards against two flushes (e.g. the online event and the focus listener)
// sending the same queued batch at the same time.
let flushInFlight: Promise<FlushResult> | null = null;

/**
 * Try to send queued batches belonging to the signed-in representative.
 * Successful and permanently rejected batches are removed; transient failures
 * stay for later up to MAX_SYNC_ATTEMPTS. Batches belonging to other accounts
 * or another section are left untouched.
 */
export function flushPendingMarks(scope?: FlushScope): Promise<FlushResult> {
  if (flushInFlight) return flushInFlight;
  const run = (async (): Promise<FlushResult> => {
    const pending = await listPendingMarks();
    const eligible = scope
      ? pending.filter(
          (item) =>
            item.markedBy === scope.userId &&
            (scope.role === 'cr' || scope.role === 'lr') &&
            Boolean(scope.sectionId) &&
            item.sectionId === scope.sectionId,
        )
      : pending;
    let synced = 0;
    let failed = 0;
    let dropped = 0;
    let lastError: string | null = null;
    const droppedErrors: string[] = [];

    for (const item of eligible) {
      try {
        await saveAttendanceBatch(item.sectionId, item.session, item.records, item.reason);
        if (item.id !== undefined) await removePendingMark(item.id);
        synced += 1;
      } catch (error) {
        const message = error instanceof Error ? error.message : 'Could not sync.';
        const attempts = (item.attempts ?? 0) + 1;
        const permanent = !isTransientSyncError(error);
        if (permanent || attempts >= MAX_SYNC_ATTEMPTS) {
          if (item.id !== undefined) await removePendingMark(item.id).catch(() => undefined);
          dropped += 1;
          droppedErrors.push(message);
        } else {
          if (item.id !== undefined) {
            try {
              await (await getDb()).put('pending-marks', { ...item, attempts, lastError: message });
            } catch {
              // If we cannot record the attempt, keep the queue item as-is.
            }
          }
          failed += 1;
        }
        lastError = message;
      }
    }
    return { synced, failed, dropped, lastError, droppedErrors };
  })();
  flushInFlight = run.finally(() => {
    flushInFlight = null;
  });
  return flushInFlight;
}
