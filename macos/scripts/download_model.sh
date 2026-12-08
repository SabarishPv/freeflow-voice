#!/usr/bin/env bash
# Downloads a whisper.cpp model into FreeFlow's model folder.
# Usage: ./download_model.sh [model]
#   small-q5_1            (~190 MB, multilingual, default; good balance)
#   base.en               (~142 MB, English only, fastest)
#   large-v3-turbo-q5_0   (~550 MB, multilingual, best accuracy)
set -euo pipefail
MODEL="${1:-small-q5_1}"
DIR="$HOME/Library/Application Support/FreeFlow/models"
mkdir -p "$DIR"
OUT="$DIR/ggml-$MODEL.bin"
if [[ -s "$OUT" ]]; then echo "Already present: $OUT"; exit 0; fi
URL="https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-$MODEL.bin"
echo "Downloading $URL"
curl -fL --progress-bar -o "$OUT.part" "$URL"
mv "$OUT.part" "$OUT"
echo "Saved $OUT"
if ! command -v whisper-server >/dev/null && [[ ! -x /opt/homebrew/bin/whisper-server ]]; then
  echo "Note: install the engine with: brew install whisper-cpp"
fi
