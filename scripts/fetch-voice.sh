#!/usr/bin/env bash
# Downloads Daysum's built-in voice engine (sherpa-onnx) and voices before a build.
# They are ~75 MB, so they are NOT kept in git; GitHub Actions runs this script automatically.
# Building on your own computer? Run once:  bash scripts/fetch-voice.sh
set -euo pipefail
cd "$(dirname "$0")/.."

SHERPA_VERSION=1.13.8
BASE=https://github.com/k2-fsa/sherpa-onnx/releases/download
LIB=app/libs/sherpa-onnx-${SHERPA_VERSION}.aar
ASSETS=app/src/main/assets/voices

mkdir -p app/libs "$ASSETS"
if [ ! -f "$LIB" ]; then
  echo "Downloading speech engine ${SHERPA_VERSION}…"
  curl -fsSL --retry 3 -o "$LIB.tmp" "$BASE/v${SHERPA_VERSION}/sherpa-onnx-${SHERPA_VERSION}.aar"
  mv "$LIB.tmp" "$LIB"
fi

# fetch <release package> <folder in assets> <model file inside the package>
fetch() {
  local pack=$1 dest=$2 model=$3
  if [ -f "$ASSETS/$dest/.pack" ] && [ "$(cat "$ASSETS/$dest/.pack")" = "$pack" ]; then return; fi
  rm -rf "${ASSETS:?}/$dest"
  echo "Downloading voice pack $pack…"
  local tmp
  tmp=$(mktemp -d)
  curl -fsSL --retry 3 "$BASE/tts-models/$pack.tar.bz2" | tar xj -C "$tmp"
  mkdir -p "$ASSETS/$dest"
  cp "$tmp/$pack/$model" "$ASSETS/$dest/model.onnx"
  cp "$tmp/$pack/tokens.txt" "$ASSETS/$dest/tokens.txt"
  echo "$pack" > "$ASSETS/$dest/.pack"
  if [ ! -d "$ASSETS/espeak-ng-data" ]; then
    cp -r "$tmp/$pack/espeak-ng-data" "$ASSETS/espeak-ng-data"
    # Keep English only: the other 100+ language dictionaries add ~17 MB.
    find "$ASSETS/espeak-ng-data" -maxdepth 1 -name '*_dict' ! -name 'en_dict' -delete
  fi
  rm -rf "$tmp"
}

# Jenny: clear British English woman (default). L2-ARCTIC: Indian English voices (2 women, 2 men).
# int8 packages: they run on phone (ARM) processors. The fp16 ones fail to load on ARM.
fetch vits-piper-en_GB-jenny_dioco-medium-int8 jenny en_GB-jenny_dioco-medium.onnx
fetch vits-piper-en_US-l2arctic-medium-int8 indian en_US-l2arctic-medium.onnx

du -sh "$LIB" "$ASSETS"
