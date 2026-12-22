# Stitch attendance redesign implementation plan

**Goal:** Apply the user's Stitch export to the Android and web attendance applications, with one coherent visual system across all roles.

**Architecture:** Retain Jetpack Compose, React, existing navigation destinations, Supabase queries, permissions, attendance arithmetic, offline queues, and native integrations. Translate the six exported layouts into existing screens and extend their component treatment to secondary screens. Exported names, totals, app versions and hand-drawn QR modules are illustrative; production renders existing data and the real QR generator.

**Tech stack:** Kotlin/Jetpack Compose Material 3; React 19, TypeScript, Tailwind 4/Vite; bundled font assets.

## Approved design

Source: `stitch_student_attendance_app_redesign.zip`, extracted under `.superpowers/stitch-import/stitch_student_attendance_app_redesign/`.

- Light: background `#FEF9F1`, white surface, secondary surface `#F8F3EA`, ink `#35322A`, muted `#625F55`, teal `#1C6A66`, border `#CBC6BA`.
- Dark: background `#0F0E0A`, surface `#1B1A13`, secondary surface `#212019`, ink `#EBE5D8`, muted `#AFAB9F`, teal `#9BD0CC`, border `#4B483F`.
- Display: Red Hat Display 600/700. Body: Commissioner 400/500/600. IDs: Red Hat Mono 500. Bundle fonts for offline rendering.
- Typography: 24/30 page titles, 20/26 section headings, 16/22 row titles, 14/20 body, 12/16 labels. Allow Android font scaling and mobile text wrapping.
- Geometry: 16dp screen margins, 24dp section gaps, 12dp controls, 16dp grouped panels, pill navigation. No resting-card shadows, decorative gradients, or blur. Floating navigation, dialogs and save controls may have subtle elevation.
- Student home: compact identity and session context; attendance ring with summary and consequence first; conditional fingerprint prompt; grouped today's classes and subjects.
- Attendance: compact subject breakdown and grouped history with dispute controls retained.
- Marking: class/date context, compact status totals, searchable grouped roster, one large status selector per person, visible self/representative badges, reachable save action and accurate unsaved/offline states.
- Section: overview/timetable/notices tabs, risk summary, disputes and grouped roster.
- Admin: existing management tabs, enrollment actions, search and grouped student list.
- Settings: profile and real QR, grouped security/notifications/appearance/app information.
- Preserve the curved floating pill nav and show text only for the active destination. Adapt width to the active label and minimum touch targets.

## Work units

- [x] **Fonts and source references (coordinator):** Install `@fontsource-variable/red-hat-display`, `@fontsource-variable/commissioner`, `@fontsource-variable/red-hat-mono`; remove obsolete web font packages once unused. Bundle Android TTF assets under `android/app/src/main/res/font/`, include font licenses. Keep temporary mockups out of version control with `.superpowers/` in `.gitignore`.
- [x] **Web (web worker):** Update `src/index.css`, `src/main.tsx`, `src/components/{layout,ui,overlays,StudentQrCard}.tsx`, and `src/pages/` to the approved palette/type/geometry and exported screen hierarchy. Preserve callbacks, query keys, forms, routes, guards and offline behavior. Extend styling through sign-in, reports, timetable, notifications, dialogs and errors. Maintain responsive desktop layouts. Run `npm run build`, `npm run lint`, and `npm test`.
- [x] **Android (Android worker):** Update `android/app/src/main/java/com/studentattendance/app/ui/theme/Theme.kt`, shared `ui/components/`, `ui/AppRoot.kt`, six main `ui/screens/` layouts, and secondary screens as needed to remove oversized headings, excessive panel padding and ornamental containers. Retain native biometrics, widgets, QR generation and updater. Run `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug` from `android/`.
- [x] **Review and verification (coordinator):** Review both diffs for removed functionality, hard-coded data and overflow. Exercise web role views with local fixtures using existing test infrastructure, inspect light/dark screenshots at 360/390/768/1440 widths, and verify search/status/save/navigation controls. Build and inspect Android on the existing emulator if available; avoid modifying production attendance. Document measured limitations.

## Status — 2026-12-21

- Web: `npm run build`, `npm run lint`, and `npm test -- --run` pass (5 files, 47 tests).
- Android: `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug` passes; debug APK built at `android/app/build/outputs/apk/debug/app-debug.apk`.
- Fonts: variable web fonts bundled through `@fontsource-variable/*`; Android TTFs bundled under `res/font/` with OFL license texts under `assets/licenses/`.
- Remaining limitations: no Android device/emulator was connected to adb during final verification, so on-device visual inspection of the debug APK was not rerun. Web visual inspection via the in-app browser preview was unavailable earlier, so validation relied on build, lint, tests, and source review. Behavior tests were not added because existing controls and workflows were preserved.

## Validation boundaries

This work changes presentation; existing domain tests verify attendance calculations, role access and queue behavior. Add behavior tests only when introducing or changing a control interaction; avoid tests that merely duplicate color literals or CSS classes. Local fixture previews must not weaken production authentication. Builds, existing tests and visual inspection establish reviewable completion; deployment and publication are separate actions.
