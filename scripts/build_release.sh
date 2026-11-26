#!/usr/bin/env bash
# Build the signed release APK for tinyasr verifier.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$HERE"

export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
GRADLE="${GRADLE:-/opt/gradle/gradle-8.7/bin/gradle}"

# Generate a release keystore once if missing.
if [ ! -f ../release.keystore ] && [ -z "${TINYASR_KEYSTORE:-}" ]; then
  keytool -genkeypair -v -keystore ../release.keystore -alias tinyasr \
    -keyalg RSA -keysize 2048 -validity 10000 -storepass tinyasr \
    -dname "CN=TinyASR Verifier, O=ampl0, C=US"
fi

"$GRADLE" assembleRelease --no-daemon --console=plain

echo
echo "Signed APK: app/build/outputs/apk/release/app-release.apk"
