// Web Push (VAPID) helpers. The subscription endpoint is tied to the signed-in
// account through register_push_subscription; on sign-out we unsubscribe and
// remove it so a shared device never receives someone else's alerts.

import { registerPushSubscription, removePushSubscription } from './api';
import { vapidPublicKey } from './supabase';

export type PushSupport = 'supported' | 'unsupported' | 'needs-install' | 'not-configured';

export function pushSupport(): PushSupport {
  if (!vapidPublicKey) return 'not-configured';
  if (typeof window === 'undefined') return 'unsupported';
  if (!('serviceWorker' in navigator) || !('PushManager' in window) || !('Notification' in window)) {
    return 'unsupported';
  }
  // iOS only exposes PushManager to home-screen (installed) web apps.
  const isIos = /iphone|ipad|ipod/i.test(navigator.userAgent);
  const standalone =
    window.matchMedia('(display-mode: standalone)').matches ||
    (navigator as Navigator & { standalone?: boolean }).standalone === true;
  if (isIos && !standalone) return 'needs-install';
  return 'supported';
}

export function pushPermission(): NotificationPermission | 'unsupported' {
  if (typeof Notification === 'undefined') return 'unsupported';
  return Notification.permission;
}

function urlBase64ToUint8Array(base64String: string): Uint8Array<ArrayBuffer> {
  const padding = '='.repeat((4 - (base64String.length % 4)) % 4);
  const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');
  const raw = atob(base64);
  const output = new Uint8Array(new ArrayBuffer(raw.length));
  for (let i = 0; i < raw.length; i += 1) output[i] = raw.charCodeAt(i);
  return output;
}

async function registration(): Promise<ServiceWorkerRegistration | null> {
  if (!('serviceWorker' in navigator)) return null;
  try {
    // `ready` never settles when no service worker is registered (e.g. during
    // local development or before the first install), so never await it alone.
    return await Promise.race([
      navigator.serviceWorker.ready,
      new Promise<null>((resolve) => setTimeout(() => resolve(null), 2500)),
    ]);
  } catch {
    return null;
  }
}

export async function currentPushSubscription(): Promise<PushSubscription | null> {
  const reg = await registration();
  if (!reg || !('pushManager' in reg)) return null;
  try {
    return await reg.pushManager.getSubscription();
  } catch {
    return null;
  }
}

/** True when the browser subscription was created with the current VAPID key. */
export function pushSubscriptionMatchesKey(sub: PushSubscription): boolean {
  const existing = sub.options?.applicationServerKey;
  if (!existing) return true;
  if (!vapidPublicKey) return false;
  const expected = urlBase64ToUint8Array(vapidPublicKey);
  const actual = new Uint8Array(existing);
  if (actual.length !== expected.length) return false;
  for (let i = 0; i < actual.length; i += 1) {
    if (actual[i] !== expected[i]) return false;
  }
  return true;
}

async function replaceSubscription(reg: ServiceWorkerRegistration, old: PushSubscription): Promise<PushSubscription> {
  // The server may still know the old endpoint; remove it best-effort before rotating.
  try {
    await removePushSubscription(old.endpoint);
  } catch {
    // ignore - the dispatcher deletes stale endpoints on the next failed send
  }
  try {
    await old.unsubscribe();
  } catch {
    // ignore
  }
  return reg.pushManager.subscribe({
    userVisibleOnly: true,
    applicationServerKey: urlBase64ToUint8Array(vapidPublicKey),
  });
}

async function saveSubscription(sub: PushSubscription): Promise<void> {
  const json = sub.toJSON();
  const p256dh = json.keys?.p256dh;
  const auth = json.keys?.auth;
  if (!p256dh || !auth) throw new Error('The browser did not return valid push keys.');
  await registerPushSubscription(sub.endpoint, p256dh, auth, navigator.userAgent.slice(0, 400));
}

/** Ask for permission, subscribe, and attach the subscription to the current user. */
export async function enablePush(): Promise<'enabled'> {
  const support = pushSupport();
  if (support === 'not-configured') throw new Error('Push notifications are not configured for this site yet.');
  if (support === 'needs-install') {
    throw new Error('On iPhone and iPad, add Student Attendance to your Home Screen first, then turn on notifications.');
  }
  if (support === 'unsupported') throw new Error('This browser does not support push notifications.');

  const permission = await Notification.requestPermission();
  if (permission !== 'granted') {
    throw new Error(
      permission === 'denied'
        ? 'Notifications are blocked for this site. Allow them in your browser settings and try again.'
        : 'Notification permission was not granted.',
    );
  }

  const reg = await registration();
  if (!reg) throw new Error('The app is still starting up. Try again in a moment.');

  let sub = await reg.pushManager.getSubscription();
  if (sub && !pushSubscriptionMatchesKey(sub)) {
    sub = await replaceSubscription(reg, sub);
  } else if (!sub) {
    sub = await reg.pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey: urlBase64ToUint8Array(vapidPublicKey),
    });
  }
  await saveSubscription(sub);
  return 'enabled';
}

/** Remove this device's subscription from the server and the browser. */
export async function disablePush(): Promise<void> {
  const sub = await currentPushSubscription();
  if (!sub) return;
  try {
    await removePushSubscription(sub.endpoint);
  } catch {
    // Even if the server call fails (e.g. offline), still unsubscribe locally.
  }
  try {
    await sub.unsubscribe();
  } catch {
    // ignore
  }
}

/** Called after sign-in: re-attach an existing subscription to whoever is now signed in.
 * If the site's VAPID key rotated, transparently replace the stale subscription. */
export async function syncPushSubscription(): Promise<void> {
  if (pushSupport() !== 'supported' || Notification.permission !== 'granted') return;
  try {
    let sub = await currentPushSubscription();
    if (!sub) return;
    if (!pushSubscriptionMatchesKey(sub)) {
      const reg = await registration();
      if (!reg) return;
      sub = await replaceSubscription(reg, sub);
    }
    await saveSubscription(sub);
  } catch {
    // Non-fatal; the user can toggle notifications from Settings.
  }
}

export async function isPushEnabledOnServer(): Promise<boolean> {
  return Boolean(await currentPushSubscription());
}
