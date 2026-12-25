// Student ID card helpers: local photo storage, a two-sided PNG renderer and
// Web Share integration. The card image is rendered with the same warm-paper,
// ink and teal palette as the app so it reads like a real printed student card.

import type { RiskState } from '../types';
import { downloadBlob, safeFilename } from './exports';

export interface StudentIdCardImageInput {
  fullName: string;
  regNo: string;
  sectionName: string | null;
  department?: string | null;
  attended: number;
  total: number;
  percent: number | null;
  state: RiskState;
  qrDataUrl: string | null;
  photoDataUrl: string | null;
}

export const STUDENT_ID_IMAGE_WIDTH = 1200;
export const STUDENT_ID_IMAGE_HEIGHT = 1540;

const PHOTO_KEY_PREFIX = 'student-attendance-id-photo:';

const FONT_DISPLAY = '"Red Hat Display Variable", "Red Hat Display", ui-sans-serif, sans-serif';
const FONT_BODY = '"Commissioner Variable", "Commissioner", ui-sans-serif, sans-serif';
const FONT_MONO = '"Red Hat Mono Variable", "Red Hat Mono", ui-monospace, monospace';

const PAPER = '#F5F1E8';
const SURFACE = '#FFFDF8';
const LINE = '#D8D0BF';
const INK = '#17211F';
const INK_2 = '#33403D';
const MUTED = '#5A6663';
const ACCENT = '#0E7268';
const ACCENT_SOFT = '#CFE8E3';

const STATE_STYLE: Record<RiskState, { fill: string; text: string; label: string }> = {
  neutral: { fill: '#E6E1D5', text: '#5A6663', label: 'No classes yet' },
  safe: { fill: '#D5EEDE', text: '#1A7448', label: 'Safe' },
  warning: { fill: '#F8E5BF', text: '#8F5205', label: 'Warning' },
  danger: { fill: '#F8D9D4', text: '#A8241A', label: 'At risk' },
};

/** First letters of the first two words, e.g. "Aarav Mehta" -> "AM". */
export function initialsOf(fullName: string): string {
  const letters = fullName
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase() ?? '')
    .join('');
  return letters || '?';
}

/** File name used for saved/shared two-sided ID card images. */
export function studentIdFileName(regNo: string): string {
  return `student-id-${safeFilename(regNo) || 'student'}.png`;
}

export function studentIdPhotoKey(profileId: string): string {
  return `${PHOTO_KEY_PREFIX}${profileId}`;
}

/** Optional local-only photo, stored as a small square JPEG data URL. */
export function readStudentIdPhoto(profileId: string): string | null {
  if (typeof window === 'undefined') return null;
  try {
    const value = window.localStorage.getItem(studentIdPhotoKey(profileId));
    return value && /^data:image\/(?:jpeg|png|webp);base64,/.test(value) ? value : null;
  } catch {
    return null;
  }
}

export function writeStudentIdPhoto(profileId: string, dataUrl: string): boolean {
  if (typeof window === 'undefined') return false;
  try {
    window.localStorage.setItem(studentIdPhotoKey(profileId), dataUrl);
    return true;
  } catch {
    return false;
  }
}

export function removeStudentIdPhoto(profileId: string): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.removeItem(studentIdPhotoKey(profileId));
  } catch {
    // Storage unavailable - nothing to remove.
  }
}

function loadImage(src: string): Promise<HTMLImageElement | null> {
  return new Promise((resolve) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => resolve(null);
    image.src = src;
  });
}

/** Downscale and centre-crop a picked photo to a 512px square JPEG data URL. */
export async function prepareStudentIdPhoto(file: Blob): Promise<string> {
  if (!file.type.startsWith('image/')) throw new Error('Choose an image file.');
  const objectUrl = URL.createObjectURL(file);
  try {
    const image = await loadImage(objectUrl);
    if (!image || !image.naturalWidth || !image.naturalHeight) throw new Error('Could not read that image.');
    const size = 512;
    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext('2d');
    if (!ctx) throw new Error('Canvas is not available on this device.');
    const scale = Math.max(size / image.naturalWidth, size / image.naturalHeight);
    const dw = image.naturalWidth * scale;
    const dh = image.naturalHeight * scale;
    ctx.imageSmoothingQuality = 'high';
    ctx.drawImage(image, (size - dw) / 2, (size - dh) / 2, dw, dh);
    return canvas.toDataURL('image/jpeg', 0.86);
  } finally {
    URL.revokeObjectURL(objectUrl);
  }
}

export type ShareImageResult = 'shared' | 'downloaded' | 'cancelled';

/** Share the PNG via the Web Share API, falling back to a normal download. */
export async function shareStudentIdImage(blob: Blob, filename: string): Promise<ShareImageResult> {
  const file = new File([blob], filename, { type: 'image/png' });
  const nav = navigator as Navigator & {
    canShare?: (data?: ShareData) => boolean;
    share?: (data?: ShareData) => Promise<void>;
  };
  if (typeof nav.share === 'function' && (typeof nav.canShare !== 'function' || nav.canShare({ files: [file] }))) {
    try {
      await nav.share({ files: [file], title: 'Student ID card', text: 'My student ID card' });
      return 'shared';
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') return 'cancelled';
    }
  }
  downloadBlob(blob, filename);
  return 'downloaded';
}

// --- Canvas rendering -------------------------------------------------------

function roundedRect(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number): void {
  const radius = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.arcTo(x + w, y, x + w, y + h, radius);
  ctx.arcTo(x + w, y + h, x, y + h, radius);
  ctx.arcTo(x, y + h, x, y, radius);
  ctx.arcTo(x, y, x + w, y, radius);
  ctx.closePath();
}

function truncateText(ctx: CanvasRenderingContext2D, text: string, maxWidth: number): string {
  if (ctx.measureText(text).width <= maxWidth) return text;
  let cut = text;
  while (cut.length > 1 && ctx.measureText(`${cut}…`).width > maxWidth) cut = cut.slice(0, -1);
  return `${cut.trimEnd()}…`;
}

function wrapTextLines(ctx: CanvasRenderingContext2D, text: string, maxWidth: number): string[] {
  const words = text.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return [''];
  const lines: string[] = [];
  let line = '';
  for (const word of words) {
    const candidate = line ? `${line} ${word}` : word;
    if (line && ctx.measureText(candidate).width > maxWidth) {
      lines.push(line);
      line = '';
    }
    if (!line && ctx.measureText(word).width > maxWidth) {
      lines.push(truncateText(ctx, word, maxWidth));
    } else {
      line = line ? `${line} ${word}` : word;
    }
  }
  if (line) lines.push(line);
  return lines;
}

function fitLines(ctx: CanvasRenderingContext2D, text: string, maxWidth: number, maxLines: number): string[] {
  const lines = wrapTextLines(ctx, text, maxWidth);
  if (lines.length <= maxLines) return lines;
  const kept = lines.slice(0, maxLines);
  let last = kept[maxLines - 1];
  while (last.length > 1 && ctx.measureText(`${last}…`).width > maxWidth) last = last.slice(0, -1);
  kept[maxLines - 1] = `${last.trimEnd()}…`;
  return kept;
}

function drawImageCover(
  ctx: CanvasRenderingContext2D,
  image: HTMLImageElement,
  x: number,
  y: number,
  w: number,
  h: number,
  radius: number,
): void {
  const iw = image.naturalWidth || image.width;
  const ih = image.naturalHeight || image.height;
  if (!iw || !ih) return;
  ctx.save();
  roundedRect(ctx, x, y, w, h, radius);
  ctx.clip();
  const scale = Math.max(w / iw, h / ih);
  const dw = iw * scale;
  const dh = ih * scale;
  ctx.drawImage(image, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh);
  ctx.restore();
}

function drawNameBlock(
  ctx: CanvasRenderingContext2D,
  text: string,
  x: number,
  topY: number,
  maxWidth: number,
  maxLines: number,
  maxSize: number,
  minSize: number,
  color: string,
): { size: number; lastBaseline: number } {
  let size = maxSize;
  let lines: string[] = [];
  while (size >= minSize) {
    ctx.font = `700 ${size}px ${FONT_DISPLAY}`;
    const raw = wrapTextLines(ctx, text.trim() || 'Student', maxWidth);
    if (raw.length <= maxLines) {
      lines = raw;
      break;
    }
    size -= 2;
  }
  if (lines.length === 0) {
    size = minSize;
    ctx.font = `700 ${size}px ${FONT_DISPLAY}`;
    lines = fitLines(ctx, text.trim() || 'Student', maxWidth, maxLines);
  }
  const lineHeight = size * 1.08;
  ctx.font = `700 ${size}px ${FONT_DISPLAY}`;
  ctx.fillStyle = color;
  ctx.textAlign = 'left';
  ctx.textBaseline = 'alphabetic';
  const firstBaseline = topY + size * 0.82;
  lines.forEach((line, index) => ctx.fillText(line, x, firstBaseline + index * lineHeight));
  return { size, lastBaseline: firstBaseline + (lines.length - 1) * lineHeight };
}

function drawHeader(
  ctx: CanvasRenderingContext2D,
  ox: number,
  oy: number,
  right: number,
  subtitle: string,
  pill: string,
): void {
  const left = ox + 56;
  const logoX = left;
  const logoY = oy + 46;
  const logoSize = 54;
  roundedRect(ctx, logoX, logoY, logoSize, logoSize, 15);
  ctx.fillStyle = ACCENT;
  ctx.fill();
  ctx.strokeStyle = '#FFFFFF';
  ctx.lineWidth = 6;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.beginPath();
  ctx.moveTo(logoX + 14, logoY + 28);
  ctx.lineTo(logoX + 24, logoY + 38);
  ctx.lineTo(logoX + 41, logoY + 18);
  ctx.stroke();

  ctx.textAlign = 'left';
  ctx.textBaseline = 'alphabetic';
  ctx.fillStyle = INK;
  ctx.font = `600 30px ${FONT_DISPLAY}`;
  ctx.fillText('Student Attendance', left + 72, oy + 78);
  ctx.fillStyle = MUTED;
  ctx.font = `600 15px ${FONT_BODY}`;
  ctx.fillText(subtitle, left + 72, oy + 101);

  ctx.font = `700 15px ${FONT_BODY}`;
  const pillTextWidth = ctx.measureText(pill).width;
  const pillW = pillTextWidth + 34;
  const pillH = 42;
  const pillX = right - pillW;
  const pillY = oy + 52;
  roundedRect(ctx, pillX, pillY, pillW, pillH, 21);
  ctx.fillStyle = ACCENT_SOFT;
  ctx.fill();
  ctx.fillStyle = ACCENT;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(pill, pillX + pillW / 2, pillY + pillH / 2 + 1);
  ctx.textAlign = 'left';
  ctx.textBaseline = 'alphabetic';

  ctx.strokeStyle = LINE;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(left, oy + 128);
  ctx.lineTo(right, oy + 128);
  ctx.stroke();
}

function drawCardBase(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number): void {
  const radius = 46;
  ctx.save();
  ctx.shadowColor = 'rgba(23, 33, 31, 0.16)';
  ctx.shadowBlur = 36;
  ctx.shadowOffsetY = 14;
  roundedRect(ctx, x, y, w, h, radius);
  ctx.fillStyle = SURFACE;
  ctx.fill();
  ctx.restore();

  ctx.save();
  roundedRect(ctx, x, y, w, h, radius);
  ctx.clip();
  ctx.fillStyle = 'rgba(14, 114, 104, 0.07)';
  ctx.beginPath();
  ctx.arc(x + w - 80, y + h - 10, 235, 0, Math.PI * 2);
  ctx.fill();
  ctx.fillStyle = ACCENT;
  ctx.fillRect(x, y, w, 10);
  ctx.restore();

  roundedRect(ctx, x, y, w, h, radius);
  ctx.strokeStyle = LINE;
  ctx.lineWidth = 3;
  ctx.stroke();
}

function drawFrontCard(
  ctx: CanvasRenderingContext2D,
  oy: number,
  input: StudentIdCardImageInput,
  photo: HTMLImageElement | null,
): void {
  const ox = 60;
  const w = 1080;
  const h = 660;
  const left = ox + 56;
  const right = ox + w - 56;
  drawCardBase(ctx, ox, oy, w, h);
  drawHeader(ctx, ox, oy, right, 'STUDENT ID CARD', 'STUDENT');

  // Photo / initials tile
  const avatarSize = 196;
  const avatarX = left;
  const avatarY = oy + 162;
  if (photo) {
    drawImageCover(ctx, photo, avatarX, avatarY, avatarSize, avatarSize, 36);
  } else {
    roundedRect(ctx, avatarX, avatarY, avatarSize, avatarSize, 36);
    ctx.fillStyle = ACCENT_SOFT;
    ctx.fill();
    ctx.fillStyle = ACCENT;
    ctx.font = `700 82px ${FONT_DISPLAY}`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(initialsOf(input.fullName), avatarX + avatarSize / 2, avatarY + avatarSize / 2 + 4);
    ctx.textAlign = 'left';
    ctx.textBaseline = 'alphabetic';
  }
  roundedRect(ctx, avatarX, avatarY, avatarSize, avatarSize, 36);
  ctx.strokeStyle = LINE;
  ctx.lineWidth = 3;
  ctx.stroke();

  // Identity
  const colX = left + avatarSize + 36;
  const colW = right - colX;
  const name = drawNameBlock(ctx, input.fullName, colX, oy + 162, colW, 2, 52, 32, INK);
  const regBase = name.lastBaseline + 46;
  ctx.fillStyle = MUTED;
  ctx.font = `500 28px ${FONT_MONO}`;
  ctx.textAlign = 'left';
  ctx.textBaseline = 'alphabetic';
  ctx.fillText(truncateText(ctx, input.regNo, colW), colX, regBase);

  const sectionText = [input.sectionName?.trim() || 'No section', input.department?.trim()].filter(Boolean).join(' · ');
  ctx.font = `600 22px ${FONT_BODY}`;
  const sectionLabel = truncateText(ctx, sectionText, colW - 32);
  const sectionW = Math.min(colW, ctx.measureText(sectionLabel).width + 32);
  const sectionY = regBase + 18;
  roundedRect(ctx, colX, sectionY, sectionW, 42, 12);
  ctx.fillStyle = ACCENT_SOFT;
  ctx.fill();
  ctx.fillStyle = ACCENT;
  ctx.fillText(sectionLabel, colX + 16, sectionY + 28);

  // Attendance footer
  const state = STATE_STYLE[input.state];
  ctx.strokeStyle = LINE;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(left, oy + 474);
  ctx.lineTo(right, oy + 474);
  ctx.stroke();

  ctx.fillStyle = MUTED;
  ctx.font = `600 16px ${FONT_BODY}`;
  ctx.fillText('OVERALL ATTENDANCE', left, oy + 520);

  const percentText = input.percent === null ? '—' : `${Number.isInteger(input.percent) ? input.percent.toFixed(0) : input.percent.toFixed(1)}%`;
  ctx.fillStyle = state.text;
  ctx.font = `700 68px ${FONT_DISPLAY}`;
  ctx.fillText(percentText, left, oy + 600);
  const percentW = ctx.measureText(percentText).width;

  ctx.font = `600 17px ${FONT_BODY}`;
  const pillTextW = ctx.measureText(state.label).width;
  const pillX = left + percentW + 22;
  const pillY = oy + 556;
  const pillH = 42;
  const pillW = 28 + pillTextW + 14;
  roundedRect(ctx, pillX, pillY, pillW, pillH, 12);
  ctx.fillStyle = state.fill;
  ctx.fill();
  ctx.beginPath();
  ctx.arc(pillX + 17, pillY + pillH / 2, 4.5, 0, Math.PI * 2);
  ctx.fillStyle = state.text;
  ctx.fill();
  ctx.textBaseline = 'middle';
  ctx.fillText(state.label, pillX + 28, pillY + pillH / 2 + 1);
  ctx.textBaseline = 'alphabetic';

  ctx.textAlign = 'right';
  ctx.fillStyle = MUTED;
  ctx.font = `600 15px ${FONT_BODY}`;
  ctx.fillText('CLASSES ATTENDED', right, oy + 520);
  ctx.fillStyle = INK;
  ctx.font = `700 34px ${FONT_DISPLAY}`;
  ctx.fillText(input.total > 0 ? `${input.attended} of ${input.total}` : 'No classes yet', right, oy + 570);
  ctx.fillStyle = MUTED;
  ctx.font = `500 16px ${FONT_BODY}`;
  ctx.fillText('Scan the QR on the back to verify', right, oy + 606);
  ctx.textAlign = 'left';
}

function drawBackCard(
  ctx: CanvasRenderingContext2D,
  oy: number,
  input: StudentIdCardImageInput,
  qr: HTMLImageElement | null,
): void {
  const ox = 60;
  const w = 1080;
  const h = 660;
  const left = ox + 56;
  const right = ox + w - 56;
  drawCardBase(ctx, ox, oy, w, h);
  drawHeader(ctx, ox, oy, right, 'PERSONAL QR', 'SCAN TO VERIFY');

  const qrBoxSize = 356;
  const qrBoxX = left;
  const qrBoxY = oy + 158;
  roundedRect(ctx, qrBoxX, qrBoxY, qrBoxSize, qrBoxSize, 30);
  ctx.fillStyle = '#FFFFFF';
  ctx.fill();
  ctx.strokeStyle = LINE;
  ctx.lineWidth = 3;
  ctx.stroke();

  const pad = 24;
  if (qr) {
    ctx.save();
    ctx.imageSmoothingEnabled = false;
    ctx.drawImage(qr, qrBoxX + pad, qrBoxY + pad, qrBoxSize - pad * 2, qrBoxSize - pad * 2);
    ctx.restore();
  } else {
    ctx.fillStyle = MUTED;
    ctx.font = `600 22px ${FONT_BODY}`;
    ctx.textAlign = 'center';
    ctx.fillText('QR unavailable', qrBoxX + qrBoxSize / 2, qrBoxY + qrBoxSize / 2);
    ctx.textAlign = 'left';
  }

  const colX = left + qrBoxSize + 36;
  const colW = right - colX;
  const name = drawNameBlock(ctx, input.fullName, colX, oy + 162, colW, 2, 44, 30, INK);
  const regBase = name.lastBaseline + 42;
  ctx.fillStyle = MUTED;
  ctx.font = `500 26px ${FONT_MONO}`;
  ctx.fillText(truncateText(ctx, input.regNo, colW), colX, regBase);

  ctx.fillStyle = INK_2;
  ctx.font = `400 23px ${FONT_BODY}`;
  const description = fitLines(
    ctx,
    'Show this code to your CR, LR or faculty to verify your registration number.',
    colW,
    4,
  );
  let cursorY = regBase + 46;
  description.forEach((line) => {
    ctx.fillText(line, colX, cursorY);
    cursorY += 33;
  });

  ctx.fillStyle = MUTED;
  ctx.font = `400 18px ${FONT_BODY}`;
  const note = fitLines(ctx, 'Contains only your register number and updates automatically if it changes.', colW, 2);
  cursorY += 8;
  note.forEach((line) => {
    ctx.fillText(line, colX, cursorY);
    cursorY += 26;
  });
}

/**
 * Render both sides of the student ID card into a single shareable PNG.
 * Front (identity + attendance) is on top, personal QR side on the bottom.
 */
export async function renderStudentIdCardImage(input: StudentIdCardImageInput): Promise<Blob> {
  try {
    await document.fonts?.ready;
  } catch {
    // Fonts are best effort; the system fallback still renders cleanly.
  }
  const [qrImage, photoImage] = await Promise.all([
    input.qrDataUrl ? loadImage(input.qrDataUrl) : Promise.resolve(null),
    input.photoDataUrl ? loadImage(input.photoDataUrl) : Promise.resolve(null),
  ]);

  const canvas = document.createElement('canvas');
  canvas.width = STUDENT_ID_IMAGE_WIDTH;
  canvas.height = STUDENT_ID_IMAGE_HEIGHT;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Canvas is not available on this device.');
  ctx.imageSmoothingQuality = 'high';
  ctx.fillStyle = PAPER;
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  drawFrontCard(ctx, 70, input, photoImage);
  drawBackCard(ctx, 770, input, qrImage);

  ctx.fillStyle = MUTED;
  ctx.font = `500 20px ${FONT_BODY}`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'alphabetic';
  ctx.fillText(`Student Attendance  ·  Student ID card  ·  ${input.regNo}`, canvas.width / 2, 1496);

  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (blob) => (blob ? resolve(blob) : reject(new Error('Could not create the image.'))),
      'image/png',
    );
  });
}
