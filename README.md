# Vit One

![CI](https://github.com/therealsujitk/android-vtop-chennai/actions/workflows/build_push.yml/badge.svg) ![License](https://img.shields.io/badge/license-GPL--3.0-orange) ![Release](https://vtopchennai.therealsuji.tk/release.svg) ![Downloads](https://vtopchennai.therealsuji.tk/downloads.svg)

An Android application for students of VIT Chennai to access
[VTOP](https://vtopcc.vit.ac.in/vtop).

## Features

### Core sync

- Sign in using your VTOP credentials to download your timetable, attendance
  (including per-class attendance details), marks, performance, exam schedule,
  staff/proctor details, announcements, receipts and spotlight updates.
- Automatic image-captcha solving at sign-in, with a manual captcha dialog as
  fallback (Google reCaptcha is supported too).
- Get notifications for ongoing & upcoming classes and exams.
- Notification badges for new marks, new announcements, etc.
- A short vibration confirms when any sync finishes.
- Switch between semesters from **Profile → Semester** (useful right after a
  new semester starts, before marks/exams are published for it).

### Fast Sync

Per-item sync from **Extras → Fast Sync** — sync only what you need instead of
the full download. Prerequisites are bundled automatically (for example,
Marks & Performance also syncs its course/marks sources, and syncing courses
re-syncs the tables that reference them so nothing goes stale):

- **Attendance** — classes attended & overall percentage
- **Marks & Performance** — assessment marks, cumulative scores & GPA
- **Exam Schedule** — upcoming exam dates & venues
- **Grade / Marks History** — all semesters, grades & assessment marks
- **Academic Journey** — CGPA, credits & curriculum progress
- **Basic & More Details** — name, CGPA, timetable & staff
- **Academic Calendar** — holidays & day orders for the timetable

Only one fast sync runs at a time; tap the running row to cancel it. A watchdog
stops a sync that takes too long (with Retry) so it can't hang forever.

### Academic Journey, Grade History & Calendar

- **Academic Journey** (Extras): CGPA summary, grade distribution, semester-wise
  GPA list, and curriculum/basket credit progress (earned vs required), built
  from the Fast Sync _Academic Journey_ row.
- **Grade / Marks History** (Extras): per-semester course grades, credits and
  assessment-wise details (class strength, mean, SD, grade ranges), fetched by
  the Fast Sync _Grade / Marks History_ row. The Journey sync reuses
  already-scraped details instead of wiping them.
- **Academic Calendar** (Extras/Home): month view of holidays and day orders,
  scraped live from VTOP; previously cached months are kept if a scrape fails.

### Extras

- **CGPA Predictor** — predict your CGPA after the current semester.
- **EventHub** — browse upcoming campus events, with offline caching.
- **Overall Attendance check**, **Exam Schedule** and **Staff** shortcuts in
  Profile.

### Customization

- Customize the liquid-glass interface with background, text, and accent
  color palettes, plus system/light/dark theme modes.
- **Background image**: upload your own (JPG/PNG/WebP, ≤ 12 MB, source up to
  8192×8192) and pan to choose which portion appears.
- **Profile photo**: upload your own with the same limits — drag to choose a
  square portion, output is 512×512.

## Building from source

Requirements: JDK 21 (CI uses Temurin 21) and the Android SDK
(compileSdk 35, minSdk 24 / Android 7.0+, targetSdk 36).
`app/google-services.json` is included for Firebase (Crashlytics/Analytics/Perf).

```bash
./gradlew assembleDebug   # debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease # release build (unsigned; CI signs it, see below)
./gradlew lint            # lint check (also runs in CI/PR checks)
./gradlew spotlessApply   # auto-format (CI auto-commits formatting on push to master)
```

Notes:

- Single-module project (`include ':app'` in `settings.gradle`). Plugin
  versions (Android Gradle Plugin, Spotless, Crashlytics, Perf,
  google-services) are pinned in the root `build.gradle` buildscript block —
  don't delete it; `app/build.gradle`'s `plugins {}` block depends on it.
- `build/` (root) and `app/build/` are generated output folders (gitignored)
  and are recreated on every build.
- Room schema exports live in `app/schemas/` (one JSON per database version).
- GitHub Actions (`.github/workflows/`): lint + format on push/PR, and a
  signed release build (keystore secrets) when a GitHub Release is published.

## How syncing works

Sync runs in a foreground service (`VTOPService`) driving a hidden WebView
through the real VTOP portal: sign-in (auto/manual/reCaptcha captcha) →
semester selection → per-stage page scrapes into the Room database. Each new
sync session starts from a fresh WebView with HTTP cache disabled and cookies
cleared, so pages are never served stale. Global sync fetches everything in
one pass; Fast Sync runs only the requested stage(s) plus their prerequisites.

#### Issues

If you've caught a bug or you'd like a new feature to be added, feel free to open an issue so that
the same can be discussed. You can also open an issue if you have a question about this project.

#### Pull Requests

If you're interested in contributing to this project, make sure the issue you'd like to resolve is
open (if not, create one) and do not start resolving said issue until you've been assigned to it.
Good knowledge in android development is recommended, you can always ask for directions if you're
stuck or don't know where to start.

## Disclaimer

The owner of this application is a student of VIT Chennai and does not have any affiliation with VIT
itself.
