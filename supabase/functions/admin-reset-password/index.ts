// Admin-only password reset: issues fresh random temporary passwords and
// forces a password change on next sign-in. Session refresh tokens and
// fingerprint-bound quick sign-in tokens are revoked.
//
// POST { profile_id }                  -> single reset (legacy shape)
// POST { profile_ids: [uuid, ...] }    -> bulk reset (max 100)

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { requireAdmin, serviceClient, type CallerProfile } from '../_shared/auth.ts';
import { generateTempPassword } from '../_shared/util.ts';
import { logAdminAction } from '../_shared/adminLog.ts';

const UUID_RE = /^[0-9a-f-]{36}$/i;
const MAX_BULK = 100;

interface ProfileRow {
  id: string;
  reg_no: string;
  full_name: string;
  role: string;
}

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const admin = await requireAdmin(req);
    const body = await readJson(req);
    const db = serviceClient();

    async function resetOne(profile: ProfileRow): Promise<string> {
      const temp_password = generateTempPassword(14);
      const { error: updateError } = await db.auth.admin.updateUserById(profile.id, { password: temp_password });
      if (updateError) throw new HttpError(500, 'Could not reset the password. Please try again.');

      const { error: flagError } = await db
        .from('profiles')
        .update({ must_change_password: true })
        .eq('id', profile.id);
      if (flagError) throw new HttpError(500, 'Password was reset but the forced change flag could not be saved.');

      // Best-effort: invalidate existing sessions so the old device is signed out.
      await db.auth.admin.signOut(profile.id, 'global').catch(() => undefined);

      // Revoke fingerprint-bound quick sign-in tokens issued to this account.
      const { error: quickError } = await db.rpc('quick_login_revoke', { p_profile: profile.id, p_token_hash: null });
      if (quickError) console.warn('admin-reset-password: could not revoke quick login', quickError.message);
      return temp_password;
    }

    if (Array.isArray(body.profile_ids)) {
      const ids = [...new Set(body.profile_ids.map((item) => String(item ?? '').trim()).filter(Boolean))];
      if (ids.length === 0) throw new HttpError(400, 'Choose at least one account to reset.');
      if (ids.length > MAX_BULK) throw new HttpError(400, `You can reset at most ${MAX_BULK} passwords at once.`);
      if (ids.some((id) => !UUID_RE.test(id))) throw new HttpError(400, 'One of the selected accounts is invalid.');

      const { data: profiles, error: profilesError } = await db
        .from('profiles')
        .select('id, reg_no, full_name, role')
        .in('id', ids);
      if (profilesError) throw new HttpError(500, 'Could not load the selected accounts.');
      const byId = new Map(((profiles ?? []) as ProfileRow[]).map((profile) => [profile.id, profile]));

      const results: {
        profile_id: string;
        reg_no?: string;
        full_name?: string;
        temp_password?: string;
        error?: string;
      }[] = [];
      let resetCount = 0;
      let failedCount = 0;

      for (const profileId of ids) {
        const profile = byId.get(profileId);
        if (!profile) {
          failedCount += 1;
          results.push({ profile_id: profileId, error: 'Account not found.' });
          continue;
        }
        if (profile.id === admin.id) {
          failedCount += 1;
          results.push({
            profile_id: profile.id,
            reg_no: profile.reg_no,
            full_name: profile.full_name,
            error: 'Reset your own password from the account menu instead.',
          });
          continue;
        }
        try {
          const temp_password = await resetOne(profile);
          resetCount += 1;
          results.push({
            profile_id: profile.id,
            reg_no: profile.reg_no,
            full_name: profile.full_name,
            temp_password,
          });
        } catch (error) {
          failedCount += 1;
          results.push({
            profile_id: profile.id,
            reg_no: profile.reg_no,
            full_name: profile.full_name,
            error: error instanceof HttpError ? error.message : 'Could not reset the password. Please try again.',
          });
        }
      }

      await logAdminAction(
        db,
        admin,
        'password.reset_bulk',
        `Reset passwords for ${resetCount} of ${ids.length} account${ids.length === 1 ? '' : 's'}`,
        { targetType: 'profile', details: { profile_ids: ids, reset_count: resetCount, failed_count: failedCount } },
      );

      return json(req, {
        results,
        reset: resetCount,
        failed: failedCount,
      });
    }

    const profileId = String(body.profile_id ?? '').trim();
    if (!UUID_RE.test(profileId)) throw new HttpError(400, 'Choose an account to reset.');

    const { data: profile, error: profileError } = await db
      .from('profiles')
      .select('id, reg_no, full_name, role')
      .eq('id', profileId)
      .maybeSingle();
    if (profileError) throw new HttpError(500, 'Could not load that account.');
    if (!profile) throw new HttpError(404, 'Account not found.');
    if (profile.id === admin.id) throw new HttpError(400, 'Reset your own password from the account menu instead.');

    const temp_password = await resetOne(profile as ProfileRow);

    await logAdminAction(
      db,
      admin,
      'password.reset',
      `Reset password for ${profile.reg_no} (${profile.full_name})`,
      { targetType: 'profile', targetId: profile.id, details: { reg_no: profile.reg_no } },
    );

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
