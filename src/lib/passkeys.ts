// Passkey (WebAuthn) client helpers. @simplewebauthn/browser is loaded lazily
// so it stays out of the main bundle.

import { ApiError, passkeyRequest } from './api';
import { supabase } from './supabase';
import type { Passkey } from '../types';

export function passkeysSupported(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.PublicKeyCredential !== 'undefined' &&
    typeof navigator !== 'undefined' &&
    typeof navigator.credentials !== 'undefined'
  );
}

export async function platformAuthenticatorAvailable(): Promise<boolean> {
  if (!passkeysSupported()) return false;
  try {
    if (typeof PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable !== 'function') return true;
    return await PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable();
  } catch {
    return false;
  }
}

async function signalUnknownCredential(credentialId: string): Promise<void> {
  try {
    const api = PublicKeyCredential as unknown as {
      signalUnknownCredential?: (options: { rpId: string; credentialId: string }) => Promise<void>;
    };
    if (typeof api.signalUnknownCredential === 'function') {
      await api.signalUnknownCredential({ rpId: window.location.hostname, credentialId });
    }
  } catch {
    // Best effort; the server message already tells the user what to do.
  }
}

function friendlyWebAuthnError(error: unknown): Error {
  const name = (error as { name?: string })?.name ?? '';
  if (name === 'NotAllowedError' || name === 'AbortError') {
    return new Error('Passkey prompt was cancelled or timed out. Please try again.');
  }
  if (name === 'InvalidStateError') {
    return new Error('This device already has a passkey for your account.');
  }
  if (name === 'SecurityError') {
    return new Error('Passkeys need a secure (https) connection and the right website address.');
  }
  if (error instanceof Error && error.message) return error;
  return new Error('Passkey request failed. Please try again.');
}

/** Create a passkey for the signed-in user (requires a recent password sign-in session). */
export async function registerPasskey(deviceLabel: string): Promise<Passkey> {
  if (!passkeysSupported()) throw new Error('This browser does not support passkeys.');

  const begin = await passkeyRequest<{ challenge_id: string; options: Record<string, unknown> }>({
    action: 'register-options',
  });

  const { startRegistration } = await import('@simplewebauthn/browser');
  let attestation: unknown;
  try {
    attestation = await startRegistration({
      optionsJSON: begin.options as unknown as Parameters<typeof startRegistration>[0]['optionsJSON'],
    });
  } catch (error) {
    throw friendlyWebAuthnError(error);
  }

  const done = await passkeyRequest<{ passkey: Passkey }>({
    action: 'register-verify',
    challenge_id: begin.challenge_id,
    response: attestation,
    device_label: deviceLabel.trim().slice(0, 60) || 'This device',
  });
  return done.passkey;
}

export interface PasskeyLoginResult {
  mustChangePassword: boolean;
}

/** Passwordless sign-in: assertion → Edge Function mints a Supabase session. */
export async function signInWithPasskey(regNo: string): Promise<PasskeyLoginResult> {
  if (!passkeysSupported()) throw new Error('This browser does not support passkeys.');

  const begin = await passkeyRequest<{ challenge_id: string; options: Record<string, unknown> }>({
    action: 'login-options',
    reg_no: regNo,
  });

  const { startAuthentication } = await import('@simplewebauthn/browser');
  let assertion: unknown;
  try {
    assertion = await startAuthentication({
      optionsJSON: begin.options as unknown as Parameters<typeof startAuthentication>[0]['optionsJSON'],
    });
  } catch (error) {
    throw friendlyWebAuthnError(error);
  }

  let done: {
    session: { access_token: string; refresh_token: string };
    user: { must_change_password: boolean };
  };
  try {
    done = await passkeyRequest<{
      session: { access_token: string; refresh_token: string };
      user: { must_change_password: boolean };
    }>({
      action: 'login-verify',
      challenge_id: begin.challenge_id,
      response: assertion,
    });
  } catch (error) {
    // If the server no longer knows this credential, ask the browser to drop
    // it from its passkey picker (WebAuthn signalUnknownCredential).
    const credentialId = (assertion as { id?: unknown } | null)?.id;
    if (error instanceof ApiError && error.code === 'unknown_credential' && typeof credentialId === 'string') {
      await signalUnknownCredential(credentialId);
    }
    throw error;
  }

  const { error } = await supabase.auth.setSession({
    access_token: done.session.access_token,
    refresh_token: done.session.refresh_token,
  });
  if (error) throw new Error('Signed in, but the session could not be saved. Please try again.');

  return { mustChangePassword: Boolean(done.user?.must_change_password) };
}
