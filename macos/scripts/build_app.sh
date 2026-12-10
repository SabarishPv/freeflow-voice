#!/usr/bin/env bash
# Builds FreeFlow.app (release, size-optimised, ad-hoc signed) into macos/build/.
set -euo pipefail
cd "$(dirname "$0")/.."
SWIFT=/Library/Developer/CommandLineTools/usr/bin/swift; [[ -x $SWIFT ]] || SWIFT=swift   # Xcode/CLT toolchain has the SwiftUI macro plugins
# Universal binary (Apple silicon + Intel). Falls back to arm64-only if that fails.
BIN=""
if "$SWIFT" build -c release --arch arm64 --arch x86_64 2>&1 | grep -vE "^\[[0-9]+/[0-9]+\]"; then
  for b in .build/out/Products/Release/FreeFlow .build/apple/Products/Release/FreeFlow; do [[ -x "$b" ]] && BIN="$b" && break; done
fi
if [[ -z "$BIN" ]]; then
  echo "Universal build unavailable, building arm64 only"
  "$SWIFT" build -c release --arch arm64 2>&1 | grep -vE "^\[[0-9]+/[0-9]+\]" || true
  BIN=".build/arm64-apple-macosx/release/FreeFlow"; [[ -x "$BIN" ]] || BIN=".build/release/FreeFlow"
fi
echo "Architectures: $(lipo -archs "$BIN")"
APP="build/FreeFlow.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp "$BIN" "$APP/Contents/MacOS/FreeFlow"
strip -x "$APP/Contents/MacOS/FreeFlow"
cp Resources/Info.plist "$APP/Contents/Info.plist"
codesign --force --sign - --entitlements Resources/FreeFlow.entitlements "$APP"
du -sh "$APP"
echo "Built $APP  →  copy it to /Applications and open it."
