# AirPilot Hub fork (mahmoudkhairyy-cell)

Fork of [AirPilot](https://github.com/0PeterAdel/airpilot) (Apache-2.0, by Peter Adel) with a
"Hub" layer on top: notification digest, mail attachments, photo cleanup and app organizing,
all reachable by voice or from the **مركز التحكم** screen in the overflow menu.

## What was added

New package `io.airpilot.android.hub`:

- `HubEngine` — read-mostly engine: notification digest, CSV attachment discovery,
  MediaStore photo scan/plan/delete/write requests, installed-app scan with usage stats.
- `HubText` — pure Kotlin (JVM-testable) digest formatting, duplicate/screenshot planner,
  Arabic app categories.
- `HubStore` — favorites.
- `HubActivity` — the one-tap control screen.
- `HubRequestActivity` — invisible helper that fires Android's own MediaStore delete /
  write request dialogs (the OS only accepts those from an activity).

Wiring:

- `AgentAction`: `digest_notifications`, `mail_csv_report`, `plan_photos`, `delete_photos`,
  `organize_photos`, `plan_apps`, `favorite_app`, `uninstall_app`, `start_my_day`
  (+ Gemini Live tool declarations, parser cases, orchestrator branches).
- `OnDeviceSafetyGate`: the three destructive actions always require confirmation, even when
  confirmations are switched off in settings.
- `InstantCommands`: Arabic phrases (لخص الإشعارات، هات ملف السي إس في، رتّب الصور،
  امسح الصور المكررة، التطبيقات، ابدأ يومي).
- Manifest: media / all-files / usage-stats / query-all-packages permissions and the two
  new activities.

## Deliberate limits

- No mailbox login. Android does not let a third-party app read another app's mailbox, and the
  corporate account rejects outside apps. Mail reading = notification digest + CSV attachments
  already downloaded to shared storage.
- No home-screen icon rearrangement — Android forbids it for every app. App organizing is
  in-app: categories, favorites, unused list, search.
- Every delete path ends in the Android system dialog, on top of the in-app confirmation.

## Build

`./gradlew :app:testDebugUnitTest :app:assembleDebug` (JDK 21, compileSdk 37).
GitHub Actions: the existing `ci.yml` / `release.yml` workflows are unchanged.
