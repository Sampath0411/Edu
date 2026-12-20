// Offline queue for attendance marking. When a CR/LR marks a class on a flaky
// connection, the batch is stored in IndexedDB and retried automatically.

import { openDB, type DBSchema, type IDBPDatabase } from 'idb';
import { saveAttendanceBatch } from './api';
import type { AttendanceRowInput, SessionInput } from '../types';

export interface PendingMark {
  id?: number;
  sectionId: string;
  session: SessionInput;
  records: AttendanceRowInput[];
  reason: string | null;
  createdAt: number;
  markedBy: string;
}

interface QueueDB extends DBSchema {
  'pending-marks': {
    key: number;
    value: PendingMark;
    indexes: { 'by-created': number };
  };
}

const DB_NAME = 'student-attendance';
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
    });
  }
  return dbPromise;
}

export async function queuePendingMark(mark: Omit<PendingMark, 'id' | 'createdAt'>): Promise<number> {
  const db = await getDb();
  return db.add('pending-marks', { ...mark, createdAt: Date.now() });
}

export async function listPendingMarks(): Promise<PendingMark[]> {
  try {
    const db = await getDb();
    return await db.getAllFromIndex('pending-marks', 'by-created');
  } catch {
    return [];
  }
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

export interface FlushResult {
  synced: number;
  failed: number;
  lastError: string | null;
}

// Guards against two flushes (e.g. the online event and the focus listener)
// sending the same queued batch at the same time.
let flushInFlight: Promise<FlushResult> | null = null;

/** Try to send every queued batch. Successful ones are removed; failed ones stay for later. */
export function flushPendingMarks(): Promise<FlushResult> {
  if (flushInFlight) return flushInFlight;
  const run = (async (): Promise<FlushResult> => {
    const pending = await listPendingMarks();
    let synced = 0;
    let failed = 0;
    let lastError: string | null = null;

    for (const item of pending) {
      try {
        await saveAttendanceBatch(item.sectionId, item.session, item.records, item.reason);
        if (item.id !== undefined) await removePendingMark(item.id);
        synced += 1;
      } catch (error) {
        failed += 1;
        lastError = error instanceof Error ? error.message : 'Could not sync.';
      }
    }
    return { synced, failed, lastError };
  })();
  flushInFlight = run.finally(() => {
    flushInFlight = null;
  });
  return flushInFlight;
}
