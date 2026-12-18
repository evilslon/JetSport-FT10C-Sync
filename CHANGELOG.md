# Changelog

## 1.2.0 — 2026-12-18

### Firmware identification and diagnostics
- Added automatic FT-10C firmware-version identification using command `A1` once per confirmed GATT session.
- Serialized the request through the existing BLE command queue.
- Validated the response marker and printable ASCII payload (1–32 bytes) before logging the firmware identifier.
- Ignored stale-session responses; malformed responses are reported without being treated as a version.
- Added unit tests for valid and malformed firmware-version payloads.
- Removed the development test-build identifier from the application screen.

### Release metadata
- Android `versionName`: `1.2.0`; `versionCode`: `173`.
- Source is based on checkpoint `0.7.4.14`, with the A1 firmware-version logging addition.

## 0.7.4.14 — Documentation and alarm lifecycle corrections

- Updated the English and Russian user guides with bracelet settings, one-time alarm scheduling/expiry behavior, and diagnostic-export privacy details.
- Clarified the protocol documentation: A9 bytes 9–10 are physically confirmed as the configurable daily step goal through progress-ring behavior.
- Documented the one-time alarm lifecycle and preserved the more extensive protocol research already present in the repository.
- User verification: Android build and automated tests completed successfully for source checkpoint 0.7.4.14.

Notable user-facing changes. Earlier development checkpoints and one-off implementation notes have been consolidated into this file; obsolete working notes are not part of the release source tree.

## 1.1.0 — 2026-12-02

### User interface and settings
- Added selectable 24-hour and 12-hour (AM/PM) time display formats.
- Kept the existing DMY/MDY date-format selection.
- Made Settings pages vertically scrollable, including the category list, device page, alarms, and diagnostics, while keeping the main navigation fixed.
- Improved layout usability on small and low-resolution displays.

### Localization
- Improved English/Russian localization for BLE connection and time-synchronization statuses.
- Localized foreground-service notification text and phone-finder stop action.
- Corrected mixed-language step-history labels and chart hints.

### Existing functionality retained
- FT-10C BLE connection, local time synchronization, step and vital-history handling, battery reading, alarms, phone finder, local persistence, and diagnostics.

### Validation notes
- User-confirmed device testing includes Huawei Nova 10 SE (Android 13) and a Lenovo A328 with a low-resolution display.
- A clean Android Gradle build and complete automated test run must be performed from the release checkout before publishing a binary. Do not infer build success from source-archive validation.

## 0.7.3.9 — Settings scroll
- Added vertical scrolling to Settings screens to prevent content from being obscured on smaller displays.

## 0.7.3.8 — Time format
- Added selectable 12-hour (AM/PM) and 24-hour time presentation.

## 0.7.3.7 — Localization
- Improved English/Russian localization for BLE status messages, step-history labels, chart hints, and foreground-service notifications.

## 0.7.3.5 — Settings refinement
- Refined alarm weekday layout and Settings navigation behavior.

Notable user-facing changes. Earlier development checkpoints and one-off implementation notes have been consolidated into this file; obsolete working notes are not part of the release source tree.
