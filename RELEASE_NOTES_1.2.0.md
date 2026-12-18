# JetSport FT-10C Sync 1.2.0

**Release date:** 2026-12-18

JetSport FT-10C Sync is an independent Android application for local BLE communication with the JetSport FT-10C bracelet. Version 1.2.0 adds automatic firmware-version identification to the existing connection workflow.

## What's new

- Added an automatic `A1` firmware-version request for a confirmed FT-10C GATT session.
- The returned firmware identifier is validated and written to the technical log (for example, `S10ADV000204`).
- The request is sent through the serialized BLE command queue and is performed once per GATT session.
- Added decoder tests covering valid responses and malformed or unsupported payloads.
- Removed the development test-build identifier from the application screen.

## Existing functionality

- Local BLE connection without a manufacturer account or cloud login.
- Automatic and manual time synchronization.
- Daily steps, estimated distance and calories, bracelet battery, and supported heart-rate/blood-pressure readings.
- Local storage and review of supported measurement and step history.
- Bracelet settings, up to three alarms, and the Find Phone feature.
- English/Russian interface, light/dark themes, and exportable diagnostic journal.

## Compatibility and limitations

- Intended for JetSport FT-10C; compatibility with other bracelet models is not established.
- SpO2 synchronization is not implemented.
- The standard BLE Battery Service value is unreliable on the tested FT-10C; the app uses its proprietary A2 flow.
- BLE and foreground-service behavior may vary by Android version and phone manufacturer.

## Validation

- `testDebugUnitTest` completed successfully after synchronizing the local source with the current GitHub `main` branch.
- `assembleDebug` completed successfully after the same synchronization.
- The debug APK was installed on the Huawei Nova 10 SE and launched successfully.
- Firmware identification was confirmed on the physical FT-10C: `S10ADV000204` appeared in the technical log.
- The device log also records successful BLE connection/profile matching, A9 profile synchronization, A0 display preferences, A3 time-sync packet exchange, battery reading, step and vital-history transfers, live step notifications, heart-rate and blood-pressure measurements, one-shot alarm expiry handling, and Find Phone notification handling.
- The most recent recorded lint run reported 0 errors, 8 warnings, and 2 informational findings.

- The release variant was built successfully with `assembleRelease`.
- Release APK metadata confirms `versionName` 1.2.0 and `versionCode` 173.
- The release APK has not yet been installed and tested on a physical device; physical-device testing was performed with the debug build.
