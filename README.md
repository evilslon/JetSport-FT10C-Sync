# JetSport FT-10C Sync

**JetSport FT-10C Sync 1.2.0** is an independent Android application for local Bluetooth Low Energy (BLE) communication with the JetSport FT-10C smart bracelet. It was created to keep essential bracelet functions usable without relying on the manufacturer's unavailable online services.

> **Compatibility:** The application is designed and tested primarily with the JetSport FT-10C. Compatibility with other bracelet models is not established. Protocol details are reverse-engineered observations, not an official specification.

## Features

- Discover and connect to FT-10C bracelets over BLE.
- Synchronize bracelet date and time automatically on connection or manually.
- Choose 24-hour or 12-hour (AM/PM) time display and DMY or MDY date display.
- Configure FT-10C screen timeout (5–99 seconds) with a compact non-linear slider, Raise to Wake, bracelet time format, and Metric/Imperial units.
- Display daily steps, distance, calories, and bracelet battery level.
- Receive and store heart-rate and blood-pressure measurements.
- Import and review step, heart-rate, and blood-pressure history where supported by the bracelet protocol.
- View measurement history and charts.
- Configure up to three bracelet alarms.
- Use the phone-finder signal feature.
- Keep the BLE session alive with an Android connected-device foreground service.
- Use the interface in English or Russian, with light and dark themes.
- Inspect and export bounded technical diagnostics, including the detected bracelet firmware version.
- Store measurements and history locally; no manufacturer account or cloud service is required.

## Screenshots

### Light theme

| Today | Health |
|:---:|:---:|
| ![Today screen](docs/images/screenshots/01-today-light.png) | ![Health screen](docs/images/screenshots/02-health-light.png) |

| History | Settings |
|:---:|:---:|
| ![History screen](docs/images/screenshots/03-history-light.png) | ![Settings screen](docs/images/screenshots/04-settings-light.png) |

| Alarms | Dark theme and Russian language |
|:---:|:---:|
| ![Alarms screen](docs/images/screenshots/05-alarms-light.png) | ![Today screen in Russian with dark theme](docs/images/screenshots/06-today-dark-ru.png) |


### Known limitations

- SpO2 is not implemented. Although the bracelet can display SpO2, a reliable FT-10C data path has not been established.
- The standard BLE Battery Service characteristic (`0x180F / 0x2A19`) is not considered authoritative for this bracelet. The application uses the FT-10C-specific A2 request/notification flow.
- BLE behavior may vary with Android version, phone manufacturer, and bracelet firmware.
- The application does not guarantee recovery after Android force-stop or process termination.

## Screens and navigation

The main navigation contains **Today**, **Health**, **History**, and **Settings**. Device connection and device-specific controls are available from Settings. Settings pages support vertical scrolling so the interface remains usable on devices with smaller displays.

## Diagnostic export privacy

The exported technical journal is plain text. Before sharing it, review and redact any device MAC address, BLE details, user-profile values, heart-rate or blood-pressure readings, and raw BLE packets it may contain.

## Build requirements

- Android Studio
- JDK 17
- Android SDK Platform 35
- Internet access for the initial Gradle distribution and dependency downloads

Project toolchain:

| Component | Version |
|---|---:|
| Gradle Wrapper | 8.12.1 |
| Android Gradle Plugin | 8.7.2 |
| Kotlin Android plugin | 2.1.21 |
| Kotlin Compose plugin | 2.1.21 |
| Java/Kotlin JVM target | 17 |
| compileSdk / targetSdk | 35 / 35 |
| minSdk | 23 |

**Use JDK 17** as the Gradle JDK. This is the project's documented and tested build environment; other JDK versions are not part of the verified toolchain.

### Build on Windows

1. Install Android Studio, JDK 17, and Android SDK Platform 35.
2. Open the project root in Android Studio.
3. Set **Gradle JDK** to JDK 17 in *Settings → Build, Execution, Deployment → Build Tools → Gradle*.
4. Open PowerShell in the project root and run:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

### Build on macOS or Linux

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

The Gradle Wrapper is included; a separate Gradle installation is not required. Do not commit `local.properties`, signing keys, or machine-specific IDE files.

## Repository layout

```text
app/                 Android application source and JVM unit tests
docs/                Architecture, protocol, and release documentation
.github/             Issue templates and release template
build.gradle.kts     Root Gradle plugin configuration
settings.gradle.kts  Gradle project configuration
gradle/              Gradle Wrapper configuration
```

## Documentation

- [Architecture overview](docs/ARCHITECTURE.md)
- [FT-10C protocol notes](docs/FT10C_PROTOCOL.md)
- [User guide (English)](docs/USER_GUIDE.md)
- [Руководство пользователя (русский)](docs/USER_GUIDE_RU.md)
- [Release notes 1.2.0](RELEASE_NOTES_1.2.0.md)
- [Release checklist](docs/RELEASE_CHECKLIST.md)
- [GitHub release guide](docs/GITHUB_RELEASE_GUIDE.md)
- [Contributing](CONTRIBUTING.md)
- [Security policy](SECURITY.md)
- [Changelog](CHANGELOG.md)

## Validation and support

JVM unit tests cover selected protocol decoders, parsers, state transitions, merge policies, command queues, calculations, and presentation logic. They do not replace Android builds or real-device testing. See the release checklist for the required verification steps.

For bug reports, include the app version, Android version, phone model, bracelet model/firmware if known, and concise reproduction steps. Remove Bluetooth addresses, personal information, and credentials from logs before sharing them.

## License

This project is distributed under the MIT License. See [LICENSE](LICENSE).

JetSport and FT-10C are referenced solely to identify the compatible device. This is an independent project and is not affiliated with or endorsed by the bracelet manufacturer.
