# FreeFlow public release v1.0.0: design

Approved 2026-12-10.

## Intent
Make FreeFlow something other people can find, understand and install. The repo `SabarishPv/freeflow-voice` will be made public by the owner. The README becomes the landing page, with download links for macOS and Android and a version on every release.

## Goals
- A versioned GitHub Release (`v1.0.0`) with `FreeFlow-macOS.zip` and `FreeFlow-Android.apk` attached.
- Releases are built by CI from a tag push, never uploaded by hand.
- README download links that never go stale: `https://github.com/SabarishPv/freeflow-voice/releases/latest/download/<file>`.
- A user-facing README covering: what it is, the privacy promise, downloads, install steps per platform, getting a Groq key, usage, FAQ, then a "For developers" build section.

## Non-goals
- Windows. That is a separate follow-up project. The README only says "Windows: coming soon".
- Apple notarization or a paid Developer ID. The README explains how to open an unidentified-developer app instead.
- Play Store or F-Droid publishing.

## Anti-goals
- Downloads that 404, or links that need editing for each version.
- A public APK signed with the debug key. Switching keys later would break updates for everyone who installed it.

## Approaches
1. **GitHub Releases built by CI on tag push (chosen).** Repeatable, and builds always match the tagged code. It's free and needs no hosting.
2. Uploading local builds with `gh release`: quick, but builds drift from the code, and Android can't be built locally (no SDK).
3. A separate download site: adds hosting for no gain.

## Decisions
- **Version:** both apps are already at 1.0.0 (Android `versionName '1.0.0'`/`versionCode 1`, Mac `CFBundleShortVersionString 1.0.0`). The tag is `v1.0.0`. Later releases bump both together.
- **Workflow `.github/workflows/release.yml`**, triggered on `v*` tags (plus `workflow_dispatch`):
  - macOS job on `macos-latest`: runs `macos/scripts/build_app.sh`, then `ditto -c -k --keepParent` to `FreeFlow-macOS.zip`.
  - Android job on `ubuntu-latest`: `assembleRelease` signed with the release key from secrets, renamed to `FreeFlow-Android.apk`.
  - Release job: `softprops/action-gh-release` (or `gh release create`) with generated notes and both files.
- **Android release signing (Claude's call):** generate a release keystore locally, then store it base64-encoded plus its passwords as repo secrets (`ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). Gradle reads them from env vars and falls back to the debug key when they're absent, so local and dev builds still work. The owner keeps a backup of the keystore outside the repo. It is never committed.
- **Mac universal binary (Claude's call):** build for arm64 and x86_64 so Intel Macs work too, if the CI toolchain supports it. Otherwise ship arm64 and say "Apple silicon" in the README.
- **README:** replace `README.md`. User content first, then developer build steps at the bottom. The comparison with Wispr Flow is kept short and factual, with no branding.

## Left to the builder
README wording and layout, release-notes text, and the exact CI action versions.
