import os from 'node:os';
import path from 'node:path';
import { defineConfig } from '@playwright/test';

// E2E smoke tests run against the live Cloudflare Pages deployment using the
// already-installed system Edge browser (no browser download needed).
// The host PC has flaky DNS for the Supabase project domain, so Edge is told
// to map the project host to its real Cloudflare IP for this test run only.
export default defineConfig({
  testDir: './e2e',
  timeout: 120_000,
  expect: { timeout: 15_000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [['list']],
  outputDir: path.join(os.tmpdir(), 'opencode-pw-results'),
  use: {
    baseURL: process.env.E2E_BASE_URL || 'https://student-attendance-ef3.pages.dev',
    channel: 'msedge',
    headless: true,
    viewport: { width: 1440, height: 1000 },
    colorScheme: 'dark',
    reducedMotion: 'reduce',
    serviceWorkers: 'block',
    screenshot: 'off',
    trace: 'off',
    launchOptions: {
      args: ['--host-resolver-rules=MAP laeiwkwntxxfeysgsppw.supabase.co 104.18.38.10'],
    },
  },
});
