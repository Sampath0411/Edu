// Trusted-device signal. FingerprintJS produces a visitor id in the browser;
// it is sent once to the device-signal Edge Function, which HMACs it with a
// server secret and stores only the digest. The raw id is never persisted here
// and never used to block or challenge anyone — it only powers a review list
// for the admin and CR/LR, plus a "new device" notice to the student.

import { recordDeviceSignal } from './api';

let cachedVisitorId: string | null = null;

async function loadVisitorId(): Promise<string | null> {
  if (cachedVisitorId) return cachedVisitorId;
  try {
    const fingerprint = await import('@fingerprintjs/fingerprintjs');
    const fp = await fingerprint.load();
    const result = await fp.get();
    cachedVisitorId = result.visitorId || null;
    return cachedVisitorId;
  } catch {
    return null;
  }
}

/** FingerprintJS visitor id, loaded lazily and cached for the tab. */
export async function getVisitorId(timeoutMs = 5000): Promise<string | null> {
  if (typeof window === 'undefined') return null;
  try {
    return await Promise.race([
      loadVisitorId(),
      new Promise<null>((resolve) => setTimeout(() => resolve(null), timeoutMs)),
    ]);
  } catch {
    return null;
  }
}

/**
 * Fire-and-forget device signal. Never throws, never blocks the UI.
 * Resolves to true when the server says this is a device the user hasn't used before.
 */
export async function sendDeviceSignal(timeoutMs = 5000): Promise<boolean> {
  if (typeof window === 'undefined') return false;
  try {
    const visitorId = await getVisitorId(timeoutMs);
    if (!visitorId) return false;
    const result = await recordDeviceSignal(visitorId);
    return Boolean(result?.new_device);
  } catch {
    return false;
  }
}

/** Test seam. */
export function resetDeviceSignalCache(): void {
  cachedVisitorId = null;
}
