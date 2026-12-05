#!/bin/bash
set -e
T=/c/Users/user/Tools/apkbuild
BT=$T/sdk/build-tools/34.0.0
AJ=$T/sdk/platforms/android-34/android.jar
export JAVA_HOME=$T/jdk/jdk-17.0.21+9
J=$JAVA_HOME/bin
cd "$(dirname "$0")"
rm -rf out && mkdir -p out/gen out/classes out/dex
$BT/aapt2.exe compile --dir res -o out/res.zip
$BT/aapt2.exe link -o out/base.apk -I $AJ --manifest AndroidManifest.xml --java out/gen --min-sdk-version 26 --target-sdk-version 34 --version-code 2 --version-name 1.1 out/res.zip
$J/javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath $AJ:$BT/core-lambda-stubs.jar -d out/classes $(find out/gen src -name "*.java")
$BT/d8.bat --lib $AJ --min-api 26 --output out/dex $(find out/classes -name "*.class")
python -c "
import zipfile
z=zipfile.ZipFile('out/base.apk','a'); z.write('out/dex/classes.dex','classes.dex'); z.close()"
$BT/zipalign.exe -f 4 out/base.apk out/aligned.apk
[ -f debug.keystore ] || $J/keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias k -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Schedule"
$BT/apksigner.bat sign --ks debug.keystore --ks-pass pass:android --out Raspisanie.apk out/aligned.apk
ls -l Raspisanie.apk
