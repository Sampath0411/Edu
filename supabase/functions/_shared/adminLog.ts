// Insert an admin_action_log row. Logging is best-effort: it must never make
// the admin operation itself fail after the change has already been applied.

import type { SupabaseClient } from 'npm:@supabase/supabase-js@2.120.1';
import type { CallerProfile } from './auth.ts';

export interface AdminActionOptions {
  targetType?: string | null;
  targetId?: string | null;
  sectionId?: string | null;
  details?: Record<string, unknown>;
}

export async function logAdminAction(
  db: SupabaseClient,
  actor: Pick<CallerProfile, 'id' | 'reg_no' | 'full_name'>,
  action: string,
  summary: string,
  options: AdminActionOptions = {},
): Promise<void> {
  try {
    const { error } = await db.from('admin_action_log').insert({
      actor_id: actor.id,
      actor_reg_no: actor.reg_no,
      actor_name: actor.full_name,
      action: action.slice(0, 80),
      summary: summary.slice(0, 400),
      target_type: options.targetType ?? null,
      target_id: options.targetId ?? null,
      section_id: options.sectionId ?? null,
      details: options.details ?? {},
    });
    if (error) console.warn('admin action log failed', error.message);
  } catch (error) {
    console.warn('admin action log failed', error instanceof Error ? error.message : error);
  }
}
