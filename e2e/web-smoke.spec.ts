import fs from 'node:fs';
import path from 'node:path';
import { expect, test, type Page } from '@playwright/test';

// Read-only smoke test across every main page for each role, saving
// full-page screenshots to docs/screenshots/web/. No attendance data is
// written; signing in claims the account's single-device active session,
// which is released again on sign out.

const SHOT_DIR = path.resolve(process.cwd(), 'docs', 'screenshots', 'web');
fs.mkdirSync(SHOT_DIR, { recursive: true });

const ERROR_TEXT = /could not be loaded|could not be generated|something went wrong|we couldn't open your account|unexpected application error/i;

interface PageProblem {
  page: string;
  text: string;
}

const IGNORE_EDGE_CORS = process.env.E2E_IGNORE_EDGE_CORS === '1';
const EXPECT_SYNC = process.env.E2E_EXPECT_SYNC === '1';

// Demo credentials come from supabase/seed.sql. Override per role with env
// vars when testing against an environment whose accounts have rotated
// passwords (never commit real credentials).
const DEMO_PASSWORD = 'Attendance@2026';
const CREDENTIALS = {
  student: {
    regNo: process.env.E2E_STUDENT_REG ?? '23CS101',
    password: process.env.E2E_STUDENT_PASSWORD ?? DEMO_PASSWORD,
  },
  cr: {
    regNo: process.env.E2E_CR_REG ?? '23CS003',
    password: process.env.E2E_CR_PASSWORD ?? DEMO_PASSWORD,
  },
  admin: {
    regNo: process.env.E2E_ADMIN_REG ?? 'ADMIN001',
    password: process.env.E2E_ADMIN_PASSWORD ?? DEMO_PASSWORD,
  },
} as const;

function watchPage(page: Page, problems: PageProblem[]) {
  page.on('pageerror', (error) => {
    problems.push({ page: page.url(), text: `pageerror: ${error.message}` });
  });
  page.on('console', (message) => {
    if (message.type() !== 'error') return;
    const text = message.text();
    // When testing against a local preview origin, Edge Functions reject the
    // origin with CORS (they only allow the deployed site). Not an app bug.
    if (IGNORE_EDGE_CORS && /functions\/v1\/(quick-login|device-signal)|Failed to load resource: net::ERR_FAILED/.test(text)) {
      return;
    }
    problems.push({ page: page.url(), text: `console.error: ${text}` });
  });
}

async function waitForSplash(page: Page) {
  // The inline startup animation holds the screen for ~2.2 s (shorter with
  // reduced motion) before fading out and removing itself.
  await page.locator('#app-splash').waitFor({ state: 'detached', timeout: 15_000 }).catch(() => undefined);
}

async function settle(page: Page) {
  await page.locator('h1').first().waitFor({ state: 'visible', timeout: 30_000 });
  await waitForSplash(page);
  // Wait for loading skeletons and in-flight Supabase reads to finish.
  await page.waitForLoadState('networkidle', { timeout: 15_000 }).catch(() => undefined);
  await page
    .locator('.animate-pulse')
    .first()
    .waitFor({ state: 'detached', timeout: 10_000 })
    .catch(() => undefined);
  await page.waitForTimeout(500);
}

async function assertHealthy(page: Page, label: string) {
  const bodyText = await page.locator('body').innerText();
  expect(bodyText, `${label} shows an error screen`).not.toMatch(ERROR_TEXT);
  const heading = (await page.locator('h1').first().innerText()).trim();
  expect(heading.length, `${label} has no visible heading`).toBeGreaterThan(0);
}

async function shot(page: Page, name: string) {
  await page.screenshot({ path: path.join(SHOT_DIR, name), fullPage: true });
}

async function signIn(page: Page, regNo: string, password: string) {
  await page.goto('/login');
  await page.locator('#regno').waitFor({ state: 'visible', timeout: 30_000 });
  await waitForSplash(page);
  await page.fill('#regno', regNo);
  await page.fill('#password', password);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await page.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 45_000 });
}

async function signOut(page: Page) {
  const button = page.getByRole('button', { name: /^Sign out$/ }).first();
  if (await button.isVisible().catch(() => false)) {
    await button.click();
  } else {
    await page.goto('/settings');
    const settingsSignOut = page.getByRole('button', { name: /^Sign out$/ }).first();
    await settingsSignOut.click();
  }
  await page.waitForURL((url) => url.pathname.startsWith('/login'), { timeout: 30_000 }).catch(() => undefined);
}

async function visit(page: Page, route: string, label: string) {
  await page.goto(route);
  await settle(page);
  await assertHealthy(page, label);
}

test.describe('web smoke (read-only)', () => {
  test('login page renders (dark + light)', async ({ page }) => {
    const problems: PageProblem[] = [];
    watchPage(page, problems);

    await page.goto('/login');
    await page.locator('#regno').waitFor({ state: 'visible', timeout: 30_000 });
    await waitForSplash(page);
    await page.waitForLoadState('networkidle', { timeout: 15_000 }).catch(() => undefined);
    await page.waitForTimeout(700);
    await shot(page, '01_login_dark.png');

    await page.getByRole('button', { name: 'Switch to light theme' }).click();
    await page.waitForTimeout(400);
    await shot(page, '02_login_light.png');

    expect(problems, JSON.stringify(problems, null, 2)).toEqual([]);
  });

  test(`student pages (${CREDENTIALS.student.regNo})`, async ({ page }) => {
    const problems: PageProblem[] = [];
    watchPage(page, problems);

    await signIn(page, CREDENTIALS.student.regNo, CREDENTIALS.student.password);
    await settle(page);
    expect(new URL(page.url()).pathname).toBe('/');
    await assertHealthy(page, 'student home');
    await shot(page, '03_student_home_dark.png');

    // Sync evidence: the student's attendance query itself is re-fetched
    // within ~15 s while Home stays open and visible (not just the 4 s
    // session-guard RPC). Opt-in via E2E_EXPECT_SYNC=1 so the smoke suite can
    // still run against the currently deployed build before Cloudflare rebuilds.
    const attendanceRequests: string[] = [];
    page.on('request', (request) => {
      if (request.url().includes('/rest/v1/rpc/get_my_attendance')) attendanceRequests.push(request.url());
    });
    const before = attendanceRequests.length;
    await page.waitForTimeout(17_500);
    if (EXPECT_SYNC) {
      expect(
        attendanceRequests.length,
        'expected a fresh get_my_attendance poll within 17.5 s on Home',
      ).toBeGreaterThan(before);
    }

    await visit(page, '/attendance', 'student attendance');
    await shot(page, '04_student_attendance_dark.png');

    await visit(page, '/timetable', 'student timetable');
    await shot(page, '05_student_timetable_dark.png');

    await visit(page, '/notifications', 'student notifications');
    await shot(page, '06_student_notifications_dark.png');

    await visit(page, '/settings', 'student settings');
    await shot(page, '07_student_settings_dark.png');

    // Light theme comparison shots.
    await visit(page, '/', 'student home (light)');
    await page.getByRole('button', { name: 'Switch to light theme' }).click();
    await page.waitForTimeout(400);
    await shot(page, '08_student_home_light.png');

    await signOut(page);
    expect(problems, JSON.stringify(problems, null, 2)).toEqual([]);
  });

  test(`CR pages (${CREDENTIALS.cr.regNo})`, async ({ page }) => {
    const problems: PageProblem[] = [];
    watchPage(page, problems);

    await signIn(page, CREDENTIALS.cr.regNo, CREDENTIALS.cr.password);
    await settle(page);
    test.skip(
      new URL(page.url()).pathname === '/change-password',
      `CR account ${CREDENTIALS.cr.regNo} must change its password first; set E2E_CR_REG and E2E_CR_PASSWORD to a ready CR account.`,
    );
    expect(new URL(page.url()).pathname).toBe('/mark');
    await assertHealthy(page, 'cr mark');
    await shot(page, '09_cr_mark_dark.png');

    await page.getByRole('button', { name: 'Switch to light theme' }).click();
    await page.waitForTimeout(400);
    await shot(page, '10_cr_mark_light.png');
    await page.getByRole('button', { name: 'Switch to dark theme' }).click();
    await page.waitForTimeout(300);

    await visit(page, '/section', 'cr section overview');
    await shot(page, '11_cr_section_overview_dark.png');

    await visit(page, '/section?tab=timetable', 'cr section timetable');
    await shot(page, '12_cr_section_timetable_dark.png');

    await visit(page, '/section?tab=notices', 'cr section notices');
    await shot(page, '13_cr_section_notices_dark.png');

    await visit(page, '/reports', 'cr reports');
    await shot(page, '14_cr_reports_dark.png');

    await visit(page, '/notifications', 'cr notifications');
    await shot(page, '15_cr_notifications_dark.png');

    await visit(page, '/settings', 'cr settings');
    await shot(page, '16_cr_settings_dark.png');

    await signOut(page);
    expect(problems, JSON.stringify(problems, null, 2)).toEqual([]);
  });

  test(`admin pages (${CREDENTIALS.admin.regNo})`, async ({ page }) => {
    const problems: PageProblem[] = [];
    watchPage(page, problems);

    await signIn(page, CREDENTIALS.admin.regNo, CREDENTIALS.admin.password);
    await settle(page);
    expect(new URL(page.url()).pathname).toBe('/admin');
    await assertHealthy(page, 'admin students');
    await shot(page, '17_admin_students_dark.png');

    for (const [tab, name] of [
      ['Import', '18_admin_import_dark.png'],
      ['Representatives', '19_admin_reps_dark.png'],
      ['Rules', '20_admin_rules_dark.png'],
    ] as const) {
      await page.getByRole('button', { name: tab, exact: true }).click();
      await page.waitForTimeout(1200);
      await page.waitForLoadState('networkidle', { timeout: 10_000 }).catch(() => undefined);
      await assertHealthy(page, `admin ${tab}`);
      await shot(page, name);
    }

    await visit(page, '/reports', 'admin reports');
    await shot(page, '21_admin_reports_dark.png');

    await visit(page, '/notifications', 'admin notifications');
    await shot(page, '22_admin_notifications_dark.png');

    await visit(page, '/settings', 'admin settings');
    await shot(page, '23_admin_settings_dark.png');

    await signOut(page);
    expect(problems, JSON.stringify(problems, null, 2)).toEqual([]);
  });
});
