// Database-backed rate limiting for unauthenticated auth Edge Functions.
// Buckets are keyed by action + caller IP and stored in private.auth_rate_limits
// through the service-role RPC so limits hold across worker instances.

import type { SupabaseClient } from 'npm:@supabase/supabase-js@2.120.1';
import { HttpError } from './http.ts';

function clientIp(req: Request): string {
  const forwarded = req.headers.get('x-forwarded-for');
  if (forwarded) {
    const first = forwarded.split(',')[0]?.trim();
    if (first) return first;
  }
  const direct = req.headers.get('cf-connecting-ip') ?? req.headers.get('x-real-ip');
  const trimmed = direct?.trim();
  return trimmed ? trimmed : 'unknown';
}

export async function enforceAuthRateLimit(
  db: SupabaseClient,
  req: Request,
  bucket: string,
  options: { limit?: number; windowSeconds?: number } = {},
): Promise<void> {
  const key = `${bucket}:${clientIp(req)}`;
  const { data, error } = await db.rpc('service_auth_rate_limit', {
    p_key: key,
    p_limit: options.limit ?? 30,
    p_window_seconds: options.windowSeconds ?? 60,
  });
  if (error) {
    // Never turn a rate-limit bookkeeping failure into an outage for normal
    // users; log it for the operator instead.
    console.error('auth rate limit check failed', error.message);
    return;
  }
  if (data === false) {
    throw new HttpError(429, 'Too many attempts. Wait a minute and try again.');
  }
}
