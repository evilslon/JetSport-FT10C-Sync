# v1.1.0 release checklist

## Source and documentation
- [x] Release version is `1.1.0`; Android `versionCode` is `172`.
- [x] README and changelog describe the 1.1.0 feature set.
- [x] English and Russian user guides describe the current Settings navigation and time-sync behavior.
- [x] Architecture documentation reflects the current diagnostic journal limit (500 records / 256 KB).
- [x] Windows update instructions preserve the existing Git repository and history.
- [x] License wording remains `Copyright (c) 2026 JetSport FT-10C Sync contributors`.

## User-confirmed device checks
- [x] Settings scrolling and fixed bottom navigation checked on Huawei Nova 10 SE / Android 13.
- [x] Basic layout usability checked on Lenovo A328 with a low-resolution display.
- [x] Time display format selection checked on the connected bracelet.
- [ ] Repeat final smoke test from the exact release checkout after building the release candidate.

## Local validation for this release candidate
- [ ] Confirm Gradle uses JDK 17.
- [ ] Run `:app:clean :app:testDebugUnitTest :app:assembleDebug`.
- [ ] Record the actual unit-test result; do not copy counts from an earlier release.
- [ ] Install the APK built from this exact source and verify launch, BLE connection, dashboard, Settings navigation, alarms, and Find Phone.
- [ ] Review diagnostic export and ensure no private information is included in release artifacts.

## Existing repository update
- [ ] Confirm `main` is clean and up to date with `origin/main`.
- [ ] Apply the reviewed source archive while preserving `.git` and local-only files.
- [ ] Review `git status`, `git diff`, and `git diff --check`.
- [ ] Ensure no `local.properties`, signing keys, private logs, build outputs, APKs, or IDE caches are staged.

## GitHub publication
- [ ] Review and commit the release changes on the existing `main` branch.
- [ ] Create annotated tag `v1.1.0` on the release commit.
- [ ] Push `main` and `v1.1.0`; preserve all existing tags, including `v1.0.0`.
- [ ] Create GitHub Release from `v1.1.0` using `RELEASE_NOTES_1.1.0.md`.
- [ ] Attach an APK only if it was built from the exact release commit and tested; state its signing/provenance accurately.
