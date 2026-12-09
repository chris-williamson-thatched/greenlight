#!/usr/bin/env bash
# One-command release build: clean assembleRelease, copy the APK to dist/, write SHA-256.
# Needs JDK 17+ (built with 21) and the Android SDK (ANDROID_HOME or local.properties sdk.dir).
# The release is signed with the Android debug key (no store key in this repo); no API key is embedded.
set -euo pipefail
cd "$(dirname "$0")/.."
VERSION="${GREENLIGHT_VERSION:-1.0.0}"
if [ ! -f local.properties ] && [ -z "${ANDROID_HOME:-}${ANDROID_SDK_ROOT:-}" ]; then
  echo "Set ANDROID_HOME or create local.properties with sdk.dir=<path to Android SDK>" >&2; exit 2
fi
./gradlew --no-daemon clean :app:assembleRelease
SRC="app/build/outputs/apk/release/app-release.apk"
[ -f "$SRC" ] || { echo "APK not found at $SRC" >&2; exit 1; }
mkdir -p dist
OUT="dist/greenlight-v${VERSION}.apk"
cp "$SRC" "$OUT"
( cd dist && shasum -a 256 "greenlight-v${VERSION}.apk" > SHA256SUMS && cat SHA256SUMS )
