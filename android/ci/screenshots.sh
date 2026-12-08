#!/usr/bin/env bash
# Runs on a CI emulator: installs the debug APK and captures screenshots of every screen.
set -x
APK="$1"; OUT="${2:-shots}"; PKG=com.freeflow.app
mkdir -p "$OUT"
adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 2; done; sleep 10
adb install -r "$APK"
adb logcat -c
kb() {  # focus the Try-it field and wait until the keyboard window is actually shown
  adb shell ime enable $PKG/.FlowKeyboard >/dev/null; adb shell ime set $PKG/.FlowKeyboard; sleep 4; adb shell input tap 540 1425
  for i in $(seq 1 30); do
    adb shell dumpsys input_method | grep -qE "mInputShown=true|isInputViewShown=true" && break; sleep 1; adb shell input tap 540 1425
  done
  echo "keyboard shown after ~${i}s"; adb shell dumpsys input_method | grep -E "mCurMethodId|mInputShown|InputViewShown" | head -5
  sleep 4
}
shot() { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; }
open() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity "$@"; }

# Fresh install → onboarding
adb shell cmd uimode night no
open; shot 01_onboarding

# Grant setup steps, then visit every tab with sample data
adb shell pm grant $PKG android.permission.RECORD_AUDIO
sleep 5
echo "===== IME LIST ====="; adb shell ime list -a -s
adb shell dumpsys package $PKG | grep -iE -A4 "InputMethod|FlowKeyboard" | head -30
for i in $(seq 1 45); do adb shell ime list -a -s | grep -q "$PKG/.FlowKeyboard" && break; sleep 2; done
echo "IME registered after ~$((i*2))s"; adb shell ime list -a -s
adb shell ime enable $PKG/.FlowKeyboard
adb shell ime set $PKG/.FlowKeyboard
open --ez demo true --ei tab 0; shot 02_home
open --ei tab 1; shot 03_dictionary
open --ei tab 2; shot 04_history
open --ei tab 3; shot 05_settings
open --ei tab 0; kb; shot 06_keyboard 1
# Tap the keyboard's mic (found via its accessibility label), record ~3s, tap again.
tap_mic() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  B=$(adb shell cat /sdcard/ui.xml | grep -o 'content-desc="Dictate"[^>]*bounds="[^"]*"' | grep -o 'bounds="[^"]*"' | grep -oE '[0-9]+' | tr '\n' ' ')
  set -- $B
  if [ -n "$4" ]; then adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); else echo "mic button not found"; fi
}
tap_mic; shot 06b_keyboard_recording 3
tap_mic; shot 06c_keyboard_after 6

# Dark mode
adb shell cmd uimode night yes
open --ei tab 0; shot 07_home_dark
open --ei tab 0; kb; shot 08_keyboard_dark 1
adb shell cmd uimode night no
adb logcat -d -b crash > "$OUT/crash.txt"
echo "===== IME LOG ====="; adb logcat -d | grep -iE "InputMethod|method\.xml|FlowKeyboard|freeflow" | grep -viE "ActivityTaskManager" | head -40
adb logcat -d '*:E' | grep -iE "freeflow|AndroidRuntime" > "$OUT/errors.txt"
echo "===== CRASH LOG ====="; cat "$OUT/crash.txt"; head -80 "$OUT/errors.txt"
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" | head
ls -la "$OUT"
if grep -q "FATAL EXCEPTION" "$OUT/crash.txt"; then echo "APP CRASHED"; exit 1; fi
