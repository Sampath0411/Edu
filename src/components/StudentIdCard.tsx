import { useEffect, useRef, useState, type ChangeEvent } from 'react';
import QRCode from 'qrcode';
import { Camera, Download, GraduationCap, QrCode, RotateCw, Share2, Trash2 } from 'lucide-react';
import { Badge, Button, Skeleton, cx, riskSoftClass, riskTextClass } from './ui';
import { useToast } from './overlays';
import { useMyAttendance, useSection } from '../hooks/queries';
import { attendancePercentRounded, formatPercent, riskState } from '../lib/attendance';
import { useAuth } from '../context/AuthContext';
import { downloadBlob } from '../lib/exports';
import {
  initialsOf,
  prepareStudentIdPhoto,
  readStudentIdPhoto,
  removeStudentIdPhoto,
  renderStudentIdCardImage,
  shareStudentIdImage,
  studentIdFileName,
  writeStudentIdPhoto,
} from '../lib/studentIdCard';
import { studentQrPayload } from '../lib/studentCodes';
import type { Profile } from '../types';

const riskLabel = {
  neutral: 'No data',
  safe: 'Safe',
  warning: 'Warning',
  danger: 'At risk',
} as const;

const riskTone = {
  neutral: 'neutral',
  safe: 'safe',
  warning: 'warning',
  danger: 'danger',
} as const;

/**
 * Each student's flippable student ID card. The front shows their photo (or
 * initials), name, register number, section and overall attendance; the back
 * holds their personal QR code (`student-attendance:student:<reg_no>`).
 * Students can flip the card, add a local-only photo, and save or share a
 * two-sided PNG.
 */
export function StudentIdCard({ profile }: { profile: Profile }) {
  const { settings } = useAuth();
  const { toast } = useToast();
  const attendanceQuery = useMyAttendance();
  const sectionQuery = useSection(profile.section_id);
  const payload = studentQrPayload(profile.reg_no);

  const [flipped, setFlipped] = useState(false);
  const [photo, setPhoto] = useState<string | null>(() => readStudentIdPhoto(profile.id));
  const [photoBusy, setPhotoBusy] = useState(false);
  const [busy, setBusy] = useState<'save' | 'share' | null>(null);
  const photoInputRef = useRef<HTMLInputElement>(null);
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

  const att = attendanceQuery.data;
  const attended = att?.overall.attended ?? 0;
  const total = att?.overall.total ?? 0;
  const percent = att ? attendancePercentRounded(attended, total) : null;
  const state = att
    ? riskState(attended, total, {
        danger: att.threshold ?? settings.attendance_threshold,
        warning: att.warning_threshold ?? settings.warning_threshold,
      })
    : 'neutral';
  const percentText = percent === null ? '—' : formatPercent(percent);
  const sectionName =
    sectionQuery.data?.name ?? (profile.section_id && sectionQuery.isPending ? 'Loading section…' : 'No section');
  const department = sectionQuery.data?.department?.trim() || null;
  const initials = initialsOf(profile.full_name);

  function flip() {
    setFlipped((value) => !value);
  }

  async function handleSave() {
    if (busy) return;
    if (!dataUrl) {
      toast('QR code is not ready yet. Try again in a moment.', 'error');
      return;
    }
    setBusy('save');
    try {
      const blob = await renderStudentIdCardImage({
        fullName: profile.full_name,
        regNo: profile.reg_no,
        sectionName: sectionQuery.data?.name ?? null,
        department,
        attended,
        total,
        percent,
        state,
        qrDataUrl: dataUrl,
        photoDataUrl: photo,
      });
      downloadBlob(blob, studentIdFileName(profile.reg_no));
      toast('Student ID image saved.', 'success');
    } catch {
      toast('Could not create the ID card image.', 'error');
    } finally {
      setBusy(null);
    }
  }

  async function handleShare() {
    if (busy) return;
    if (!dataUrl) {
      toast('QR code is not ready yet. Try again in a moment.', 'error');
      return;
    }
    setBusy('share');
    try {
      const blob = await renderStudentIdCardImage({
        fullName: profile.full_name,
        regNo: profile.reg_no,
        sectionName: sectionQuery.data?.name ?? null,
        department,
        attended,
        total,
        percent,
        state,
        qrDataUrl: dataUrl,
        photoDataUrl: photo,
      });
      const result = await shareStudentIdImage(blob, studentIdFileName(profile.reg_no));
      if (result === 'shared') toast('Student ID image shared.', 'success');
      else if (result === 'downloaded') toast('Sharing is not available here, so the image was downloaded.', 'info');
    } catch {
      toast('Could not share the ID card image.', 'error');
    } finally {
      setBusy(null);
    }
  }

  async function handlePhotoPicked(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file || photoBusy) return;
    setPhotoBusy(true);
    try {
      const resized = await prepareStudentIdPhoto(file);
      if (!writeStudentIdPhoto(profile.id, resized)) throw new Error('Storage is unavailable.');
      setPhoto(resized);
      toast('Photo added to your ID card.', 'success');
    } catch {
      toast('Could not use that image. Choose a JPG or PNG photo.', 'error');
    } finally {
      setPhotoBusy(false);
    }
  }

  function handleRemovePhoto() {
    removeStudentIdPhoto(profile.id);
    setPhoto(null);
    toast('Photo removed.', 'success');
  }

  return (
    <section aria-labelledby="student-id-heading">
      <div className="mb-2 px-1">
        <h2 id="student-id-heading" className="text-xs leading-4 font-semibold text-muted">
          Student ID card
        </h2>
        <p className="mt-0.5 text-xs text-muted">Tap the card to flip between your details and personal QR.</p>
      </div>
      <div className="card p-4 sm:p-5">
        <div className="id-card-scene mx-auto w-full max-w-[380px]">
          <div
            className={cx('id-card-inner aspect-[1.55/1] w-full cursor-pointer', flipped && 'is-flipped')}
            onClick={flip}
          >
            {/* Front: identity + attendance */}
            <div
              aria-hidden={flipped}
              className="id-card-face rounded-3xl border border-line bg-linear-to-br from-surface via-surface to-accent-soft/40 shadow-lift"
            >
              <div aria-hidden className="absolute inset-x-0 top-0 h-1.5 bg-accent" />
              <div aria-hidden className="pointer-events-none absolute -right-12 -bottom-16 size-48 rounded-full bg-accent-soft/35" />
              <div className="relative flex h-full flex-col p-4 sm:p-5">
                <div className="flex items-center gap-2">
                  <span className="inline-flex size-7 shrink-0 items-center justify-center rounded-lg bg-accent text-accent-ink">
                    <GraduationCap aria-hidden className="size-3.5" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="font-display text-xs leading-4 font-bold text-ink">Student Attendance</p>
                    <p className="text-[8px] leading-3 font-semibold tracking-[0.14em] text-muted uppercase">
                      Student ID card
                    </p>
                  </div>
                  <span className="rounded-full bg-accent-soft px-2 py-0.5 text-[8px] font-bold tracking-[0.12em] text-accent uppercase">
                    Student
                  </span>
                </div>

                <div className="mt-2.5 flex min-h-0 flex-1 items-center gap-3">
                  <div className="relative size-16 shrink-0 overflow-hidden rounded-2xl border border-line bg-accent-soft sm:size-[72px]">
                    {photo ? (
                      <img src={photo} alt="" className="size-full object-cover" />
                    ) : (
                      <span
                        aria-hidden
                        className="flex size-full items-center justify-center font-display text-xl font-bold text-accent sm:text-2xl"
                      >
                        {initials}
                      </span>
                    )}
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="line-clamp-2 font-display text-base leading-[1.12] font-bold text-ink sm:text-lg">
                      {profile.full_name}
                    </p>
                    <p className="tnum mt-1 truncate font-mono text-xs leading-4 font-medium text-muted">
                      {profile.reg_no}
                    </p>
                    <p className="mt-1 flex items-center gap-1 text-[11px] leading-4 font-semibold text-ink-2">
                      <GraduationCap aria-hidden className="size-3 shrink-0 text-accent" />
                      <span className="truncate">{sectionName}</span>
                    </p>
                    {department ? <p className="mt-0.5 truncate text-[9px] leading-3 text-muted">{department}</p> : null}
                  </div>
                </div>

                <div className="mt-2.5 flex items-end justify-between gap-2">
                  <div className="min-w-0">
                    <p className="text-[8px] leading-3 font-semibold tracking-[0.12em] text-muted uppercase">
                      Overall attendance
                    </p>
                    {attendanceQuery.isPending ? (
                      <Skeleton className="mt-1 h-6 w-16" />
                    ) : (
                      <div className="mt-0.5 flex flex-wrap items-center gap-2">
                        <span className={cx('tnum font-display text-xl leading-6 font-bold sm:text-2xl', riskTextClass(state))}>
                          {percentText}
                        </span>
                        <span
                          className={cx(
                            'inline-flex items-center gap-1.5 rounded-md px-2 py-0.5 text-[10px] font-semibold',
                            riskSoftClass(state),
                            riskTextClass(state),
                          )}
                        >
                          <span aria-hidden className="size-1.5 rounded-full bg-current" />
                          {riskLabel[state]}
                        </span>
                      </div>
                    )}
                  </div>
                  <p className="flex shrink-0 items-center gap-1 text-[9px] text-muted">
                    <RotateCw aria-hidden className="size-2.5" />
                    Tap to flip
                  </p>
                </div>
              </div>
            </div>

            {/* Back: personal QR */}
            <div
              aria-hidden={!flipped}
              className="id-card-face id-card-back rounded-3xl border border-line bg-linear-to-br from-surface via-surface to-accent-soft/40 shadow-lift"
            >
              <div aria-hidden className="absolute inset-x-0 top-0 h-1.5 bg-accent" />
              <div aria-hidden className="pointer-events-none absolute -right-12 -bottom-16 size-48 rounded-full bg-accent-soft/35" />
              <div className="relative flex h-full flex-col p-4 sm:p-5">
                <div className="flex items-center gap-2">
                  <span className="inline-flex size-7 shrink-0 items-center justify-center rounded-lg bg-accent text-accent-ink">
                    <QrCode aria-hidden className="size-3.5" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="font-display text-xs leading-4 font-bold text-ink">Student Attendance</p>
                    <p className="text-[8px] leading-3 font-semibold tracking-[0.14em] text-muted uppercase">Personal QR</p>
                  </div>
                  <span className="rounded-full bg-accent-soft px-2 py-0.5 text-[8px] font-bold tracking-[0.12em] text-accent uppercase">
                    Scan to verify
                  </span>
                </div>

                <div className="mt-2.5 flex min-h-0 flex-1 items-center gap-3">
                  <div className="flex size-[104px] shrink-0 items-center justify-center overflow-hidden rounded-2xl border border-line bg-white p-1.5 sm:size-[112px]">
                    {failed ? (
                      <span className="flex flex-col items-center gap-1 text-center text-[0.6rem] leading-3 text-neutral-600">
                        <QrCode aria-hidden className="size-6" />
                        QR unavailable
                      </span>
                    ) : dataUrl ? (
                      <img src={dataUrl} alt={`QR code for ${profile.reg_no}`} className="size-full object-contain" />
                    ) : (
                      <Skeleton className="size-full" />
                    )}
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="line-clamp-2 font-display text-sm leading-4 font-bold text-ink sm:text-base sm:leading-5">
                      {profile.full_name}
                    </p>
                    <p className="tnum mt-0.5 truncate font-mono text-[11px] leading-4 font-medium text-muted">
                      {profile.reg_no}
                    </p>
                    <p className="mt-1.5 text-[10px] leading-[14px] text-ink-2 sm:text-[11px] sm:leading-4">
                      Show this code to your CR, LR or faculty to verify your registration number.
                    </p>
                    <p className="mt-1 text-[9px] leading-3 text-muted">Contains only your register number.</p>
                  </div>
                </div>

                <div className="mt-2 flex items-center justify-between text-[9px] text-muted">
                  <span>Personal QR</span>
                  <span className="flex items-center gap-1">
                    <RotateCw aria-hidden className="size-2.5" />
                    Flip back
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>

        <div className="mt-4 flex flex-wrap items-center justify-center gap-2">
          <Button variant="secondary" size="sm" icon={RotateCw} onClick={flip}>
            {flipped ? 'Show front' : 'Show QR'}
          </Button>
          <Button
            variant="soft"
            size="sm"
            icon={Download}
            onClick={handleSave}
            loading={busy === 'save'}
            disabled={busy !== null}
          >
            Save image
          </Button>
          <Button
            variant="soft"
            size="sm"
            icon={Share2}
            onClick={handleShare}
            loading={busy === 'share'}
            disabled={busy !== null}
          >
            Share
          </Button>
        </div>

        <div className="mt-1.5 flex flex-wrap items-center justify-center gap-1">
          <input
            ref={photoInputRef}
            type="file"
            accept="image/*"
            className="sr-only"
            onChange={handlePhotoPicked}
          />
          <Button
            variant="ghost"
            size="sm"
            icon={Camera}
            onClick={() => photoInputRef.current?.click()}
            disabled={photoBusy}
            loading={photoBusy}
          >
            {photo ? 'Change photo' : 'Add photo'}
          </Button>
          {photo ? (
            <Button variant="ghost" size="sm" icon={Trash2} onClick={handleRemovePhoto} disabled={photoBusy}>
              Remove photo
            </Button>
          ) : null}
        </div>

        <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-line pt-3">
          <p className="text-xs leading-5 text-muted">
            Saves or shares a two-sided PNG with your details and personal QR. Your photo stays on this device.
          </p>
          {att && att.overall.total > 0 ? (
            <Badge tone={riskTone[state]} dot>
              {att.overall.attended} / {att.overall.total} classes
            </Badge>
          ) : null}
        </div>
      </div>
    </section>
  );
}
