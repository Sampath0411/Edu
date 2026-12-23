// Notification dispatcher: in-app row (already written) → Web Push → email.
//
// Triggered every minute by pg_cron through private.dispatch_notification_http()
// with the x-cron-secret header. Also safe to call manually with the secret.
//
// Env: CRON_SECRET, VAPID_PUBLIC_KEY, VAPID_PRIVATE_KEY, VAPID_SUBJECT,
//      RESEND_API_KEY, EMAIL_FROM, APP_URL / APP_ORIGINS.

import webpush from 'npm:web-push@3.6.7';
import { HttpError, fail, json, methodNotAllowed, preflight } from '../_shared/http.ts';
import { allowedOrigins } from '../_shared/http.ts';
import { serviceClient } from '../_shared/auth.ts';
import { constantTimeEqual } from '../_shared/util.ts';
import { notificationEmailHtml, sendEmail } from '../_shared/email.ts';

// Only these notification types fall back to email. Daily reminders stay in-app/push.
const EMAIL_TYPES = new Set([
  'attendance_warning',
  'attendance_danger',
  'dispute_approved',
  'dispute_rejected',
  'new_device',
]);

const MAX_ROUNDS = 6;

interface NotificationPayload {
  id: string;
  profile_id: string;
  type: string;
  title: string;
  body: string;
  link: string | null;
  data: Record<string, unknown>;
  created_at: string;
}

interface ClaimedDelivery {
  delivery_id: number;
  channel: 'push' | 'email';
  attempts: number;
  notification: NotificationPayload;
  profile: { reg_no: string; full_name: string; contact_email: string | null; section_id: string | null };
  preferences: { email_fallback: boolean };
}

interface PushSubscriptionRow {
  id: string;
  endpoint: string;
  p256dh: string;
  auth: string;
}

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const expected = Deno.env.get('CRON_SECRET') ?? '';
    const provided = req.headers.get('x-cron-secret') ?? '';
    if (expected.length < 16) throw new HttpError(503, 'Dispatcher is not configured.');
    if (!constantTimeEqual(expected, provided)) throw new HttpError(401, 'Unauthorized.');

    const db = serviceClient();
    const appUrl = (Deno.env.get('APP_URL') ?? allowedOrigins()[0] ?? 'http://localhost:5173').replace(/\/+$/, '');

    // VAPID setup (optional until push is configured; failures then fall back to email).
    const vapidPublic = Deno.env.get('VAPID_PUBLIC_KEY') ?? '';
    const vapidPrivate = Deno.env.get('VAPID_PRIVATE_KEY') ?? '';
    const vapidSubject = Deno.env.get('VAPID_SUBJECT') ?? 'mailto:admin@student-attendance.local';
    let pushReady = Boolean(vapidPublic && vapidPrivate);
    if (pushReady) {
      try {
        webpush.setVapidDetails(vapidSubject, vapidPublic, vapidPrivate);
      } catch (error) {
        pushReady = false;
        console.error('notify-dispatch: invalid VAPID configuration', error instanceof Error ? error.message : error);
      }
    }

    async function finish(deliveryId: number, status: 'sent' | 'failed' | 'skipped', error: string | null = null) {
      await db
        .from('notification_deliveries')
        .update({ status, error: error ? error.slice(0, 500) : null, locked_until: null })
        .eq('id', deliveryId);
    }

    async function scheduleEmail(item: ClaimedDelivery, reason: string): Promise<boolean> {
      const n = item.notification;
      if (!EMAIL_TYPES.has(n.type)) return false;
      if (!item.preferences?.email_fallback) return false;
      if (!item.profile?.contact_email) return false;

      const { error } = await db.from('notification_deliveries').upsert(
        {
          notification_id: n.id,
          channel: 'email',
          status: 'pending',
          error: `Fallback after push: ${reason}`.slice(0, 500),
        },
        { onConflict: 'notification_id,channel', ignoreDuplicates: true },
      );
      if (error) {
        console.warn('notify-dispatch: could not queue email fallback', error.message);
        return false;
      }
      return true;
    }

    async function deliverPush(item: ClaimedDelivery) {
      const n = item.notification;
      const { data: subs, error: subsError } = await db
        .from('push_subscriptions')
        .select('id, endpoint, p256dh, auth')
        .eq('profile_id', n.profile_id);

      if (subsError) {
        await finish(item.delivery_id, 'failed', 'Could not read push subscriptions.');
        await scheduleEmail(item, 'subscription lookup failed');
        return;
      }

      const subscriptions = (subs ?? []) as PushSubscriptionRow[];
      if (subscriptions.length === 0) {
        await finish(item.delivery_id, 'skipped', 'No push subscription on file.');
        await scheduleEmail(item, 'no subscription');
        return;
      }

      if (!pushReady) {
        await finish(item.delivery_id, 'failed', 'Push is not configured on the server.');
        await scheduleEmail(item, 'push not configured');
        return;
      }

      const payload = JSON.stringify({
        title: n.title,
        body: n.body,
        url: n.link ?? '/',
        tag: `${n.type}-${n.id}`,
        notificationId: n.id,
        type: n.type,
        timestamp: n.created_at,
      });
      const urgency = n.type === 'attendance_danger' ? 'high' : 'normal';

      let delivered = 0;
      let lastError = '';
      const staleIds: string[] = [];

      for (const sub of subscriptions) {
        try {
          await webpush.sendNotification(
            { endpoint: sub.endpoint, keys: { p256dh: sub.p256dh, auth: sub.auth } },
            payload,
            { TTL: 3600, urgency, topic: n.type.slice(0, 32) },
          );
          delivered += 1;
        } catch (error) {
          const statusCode = (error as { statusCode?: number })?.statusCode;
          const body = (error as { body?: string })?.body;
          lastError = `${statusCode ?? 'network'}: ${(body ?? (error instanceof Error ? error.message : 'push failed')).slice(0, 200)}`;
          if (statusCode === 404 || statusCode === 410) staleIds.push(sub.id);
        }
      }

      if (staleIds.length > 0) {
        await db.from('push_subscriptions').delete().in('id', staleIds);
      }

      if (delivered > 0) {
        await finish(item.delivery_id, 'sent');
        return;
      }

      await finish(item.delivery_id, 'failed', lastError || 'Push could not be delivered.');
      if (item.attempts >= 1) await scheduleEmail(item, 'push failed');
    }

    async function deliverEmail(item: ClaimedDelivery) {
      const n = item.notification;
      if (!EMAIL_TYPES.has(n.type)) {
        await finish(item.delivery_id, 'skipped', 'This notification type is not emailed.');
        return;
      }
      if (!item.preferences?.email_fallback) {
        await finish(item.delivery_id, 'skipped', 'Email fallback is turned off.');
        return;
      }
      const to = item.profile?.contact_email;
      if (!to) {
        await finish(item.delivery_id, 'skipped', 'No contact email on file.');
        return;
      }

      const link = n.link ?? '/';
      const absolute = `${appUrl}${link.startsWith('/') ? link : `/${link}`}`;
      const result = await sendEmail({
        to,
        subject: `${n.title} · Student Attendance`,
        text: `${n.title}\n\n${n.body}\n\nOpen Student Attendance: ${absolute}\n\nYou are receiving this because push notifications were unavailable and email fallback is on. You can turn it off in Settings → Notifications.`,
        html: notificationEmailHtml(n.title, n.body, link, appUrl),
        idempotencyKey: `notification-${n.id}`,
      });

      if (result.ok) {
        await finish(item.delivery_id, 'sent');
      } else if (result.skipped) {
        await finish(item.delivery_id, 'skipped', result.error ?? 'Email was skipped.');
      } else {
        await finish(item.delivery_id, 'failed', result.error ?? 'Email could not be sent.');
      }
    }

    let enqueued = 0;
    let processed = 0;

    for (let round = 0; round < MAX_ROUNDS; round += 1) {
      const { data: added, error: enqueueError } = await db.rpc('dispatch_enqueue_deliveries', { p_limit: 200 });
      if (enqueueError) throw new HttpError(500, 'Could not enqueue notifications.');
      enqueued += Number(added ?? 0);

      const { data: claimed, error: claimError } = await db.rpc('dispatch_claim_deliveries', { p_limit: 25 });
      if (claimError) throw new HttpError(500, 'Could not claim pending deliveries.');
      const items = (claimed ?? []) as ClaimedDelivery[];
      if (items.length === 0) break;

      for (const item of items) {
        processed += 1;
        try {
          if (item.channel === 'email') await deliverEmail(item);
          else await deliverPush(item);
        } catch (error) {
          console.error('notify-dispatch: delivery failed', item.delivery_id, error);
          await finish(item.delivery_id, 'failed', error instanceof Error ? error.message : 'Delivery failed.');
        }
      }
    }

    return json(req, { ok: true, enqueued, processed });
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('notify-dispatch failed', error);
    return fail(req, 500, 'Dispatch failed.');
  }
});
