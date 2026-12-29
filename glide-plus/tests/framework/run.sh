#!/usr/bin/env bash
# Optional Android 14 simulations on a Linux development host.
set -euo pipefail
cd "$(dirname "$0")/../.."
ROOT="$PWD"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-../sdk}}"
JAR="${ANDROID_JAR:-$SDK/platforms/android-36/android.jar}"
[ -f "$JAR" ] || JAR="$SDK/android-36/android.jar"
JAR="$(realpath "$JAR")"
mkdir -p build/framework/{compiled/com/android/tools,jars,platform}
cd build/framework
while read -r sum file url; do
    if [ ! -f "$file" ]; then curl -fsSL --retry 2 "$url" -o "$file.part"; mv "$file.part" "$file"; fi
    echo "$sum  $file" | sha256sum -c - --quiet
    if [[ "$file" == *.aar ]]; then unzip -p "$file" classes.jar > "${file%.aar}.jar"; fi
done < "$ROOT/tests/framework/dependencies.lock"
echo "android_merged_manifest=$ROOT/AndroidManifest.xml
android_resource_apk=$ROOT/build/Glide.apk
android_custom_package=app.codezero.glideplus" >compiled/com/android/tools/test_config.properties
CP="$ROOT/build/src.jar:$(printf '%s:' jars/*.jar "$ROOT"/libs/*.jar)"
java -m jdk.compiler/com.sun.tools.javac.Main -proc:none -cp "$CP:$JAR" -encoding UTF-8 -d compiled "$ROOT/tests/framework/UiTest.java"
java -Xmx1500m -Drobolectric.offline=true -Drobolectric.dependency.dir="$PWD/platform" -cp "compiled:$CP:$JAR" org.junit.runner.JUnitCore app.codezero.glideplus.UiTest
