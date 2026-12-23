/// <reference lib="webworker" />
// Service worker (injectManifest). Precaches the app shell so the UI opens
// offline, and shows Web Push notifications sent by the `notify-dispatch`
// Edge Function. Offline attendance marking is handled by the IndexedDB queue
// in the page itself; this worker never touches attendance data.

import { cleanupOutdatedCaches, createHandlerBoundToURL, precacheAndRoute } from 'workbox-precaching';
import { NavigationRoute, registerRoute } from 'workbox-routing';
import { clientsClaim } from 'workbox-core';

declare let self: ServiceWorkerGlobalScope & {
  __WB_MANIFEST: Array<{ url: string; revision: string | null }>;
};

interface PushPayload {
  title?: string;
  body?: string;
  url?: string;
  tag?: string;
}

cleanupOutdatedCaches();
precacheAndRoute(self.__WB_MANIFEST);
clientsClaim();

// Serve the precached app shell for every in-app route (e.g. /mark, /settings)
// so the app opens when offline, not just requests for exact precached files.
registerRoute(new NavigationRoute(createHandlerBoundToURL('/index.html')));

// The page asks the waiting worker to take over when the user accepts an update.
self.addEventListener('message', (event) => {
  const data = event.data as { type?: string } | null;
  if (data && data.type === 'SKIP_WAITING') {
    void self.skipWaiting();
  }
});

function safeUrl(raw: unknown): string {
  if (typeof raw !== 'string') return '/';
  const value = raw.trim();
  if (!value || !value.startsWith('/')) return '/';
  try {
    // Parse even protocol-relative values ("//evil.example") so the origin
    // check rejects them; never trust the leading slash alone.
    const parsed = new URL(value, self.location.origin);
    if (parsed.origin === self.location.origin) return `${parsed.pathname}${parsed.search}${parsed.hash}`;
  } catch {
    // fall through
  }
  return '/';
}

self.addEventListener('push', (event) => {
  let payload: PushPayload = {};
  try {
    if (event.data) payload = (event.data.json() as PushPayload) ?? {};
  } catch {
    payload = { body: event.data ? event.data.text() : '' };
  }

  const title = typeof payload.title === 'string' && payload.title ? payload.title : 'Student Attendance';
  const body = typeof payload.body === 'string' ? payload.body : '';
  const url = safeUrl(payload.url);
  const tag = typeof payload.tag === 'string' && payload.tag ? payload.tag : undefined;

  event.waitUntil(
    self.registration.showNotification(title, {
      body,
      tag,
      icon: '/icons/icon-192.png',
      badge: '/icons/icon-192.png',
      data: { url },
    }),
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const target = safeUrl((event.notification.data as { url?: unknown } | null)?.url);
  const absolute = new URL(target, self.location.origin).href;

  event.waitUntil(
    (async () => {
      const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
      for (const client of windows) {
        const windowClient = client as WindowClient;
        try {
          const current = new URL(windowClient.url);
          if (current.origin !== self.location.origin) continue;
          windowClient.navigate(absolute).catch(() => undefined);
          return windowClient.focus();
        } catch {
          // try the next client
        }
      }
      return self.clients.openWindow(absolute);
    })(),
  );
});
