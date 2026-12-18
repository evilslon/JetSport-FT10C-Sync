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

- All unit tests completed successfully.
- Debug APK built successfully and tested on a physical Huawei Nova 10 SE running Android 13.
- Release APK built successfully with `versionName` 1.2.0 and `versionCode` 173.
- Release APK signed using the permanent release keystore (`jetsport-release.jks`).
- APK signature verified successfully; the signing certificate SHA-256 fingerprint matches the certificate stored in the release keystore.
- Signed Release APK installed and successfully tested on the physical device.
- Application launch, bracelet connection, synchronization, measurements, history, device settings, alarms, and other tested functionality worked as expected.
