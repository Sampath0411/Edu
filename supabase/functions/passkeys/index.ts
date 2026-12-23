// Passkey (WebAuthn) registration and passwordless sign-in.
//
// POST { action: 'register-options' }                       (signed in)
// POST { action: 'register-verify', challenge_id, response, device_label? }  (signed in)
// POST { action: 'login-options', reg_no }                   (public)
// POST { action: 'login-verify', challenge_id, response }    (public → mints Supabase session)
//
// Env: PASSKEY_RP_ID (e.g. attendance.example.edu), APP_ORIGINS, DEVICE_HASH_SECRET.

import {
  generateAuthenticationOptions,
  generateRegistrationOptions,
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
} from 'npm:@simplewebauthn/server@14.2.1';
import type { AuthenticationResponseJSON, RegistrationResponseJSON } from 'npm:@simplewebauthn/server@14.2.1';

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { allowedOrigins } from '../_shared/http.ts';
import { anonClient, claimSessionForProfile, requireCaller, serviceClient, syntheticEmail } from '../_shared/auth.ts';
import { enforceAuthRateLimit } from '../_shared/rateLimit.ts';
import { normalizeRegNo, REG_NO_RE } from '../_shared/util.ts';

const RP_NAME = 'Student Attendance';

function rpID(): string {
  return (Deno.env.get('PASSKEY_RP_ID') ?? 'localhost').trim();
}

function fromBase64Url(value: string): Uint8Array {
  const normalized = value.replace(/-/g, '+').replace(/_/g, '/');
  const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

function toBase64Url(bytes: Uint8Array): string {
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function normalizeTransports(value: unknown): string[] {
  if (!Array.isArray(value)) return [];
  const allowed = new Set(['usb', 'nfc', 'ble', 'internal', 'hybrid']);
  return value.filter((t): t is string => typeof t === 'string' && allowed.has(t));
}

function uuidLike(value: unknown): string | null {
  const v = String(value ?? '').trim();
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(v) ? v : null;
}

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const body = await readJson(req);
    const action = String(body.action ?? '').trim();
    const db = serviceClient();
    const origins = allowedOrigins();
    const rp = rpID();

    // ------------------------------------------------------------------ register
    if (action === 'register-options') {
      const caller = await requireCaller(req);
      await enforceAuthRateLimit(db, req, `passkeys:register-options:${caller.id}`, { limit: 30, windowSeconds: 60 });
      const { data: existing, error } = await db
        .from('passkeys')
        .select('credential_id, transports')
        .eq('profile_id', caller.id);
      if (error) throw new HttpError(500, 'Could not load your passkeys.');

      const excludeCredentials = (existing ?? []).map((p: { credential_id: string; transports: unknown }) => ({
        id: p.credential_id,
        transports: normalizeTransports(p.transports),
      }));

      const regOptions = await generateRegistrationOptions({
        rpName: RP_NAME,
        rpID: rp,
        userName: caller.reg_no,
        userDisplayName: caller.full_name,
        userID: new TextEncoder().encode(caller.id),
        attestationType: 'none',
        excludeCredentials,
        authenticatorSelection: {
          residentKey: 'required',
          userVerification: 'required',
        },
        timeout: 120_000,
      });

      const { data: challengeId, error: challengeError } = await db.rpc('passkey_challenge_create', {
        p_profile: caller.id,
        p_challenge: regOptions.challenge,
        p_kind: 'registration',
        p_ttl_seconds: 300,
      });
      if (challengeError || !challengeId) throw new HttpError(500, 'Could not start passkey setup.');

      return json(req, { challenge_id: challengeId, options: regOptions });
    }

    if (action === 'register-verify') {
      const caller = await requireCaller(req);
      await enforceAuthRateLimit(db, req, `passkeys:register-verify:${caller.id}`, { limit: 30, windowSeconds: 60 });
      const challengeId = uuidLike(body.challenge_id);
      const response = body.response as RegistrationResponseJSON | undefined;
      const labelRaw = String(body.device_label ?? '').trim().slice(0, 60);
      const deviceLabel = labelRaw.length >= 1 ? labelRaw : 'This device';

      if (!challengeId || !response || typeof response !== 'object' || typeof response.id !== 'string') {
        throw new HttpError(400, 'Passkey setup response is incomplete.');
      }

      const { data: consumed, error: consumeError } = await db.rpc('passkey_challenge_consume', {
        p_id: challengeId,
        p_kind: 'registration',
      });
      if (consumeError) throw new HttpError(500, 'Could not verify passkey setup.');
      const challenge = consumed as { ok: boolean; profile_id?: string; challenge?: string } | null;
      if (!challenge?.ok || challenge.profile_id !== caller.id || !challenge.challenge) {
        throw new HttpError(400, 'Passkey setup expired. Please try again.');
      }

      let verification;
      try {
        verification = await verifyRegistrationResponse({
          response,
          expectedChallenge: challenge.challenge,
          expectedOrigin: origins,
          expectedRPID: rp,
          requireUserVerification: true,
        });
      } catch (error) {
        console.warn('passkey registration verification failed', error instanceof Error ? error.message : error);
        throw new HttpError(400, 'This passkey could not be verified. Please try again.');
      }

      if (!verification.verified || !verification.registrationInfo) {
        throw new HttpError(400, 'This passkey could not be verified. Please try again.');
      }

      const info = verification.registrationInfo;
      const credential = info.credential;
      const transports = normalizeTransports(
        (credential as { transports?: unknown }).transports ?? (response.response as { transports?: unknown })?.transports,
      );

      const { data: inserted, error: insertError } = await db
        .from('passkeys')
        .insert({
          profile_id: caller.id,
          credential_id: credential.id,
          public_key: toBase64Url(credential.publicKey),
          counter: credential.counter,
          transports,
          device_label: deviceLabel,
          backed_up: Boolean(info.credentialBackedUp),
        })
        .select('id, device_label, created_at')
        .single();

      if (insertError) {
        if (insertError.code === '23505' || /duplicate|unique/i.test(insertError.message)) {
          throw new HttpError(409, 'This device is already set up as a passkey.');
        }
        throw new HttpError(500, 'Could not save the passkey.');
      }

      return json(req, { passkey: inserted });
    }

    // --------------------------------------------------------------------- login
    if (action === 'login-options') {
      await enforceAuthRateLimit(db, req, 'passkeys:login-options', { limit: 30, windowSeconds: 60 });
      const regNo = normalizeRegNo(body.reg_no);
      const discoverable = regNo === '';
      if (!discoverable && !REG_NO_RE.test(regNo)) throw new HttpError(400, 'Enter a valid register number.');

      let profileId: string | null = null;
      let allowCredentials: { id: string; transports: ReturnType<typeof normalizeTransports> }[] = [];

      if (!discoverable) {
        // Unknown register numbers get the same options response as accounts
        // with passkeys (an empty allowCredentials list) so this endpoint cannot
        // be used to enumerate accounts.
        const { data: profile, error: profileError } = await db
          .from('profiles')
          .select('id')
          .eq('reg_no', regNo)
          .maybeSingle();
        if (profileError) throw new HttpError(500, 'Could not load passkeys.');

        if (profile) {
          const { data: passkeys, error: keysError } = await db
            .from('passkeys')
            .select('credential_id, transports')
            .eq('profile_id', profile.id)
            .order('created_at', { ascending: true });
          if (keysError) throw new HttpError(500, 'Could not load passkeys.');
          if (passkeys && passkeys.length > 0) {
            profileId = profile.id;
            allowCredentials = passkeys.map((p: { credential_id: string; transports: unknown }) => ({
              id: p.credential_id,
              transports: normalizeTransports(p.transports),
            }));
          }
        }
      } else {
        // Discoverable sign-in: if the server has no passkeys at all there is
        // nothing a browser picker could match (any passkey shown locally is
        // stale, e.g. after an admin reset). Fail clearly before prompting.
        const { count, error: countError } = await db
          .from('passkeys')
          .select('id', { count: 'exact', head: true });
        if (countError) throw new HttpError(500, 'Could not load passkeys.');
        if (!count) {
          throw new HttpError(
            404,
            'No passkeys have been set up yet. Sign in with your password, then add a passkey under Settings > Security.',
          );
        }
      }

      // With no register number the browser shows its discoverable passkeys
      // for this site, so sign-in stays a single tap.
      const authOptions = await generateAuthenticationOptions({
        rpID: rp,
        ...(discoverable ? {} : { allowCredentials }),
        userVerification: 'required',
        timeout: 120_000,
      });

      const { data: challengeId, error: challengeError } = await db.rpc('passkey_challenge_create', {
        p_profile: profileId,
        p_challenge: authOptions.challenge,
        p_kind: 'authentication',
        p_ttl_seconds: 300,
      });
      if (challengeError || !challengeId) throw new HttpError(500, 'Could not start passkey sign-in.');

      return json(req, { challenge_id: challengeId, options: authOptions });
    }

    if (action === 'login-verify') {
      await enforceAuthRateLimit(db, req, 'passkeys:login-verify', { limit: 30, windowSeconds: 60 });
      const challengeId = uuidLike(body.challenge_id);
      const response = body.response as AuthenticationResponseJSON | undefined;
      if (!challengeId || !response || typeof response !== 'object' || typeof response.id !== 'string') {
        throw new HttpError(400, 'Passkey sign-in response is incomplete.');
      }

      const { data: consumed, error: consumeError } = await db.rpc('passkey_challenge_consume', {
        p_id: challengeId,
        p_kind: 'authentication',
      });
      if (consumeError) throw new HttpError(500, 'Could not verify passkey sign-in.');
      const challenge = consumed as { ok: boolean; profile_id?: string | null; challenge?: string } | null;
      if (!challenge?.ok || !challenge.challenge) {
        throw new HttpError(400, 'Passkey sign-in expired. Please try again.');
      }

      let passkeyQuery = db
        .from('passkeys')
        .select('id, profile_id, credential_id, public_key, counter, transports')
        .eq('credential_id', response.id);
      if (challenge.profile_id) passkeyQuery = passkeyQuery.eq('profile_id', challenge.profile_id);
      const { data: passkey } = await passkeyQuery.maybeSingle();
      if (!passkey) {
        // The browser offered a credential the server does not know (removed
        // by an admin/reset, or registered on another deployment). Tell the
        // client to signal it as unknown so the browser can drop it, and show
        // a clear path back to adding a fresh passkey.
        return fail(
          req,
          404,
          'This passkey is no longer registered. Sign in with your password, then add a new passkey under Settings > Security.',
          { code: 'unknown_credential', credential_id: response.id },
        );
      }

      let verification;
      try {
        verification = await verifyAuthenticationResponse({
          response,
          expectedChallenge: challenge.challenge,
          expectedOrigin: origins,
          expectedRPID: rp,
          credential: {
            id: passkey.credential_id,
            publicKey: fromBase64Url(passkey.public_key),
            counter: Number(passkey.counter),
            transports: normalizeTransports(passkey.transports),
          },
          requireUserVerification: true,
        });
      } catch (error) {
        console.warn('passkey login verification failed', error instanceof Error ? error.message : error);
        throw new HttpError(401, 'Passkey sign-in could not be verified. Try again or use your password.');
      }

      if (!verification.verified) {
        throw new HttpError(401, 'Passkey sign-in could not be verified. Try again or use your password.');
      }

      await db
        .from('passkeys')
        .update({
          counter: verification.authenticationInfo.newCounter,
          last_used_at: new Date().toISOString(),
        })
        .eq('id', passkey.id);

      const { data: profile, error: profileError } = await db
        .from('profiles')
        .select('id, reg_no, full_name, role, section_id, must_change_password')
        .eq('id', passkey.profile_id)
        .maybeSingle();
      if (profileError || !profile) throw new HttpError(403, 'Your account has not been set up yet.');

      // Mint a real Supabase session: admin magic-link token → verifyOtp.
      const { data: linkData, error: linkError } = await db.auth.admin.generateLink({
        type: 'magiclink',
        email: syntheticEmail(profile.reg_no),
      });
      const tokenHash = linkData?.properties?.hashed_token;
      if (linkError || !tokenHash) {
        console.error('passkey session link failed', linkError?.message);
        throw new HttpError(500, 'Could not start your session. Try signing in with your password.');
      }

      const auth = anonClient();
      const { data: otpData, error: otpError } = await auth.auth.verifyOtp({
        type: 'magiclink',
        token_hash: tokenHash,
      });
      if (otpError || !otpData.session) {
        console.error('passkey session exchange failed', otpError?.message);
        throw new HttpError(500, 'Could not start your session. Try signing in with your password.');
      }
      await claimSessionForProfile(db, profile.id, otpData.session.access_token);

      return json(req, {
        session: {
          access_token: otpData.session.access_token,
          refresh_token: otpData.session.refresh_token,
          expires_in: otpData.session.expires_in,
          expires_at: otpData.session.expires_at,
          token_type: otpData.session.token_type,
        },
        user: {
          id: profile.id,
          reg_no: profile.reg_no,
          full_name: profile.full_name,
          role: profile.role,
          must_change_password: profile.must_change_password,
        },
      });
    }

    throw new HttpError(400, 'Unknown action.');
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('passkeys failed', error);
    return fail(req, 500, 'Passkey request failed. Please try again.');
  }
});
