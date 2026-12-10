#!/usr/bin/env bash
# Zips build/FreeFlow.app into build/FreeFlow-macOS.zip for a release (ditto keeps the signature).
set -euo pipefail
cd "$(dirname "$0")/.."
[[ -d build/FreeFlow.app ]] || { echo "Run scripts/build_app.sh first"; exit 1; }
rm -f build/FreeFlow-macOS.zip
ditto -c -k --keepParent build/FreeFlow.app build/FreeFlow-macOS.zip
du -h build/FreeFlow-macOS.zip
