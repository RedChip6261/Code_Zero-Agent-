#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../.."
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-../sdk}}"
BT="${BUILD_TOOLS:-$SDK/build-tools/36.0.0}"
JAR="${ANDROID_JAR:-$SDK/platforms/android-36/android.jar}"
[ -f "$JAR" ] || JAR="$SDK/android-36/android.jar"
[ -x "$BT/aapt2" ] || BT="$SDK/android-16"
mkdir -p build/qa/{classes,dex}
"$BT/aapt2" link -o build/qa/qa.zip --manifest tests/device/AndroidManifest.xml -I "$JAR"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 11 -target 11 -Xlint:-options -cp "$JAR:build/src.jar:$(printf '%s:' libs/*.jar)" -d build/qa/classes tests/device/*.java
java -m jdk.jartool/sun.tools.jar.Main cf build/qa/qa.jar -C build/qa/classes .
"$BT/d8" --release --lib "$JAR" --classpath build/src.jar --min-api 34 --output build/qa/dex build/qa/qa.jar
(cd build/qa/dex && zip -q ../qa.zip classes*.dex)
"$BT/zipalign" -f 4 build/qa/qa.zip build/qa/aligned.apk
KS="${GLIDE_SIGNING_STORE:-$HOME/.glide/personal.p12}"
if [ -z "${GLIDE_STORE_PASS:-}" ]; then export GLIDE_STORE_PASS="$(cat "$KS.pass")"; fi
"$BT/apksigner" sign --ks "$KS" --ks-pass env:GLIDE_STORE_PASS --v4-signing-enabled false --out build/qa/probe.apk build/qa/aligned.apk
"$BT/apksigner" verify build/qa/probe.apk
