## What's new in 1.4.0

- **Student ID card** - the personal QR in Settings is now a polished, flippable student ID card on web and Android. Tap the card to flip between the front (photo or initials, name, register number, section and overall attendance percentage) and the back (your personal QR code encoding `student-attendance:student:<reg_no>`). Add an optional photo from your device (stored locally only), then save or share a two-sided PNG image of the card.

## What's new in 1.3.0

- **Offline read cache** - students and CR/LR representatives can open their attendance, timetable, notices, calendar and section screens without a connection. The app shows the last saved data with an "Offline — showing data saved" banner, clears cached data on sign-out or account switch, and keeps admin tools and reports online-only.
- **Calendar view** - students get a List / Calendar toggle in Attendance (and `/calendar` opens calendar mode), representatives get a Calendar tab in My Section, and admins get a Calendar tab for the selected section with monthly grid navigation, holidays, timetable slots, held/cancelled sessions, marks and day details.
- **Holiday management** - admins can add, edit, delete and bulk-import holidays from CSV with validation, duplicate updates and an import summary.
- **Bulk admin actions** - move selected students to another section with an effective date, reset passwords for selected students with a one-time temporary credential list, assign one selected student as CR or LR (replacing the current holder after confirmation), and remove the representative role from selected reps.
- **Admin audit log and delivery history** - a unified audit log viewer with filters and CSV export, plus notification delivery history with retry for failed or skipped deliveries.

## What's new in 1.2.10

- **Startup animation fix on Android 10 and below** - the system splash screen is no longer held over the app while boot loading finishes, so the "Student Attendance" startup animation now plays on every cold start instead of being hidden behind the splash.

## What's new in 1.2.9

- **Polished startup animation** - the gradient "Student Attendance" wordmark and bright panel phase now stay fully visible on every screen size with no clipped letters, and the panel crossfades cleanly back to the dark gradient lockup without a dark ghost frame.

## What's new in 1.2.8

- **New cinematic startup animation** - the app now opens with a dark title-card animation: the giant gradient "Student Attendance" wordmark sweeps in, flips over a bright gradient panel, then shrinks into a centred gradient lockup with the app badge, tagline and loading dots.
- **Seamless cold-start screen** - the system launch screen now matches the dark navy splash background, so opening the app flows straight into the animation without a light flash.

## What's new in 1.2.7

- **New Liquid glass theme** - a standalone appearance option in Settings on web and Android with an animated glass backdrop, frosted surfaces and the aurora palette. It overrides the light, dark and system choices until you switch back.
- **Real notification popups** - admin, CR and LR notices now arrive as system notifications on Android and web instead of only showing inside the app, and tapping one opens the relevant screen.
- **Refined home and reports** - animated count-up figures and spotlight cards bring the attendance summary and report totals to life.
- **Reliable web push** - stale browser push subscriptions are detected automatically and refreshed, so alerts keep arriving after a key update.

## What's new in 1.2.6

- **Warm-paper and ink palette restored** on web and Android, keeping the redesigned layout, typography, curved pill navigation, swipe-down refresh and all features.
- **Mobile web layout fixes** - section headings and settings labels stack cleanly on narrow screens, segmented controls no longer wrap or overflow, admin rules switches show descriptions, and CR status buttons stay on one line.
- **Android CR navigation fix** - all six pill navigation items fit cleanly on narrow screens without clipping, with a compact logo on small devices.
- **Admin rules save fix (Android)** - saving the "Student session timeout" toggle now updates the form state correctly, so "Unsaved changes" clears immediately and the setting persists.
- **Clearer sign-out notice** - the Android sign-out dialog now correctly states that signing out turns off local notifications for the device.

## What's new in 1.2.4

- **In-app install fixed on Xiaomi / MIUI (POCO, Redmi)** - the updater now hands the verified APK to the phone's system installer instead of opening a direct install session, which MIUI was rejecting with "Permission Denied". After installing this release once, future in-app updates install normally.
- **One-time manual install from older versions** - devices on v1.2.3 or earlier still have the old installer step. If in-app update reports **"The update could not be installed"**, open the GitHub Releases page, download `app-release.apk` for v1.2.4 and install it once; later updates work in-app.

## What's new in 1.2.3

- **CR/LR attendance tracking** - class representatives are now part of their section's marking roster, attendance reports and risk tracking, so they can mark their own status just like any other student. Their names show a CR or LR badge on the marking screen, and they receive the same risk alerts as students.
- **Add a student one at a time (admin)** - the admin Students tab now has an **Add student** button on web and Android for creating a single student with their register number, full name and optional contact email. A temporary password is issued for them right away, and CSV/XLSX import remains available for bulk additions.

## What's new in 1.2.2

- **Cleaner bottom navigation** - the floating pill bar now shows the name of the tab you're on next to its icon, while the other tabs stay icon-only. The active tab also widens smoothly as you switch.

## What's new in 1.2.1

- **In-app update fix for older Android devices** - the updater now reads the APK's signing certificate directly from the downloaded file instead of relying on the system PackageManager, which could not read the app's private cache on Android 10. Installs with v1.2.1 or newer can now download and install future updates in-app.
- **One-time manual install from v1.1.0** - v1.1.0 itself still has the old verification step, so if "Check for updates" there reports "Could not verify who signed this update", install this release once from the GitHub release page; later updates will work in-app.

## What's new in 1.2.0

- **CR/LR student management** - class representatives can add students (register numbers `325506402001`-`325506402600`), move students between sections, and remove students from their section.
- **Personal student QR code** - each student's profile/settings now shows their own QR code encoding their register number, on web and Android.
- **Fingerprint sign-in prompt** - the home screen only shows the fingerprint setup prompt while quick sign-in is off; it disappears once enabled.
- **New bottom navigation** - a curved, floating pill-shaped navigation bar with rounded icons.
- **Home-screen widgets** - overall attendance and today's timetable widgets on Android, refreshed in the background.
- **Sync, polish and CI** - automatic web deploys to Cloudflare Pages when credentials are configured, database tests in CI, and general reliability improvements.
