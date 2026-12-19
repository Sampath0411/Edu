// Generates the PWA icons and favicon from a single vector source.
// Usage: npm run icons   (outputs to public/icons and public/favicon.svg)

import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const publicDir = path.join(root, 'public');
const iconsDir = path.join(publicDir, 'icons');

const TEAL = '#0e7268';
const PAPER = '#fffdf8';

function iconSvg({ size, maskable = false }) {
  // A crisp, high-contrast check mark on the brand teal.
  const radius = maskable ? 0 : 112;
  const scale = maskable ? 0.72 : 1;
  const offset = (512 - 512 * scale) / 2;
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 512 512">
  <rect width="512" height="512" rx="${radius}" fill="${TEAL}"/>
  <g transform="translate(${offset} ${offset}) scale(${scale})">
    <path d="M132 268 L222 358 L392 164" fill="none" stroke="${PAPER}" stroke-width="52" stroke-linecap="round" stroke-linejoin="round"/>
  </g>
</svg>`;
}

const FAVICON_SVG = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64">
  <rect width="64" height="64" rx="16" fill="${TEAL}"/>
  <path d="M16.5 33.5 L27.75 44.75 L49 19" fill="none" stroke="${PAPER}" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
</svg>
`;

async function renderPng(svg, size, file) {
  await sharp(Buffer.from(svg)).resize(size, size).png({ compressionLevel: 9 }).toFile(file);
  console.log(`  wrote ${path.relative(root, file)} (${size}x${size})`);
}

async function main() {
  await mkdir(iconsDir, { recursive: true });
  await writeFile(path.join(publicDir, 'favicon.svg'), FAVICON_SVG, 'utf8');
  console.log('  wrote public/favicon.svg');

  await renderPng(iconSvg({ size: 192 }), 192, path.join(iconsDir, 'icon-192.png'));
  await renderPng(iconSvg({ size: 512 }), 512, path.join(iconsDir, 'icon-512.png'));
  await renderPng(iconSvg({ size: 512, maskable: true }), 512, path.join(iconsDir, 'icon-maskable-512.png'));
  await renderPng(iconSvg({ size: 180, maskable: true }), 180, path.join(iconsDir, 'apple-touch-icon.png'));
  console.log('Icons generated.');
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
