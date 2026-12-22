// CR / LR student management: add a student to the caller's own section or
// remove a student from it. Moving is handled by the rep_move_student RPC.
//
// POST { action: 'add', reg_no, full_name, contact_email? }
// POST { action: 'remove', profile_id }
// POST { action: 'remove_bulk', profile_ids: [uuid, ...] }
//
// New students must use a register number in 325506402001-325506402600.

import { HttpError, fail, json, methodNotAllowed, preflight, readJson } from '../_shared/http.ts';
import { requireCaller, serviceClient, syntheticEmail, type CallerProfile } from '../_shared/auth.ts';
import {
  generateTempPassword,
  normalizeEmail,
  normalizeName,
  normalizeRegNo,
  validateStudentRow,
} from '../_shared/util.ts';

const UUID_RE = /^[0-9a-f-]{36}$/i;
const REG_RANGE_MESSAGE = 'Registration number must be between 325506402001 and 325506402600.';
const MAX_BULK = 200;

function parseProfileIds(value: unknown): string[] {
  if (!Array.isArray(value)) throw new HttpError(400, 'Choose at least one student to remove.');
  const ids = [...new Set(value.map((item) => String(item ?? '').trim()).filter(Boolean))];
  if (ids.length === 0) throw new HttpError(400, 'Choose at least one student to remove.');
  if (ids.length > MAX_BULK) throw new HttpError(400, `You can remove at most ${MAX_BULK} students at once.`);
  if (ids.some((id) => !UUID_RE.test(id))) throw new HttpError(400, 'One of the selected students is invalid.');
  return ids;
}

export function isAllowedStudentRegNo(regNo: string): boolean {
  if (!/^325506402\d{3}$/.test(regNo)) return false;
  const serial = Number.parseInt(regNo.slice(9), 10);
  return serial >= 1 && serial <= 600;
}

async function requireSectionRep(caller: CallerProfile): Promise<string> {
  if (caller.role !== 'cr' && caller.role !== 'lr') {
    throw new HttpError(403, 'Only class representatives can manage students.');
  }
  if (!caller.section_id) {
    throw new HttpError(400, 'Your representative account is not attached to a section yet.');
  }
  const db = serviceClient();
  const { data, error } = await db
    .from('section_reps')
    .select('section_id')
    .eq('section_id', caller.section_id)
    .eq('profile_id', caller.id)
    .maybeSingle();
  if (error) throw new HttpError(500, 'Could not verify your representative role.');
  if (!data) throw new HttpError(403, 'Only class representatives can manage students.');
  return caller.section_id;
}

Deno.serve(async (req) => {
  const options = preflight(req);
  if (options) return options;
  if (req.method !== 'POST') return methodNotAllowed(req);

  try {
    const caller = await requireCaller(req);
    const sectionId = await requireSectionRep(caller);
    const body = await readJson(req);
    const action = String(body.action ?? '').trim();
    const db = serviceClient();

    if (action === 'add') {
      const reg_no = normalizeRegNo(body.reg_no);
      const full_name = normalizeName(body.full_name);
      const contact_email = normalizeEmail(body.contact_email);

      if (!isAllowedStudentRegNo(reg_no)) throw new HttpError(400, REG_RANGE_MESSAGE);
      const invalid = validateStudentRow({ reg_no, full_name, contact_email });
      if (invalid) throw new HttpError(400, invalid);

      const { data: existing, error: existingError } = await db
        .from('profiles')
        .select('id')
        .eq('reg_no', reg_no)
        .maybeSingle();
      if (existingError) throw new HttpError(500, 'Could not check existing register numbers.');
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
        throw new HttpError(
          duplicate ? 409 : 500,
          duplicate ? 'An account with this register number already exists.' : 'Could not create the student account.',
        );
      }

      const { error: profileError } = await db.from('profiles').insert({
        id: authUser.user.id,
        reg_no,
        full_name,
        role: 'student',
        section_id: sectionId,
        contact_email,
        must_change_password: true,
      });
      if (profileError) {
        await db.auth.admin.deleteUser(authUser.user.id).catch(() => undefined);
        throw new HttpError(500, 'Could not save the student profile.');
      }

      return json(req, {
        student: {
          profile_id: authUser.user.id,
          reg_no,
          full_name,
          contact_email,
          section_id: sectionId,
        },
        temp_password,
      });
    }

    if (action === 'remove') {
      const profileId = String(body.profile_id ?? '').trim();
      if (!UUID_RE.test(profileId)) throw new HttpError(400, 'Choose a student to remove.');

      const { data: profile, error: profileError } = await db
        .from('profiles')
        .select('id, reg_no, full_name, role, section_id')
        .eq('id', profileId)
        .maybeSingle();
      if (profileError) throw new HttpError(500, 'Could not load the student.');
      if (!profile) throw new HttpError(404, 'Student not found.');
      if (profile.role !== 'student') throw new HttpError(400, 'Only students can be removed.');
      if (profile.section_id !== sectionId) {
        throw new HttpError(403, 'You can only remove students from your own section.');
      }

      const { error: deleteError } = await db.auth.admin.deleteUser(profileId);
      if (deleteError) throw new HttpError(500, 'Could not remove the student.');

      return json(req, {
        profile_id: profileId,
        reg_no: profile.reg_no,
        full_name: profile.full_name,
        removed: true,
      });
    }

    if (action === 'remove_bulk') {
      const profileIds = parseProfileIds(body.profile_ids);
      const { data: profiles, error: profilesError } = await db
        .from('profiles')
        .select('id, reg_no, full_name, role, section_id')
        .in('id', profileIds);
      if (profilesError) throw new HttpError(500, 'Could not load the selected students.');
      const found = new Map((profiles ?? []).map((p) => [p.id, p]));
      if (found.size !== profileIds.length) throw new HttpError(404, 'Some selected students could not be found.');
      for (const profile of found.values()) {
        if (profile.role !== 'student') throw new HttpError(400, 'Only students can be removed.');
        if (profile.section_id !== sectionId) {
          throw new HttpError(403, 'You can only remove students from your own section.');
        }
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
      return json(req, { removed, failed });
    }

    throw new HttpError(400, 'Unknown action.');
  } catch (error) {
    if (error instanceof HttpError) return fail(req, error.status, error.message);
    console.error('rep-manage-students failed', error);
    return fail(req, 500, 'The request could not be completed. Please try again.');
  }
});
