import { describe, expect, it } from 'vitest';
import { sessionIdFromSession, sessionIdFromToken } from './sessionGuard';

function fakeJwt(payload: Record<string, unknown>): string {
  const encode = (value: Record<string, unknown>) =>
    Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.signature`;
}

describe('session guard token decoding', () => {
  it('reads session_id from a Supabase access token', () => {
    const token = fakeJwt({ sub: 'user-1', session_id: '11111111-2222-4333-8444-555555555555' });
    expect(sessionIdFromToken(token)).toBe('11111111-2222-4333-8444-555555555555');
    expect(sessionIdFromSession({ access_token: token })).toBe('11111111-2222-4333-8444-555555555555');
  });

  it('returns null when the claim is missing or the token is malformed', () => {
    expect(sessionIdFromToken(fakeJwt({ sub: 'user-1' }))).toBeNull();
    expect(sessionIdFromToken('not-a-jwt')).toBeNull();
    expect(sessionIdFromToken('a.!!!.c')).toBeNull();
    expect(sessionIdFromToken(null)).toBeNull();
    expect(sessionIdFromSession(null)).toBeNull();
  });
});
