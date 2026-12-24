// Admin-only CR / LR management. CR and LR have identical rights and both act
// on their own section only (enforced by RLS + RPCs).
//
// POST { action: 'create', section_id, rep_type, reg_no, full_name, contact_email? }
// POST { action: 'assign', section_id, rep_type, profile_id }   (replace existing rep)
// POST { action: 'remove', profile_id }
// POST { action: 'remove_bulk', profile_ids: [uuid, ...] }

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { requireAdmin, serviceClient, syntheticEmail } from '../_shared/auth.ts';
import { logAdminAction } from '../_shared/adminLog.ts';
import {
  generateTempPassword,
  normalizeEmail,
  normalizeName,
  normalizeRegNo,
  validateStudentRow,
} from '../_shared/util.ts';

type RepType = 'cr' | 'lr';
const UUID_RE = /^[0-9a-f-]{36}$/i;
const MAX_BULK = 200;

function parseRepType(value: unknown): RepType {
  const v = String(value ?? '').trim().toLowerCase();
  if (v !== 'cr' && v !== 'lr') throw new HttpError(400, 'Representative type must be CR or LR.');
  return v;
}

function repLabel(type: RepType): string {
  return type === 'cr' ? 'CR' : 'LR';
}

async function getSection(db: ReturnType<typeof serviceClient>, sectionId: string): Promise<{ id: string; name: string }> {
  if (!UUID_RE.test(sectionId)) throw new HttpError(400, 'Choose a section.');
  const { data, error } = await db.from('sections').select('id, name').eq('id', sectionId).maybeSingle();
  if (error) throw new HttpError(500, 'Could not verify the section.');
  if (!data) throw new HttpError(404, 'That section does not exist.');
  return data as { id: string; name: string };
}

async function demote(db: ReturnType<typeof serviceClient>, profileId: string) {
  await db.from('section_reps').delete().eq('profile_id', profileId);
  await db.from('profiles').update({ role: 'student' }).eq('id', profileId).neq('role', 'student');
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

    if (action === 'create') {
      const section = await getSection(db, String(body.section_id ?? '').trim());
      const repType = parseRepType(body.rep_type);
      const reg_no = normalizeRegNo(body.reg_no);
      const full_name = normalizeName(body.full_name);
      const contact_email = normalizeEmail(body.contact_email);

      const invalid = validateStudentRow({ reg_no, full_name, contact_email });
      if (invalid) throw new HttpError(400, invalid);

      // Replace whoever currently holds this section's CR/LR seat.
      const { data: current } = await db
        .from('section_reps')
        .select('profile_id')
        .eq('section_id', section.id)
        .eq('rep_type', repLabel(repType))
        .maybeSingle();

      const { data: existing } = await db.from('profiles').select('id').eq('reg_no', reg_no).maybeSingle();
      if (existing) throw new HttpError(409, 'An account with this register number already exists.');

      const temp_password = generateTempPassword(14);
      const { data: authUser, error: createError } = await db.auth.admin.createUser({
        email: syntheticEmail(reg_no),
        password: temp_password,
        email_confirm: true,
        user_metadata: { reg_no, full_name },
      });
      if (createError || !authUser.user) {
        const duplicate = /already|exists|registered/i.test(createError?.message ?? '');
        throw new HttpError(duplicate ? 409 : 500, duplicate ? 'An account with this register number already exists.' : 'Could not create the account.');
      }

      const { error: profileError } = await db.from('profiles').insert({
        id: authUser.user.id,
        reg_no,
        full_name,
        role: repType,
        section_id: section.id,
        contact_email,
        must_change_password: true,
      });
      if (profileError) {
        await db.auth.admin.deleteUser(authUser.user.id).catch(() => undefined);
        throw new HttpError(500, 'Could not save the representative profile.');
      }

      if (current?.profile_id) await demote(db, current.profile_id);

      const { error: repError } = await db.from('section_reps').insert({
        section_id: section.id,
        profile_id: authUser.user.id,
        rep_type: repLabel(repType),
      });
      if (repError) {
        // Compensate: remove the half-created rep account.
        await db.auth.admin.deleteUser(authUser.user.id).catch(() => undefined);
        throw new HttpError(500, 'Could not assign the representative role.');
      }

      await logAdminAction(
        db,
        admin,
        'rep.create',
        `Created ${repLabel(repType)} ${reg_no} (${full_name}) for ${section.name}`,
        {
          targetType: 'profile',
          targetId: authUser.user.id,
          sectionId: section.id,
          details: { reg_no, full_name, rep_type: repLabel(repType), replaced_profile_id: current?.profile_id ?? null },
        },
      );

      return json(req, {
        profile_id: authUser.user.id,
        reg_no,
        full_name,
        role: repType,
        rep_type: repLabel(repType),
        section: { id: section.id, name: section.name },
        temp_password,
        replaced_profile_id: current?.profile_id ?? null,
      });
    }

    if (action === 'assign') {
      const section = await getSection(db, String(body.section_id ?? '').trim());
      const repType = parseRepType(body.rep_type);
      const profileId = String(body.profile_id ?? '').trim();
      if (!UUID_RE.test(profileId)) throw new HttpError(400, 'Choose a student to promote.');

      const { data: profile } = await db
        .from('profiles')
        .select('id, reg_no, full_name, role, section_id')
        .eq('id', profileId)
        .maybeSingle();
      if (!profile) throw new HttpError(404, 'Account not found.');
      if (profile.role === 'admin') throw new HttpError(400, 'Admins cannot be class representatives.');

      // A rep can only serve their own section; move them first if needed.
      if (profile.section_id !== section.id) {
        throw new HttpError(400, 'Move the student into this section before making them a representative.');
      }

      const { data: current } = await db
        .from('section_reps')
        .select('profile_id')
        .eq('section_id', section.id)
        .eq('rep_type', repLabel(repType))
        .maybeSingle();

      if (current?.profile_id === profileId) {
        // Already holds this exact seat: just make sure the role matches.
        await db.from('profiles').update({ role: repType }).eq('id', profileId);
        return json(req, { profile_id: profileId, reg_no: profile.reg_no, full_name: profile.full_name, role: repType, rep_type: repLabel(repType), replaced_profile_id: null, changed: false });
      }

      // Demote the previous holder and clear any other seat this profile held.
      if (current?.profile_id) await demote(db, current.profile_id);
      await db.from('section_reps').delete().eq('profile_id', profileId);

      const { error: roleError } = await db.from('profiles').update({ role: repType }).eq('id', profileId);
      if (roleError) throw new HttpError(500, 'Could not update the role.');

      const { error: repError } = await db.from('section_reps').insert({
        section_id: section.id,
        profile_id: profileId,
        rep_type: repLabel(repType),
      });
      if (repError) {
        await db.from('profiles').update({ role: 'student' }).eq('id', profileId);
        throw new HttpError(500, 'Could not assign the representative role.');
      }

      await logAdminAction(
        db,
        admin,
        'rep.assign',
        `Assigned ${profile.reg_no} (${profile.full_name}) as ${repLabel(repType)} of ${section.name}`,
        {
          targetType: 'profile',
          targetId: profileId,
          sectionId: section.id,
          details: { reg_no: profile.reg_no, rep_type: repLabel(repType), replaced_profile_id: current?.profile_id ?? null },
        },
      );

      return json(req, {
        profile_id: profileId,
        reg_no: profile.reg_no,
        full_name: profile.full_name,
        role: repType,
        rep_type: repLabel(repType),
        replaced_profile_id: current?.profile_id ?? null,
        changed: true,
      });
    }

    if (action === 'remove') {
      const profileId = String(body.profile_id ?? '').trim();
      if (!UUID_RE.test(profileId)) throw new HttpError(400, 'Choose a representative to remove.');

      const { data: profile } = await db
        .from('profiles')
        .select('id, reg_no, full_name, role')
        .eq('id', profileId)
        .maybeSingle();
      if (!profile) throw new HttpError(404, 'Account not found.');
      if (profile.role !== 'cr' && profile.role !== 'lr') {
        throw new HttpError(400, 'That account is not a class representative.');
      }

      await demote(db, profileId);
      await logAdminAction(
        db,
        admin,
        'rep.remove',
        `Removed ${profile.reg_no} (${profile.full_name}) as class representative`,
        { targetType: 'profile', targetId: profileId, details: { reg_no: profile.reg_no } },
      );
      return json(req, { profile_id: profileId, reg_no: profile.reg_no, full_name: profile.full_name, role: 'student', changed: true });
    }

    if (action === 'remove_bulk') {
      if (!Array.isArray(body.profile_ids)) throw new HttpError(400, 'Choose at least one representative to remove.');
      const ids = [...new Set(body.profile_ids.map((item) => String(item ?? '').trim()).filter(Boolean))];
      if (ids.length === 0) throw new HttpError(400, 'Choose at least one representative to remove.');
      if (ids.length > MAX_BULK) throw new HttpError(400, `You can remove at most ${MAX_BULK} representatives at once.`);
      if (ids.some((id) => !UUID_RE.test(id))) throw new HttpError(400, 'One of the selected accounts is invalid.');

      const { data: profiles, error: profilesError } = await db
        .from('profiles')
        .select('id, reg_no, full_name, role')
        .in('id', ids);
      if (profilesError) throw new HttpError(500, 'Could not load the selected accounts.');
      const byId = new Map((profiles ?? []).map((profile) => [profile.id, profile]));

      const removed: { profile_id: string; reg_no: string; full_name: string }[] = [];
      const failed: { profile_id: string; reg_no?: string; full_name?: string; error: string }[] = [];
      for (const profileId of ids) {
        const profile = byId.get(profileId);
        if (!profile) {
          failed.push({ profile_id: profileId, error: 'Account not found.' });
          continue;
        }
        if (profile.role !== 'cr' && profile.role !== 'lr') {
          failed.push({ profile_id: profileId, reg_no: profile.reg_no, full_name: profile.full_name, error: 'That account is not a class representative.' });
          continue;
        }
        try {
          await demote(db, profileId);
          removed.push({ profile_id: profileId, reg_no: profile.reg_no, full_name: profile.full_name });
        } catch {
          failed.push({ profile_id: profileId, reg_no: profile.reg_no, full_name: profile.full_name, error: 'Could not remove the representative role.' });
        }
      }

      await logAdminAction(
        db,
        admin,
        'rep.remove_bulk',
        `Removed representative role from ${removed.length} of ${ids.length} account${ids.length === 1 ? '' : 's'}`,
        {
          targetType: 'profile',
          details: { profile_ids: ids, removed, failed_count: failed.length },
        },
      );

      return json(req, { removed, failed });
    }

    throw new HttpError(400, 'Unknown action.');
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('admin-manage-reps failed', error);
    return fail(req, 500, 'The request could not be completed. Please try again.');
  }
});
