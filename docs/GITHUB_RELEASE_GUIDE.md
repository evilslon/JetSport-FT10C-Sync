# GitHub update and release guide

This project already has a GitHub repository. Update the existing local clone; do not initialize a new repository or replace its `.git` directory.

## Repository

- URL: https://github.com/evilslon/JetSport-FT10C-Sync
- Local Windows working copy: `D:\FT-10C_SYNC`
- Release: `1.1.0`
- Suggested annotated tag: `v1.1.0`

## Before updating

1. Open PowerShell in `D:\FT-10C_SYNC`.
2. Confirm that this is the existing clone and inspect its state:

```powershell
git rev-parse --show-toplevel
git remote -v
git branch --show-current
git status --short
git log -5 --oneline --decorate
```

3. If there are uncommitted changes, stop and review them. Commit or safely stash intentional work before proceeding. Do not overwrite or discard unknown local changes.
4. Create a backup of the working directory or at minimum the `.git` directory before the update.
5. Fetch the remote and inspect divergence:

```powershell
git fetch origin
git status -sb
git log --oneline --left-right HEAD...origin/main
```

If the default branch is not `main`, use the branch shown by `git remote show origin`.

## Apply the cleaned source

- Extract the release source archive into a temporary directory, not directly over the working copy.
- Compare the temporary source tree with `D:\FT-10C_SYNC`.
- Copy the reviewed project files into the existing working tree while preserving `.git/` and any intentional local-only files.
- Do not copy `.gradle/`, `.idea/` user state, `local.properties`, build outputs, APK/AAB files, signing material, logs, or temporary archives.
- Review deletions carefully. Historical one-off development notes were consolidated into `CHANGELOG.md`; core architecture and protocol documentation remain under `docs/`.

## Validate before committing

From `D:\FT-10C_SYNC`:

```powershell
.\gradlew.bat :app:clean :app:testDebugUnitTest :app:assembleDebug
```

Install the resulting APK and complete the hardware/UI checks in `RELEASE_CHECKLIST.md`. Record only checks actually performed.

Then inspect the proposed commit:

```powershell
git status --short
git diff --stat
git diff --check
git diff --name-status
```

Review the complete diff, especially deleted files, version metadata, `.gitignore`, and any changed protocol or BLE files. Stage only intended files:

```powershell
git add -A
git diff --cached --stat
git diff --cached --check
git diff --cached --name-status
```

Commit after the staged diff is understood:

```powershell
git commit -m "Release JetSport FT-10C Sync 1.1.0"
```

## Push and tag

Only after the commit is verified and the remote branch is up to date:

```powershell
git push origin main
git tag -a v1.1.0 -m "JetSport FT-10C Sync 1.1.0"
git push origin v1.1.0
```

If `git push` reports a non-fast-forward rejection, do not force-push. Fetch and reconcile the remote history first.

## GitHub Release

Create a GitHub Release from tag `v1.1.0`. Attach an APK only if it was freshly built from this exact commit and installed/tested. The source archive can be attached separately. Describe the validation honestly and list known limitations, including that SpO2 is not implemented.
