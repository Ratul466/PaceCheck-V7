# PaceCheck

A routine-based time tracker for Android. You set a weekday routine and a weekend routine, and PaceCheck measures how closely each day matches them. It suits students and anyone who wants to plan study, rest and idle time, then check what actually happened.

## Features

### Routines and factors
- Split your day into **factors**. The defaults are **Study**, **Rest** and **Idle**.
- Add, rename or remove factors (up to 12).
- Each factor is a **goal** (reach the target) or a **budget** (stay under it).
- Separate weekday and weekend targets, with selectable weekend days.
- Optional day and night rhythm using wake-up time and bedtime.
- Quick-apply presets: **Student**, **Balanced** and **Light**.

### Time tracking
- One-tap switching from the Today tab, Track tab or notification.
- Elapsed time is calculated from saved timestamps, so it survives app closure and restarts.
- Sessions stop at bedtime (with rhythm on) or after 18 hours.
- Add forgotten time for today or yesterday.
- Hold a goal factor for 0.8 s to credit the rest of its target. This can be undone.

### Tasks and schedule
- Tasks belong to a factor and can have a target time.
- Hold a task to complete it. Any untracked part of its target is credited, and you can undo this.
- Repeating time blocks (up to 60 blocks, 5 minutes to 12 hours each), which can be moved for a single day.
- Missed-block reminders offer **Tomorrow**, **Later today** or **Skip today**.

### App usage and distraction guard
- View today's app usage and tag apps as **Study**, **Normal** or **Distracting**.
- Common study and distracting apps are tagged by default.
- A block screen can cover distracting apps while a guarded factor is running.
- Without the overlay permission, the guard uses pop-up alerts instead.

### Alerts
- Long-idle alert on budget factors (default: 30 minutes).
- Prompt to switch timers when you are using a study app.
- Evening check-in if the main goal is behind (needs the day and night rhythm).
- Configurable sound, pop-ups, repeat interval, strict mode and daily goal.
- Snooze for 10 minutes from supported alerts.

### Stats
- Daily alignment score and streak.
- Day-by-day history with a graph and date slider.
- 7-day and 30-day summaries with trends, factor totals and weekday/weekend comparison.
- Distracting-app time and openings.
- Shareable text summary.

### Setup and appearance
- Three-step first-run setup and a short tutorial.
- System, light and dark modes, with an optional pure black dark mode.
- Six palettes: Ocean, Catppuccin, Green Apple, Lavender, Rose and Amber.

## How alignment is scored

- Goal factors score by the fraction of the target reached. The first goal factor counts double.
- Going over budgets can subtract up to 25 points.
- A day counts toward your streak when it meets your daily goal (default: 80%).

## Tech stack

| Area | Used |
|---|---|
| Language | Kotlin 2.0.21 |
| UI | Jetpack Compose (BOM 2024.10.01), Material 3 |
| Activity | `androidx.activity:activity-compose` 1.9.3 |
| Build | Gradle (Kotlin DSL), Android Gradle Plugin 8.7.3 |
| Storage | `SharedPreferences` with JSON (`org.json`) |
| Android SDK | Min 29 (Android 10), target and compile 35 |

## Architecture

- **`Store`** is the central data layer. It keeps an in-memory snapshot of frequently read data.
- **UI state builders** (`Insights.kt`, `StatsData.kt`) prepare data for the Compose screens.
- **`WatchService`** is a foreground service that checks usage, limits, reminders and the guard every 5 seconds.
- **`DistractionGuard`** draws the block screen.
- **`Alerts`** manages notifications and their actions.

```text
.
├── .github/workflows/build.yml    # APK build workflow
├── app/
│   ├── build.gradle.kts
│   ├── pacecheck-debug.keystore   # Debug signing key
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/me/focus/     # All Kotlin sources
│       └── res/                   # Icons and themes
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

Main source files in `com/me/focus/`:

| Files | Purpose |
|---|---|
| `MainActivity`, `FocusApp` | App entry, navigation, crash capture |
| `Store`, `Factors`, `Schedule`, `Distraction` | Data models and storage |
| `Today`, `TodayParts`, `Timer`, `Tasks` | Today, Track and task UI |
| `Plan`, `PlanFactors`, `PlanSchedule` | Plan tab |
| `Screen`, `Usage`, `UsageData` | Usage tab, app usage, permission state |
| `Stats`, `StatsData`, `StatsExplorer` | Statistics |
| `WatchService`, `Guard`, `Alerts` | Background checks, blocking, notifications |
| `SettingsScreen`, `Onboarding`, `Tutorial` | Settings and first run |
| `Theme`, `Components`, `Inputs`, `Hold` | Themes and shared UI |

## Building

### With GitHub Actions

The **Build APK** workflow runs on pushes to `main` or `master`, and can be run manually.

1. Open the **Actions** tab and select **Build APK**.
2. Run the workflow, or open the latest successful run.
3. Under **Artifacts**, download **PaceCheck-apk**.
4. Extract the ZIP and install `PaceCheck.apk` on your phone.

Artifacts are kept for 30 days.

### Locally

You need:
- JDK 17
- Android SDK with API 35
- Gradle 8.9 (the repository has no Gradle wrapper)

```bash
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

To install on a connected device with USB debugging enabled:

```bash
gradle installDebug
```

### Signing

Debug builds use `app/pacecheck-debug.keystore` if it exists, so new builds can install over older ones. Its password is visible in `app/build.gradle.kts`. It is not suitable as a private release key.

## Data and backups

- Data is stored on the device in `SharedPreferences`.
- The app does not request the `INTERNET` permission.
- The manifest does not disable Android Auto Backup, so Android may back up app data depending on device settings.
- Per-app study history is kept for 120 days.

**Export:** Settings → Export backup shares JSON text through the Android share sheet.

**Restore:** Copy the backup text, then choose Settings → Restore backup.

| Included in backup | Not included |
|---|---|
| Routines, factors, weekend days, rhythm | Theme and palette |
| Tracked time, daily targets, typed entries | Alert, guard and daily goal settings |
| Tasks and schedule | Tutorial status |
| Study and distraction history | A currently running session |
| Study and distracting app tags | Crash report |

Restoring replaces existing data. Stop any running timer before exporting.

## Permissions

| Permission | Purpose |
|---|---|
| `PACKAGE_USAGE_STATS` | App usage and foreground app detection |
| `SYSTEM_ALERT_WINDOW` | Distraction block screen |
| `POST_NOTIFICATIONS` | Alerts and quick-switch notification |
| `USE_FULL_SCREEN_INTENT` | Pop-up alerts |
| `VIBRATE` | Alert vibration |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Background watcher |
| `RECEIVE_BOOT_COMPLETED` | Restart the watcher after reboot |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Ask to run without battery restrictions |

Usage access and display over other apps are granted in Android settings. The manifest also declares package queries for launcher and home apps.

Some phones may still restrict background activity, which can delay or stop alerts and blocking.

## Project status

- Current version: **4.0** (version code 4).
- The build configuration and workflow produce a debug APK. No release signing is configured.
- The repository includes no automated tests, license file or documented roadmap.
