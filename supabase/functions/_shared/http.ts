// CORS + tiny HTTP helpers shared by every Edge Function.

export function allowedOrigins(): string[] {
  return (Deno.env.get('APP_ORIGINS') ?? 'http://localhost:5173')
    .split(',')
    .map((o) => o.trim().replace(/\/+$/, ''))
    .filter(Boolean);
}

export function corsHeaders(req: Request): Record<string, string> {
  const origin = req.headers.get('origin');
  const allowed = allowedOrigins();
  const match = origin && allowed.includes(origin) ? origin : null;
  const headers: Record<string, string> = {
    'Access-Control-Allow-Methods': 'POST, OPTIONS',
    'Access-Control-Allow-Headers': 'authorization, x-client-info, x-application-name, apikey, content-type, x-cron-secret',
    'Access-Control-Max-Age': '86400',
    Vary: 'Origin',
  };
  if (match) headers['Access-Control-Allow-Origin'] = match;
  return headers;
}

export function preflight(req: Request): Response | null {
  if (req.method !== 'OPTIONS') return null;
  const origin = req.headers.get('origin');
  const allowed = allowedOrigins();
  // Requests from unknown browser origins get no CORS grant; the browser blocks them.
  if (origin && !allowed.includes(origin.replace(/\/+$/, ''))) {
    return new Response(null, { status: 204 });
  }
  return new Response(null, { status: 204, headers: corsHeaders(req) });
}

export function json(req: Request, body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders(req), 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' },
  });
}

export function fail(req: Request, status: number, message: string, extra: Record<string, unknown> = {}): Response {
  return json(req, { error: message, ...extra }, status);
}

export async function readJson(req: Request): Promise<Record<string, unknown>> {
  const text = await req.text();
  if (!text) return {};
  if (text.length > 512_000) throw new HttpError(413, 'Request body is too large.');
  try {
    const parsed = JSON.parse(text);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      throw new Error('not an object');
    }
    return parsed as Record<string, unknown>;
  } catch {
    throw new HttpError(400, 'Request body must be valid JSON.');
  }
}

export class HttpError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

export function methodNotAllowed(req: Request): Response {
  return fail(req, 405, 'Method not allowed.');
}
