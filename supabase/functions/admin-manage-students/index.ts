// Admin-only student account management. Deleting an account requires the
// Auth admin API, so it lives here rather than in a database RPC. Only
// student accounts can be removed; representatives are managed separately.
//
// POST { action: 'remove_bulk', profile_ids: [uuid, ...] }

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { requireAdmin, serviceClient } from '../_shared/auth.ts';
import { logAdminAction } from '../_shared/adminLog.ts';

const UUID_RE = /^[0-9a-f-]{36}$/i;
const MAX_BULK = 200;

function parseProfileIds(value: unknown): string[] {
  if (!Array.isArray(value)) throw new HttpError(400, 'Choose at least one student to remove.');
  const ids = [...new Set(value.map((item) => String(item ?? '').trim()).filter(Boolean))];
  if (ids.length === 0) throw new HttpError(400, 'Choose at least one student to remove.');
  if (ids.length > MAX_BULK) throw new HttpError(400, `You can remove at most ${MAX_BULK} students at once.`);
  if (ids.some((id) => !UUID_RE.test(id))) throw new HttpError(400, 'One of the selected students is invalid.');
  return ids;
}

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const admin = await requireAdmin(req);
    const body = await readJson(req);
    const action = String(body.action ?? '').trim();
    const db = serviceClient();

    if (action !== 'remove_bulk') throw new HttpError(400, 'Unknown action.');

    const profileIds = parseProfileIds(body.profile_ids);
    const { data: profiles, error: profilesError } = await db
      .from('profiles')
      .select('id, reg_no, full_name, role')
      .in('id', profileIds);
    if (profilesError) throw new HttpError(500, 'Could not load the selected students.');
    const found = new Map((profiles ?? []).map((p) => [p.id, p]));
    if (found.size !== profileIds.length) throw new HttpError(404, 'Some selected students could not be found.');
    for (const profile of found.values()) {
      if (profile.role !== 'student') throw new HttpError(400, 'Only students can be removed.');
    }

    const removed: { profile_id: string; reg_no: string; full_name: string }[] = [];
    const failed: { profile_id: string; reg_no: string; full_name: string; error: string }[] = [];
    for (const profileId of profileIds) {
      const profile = found.get(profileId)!;
      const { error: deleteError } = await db.auth.admin.deleteUser(profileId);
      if (deleteError) {
        failed.push({
          profile_id: profileId,
          reg_no: profile.reg_no,
          full_name: profile.full_name,
          error: 'Could not remove this student.',
        });
      } else {
        removed.push({ profile_id: profileId, reg_no: profile.reg_no, full_name: profile.full_name });
      }
    }
    await logAdminAction(
      db,
      admin,
      'students.remove_bulk',
      `Removed ${removed.length} of ${profileIds.length} student${profileIds.length === 1 ? '' : 's'}`,
      {
        targetType: 'profile',
        details: { profile_ids: profileIds, removed, failed_count: failed.length },
      },
    );
    return json(req, { removed, failed });
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('admin-manage-students failed', error);
    return fail(req, 500, 'The request could not be completed. Please try again.');
  }
});
