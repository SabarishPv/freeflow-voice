# Public Release v1.0.0 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Publish FreeFlow v1.0.0 as a GitHub Release, built by CI, with a user-facing README that links to the downloads.

**Architecture:** Pushing a `v*` tag runs `.github/workflows/release.yml`. A macOS job builds a universal `FreeFlow-macOS.zip` and a Linux job builds a release-signed `FreeFlow-Android.apk`. A final job attaches both to a GitHub Release. The README links to `releases/latest/download/<file>`.

**Tech Stack:** GitHub Actions, SwiftPM (Xcode toolchain), Gradle/AGP, bash, `gh` CLI.

**Spec:** `docs/superpowers/specs/2026-12-10-public-release-design.md`

## Global Constraints
- Asset names, exactly: `FreeFlow-macOS.zip`, `FreeFlow-Android.apk`.
- Tag `v1.0.0`; apps already at 1.0.0 (Android `versionName '1.0.0'`, `versionCode 1`; Mac `CFBundleShortVersionString 1.0.0`).
- Download URL form: `https://github.com/SabarishPv/freeflow-voice/releases/latest/download/<asset>`.
- Keystore is never committed. Secrets: `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
- Android stays dependency-free. Mac minimum stays macOS 13.
- No Wispr Flow branding in the README.

## Review Focus
- Fork/PR or local builds without signing secrets: the release build must still succeed with the debug key (Task 1 checks a local fallback build in CI's existing `android.yml`).
- An Intel Mac downloading the zip: the binary must contain x86_64 (Task 2 asserts `lipo -archs`).
- Gatekeeper on the downloaded zip: `ditto` must keep the signature, so `codesign --verify` passes after unzipping (Task 2).
- The release APK must not be debug-signed (Task 3 asserts the cert subject ≠ `CN=Android Debug`).
- Links in the README must resolve once the repo is public (Task 5 checks `curl -sIL` returns 200).

---

### Task 1: Android release signing

**Files:**
- Modify: `android/app/build.gradle` (add `signingConfigs.release`; `buildTypes.release.signingConfig`)
- Modify: `.gitignore` (add `*.jks`, `*.keystore`)

**Interfaces:**
- Produces: the Gradle release build reads env `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. When `ANDROID_KEYSTORE_PATH` is unset or missing, release uses `signingConfigs.debug`.

- [ ] **Step 1:** Generate the keystore outside the repo: `keytool -genkeypair -v -keystore ~/freeflow-release.jks -alias freeflow -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=FreeFlow"` with a random password (`openssl rand -base64 24`). Save the password to `~/freeflow-release-password.txt` (chmod 600).
- [ ] **Step 2:** Set the repo secrets with `gh secret set` (keystore as `base64 -i ~/freeflow-release.jks`). Verify: `gh secret list` shows all four.
- [ ] **Step 3:** Edit `build.gradle`: add a `release` signingConfig built from the env vars, and choose it when the file exists, otherwise use debug.
- [ ] **Step 4:** Commit: `Android: release signing from CI secrets, debug fallback`. Verify that the existing `android.yml` run (no secrets passed) still goes green: `gh run watch`.

### Task 2: Universal Mac build and zip

**Files:**
- Modify: `macos/scripts/build_app.sh` (build `--arch arm64 --arch x86_64`, find the binary under `.build/apple/Products/Release/FreeFlow`, fall back to arm64-only if the universal build fails)
- Create: `macos/scripts/package_zip.sh` (`ditto -c -k --keepParent build/FreeFlow.app build/FreeFlow-macOS.zip`)

**Interfaces:**
- Produces: `macos/build/FreeFlow-macOS.zip` containing `FreeFlow.app`.

- [ ] **Step 1:** Run `macos/scripts/build_app.sh && macos/scripts/package_zip.sh` locally.
- [ ] **Step 2:** Verify: `lipo -archs macos/build/FreeFlow.app/Contents/MacOS/FreeFlow` prints `x86_64 arm64`. Unzip into a temp dir; `codesign --verify --deep` passes there; `plutil -extract CFBundleShortVersionString raw` prints `1.0.0`.
- [ ] **Step 3:** Commit: `macOS: universal build and release zip`.

### Task 3: Release workflow

**Files:**
- Create: `.github/workflows/release.yml`

**Interfaces:**
- Consumes: Task 1 env vars, Task 2 scripts.
- Produces: a GitHub Release named `FreeFlow vX.Y.Z` with assets `FreeFlow-macOS.zip` and `FreeFlow-Android.apk`.

- [ ] **Step 1:** Write the workflow. It triggers on `push: tags: ['v*']` and `workflow_dispatch`. Jobs:
  - `macos` (`macos-latest`): runs both scripts, uploads the zip artifact.
  - `android` (`ubuntu-latest`, Java 21): decodes the secret to `$RUNNER_TEMP/release.jks`, `assembleRelease`, renames to `FreeFlow-Android.apk`. Fails if `apksigner verify --print-certs` contains `CN=Android Debug`.
  - `release` (needs both, `permissions: contents: write`): `gh release create "$GITHUB_REF_NAME" FreeFlow-macOS.zip FreeFlow-Android.apk --title "FreeFlow $GITHUB_REF_NAME" --generate-notes`. Under `workflow_dispatch` it uploads artifacts only.
- [ ] **Step 2:** Commit, push, then `gh workflow run release.yml` and `gh run watch`. Expected: both build jobs green, and the two artifacts downloadable.

### Task 4: User-facing README

**Files:**
- Modify: `README.md` (full rewrite)

- [ ] **Step 1:** Sections in order: title + one-line pitch; download buttons (Mac, Android, "Windows: coming soon"); why FreeFlow (privacy: audio never stored, text-only history; free; tiny); Mac install (unzip → Applications → right-click Open / System Settings "Open Anyway"; mic + Accessibility; optional `brew install whisper-cpp` + model script for the offline engine; Fn key setting); Android install (allow unknown apps, enable keyboard, switch to it); getting a free Groq key (console.groq.com → API Keys); usage (hold/double-tap Fn, command mode, Esc; Android 🎙/✨/🌐); FAQ (is my audio sent anywhere, which engine to pick, Intel Macs, updates); For developers (existing build steps + how to release: bump versions, `git tag vX.Y.Z && git push --tags`).
- [ ] **Step 2:** Check that every command, path and key name in the README exists in the repo (`grep` each script path; `ls` each file).
- [ ] **Step 3:** Commit: `README: user-facing guide with download links`.

### Task 5: Ship v1.0.0 (after the owner makes the repo public)

- [ ] **Step 1:** Confirm the repo is public: `gh repo view --json visibility` prints `PUBLIC`.
- [ ] **Step 2:** `git tag v1.0.0 && git push origin main v1.0.0`; `gh run watch`.
- [ ] **Step 3:** Verify: `gh release view v1.0.0` lists both assets. Each README URL returns 200 with `curl -sIL -o /dev/null -w '%{http_code}'`. The downloaded APK's cert is the release cert.
- [ ] **Step 4:** Replace `apk/app-release.apk` locally with the released APK.
