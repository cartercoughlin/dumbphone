#!/bin/bash
# Builds Reminders.apk without Gradle. Usage: ./build.sh [install]
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/Library/Android/sdk}; BT=$SDK/build-tools/36.0.0; JAR=$SDK/platforms/android-37.0/android.jar
# Android Studio's bundled JDK if present, else Homebrew openjdk@21 (`brew install openjdk@21`). Override with JDK=...
JDK="${JDK:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
[ -d "$JDK" ] || JDK=/opt/homebrew/opt/openjdk@21
export JAVA_HOME="$JDK" PATH="$JDK/bin:$PATH"
rm -rf build && mkdir -p build/classes build/res build/dex build/test

# parser unit tests first
javac -d build/test src/com/carter/reminders/Parser.java test/ParserTest.java
java -cp build/test ParserTest | tail -1

$BT/aapt2 compile --dir res -o build/res/res.zip
$BT/aapt2 link -I $JAR --manifest AndroidManifest.xml -o build/base.apk build/res/res.zip --java build/gen --auto-add-overlay
javac -source 17 -target 17 -Xlint:-options -nowarn -cp $JAR -d build/classes $(find src build/gen -name '*.java')
$BT/d8 --min-api 26 --lib $JAR --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
KS=debug.keystore
[ -f $KS ] || keytool -genkeypair -keystore $KS -storepass android -keypass android -alias reminders -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Reminders" >/dev/null 2>&1
$BT/apksigner sign --ks $KS --ks-pass pass:android --key-pass pass:android --out Reminders.apk build/aligned.apk
echo "built Reminders.apk ($(stat -f %z Reminders.apk) bytes)"

if [ "${1:-}" = install ]; then
  # uses the only connected device, or set ANDROID_SERIAL to pick one
  adb install -r Reminders.apk
  adb shell pm grant com.carter.reminders android.permission.RECORD_AUDIO
  adb shell appops set com.carter.reminders SYSTEM_ALERT_WINDOW allow
fi
