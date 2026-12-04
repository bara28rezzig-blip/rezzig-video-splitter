#!/usr/bin/env bash
# Builds RezzigVideoSplitter.apk with the plain Android command line tools (no Gradle).
# Usage: scripts/build.sh [keystore] [alias] [storepass]
# Without a keystore, a throwaway one is generated (fine for a beta, see README).
set -euo pipefail
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/android/sdk}}"
BT="$SDK/build-tools/34.0.0"
AJ="$SDK/platforms/android-34/android.jar"
rm -rf build gen classes dex; mkdir -p build gen classes dex
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk --java gen -I "$AJ" --manifest AndroidManifest.xml build/res.zip --min-sdk-version 29 --target-sdk-version 34
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -d classes $(find gen src -name '*.java')
"$BT/d8" --min-api 29 --lib "$AJ" --output dex $(find classes -name '*.class')
cp build/base.apk build/unsigned.apk && (cd dex && zip -q ../build/unsigned.apk classes.dex)
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
KS="${1:-}"; ALIAS="${2:-rezzig}"; PASS="${3:-rezzigtemp}"
if [ -z "$KS" ]; then
  KS=build/throwaway.keystore
  keytool -genkeypair -keystore "$KS" -alias "$ALIAS" -storepass "$PASS" -keypass "$PASS" -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Rezzig Video Splitter beta"
fi
"$BT/apksigner" sign --v2-signing-enabled true --ks "$KS" --ks-key-alias "$ALIAS" --ks-pass "pass:$PASS" --out RezzigVideoSplitter.apk build/aligned.apk
"$BT/apksigner" verify --verbose RezzigVideoSplitter.apk | head -5
