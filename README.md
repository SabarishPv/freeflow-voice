# FreeFlow: free, private voice typing (macOS and Android)

This is our own take on Wispr Flow. See `../original_wisper_files/ANALYSIS.md` for how the original works.

| | Wispr Flow | FreeFlow macOS | FreeFlow Android |
|---|---|---|---|
| Size | 616 MB (Electron) | **~380 KB** (native Swift) | a few hundred KB APK (Java, no libraries) |
| Speech-to-text | Wispr cloud (paid) | **Local whisper.cpp** or **Groq**, switchable | Groq |
| Cleanup | Wispr server LLM | Rules + Groq LLM (your key) | Rules + Groq LLM (your key) |
| Audio storage | Kept in history | **Memory only, wiped after each dictation** | **Memory only, wiped after each dictation** |
| History | Text, audio, screenshots | **Text only** | **Text only** |

## macOS

```bash
brew install whisper-cpp                       # local engine (done on this Mac)
macos/scripts/download_model.sh small-q5_1     # ~190 MB, done; or base.en / large-v3-turbo-q5_0
macos/scripts/build_app.sh                     # → macos/build/FreeFlow.app
cp -R macos/build/FreeFlow.app /Applications && open /Applications/FreeFlow.app
```

First run:
1. Allow **Microphone**.
2. Turn FreeFlow on under System Settings → Privacy & Security → **Accessibility**. It needs this for the global hotkey and for pasting.
3. Menu-bar icon → *Settings & History…* → **Groq** tab: paste your key and press Save.
4. If you use Fn: set System Settings → Keyboard → "Press 🌐 key to" → **Do Nothing**.

Usage:
* **Hold Fn**, speak, release. The text is typed into whatever app is focused.
* **Double-tap Fn** for hands-free. Press Fn again to finish.
* **Select text, then hold Fn + Control** and say "make this more formal" (command mode).
* **Esc** cancels.
* Settings has tabs for the engine, local model, language, style, dictionary, snippets ("my email" → address) and searchable history.

Headless check: `FreeFlow.app/Contents/MacOS/FreeFlow --selftest some16k.wav local|groq`

Note: the app is ad-hoc signed. After each rebuild, macOS may ask you to re-grant Accessibility.
The build script uses the Command Line Tools Swift, because SwiftUI macros aren't available in the swiftly toolchain.

## Android

It's a keyboard (IME), so it works in every app.

```bash
cd android
# needs the Android SDK: set ANDROID_HOME or create local.properties with sdk.dir=/path/to/sdk
./gradlew assembleRelease        # → app/build/outputs/apk/release/app-release.apk
adb install app/build/outputs/apk/release/app-release.apk
```

In the app:
1. Allow the microphone.
2. Enable the FreeFlow keyboard and switch to it.
3. Paste your Groq key, then Save and Test.

On the keyboard:
* Tap 🎙 to start, tap ■ to finish.
* Select text, tap ✨, then speak an edit instruction.
* 🌐 switches back to your normal keyboard.

Size: no AndroidX, no OkHttp, no Kotlin stdlib, R8 plus resource shrinking, a vector icon and English-only resources.
The Groq key is encrypted with the Android Keystore.
The release build uses the debug signing key so it installs directly. Use your own keystore before distributing it.
