// Admin-only password reset: issues a fresh random temporary password and
// forces a password change on next sign-in. Session refresh tokens are revoked.
// POST { profile_id }

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { requireAdmin, serviceClient } from '../_shared/auth.ts';
import { generateTempPassword } from '../_shared/util.ts';

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const admin = await requireAdmin(req);
    const body = await readJson(req);
    const profileId = String(body.profile_id ?? '').trim();
    if (!/^[0-9a-f-]{36}$/i.test(profileId)) throw new HttpError(400, 'Choose an account to reset.');

    const db = serviceClient();
    const { data: profile, error: profileError } = await db
      .from('profiles')
      .select('id, reg_no, full_name, role')
      .eq('id', profileId)
      .maybeSingle();
    if (profileError) throw new HttpError(500, 'Could not load that account.');
    if (!profile) throw new HttpError(404, 'Account not found.');
    if (profile.id === admin.id) throw new HttpError(400, 'Reset your own password from the account menu instead.');

    const temp_password = generateTempPassword(14);
    const { error: updateError } = await db.auth.admin.updateUserById(profileId, { password: temp_password });
    if (updateError) throw new HttpError(500, 'Could not reset the password. Please try again.');

    const { error: flagError } = await db
      .from('profiles')
      .update({ must_change_password: true })
      .eq('id', profileId);
    if (flagError) throw new HttpError(500, 'Password was reset but the forced change flag could not be saved.');

    // Best-effort: invalidate existing sessions so the old device is signed out.
    await db.auth.admin.signOut(profileId, 'global').catch(() => undefined);

    // Revoke fingerprint-bound quick sign-in tokens issued to this account.
    const { error: quickError } = await db.rpc('quick_login_revoke', { p_profile: profileId, p_token_hash: null });
    if (quickError) console.warn('admin-reset-password: could not revoke quick login', quickError.message);

    return json(req, {
      profile_id: profile.id,
      reg_no: profile.reg_no,
      full_name: profile.full_name,
      temp_password,
    });
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('admin-reset-password failed', error);
    return fail(req, 500, 'The password could not be reset. Please try again.');
  }
});
