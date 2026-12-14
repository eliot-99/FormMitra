#!/bin/bash
# Build FormMitra.apk without Gradle: aapt2 + Kotlin compiler (embeddable) + d8.
set -e
cd "$(dirname "$0")"
SDK="${ANDROID_SDK:-$HOME/workspace/tools/android-build/sdk}"
JDK="${JAVA_HOME:-$HOME/workspace/tools/android-build/jdk}"
GRADLE_LIB="$HOME/workspace/tools/android-build/gradle-8.11.1/lib"
export PATH="$JDK/bin:$PATH"
BT="$SDK/build-tools/34.0.0"; JAR="$SDK/platforms/android-34/android.jar"
rm -rf build/classes build/gen build/dex
mkdir -p build/classes build/gen build/dex dist
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/app-unsigned.apk -I "$JAR" --manifest AndroidManifest.xml \
  --java build/gen --min-sdk-version 26 --target-sdk-version 34 build/res.zip
"$JDK/bin/javac" -cp "$JAR" -d build/classes $(find build/gen -name '*.java')
java -cp "$GRADLE_LIB/kotlin-compiler-embeddable-2.0.20.jar:$GRADLE_LIB/kotlin-stdlib-2.0.20.jar:$GRADLE_LIB/annotations-24.0.1.jar:$GRADLE_LIB/kotlinx-coroutines-core-jvm-1.6.4.jar:$GRADLE_LIB/trove4j-1.0.20200330.jar" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -classpath "$JAR:build/classes:$GRADLE_LIB/kotlin-stdlib-2.0.20.jar" -jvm-target 1.8 -no-stdlib -no-reflect \
  -d build/classes $(find src -name '*.kt') 2>&1 | grep -v '^warning:' || true
test -f build/classes/com/formmitra/app/MainActivity.class
"$BT/d8" --lib "$JAR" --min-api 26 --output build/dex \
  $(find build/classes -name '*.class') "$GRADLE_LIB/kotlin-stdlib-2.0.20.jar"
cd build
cp dex/classes.dex classes.dex && zip -q app-unsigned.apk classes.dex && rm classes.dex
# extra dex files if any
for d in dex/classes*.dex; do
  n=$(basename "$d")
  if [ "$n" != "classes.dex" ]; then cp "$d" "$n" && zip -q app-unsigned.apk "$n" && rm "$n"; fi
done
cd ..
"$BT/zipalign" -f 4 build/app-unsigned.apk build/app-aligned.apk
# Signing credentials come from the environment, never from this repo:
#   FORMMITRA_KS_PASS=... FORMMITRA_KEY_PASS=... bash build.sh
: "${FORMMITRA_KS_PASS:?Set FORMMITRA_KS_PASS (keystore password)}"
: "${FORMMITRA_KEY_PASS:=$FORMMITRA_KS_PASS}"
if [ ! -f build/formmitra.keystore ]; then
  keytool -genkeypair -keystore build/formmitra.keystore -storepass "$FORMMITRA_KS_PASS" -keypass "$FORMMITRA_KEY_PASS" \
    -alias formmitra -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=FormMitra,O=Alieno,C=IN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --min-sdk-version 26 --v1-signing-enabled true --v2-signing-enabled true \
  --v3-signing-enabled true --ks build/formmitra.keystore --ks-pass "pass:$FORMMITRA_KS_PASS" \
  --key-pass "pass:$FORMMITRA_KEY_PASS" --out dist/FormMitra-v2.3.apk build/app-aligned.apk
"$BT/apksigner" verify dist/FormMitra-v2.3.apk && ls -lh dist/FormMitra-v2.3.apk
