import { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { Download, QrCode } from 'lucide-react';
import { Card, SectionTitle, Skeleton } from './ui';
import { studentQrPayload } from '../lib/studentCodes';
import type { Profile } from '../types';

/**
 * Each student's personal QR code, shown in their profile/settings. The code
 * encodes their register number (as `student-attendance:student:<reg_no>`) so
 * a CR, LR or faculty member can scan it to verify who the student is.
 */
export function StudentQrCard({ profile }: { profile: Profile }) {
  const payload = studentQrPayload(profile.reg_no);
  const [qr, setQr] = useState<{ payload: string; dataUrl: string | null; failed: boolean }>({
    payload: '',
    dataUrl: null,
    failed: false,
  });

  useEffect(() => {
    let cancelled = false;
    QRCode.toDataURL(payload, {
      width: 440,
      margin: 2,
      errorCorrectionLevel: 'M',
      color: { dark: '#17211f', light: '#ffffff' },
    })
      .then((url) => {
        if (!cancelled) setQr({ payload, dataUrl: url, failed: false });
      })
      .catch(() => {
        if (!cancelled) setQr({ payload, dataUrl: null, failed: true });
      });
    return () => {
      cancelled = true;
    };
  }, [payload]);

  const fresh = qr.payload === payload;
  const dataUrl = fresh ? qr.dataUrl : null;
  const failed = fresh && qr.failed;

  return (
    <section aria-labelledby="student-qr-heading">
      <SectionTitle
        title="Your student QR code"
        subtitle="Show this code to your CR, LR or faculty to verify your registration number."
      />
      <Card className="p-5 sm:p-6">
        <div className="flex flex-col items-center gap-5 sm:flex-row">
          <div className="flex size-44 shrink-0 items-center justify-center overflow-hidden rounded-2xl border border-line bg-white p-2">
            {failed ? (
              <span className="flex flex-col items-center gap-1.5 text-center text-xs text-neutral-600">
                <QrCode aria-hidden className="size-8" />
                QR code could not be drawn
              </span>
            ) : dataUrl ? (
              <img src={dataUrl} alt={`QR code for ${profile.reg_no}`} className="size-full object-contain" />
            ) : (
              <Skeleton className="size-full" />
            )}
          </div>
          <div className="min-w-0 flex-1 text-center sm:text-left">
            <p className="text-xs font-bold tracking-[0.12em] text-muted uppercase">Registration number</p>
            <p className="tnum mt-1 font-mono text-2xl font-bold tracking-wide text-ink">{profile.reg_no}</p>
            <p className="mt-1 text-sm text-muted">{profile.full_name}</p>
            <p className="mt-3 text-xs leading-relaxed text-muted">
              This QR code belongs to you. It contains only your registration number and updates automatically if your
              register number changes.
            </p>
            {dataUrl ? (
              <a
                href={dataUrl}
                download={`student-qr-${profile.reg_no}.png`}
                className="mt-4 inline-flex min-h-10 items-center gap-2 rounded-xl border border-line bg-surface px-3.5 text-sm font-semibold text-ink-2 transition-colors hover:border-accent hover:text-accent"
              >
                <Download aria-hidden className="size-4" />
                Download QR
              </a>
            ) : null}
          </div>
        </div>
      </Card>
    </section>
  );
}
