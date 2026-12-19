// Records a hashed trusted-device signal for the signed-in user and notifies
// them when a device they have not used before signs in.
//
// The raw browser visitor id is never stored or logged: it is HMAC-SHA256'd
// with DEVICE_HASH_SECRET and only the 64-char hex digest is persisted. This is
// a review signal only — it never blocks or challenges a sign-in.
//
// POST { visitor_id }  (Authorization: Bearer <access token>)

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { requireCaller, serviceClient } from '../_shared/auth.ts';
import { hmacHex } from '../_shared/util.ts';

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const caller = await requireCaller(req);
    const body = await readJson(req);
    const visitorId = typeof body.visitor_id === 'string' ? body.visitor_id.trim() : '';

    if (visitorId.length < 8 || visitorId.length > 256) {
      throw new HttpError(400, 'A device signal is required.');
    }

    const secret = Deno.env.get('DEVICE_HASH_SECRET');
    if (!secret || secret.length < 16) throw new HttpError(500, 'Device signals are not configured on the server.');

    const visitorHash = await hmacHex(visitorId, secret);
    const deviceRef = visitorHash.slice(0, 12);
    const userAgent = (req.headers.get('user-agent') ?? '').slice(0, 400) || null;
    const db = serviceClient();

    const { data: existing, error: lookupError } = await db
      .from('trusted_devices')
      .select('id')
      .eq('profile_id', caller.id)
      .eq('visitor_hash', visitorHash)
      .maybeSingle();
    if (lookupError) throw new HttpError(500, 'Could not record this device.');

    if (existing) {
      await db
        .from('trusted_devices')
        .update({ last_seen: new Date().toISOString(), user_agent: userAgent })
        .eq('id', existing.id);
      return json(req, { new_device: false, device_ref: deviceRef });
    }

    const nowIso = new Date().toISOString();
    const { error: insertError } = await db.from('trusted_devices').insert({
      profile_id: caller.id,
      visitor_hash: visitorHash,
      user_agent: userAgent,
      first_seen: nowIso,
      last_seen: nowIso,
    });
    if (insertError) {
      // Unique (profile_id, visitor_hash): a concurrent request already inserted it.
      if (insertError.code === '23505' || /duplicate|unique/i.test(insertError.message)) {
        return json(req, { new_device: false, device_ref: deviceRef });
      }
      throw new HttpError(500, 'Could not record this device.');
    }

    const when = new Intl.DateTimeFormat('en-GB', {
      timeZone: 'UTC',
      day: 'numeric',
      month: 'short',
      hour: '2-digit',
      minute: '2-digit',
      hour12: true,
    }).format(new Date());

    const { error: notifyError } = await db.from('notifications').insert({
      profile_id: caller.id,
      type: 'new_device',
      title: 'New device signed in',
      body: `Your account was used on a new device on ${when} UTC. If this wasn't you, change your password and contact your admin.`,
      link: '/settings',
      data: { device_ref: deviceRef },
    });
    if (notifyError) console.warn('device-signal: could not create notification', notifyError.message);

    return json(req, { new_device: true, device_ref: deviceRef });
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('device-signal failed', error);
    return fail(req, 500, 'Could not record this device.');
  }
});
