[PaceCheck-V7 README.md](https://github.com/user-attachments/files/36282661/PaceCheck-V7.README.md)
<div align="center">

# PaceCheck V7

**Offline-first Android focus timer, routine planner, and distraction blocker built with Kotlin & Jetpack Compose.**

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![UI](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Storage](https://img.shields.io/badge/Storage-100%25%20Local%20%7C%20JSON-informational)](#data--privacy)

[Download Latest APK](https://github.com/Ratul466/PaceCheck-V7/releases/latest) · [Features](#features) · [Architecture](#architecture) · [Build from Source](#build-from-source)

</div>

---

## Overview

**PaceCheck** (`com.me.focus`) is a native, local-first Android productivity companion designed to keep your daily schedule, focus sessions, and app habits aligned without accounts, subscriptions, or cloud sync.

Instead of treating every hour the same, PaceCheck organizes your day around **Goal factors** (time you want to reach, like *Study* or *Rest*) and **Budget factors** (time you want to stay under, like *Idle*), pairing live session tracking with foreground distraction protection and scheduled routine blocks.

---

## Features

### Custom Factors & Flexible Routines
* **Editable Goal & Budget Factors:** Track built-in factors (*Study*, *Rest*, *Idle*) or create custom factors with personalized targets, weights, and deterministic color accents.
* **Custom Weekend Masks:** Pick any combination of days (`Mon`–`Sun`) as your weekend schedule—no hardcoded Fri–Sat or Sat–Sun assumptions.
* **Keyboard & Stepper Time Entry:** Adjust durations (`2h 30m`, `45m`, `120`) and clock times (`07:00`) via quick `-` / `+` steppers or direct numeric keyboard input.
* **Routine Presets & Day/Night Rhythm:** Apply starter templates or configure weekday/weekend targets alongside wake and bedtime boundaries.

### Focus Tracking & Quick Logging
* **Today Dashboard:** Live factor progress bars, stacked `FactorStrip` breakdowns, task-linked sessions, and one-tap Start/Stop controls.
* **Long-Press Completion & Undo:** Long-press any factor card on *Today* to bank/mark it complete immediately, or long-press again (or tap **Undo**) to roll it back cleanly.
* **Manual Quick-Log:** Add missed or offline time blocks directly to any factor or task in seconds.

### Scheduled Routine Blocks & Smart Reminders
* **Exact Time-Block Planning:** Assign specific factors and tasks to exact time windows (`HH:MM`–`HH:MM`) across selected days of the week.
* **Actionable Notifications:**
  * **Block Start:** Jump straight into tracking, snooze for 15 minutes, or skip for the day.
  * **Missed Block Recovery:** Log the session manually, reschedule it to later today, move it to another day, or skip it.

### Distraction Guard & Full-Screen App Blocking
* **Foreground App Monitoring:** Detects when distracting apps are opened during active Goal sessions.
* **System Overlay Blocker:** Displays a full-screen guard (`TYPE_APPLICATION_OVERLAY`) letting you return immediately to your active factor or grant a 1-minute temporary snooze.
* **Fallback Notification Alerts:** Sends actionable distraction reminders with quiet-hours and cooldown support when overlay mode is disabled.

### Usage & Day-by-Day Alignment Stats
* **Daily Alignment Score:** Measures how closely your actual tracked time matches your planned Goal targets and Budget limits.
* **Interactive Day-by-Day Slider:** Scrub across 7-day or 30-day windows (or tap any bar directly) to inspect individual days, factor splits, and distraction totals.
* **Distraction Breakdown:** Tracks top distracting apps and calculates the percentage of study/focus time impacted by distractions.

### Personalization & Guided Setup
* **Multi-Palette Theme Engine:** Switch across curated light and pure-black-friendly dark color palettes (`Forest`, `Clay`, `Sand`, `Plum`, `Slate`, `Cobalt`, `Moss`, `Ember`, and more).
* **Step-by-Step Onboarding & Interactive Tutorial:** Guided initial setup for routines and Android permissions, followed by an interactive 4-step walkthrough that can be replayed anytime from Settings.

---

## Screenshots

> *Add screenshots of `Today`, `Plan`, `Track`, `Usage`, and `Stats` here once captured from your device.*

| Today | Plan & Blocks | Stats & Slider |
| :---: | :---: | :---: |
| *(Add screenshot)* | *(Add screenshot)* | *(Add screenshot)* |

---

## Architecture

PaceCheck is built purely with native Android APIs and Jetpack Compose—avoiding heavy third-party database or networking dependencies:

* **UI Layer:** Jetpack Compose + Material 3 with custom reusable primitives (`PaceCard`, `FactorStrip`, `BarChart`, `WeekendDayPicker`, `EditableDurationRow`, `EditableTimeRow`, `ScreenHeader`).
* **State & Persistence (`Store.kt`):** Thread-safe single-source-of-truth store backed by synchronized `SharedPreferences` JSON serialization, supporting backward-compatible `v1` and `v2` routine schemas and full `exportJson` / `importJson` backups.
* **Background Monitoring (`WatchService.kt`):** Foreground service leveraging `UsageStatsManager`, `WindowManager`, and `NotificationManager` for session tracking, routine block scheduling, and distraction enforcement.

```text
app/src/main/java/com/me/focus/
├── MainActivity.kt       # App entry point, 5-tab navigation & tutorial host
├── Store.kt              # Synchronized local storage, models, alignment math & JSON backup
├── WatchService.kt       # Foreground usage polling, block attendance & distraction checks
├── BlockOverlay.kt       # System alert window overlay for blocking distracting apps
├── Alerts.kt             # Notification channels, quiet hours & actionable reminders
├── Today.kt              # Daily dashboard, factor progress & long-press completion
├── Plan.kt               # Routine editor, custom factor manager & scheduled blocks
├── Timer.kt              # Active focus timer & factor/task session picker
├── Tasks.kt              # Task management & factor linking
├── Usage.kt              # App usage breakdown & study/distraction categorization
├── Stats.kt              # Alignment bar charts, per-day slider & distraction analytics
├── Onboarding.kt         # Multi-step initial setup & permission flow
├── Tutorial.kt           # Interactive first-run spotlight walkthrough
├── SettingsScreen.kt     # Theme palettes, alert toggles, permissions & backup import/export
├── Components.kt         # Shared Compose cards, charts, pickers & dialogs
└── Theme.kt              # Dynamic color palettes & typography
```

---

## Data & Privacy

* **100% On-Device:** All timers, routines, app-usage logs, and settings stay strictly on your phone.
* **Portable Backups:** Export your complete history and configuration to a `.json` file anytime from **Settings**, and restore seamlessly on any device (including backward compatibility with older backup formats).

### Permissions Used
| Permission | Purpose |
| :--- | :--- |
| `PACKAGE_USAGE_STATS` | Detects foreground app activity to measure study/distraction usage during active sessions. |
| `SYSTEM_ALERT_WINDOW` | Displays the optional full-screen distraction blocker overlay over distracting apps. |
| `POST_NOTIFICATIONS` | Delivers ongoing timer controls, routine block reminders, and distraction alerts. |
| `FOREGROUND_SERVICE` | Keeps active timers and block schedules reliable in the background. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Prevents OEM battery savers from killing active focus tracking mid-session. |

---

## Build from Source

### Prerequisites
* **Android Studio** (Ladybug or newer) or **JDK 17+**
* **Android SDK** (compileSdk 34+)

### Steps
```bash
# 1. Clone the repository
git clone https://github.com/Ratul466/PaceCheck-V7.git
cd PaceCheck-V7

# 2. Build the debug APK
./gradlew :app:assembleDebug

# Output APK location:
# app/build/outputs/apk/debug/app-debug.apk
```

---

## License

Distributed under the **MIT License**. See [`LICENSE`](LICENSE) for details.
