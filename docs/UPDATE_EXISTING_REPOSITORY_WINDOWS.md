# Updating the existing Windows checkout

This project already has a Git history. Update that checkout in place. **Do not delete `.git`, reinitialize Git, force-push, or replace the repository with a fresh import.**

## 1. Confirm the existing checkout

Open PowerShell:

```powershell
Set-Location D:\FT-10C_SYNC
git status -sb
git remote -v
git branch --show-current
git log -3 --oneline --decorate
```

Confirm that the branch is `main`, the remote is `https://github.com/evilslon/JetSport-FT10C-Sync.git`, and the working tree is clean. If it is not clean, stop and review the local changes before proceeding.

Fetch and fast-forward the existing branch:

```powershell
git fetch origin --tags
git pull --ff-only origin main
git status -sb
```

Do not use `reset --hard`, `push --force`, or delete existing tags.

## 2. Apply the release source safely

1. Extract the supplied source ZIP into a temporary directory, not directly into the repository.
2. Confirm that the archive does not contain a `.git` directory.
3. Compare its contents with `D:\FT-10C_SYNC`.
4. Copy the reviewed release files into the existing working tree, preserving `.git` and intentional local-only files.
5. Review removals individually. Do not copy `.gradle/`, `.idea/` user state, `local.properties`, build outputs, APK/AAB files, signing material, exported logs, or temporary archives.

## 3. Review and validate

From the repository root:

```powershell
git status --short
git diff --stat
git diff --check
git diff --name-status
```

Review the complete diff, especially version metadata, documentation, `.gitignore`, and any changed BLE/protocol files.

Set Android Studio's Gradle JDK to JDK 17, then run:

```powershell
.\gradlew.bat :app:clean :app:testDebugUnitTest :app:assembleDebug
```

Install the resulting debug APK and perform the hardware/UI checks listed in `docs/RELEASE_CHECKLIST.md`. Record only checks actually completed.

Stage and inspect the intended changes:

```powershell
git add -A
git diff --cached --stat
git diff --cached --check
git diff --cached --name-status
```

Do not stage `local.properties`, signing keys, private logs, APKs, build outputs, or IDE caches.

## 4. Commit, tag and push

Only after the build, tests, device checks, and staged diff review are complete:

```powershell
git commit -m "Release JetSport FT-10C Sync 1.1.0"
git tag -a v1.1.0 -m "JetSport FT-10C Sync 1.1.0"
git push origin main
git push origin v1.1.0
```

If the push is rejected as non-fast-forward, fetch and reconcile the remote history. Never force-push as a shortcut.

## 5. GitHub Release

Create a GitHub Release from tag `v1.1.0` using `RELEASE_NOTES_1.1.0.md`. Attach an APK only if it was freshly built from this exact commit and installed/tested. Describe validation honestly and retain the known limitations, including that SpO2 is not implemented.
