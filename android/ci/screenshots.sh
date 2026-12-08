#!/usr/bin/env bash
# Runs on a CI emulator: installs the debug APK and captures screenshots of every screen.
set -x
APK="$1"; OUT="${2:-shots}"; PKG=com.freeflow.app
mkdir -p "$OUT"
adb install -r "$APK"
shot() { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; }
open() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity "$@"; }

# Fresh install → onboarding
adb shell cmd uimode night no
open; shot 01_onboarding

# Grant setup steps, then visit every tab with sample data
adb shell pm grant $PKG android.permission.RECORD_AUDIO
adb shell ime enable $PKG/.FlowKeyboard
adb shell ime set $PKG/.FlowKeyboard
open --ez demo true --ei tab 0; shot 02_home
open --ei tab 1; shot 03_dictionary
open --ei tab 2; shot 04_history
open --ei tab 3; shot 05_settings
open --ei tab 0 --ez focusTry true; shot 06_keyboard 5

# Dark mode
adb shell cmd uimode night yes
open --ei tab 0; shot 07_home_dark
open --ei tab 0 --ez focusTry true; shot 08_keyboard_dark 5
adb shell cmd uimode night no
ls -la "$OUT"
