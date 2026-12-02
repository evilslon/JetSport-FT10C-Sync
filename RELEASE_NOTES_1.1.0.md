# JetSport FT-10C Sync 1.1.0

**Release date:** 2026-12-02

JetSport FT-10C Sync is an independent Android application for local BLE communication with the JetSport FT-10C bracelet. Version 1.1.0 focuses on usability, localization, and a more reliable settings experience.

## What's new

- Added 12-hour (AM/PM) time display alongside the 24-hour format.
- Retained independent date-format selection (`DD.MM.YYYY` / `MM.DD.YYYY`).
- Made Settings pages vertically scrollable while keeping the main navigation fixed.
- Improved usability on smaller and low-resolution displays.
- Improved English/Russian localization for BLE statuses, step-history labels, chart hints, and foreground-service notifications.

## Existing functionality

- Local BLE connection without a manufacturer account or cloud login.
- One-time automatic time synchronization during connection when enabled, plus manual synchronization from Settings.
- Daily steps, estimated distance and calories, bracelet battery, and supported heart-rate/blood-pressure readings.
- Local storage and review of supported measurement and step history.
- Up to three bracelet alarms and the Find Phone feature.
- English/Russian interface, light/dark themes, and exportable diagnostic journal.

## Compatibility and limitations

- Intended for JetSport FT-10C; compatibility with other bracelet models is not established.
- SpO2 synchronization is not implemented.
- The standard BLE Battery Service value is unreliable on the tested FT-10C; the app uses its proprietary A2 flow.
- BLE and foreground-service behavior may vary by Android version and phone manufacturer.

## Validation

User-confirmed testing includes Huawei Nova 10 SE on Android 13 and basic interface usability on Lenovo A328. A release build, automated tests, and final installation check must be completed from the exact release commit before publishing an APK. Do not claim those checks unless they have actually been performed.
