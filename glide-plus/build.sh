#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-../sdk}}"
BT="${BUILD_TOOLS:-$SDK/build-tools/36.0.0}"
JAR="${ANDROID_JAR:-$SDK/platforms/android-36/android.jar}"
[ -f "$JAR" ] || JAR="$SDK/android-36/android.jar"
[ -x "$BT/aapt2" ] || BT="$SDK/android-16"
mkdir -p build
rm -rf build/classes build/dex build/gen
mkdir -p build/{classes,dex,gen}
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/app.zip --manifest AndroidManifest.xml -I "$JAR" --java build/gen build/res.zip
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 11 -target 11 -Xlint:-options -cp "$JAR:$(printf "%s:" libs/*.jar)" -d build/classes $(find src build/gen -name '*.java')
if [ ! -f build/deps.zip ] || [ "$(find libs -newer build/deps.zip | head -1)" ]; then
  "$BT/d8" --release --lib "$JAR" --min-api 34 --output build/deps.zip libs/*.jar
fi
java -m jdk.jartool/sun.tools.jar.Main cf build/src.jar -C build/classes .
"$BT/d8" --release --lib "$JAR" --min-api 34 --output build/dex build/src.jar build/deps.zip
(cd build/dex && zip -q ../app.zip classes*.dex)
"$BT/zipalign" -f 4 build/app.zip build/aligned.apk
KS="${GLIDE_SIGNING_STORE:-$HOME/.glide/personal.p12}"
mkdir -p "$(dirname "$KS")"
if [ ! -e "$KS" ]; then
  umask 077
  if [ -z "${GLIDE_STORE_PASS:-}" ]; then
    openssl rand -hex 32 > "$KS.pass"
    export GLIDE_STORE_PASS="$(cat "$KS.pass")"
  fi
  keytool -genkeypair -alias glide -keystore "$KS" -storetype PKCS12 -storepass:env GLIDE_STORE_PASS -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Glide Personal"
fi
if [ -z "${GLIDE_STORE_PASS:-}" ]; then export GLIDE_STORE_PASS="$(cat "$KS.pass")"; fi
"$BT/apksigner" sign --ks "$KS" --ks-pass env:GLIDE_STORE_PASS --v4-signing-enabled false --out build/Glide.apk build/aligned.apk
"$BT/apksigner" verify --verbose build/Glide.apk
"$BT/zipalign" -c 4 build/Glide.apk
sha256sum build/Glide.apk
