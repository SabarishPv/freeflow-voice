# FreeFlow

**Free, private voice typing for Mac and Android.** Hold a key, speak, and polished text appears in whatever app you're using.

[![Download for Mac](https://img.shields.io/badge/Download-macOS-black?style=for-the-badge&logo=apple)](https://github.com/SabarishPv/freeflow-voice/releases/latest/download/FreeFlow-macOS.zip)
[![Download for Android](https://img.shields.io/badge/Download-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/SabarishPv/freeflow-voice/releases/latest/download/FreeFlow-Android.apk)
![Windows: coming soon](https://img.shields.io/badge/Windows-coming%20soon-lightgrey?style=for-the-badge&logo=windows)

Latest version and release notes: **[Releases](https://github.com/SabarishPv/freeflow-voice/releases/latest)**

---

## Why FreeFlow

- **Your voice is never stored.** Audio stays in memory only and is wiped as soon as it becomes text. History keeps the text and nothing else.
- **Free.** On Mac, use the offline engine, which needs no account. Or use [Groq](https://console.groq.com) on its free tier with your own key.
- **Tiny.** The Mac app is under 1 MB and the Android app is about 50 KB. Neither has trackers or ads.
- **Smart cleanup.** Filler words ("um", "uh") are removed, punctuation is fixed, and with a Groq key an AI tidies up the wording.
- **Works everywhere.** Mail, Slack, Docs, WhatsApp, a terminal: any text field.

| | Mac | Android |
|---|---|---|
| Speech-to-text | Offline on your Mac (whisper.cpp) **or** Groq cloud | Groq cloud |
| Works offline | Yes, with the offline engine | No |
| How you trigger it | Hold the **Fn** key | Tap the 🎙 button on the FreeFlow keyboard |
| Edit selected text by voice | Yes (Fn + Control) | Yes (✨ button) |
| Size | ~750 KB | ~50 KB |

---

## Install on Mac

Requires macOS 13 (Ventura) or newer, on Apple silicon or Intel.

1. **[Download FreeFlow-macOS.zip](https://github.com/SabarishPv/freeflow-voice/releases/latest/download/FreeFlow-macOS.zip)**, unzip it, and drag **FreeFlow.app** into **Applications**.
2. **Open it the first time.** FreeFlow is free and isn't registered with Apple, so macOS will block it the first time with a warning about an unknown developer. To allow it:
   1. Double-click FreeFlow.app and click **Done** on the warning.
   2. Go to System Settings → **Privacy & Security**, scroll down, and click **Open Anyway** next to FreeFlow. Confirm with your password.
   3. On macOS 14 or older you can instead right-click FreeFlow.app → **Open** → **Open**.
3. **Allow the microphone** when asked.
4. **Allow Accessibility:** System Settings → Privacy & Security → Accessibility → turn on **FreeFlow**. It needs this for the Fn hotkey and to type text into other apps.
5. **Make Fn free for FreeFlow:** System Settings → Keyboard → "Press 🌐 key to" → **Do Nothing**. (Prefer another key? Settings → General → **Hold to talk** also offers Right ⌥ Option or Right ⌘ Command.)
6. FreeFlow lives in the **menu bar**. Click its icon → **Settings & History…** and pick a speech engine (see below).

### Pick a speech engine

**Option A: Groq (easiest, free tier).** [Get a free Groq key](#get-a-free-groq-api-key), paste it into Settings → **Groq** tab, press **Save**, then **Test key**. On the **General** tab, set **Engine** to **Groq Whisper (cloud)**.

**Option B: Offline on your Mac (no internet, no account).** Install the engine with [Homebrew](https://brew.sh), then download a model:

```bash
brew install whisper-cpp
mkdir -p ~/Library/Application\ Support/FreeFlow/models
curl -fL -o ~/Library/Application\ Support/FreeFlow/models/ggml-small-q5_1.bin \
  https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin
```

Then, on the **General** tab, set **Engine** to **Local (whisper.cpp, offline)** and pick the model you downloaded. Other models you can download the same way (swap the file name):

| Model file | Size | Best for |
|---|---|---|
| `ggml-base.en.bin` | ~142 MB | English only, fastest |
| `ggml-small-q5_1.bin` | ~190 MB | Many languages, good balance (recommended) |
| `ggml-large-v3-turbo-q5_0.bin` | ~550 MB | Many languages, best accuracy |

You can use both engines: offline for privacy, Groq for speed. Switch any time in Settings.

### Using it on Mac

| Do this | What happens |
|---|---|
| **Hold Fn**, speak, release | Your words are typed into the focused app |
| **Double-tap Fn** | Hands-free mode. Press Fn again to finish |
| Select text, **hold Fn + Control**, say "make this more formal" | The selected text is rewritten |
| **Esc** | Cancel |

Settings also has your **dictionary** (names and jargon it should spell right), **snippets** (say "my email" and get your address), writing **style**, **language**, and a searchable text-only **history**.

---

## Install on Android

Requires Android 8.0 or newer. FreeFlow is a **keyboard**, so it works in every app.

1. **[Download FreeFlow-Android.apk](https://github.com/SabarishPv/freeflow-voice/releases/latest/download/FreeFlow-Android.apk)** on your phone and open it.
2. If asked, allow your browser or files app to **install unknown apps**, then tap **Install**.
3. Open **FreeFlow** and follow the setup:
   1. Allow the **microphone**.
   2. **Enable** the FreeFlow keyboard, then **switch** to it.
   3. Tap **Add key**, paste your **[Groq key](#get-a-free-groq-api-key)**, and tap **Save**. To check it works, open the **Settings** tab and tap **Test connection**.

### Using it on Android

| Button | What it does |
|---|---|
| 🎙 | Start talking. Tap **■** to finish, and the text is typed in |
| ✨ | Select some text first, tap ✨, then say how to change it ("shorter", "fix grammar") |
| 🌐 | Switch back to your normal keyboard |

Your Groq key is encrypted on the device with the Android Keystore.

---

## Get a free Groq API key

1. Go to **[console.groq.com](https://console.groq.com)** and sign in (Google or email).
2. Open **API Keys** → **Create API Key**, and copy it.
3. Paste it into FreeFlow (Mac: Settings → Groq tab; Android: the setup screen).

The key stays on your device and is only sent to Groq. FreeFlow has no servers of its own.

---

## FAQ

**Is my audio sent anywhere?**
With the Mac offline engine, nothing leaves your computer. With Groq, the audio clip goes to Groq to be transcribed, and FreeFlow keeps no copy. On both, audio is wiped from memory right after each dictation.

**Is it really free?**
Yes. The app is free. The offline engine costs nothing, and Groq's free tier is plenty for personal dictation.

**Will it work on my Intel Mac?**
Yes. The Mac app runs on Apple silicon and Intel.

**Why does macOS say it's from an unidentified developer?**
FreeFlow isn't registered with Apple's paid developer program. Allow it once in System Settings → Privacy & Security → **Open Anyway**, as described above.

**FreeFlow stopped typing after I updated it.**
Because FreeFlow isn't signed by Apple, macOS resets its Accessibility permission on every update. In System Settings → Privacy & Security → Accessibility, remove FreeFlow (−), add it again (+), and turn it on.

**Pressing Fn opens the emoji picker or dictation instead.**
Set System Settings → Keyboard → "Press 🌐 key to" → **Do Nothing**.

**How do I update?**
Download the latest version from the links above and install it over the old one. Your settings and history are kept. On Mac, turn Accessibility back on afterwards (see above).

**Windows?**
Coming soon.

---

## For developers

The Mac app is native Swift (SwiftPM, no Xcode project). The Android app is plain Java with no libraries.

### Build the Mac app

```bash
macos/scripts/build_app.sh          # → macos/build/FreeFlow.app (universal, ad-hoc signed)
macos/scripts/package_zip.sh        # → macos/build/FreeFlow-macOS.zip
macos/scripts/download_model.sh     # optional: fetch an offline model (small-q5_1 by default)
```

Headless check: `FreeFlow.app/Contents/MacOS/FreeFlow --selftest some16k.wav local|groq`

### Build the Android app

```bash
cd android
./gradlew assembleRelease           # needs the Android SDK (ANDROID_HOME or local.properties)
```

Without release-key environment variables, the release build is signed with the debug key.

### Make a release

1. Bump the version in `android/app/build.gradle` (`versionName`, and `versionCode` + 1) and `macos/Resources/Info.plist` (`CFBundleShortVersionString`, `CFBundleVersion`).
2. Commit, then tag and push:
   ```bash
   git tag v1.1.0 && git push origin main v1.1.0
   ```
3. The **Release** workflow builds `FreeFlow-macOS.zip` and a release-signed `FreeFlow-Android.apk` and publishes them to GitHub Releases. The download links above always point to the newest release.

The Android release key lives in repository secrets (`ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). Keep a backup of the keystore: if it's lost, users can't update without uninstalling.
