#!/usr/bin/env bash
# Builds FreeFlow.app (release, size-optimised, ad-hoc signed) into macos/build/.
set -euo pipefail
cd "$(dirname "$0")/.."
SWIFT=/Library/Developer/CommandLineTools/usr/bin/swift; [[ -x $SWIFT ]] || SWIFT=swift   # Xcode/CLT toolchain has the SwiftUI macro plugins
"$SWIFT" build -c release --arch arm64 2>&1 | grep -vE "^\[[0-9]+/[0-9]+\]" || true
BIN=".build/arm64-apple-macosx/release/FreeFlow"
[[ -x "$BIN" ]] || BIN=".build/release/FreeFlow"
APP="build/FreeFlow.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp "$BIN" "$APP/Contents/MacOS/FreeFlow"
strip -x "$APP/Contents/MacOS/FreeFlow"
cp Resources/Info.plist "$APP/Contents/Info.plist"
codesign --force --sign - --entitlements Resources/FreeFlow.entitlements "$APP"
du -sh "$APP"
echo "Built $APP  →  copy it to /Applications and open it."
