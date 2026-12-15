#!/bin/bash
# Builds Bridge.apk without Gradle. Usage: ./build.sh [install]
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/Library/Android/sdk}; BT=$SDK/build-tools/36.0.0; JAR=$SDK/platforms/android-37.0/android.jar
JDK="${JDK:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export JAVA_HOME="$JDK" PATH="$JDK/bin:$PATH"
rm -rf build && mkdir -p build/classes build/res build/dex build/test

# number unit tests first
javac -d build/test src/com/carter/bridge/Numbers.java test/NumbersTest.java
java -cp build/test com.carter.bridge.NumbersTest | tail -1

$BT/aapt2 compile --dir res -o build/res/res.zip
$BT/aapt2 link -I $JAR --manifest AndroidManifest.xml -o build/base.apk build/res/res.zip --java build/gen --auto-add-overlay
javac -source 17 -target 17 -Xlint:-options -nowarn -cp $JAR -d build/classes $(find src build/gen -name '*.java')
$BT/d8 --min-api 29 --lib $JAR --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
KS=debug.keystore
[ -f $KS ] || keytool -genkeypair -keystore $KS -storepass android -keypass android -alias bridge -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Bridge" >/dev/null 2>&1
$BT/apksigner sign --ks $KS --ks-pass pass:android --key-pass pass:android --out Bridge.apk build/aligned.apk
echo "built Bridge.apk ($(stat -f %z Bridge.apk) bytes)"

if [ "${1:-}" = install ]; then
  # uses the only connected device, or set ANDROID_SERIAL to pick one
  adb install -r Bridge.apk
  for p in READ_CONTACTS READ_PHONE_STATE READ_CALL_LOG ANSWER_PHONE_CALLS; do
    adb shell pm grant com.carter.bridge android.permission.$p
  done
  adb shell appops set com.carter.bridge SYSTEM_ALERT_WINDOW allow
fi
