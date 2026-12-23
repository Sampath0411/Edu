// Fingerprint-bound quick sign-in for returning devices.
//
// POST { action: 'enroll', visitor_id }                   (signed in)
// POST { action: 'login', token, visitor_id }             (public → mints a Supabase session)
// POST { action: 'revoke', token? }                       (signed in; revokes this device or all)
//
// The browser holds a random 32-byte token (localStorage) and computes a
// FingerprintJS visitor id. The server stores only the token hash and the HMAC
// of the visitor id (DEVICE_HASH_SECRET), so a copied token alone cannot be
// used on another device. Quick sign-in only mints a normal Supabase session;
// RLS and RPC checks still apply to every request afterwards.

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { anonClient, claimSessionForProfile, requireCaller, serviceClient, syntheticEmail } from '../_shared/auth.ts';
import { enforceAuthRateLimit } from '../_shared/rateLimit.ts';
import { constantTimeEqual, hmacHex, sha256Hex } from '../_shared/util.ts';

function visitorIdFrom(value: unknown): string {
  const visitorId = typeof value === 'string' ? value.trim() : '';
  if (visitorId.length < 8 || visitorId.length > 256) {
    throw new HttpError(400, 'A device signal is required.');
  }
  return visitorId;
}

function deviceSecret(): string {
  const secret = Deno.env.get('DEVICE_HASH_SECRET');
  if (!secret || secret.length < 16) throw new HttpError(500, 'Quick sign-in is not configured on the server.');
  return secret;
}

function newToken(): string {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function tokenLooksValid(value: unknown): string | null {
  const token = typeof value === 'string' ? value.trim() : '';
  return /^[A-Za-z0-9_-]{32,128}$/.test(token) ? token : null;
}

const EXPIRED = 'Quick sign-in has expired. Sign in with your password to turn it on again.';

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const body = await readJson(req);
    const action = String(body.action ?? '').trim();
    const db = serviceClient();

    if (action === 'enroll') {
      const caller = await requireCaller(req);
      await enforceAuthRateLimit(db, req, `quick-login:enroll:${caller.id}`, { limit: 20, windowSeconds: 60 });
      const visitorId = visitorIdFrom(body.visitor_id);
      const visitorHash = await hmacHex(visitorId, deviceSecret());
      const token = newToken();
      const tokenHash = await sha256Hex(token);
      const userAgent = (req.headers.get('user-agent') ?? '').slice(0, 400) || null;

      const { data, error } = await db.rpc('quick_login_create', {
        p_profile: caller.id,
        p_token_hash: tokenHash,
        p_visitor_hash: visitorHash,
        p_user_agent: userAgent,
        p_ttl_days: 30,
      });
      if (error || !data) {
        console.error('quick-login enroll failed', error?.message);
        throw new HttpError(500, 'Could not turn on quick sign-in for this device.');
      }
      const expiresAt = (data as { expires_at?: string })?.expires_at ?? null;
      return json(req, {
        token,
        expires_at: expiresAt,
        device_ref: visitorHash.slice(0, 12),
      });
    }

    if (action === 'login') {
      await enforceAuthRateLimit(db, req, 'quick-login:login', { limit: 30, windowSeconds: 60 });
      const token = tokenLooksValid(body.token);
      const visitorId = visitorIdFrom(body.visitor_id);
      if (!token) throw new HttpError(401, EXPIRED);

      const tokenHash = await sha256Hex(token);
      const visitorHash = await hmacHex(visitorId, deviceSecret());
      const { data, error } = await db.rpc('quick_login_lookup', { p_token_hash: tokenHash });
      if (error) {
        console.error('quick-login lookup failed', error.message);
        throw new HttpError(500, 'Could not complete quick sign-in. Try your password instead.');
      }
      const row = data as
        | {
            ok?: boolean;
            profile_id?: string;
            reg_no?: string;
            full_name?: string;
            role?: string;
            must_change_password?: boolean;
            visitor_hash?: string;
          }
        | null;
      if (!row?.ok || !row.profile_id || !row.reg_no || !row.visitor_hash) {
        throw new HttpError(401, EXPIRED);
      }
      if (!constantTimeEqual(row.visitor_hash, visitorHash)) {
        // A valid token used from a different browser fingerprint: refuse and
        // make the user fall back to their password.
        console.warn('quick-login device mismatch', { device_ref: visitorHash.slice(0, 12) });
        throw new HttpError(401, 'This quick sign-in belongs to another device. Sign in with your password.');
      }

      const { data: linkData, error: linkError } = await db.auth.admin.generateLink({
        type: 'magiclink',
        email: syntheticEmail(row.reg_no),
      });
      const tokenHashValue = linkData?.properties?.hashed_token;
      if (linkError || !tokenHashValue) {
        console.error('quick-login session link failed', linkError?.message);
        throw new HttpError(500, 'Could not start your session. Try signing in with your password.');
      }

      const auth = anonClient();
      const { data: otpData, error: otpError } = await auth.auth.verifyOtp({
        type: 'magiclink',
        token_hash: tokenHashValue,
      });
      if (otpError || !otpData.session) {
        console.error('quick-login session exchange failed', otpError?.message);
        throw new HttpError(500, 'Could not start your session. Try signing in with your password.');
      }
      await claimSessionForProfile(db, row.profile_id, otpData.session.access_token);

      return json(req, {
        session: {
          access_token: otpData.session.access_token,
          refresh_token: otpData.session.refresh_token,
          expires_in: otpData.session.expires_in,
          expires_at: otpData.session.expires_at,
          token_type: otpData.session.token_type,
        },
        user: {
          id: row.profile_id,
          reg_no: row.reg_no,
          full_name: row.full_name,
          role: row.role,
          must_change_password: row.must_change_password,
        },
      });
    }

    if (action === 'revoke') {
      const caller = await requireCaller(req);
      await enforceAuthRateLimit(db, req, `quick-login:revoke:${caller.id}`, { limit: 30, windowSeconds: 60 });
      const rawToken = typeof body.token === 'string' ? body.token.trim() : '';
      const tokenHash = rawToken ? await sha256Hex(rawToken) : null;
      const rawVisitor = typeof body.visitor_id === 'string' ? body.visitor_id.trim() : '';
      const visitorHash =
        rawVisitor.length >= 8 && rawVisitor.length <= 256 ? await hmacHex(rawVisitor, deviceSecret()) : null;
      const { data, error } = await db.rpc('quick_login_revoke', {
        p_profile: caller.id,
        p_token_hash: tokenHash,
        p_visitor_hash: visitorHash,
      });
      if (error) throw new HttpError(500, 'Could not turn off quick sign-in.');
      return json(req, { revoked: Number(data ?? 0) });
    }

    throw new HttpError(400, 'Unknown action.');
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('quick-login failed', error);
    return fail(req, 500, 'Quick sign-in failed. Try your password instead.');
  }
});
