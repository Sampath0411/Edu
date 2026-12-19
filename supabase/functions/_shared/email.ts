// Resend HTTP API fallback for notifications when Web Push is unavailable.

export interface EmailMessage {
  to: string;
  subject: string;
  text: string;
  html?: string;
  idempotencyKey?: string;
}

export interface EmailResult {
  ok: boolean;
  skipped?: boolean;
  error?: string;
}

export async function sendEmail(message: EmailMessage): Promise<EmailResult> {
  const apiKey = Deno.env.get('RESEND_API_KEY');
  const from = Deno.env.get('EMAIL_FROM') ?? 'Student Attendance <onboarding@resend.dev>';
  if (!apiKey) return { ok: false, skipped: true, error: 'Email channel is not configured.' };
  if (!message.to) return { ok: false, skipped: true, error: 'No contact email on file.' };

  try {
    const response = await fetch('https://api.resend.com/emails', {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${apiKey}`,
        'Content-Type': 'application/json',
        ...(message.idempotencyKey ? { 'Idempotency-Key': message.idempotencyKey } : {}),
      },
      body: JSON.stringify({
        from,
        to: [message.to],
        subject: message.subject,
        text: message.text,
        ...(message.html ? { html: message.html } : {}),
      }),
      signal: AbortSignal.timeout(8000),
    });

    if (!response.ok) {
      const detail = (await response.text().catch(() => '')).slice(0, 300);
      return { ok: false, error: `Resend responded ${response.status}${detail ? `: ${detail}` : ''}` };
    }
    return { ok: true };
  } catch (error) {
    return { ok: false, error: error instanceof Error ? error.message : 'Email request failed.' };
  }
}

export function escapeHtml(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

export function notificationEmailHtml(title: string, body: string, link: string | null, appUrl: string | null): string {
  const url = appUrl && link ? `${appUrl.replace(/\/+$/, '')}${link.startsWith('/') ? link : `/${link}`}` : null;
  return `<!doctype html><html><body style="margin:0;background:#f5f1e8;font-family:Arial,Helvetica,sans-serif;color:#17211f;padding:24px">
  <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:520px;margin:0 auto;background:#fffdf8;border:1px solid #dcd5c6;border-radius:14px">
    <tr><td style="padding:24px 24px 8px">
      <p style="margin:0 0 4px;font-size:12px;letter-spacing:.08em;text-transform:uppercase;color:#0e7268;font-weight:700">Student Attendance</p>
      <h1 style="margin:0 0 12px;font-size:20px;line-height:1.3">${escapeHtml(title)}</h1>
      <p style="margin:0 0 18px;font-size:15px;line-height:1.55">${escapeHtml(body)}</p>
      ${url ? `<p style="margin:0 0 8px"><a href="${escapeHtml(url)}" style="display:inline-block;background:#0e7268;color:#ffffff;text-decoration:none;font-weight:700;padding:10px 18px;border-radius:10px">Open Student Attendance</a></p>` : ''}
    </td></tr>
    <tr><td style="padding:12px 24px 22px;font-size:12px;line-height:1.5;color:#5c6663">
      You are receiving this because push notifications were unavailable and email fallback is on. You can turn email fallback off in Settings → Notifications.
    </td></tr>
  </table></body></html>`;
}
