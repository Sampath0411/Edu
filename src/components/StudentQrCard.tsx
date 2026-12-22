import { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { Download, QrCode } from 'lucide-react';
import { Skeleton } from './ui';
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
      <h2 id="student-qr-heading" className="mb-2 px-1 text-xs leading-4 font-semibold text-muted">
        Student profile and QR
      </h2>
      <div className="card p-4">
        <div className="flex items-center gap-4">
          <div className="flex size-[92px] shrink-0 items-center justify-center overflow-hidden rounded-xl border border-line bg-white p-1.5">
            {failed ? (
              <span className="flex flex-col items-center gap-1 text-center text-[0.65rem] text-neutral-600">
                <QrCode aria-hidden className="size-7" />
                QR unavailable
              </span>
            ) : dataUrl ? (
              <img src={dataUrl} alt={`QR code for ${profile.reg_no}`} className="size-full object-contain" />
            ) : (
              <Skeleton className="size-full" />
            )}
          </div>
          <div className="min-w-0 flex-1">
            <p className="text-lg leading-6 font-semibold text-ink">{profile.full_name}</p>
            <p className="tnum mt-0.5 font-mono text-[13px] leading-[18px] font-medium text-muted">{profile.reg_no}</p>
            <p className="mt-0.5 text-xs leading-4 font-semibold text-muted">Student · Your personal QR</p>
            {dataUrl ? (
              <a
                href={dataUrl}
                download={`student-qr-${profile.reg_no}.png`}
                className="mt-2 inline-flex min-h-9 items-center gap-1.5 rounded-xl border border-transparent bg-accent-soft px-3 text-xs font-semibold text-accent transition-colors hover:brightness-95"
              >
                <Download aria-hidden className="size-3.5" />
                Download QR
              </a>
            ) : null}
          </div>
        </div>
        <p className="mt-3 border-t border-line pt-3 text-xs leading-5 text-muted">
          Show this code to your CR, LR or faculty to verify your registration number. It contains only your register
          number and updates automatically if it changes.
        </p>
      </div>
    </section>
  );
}
