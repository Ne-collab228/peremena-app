#!/bin/bash
set -e
T=/c/Users/user/Tools/apkbuild
BT=$T/sdk/build-tools/34.0.0
AJ=$T/sdk/platforms/android-34/android.jar
export JAVA_HOME=$T/jdk/jdk-17.0.21+9
J=$JAVA_HOME/bin
cd "$(dirname "$0")"
rm -rf out && mkdir -p out/gen out/classes out/dex out/gen/com/schedulewidget
# токен автора (только для личной сборки, PTOKEN в окружении) — публичная сборка без него
printf 'package com.schedulewidget;
class Secrets { static final String TOKEN = "%s"; }
' "${PTOKEN:-}" > out/gen/com/schedulewidget/Secrets.java
$BT/aapt2.exe compile --dir res -o out/res.zip
$BT/aapt2.exe link -o out/base.apk -I $AJ --manifest AndroidManifest.xml --java out/gen --min-sdk-version 26 --target-sdk-version 34 --version-code ${VCODE:?задайте VCODE} --version-name ${VER:?задайте VER} out/res.zip
$J/javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath $AJ:$BT/core-lambda-stubs.jar -d out/classes $(find out/gen src -name "*.java")
$BT/d8.bat --lib $AJ --min-api 26 --output out/dex $(find out/classes -name "*.class")
python -c "
import zipfile
z=zipfile.ZipFile('out/base.apk','a'); z.write('out/dex/classes.dex','classes.dex'); z.close()"
$BT/zipalign.exe -f 4 out/base.apk out/aligned.apk
[ -f debug.keystore ] || { echo "НЕТ debug.keystore: без родного ключа обновления поверх установленной версии не встанут. Копия: C:/Users/user/Documents/Peremena-key"; exit 1; }
$BT/apksigner.bat sign --ks debug.keystore --ks-pass pass:android --out "${OUT:-Raspisanie.apk}" out/aligned.apk
ls -l "${OUT:-Raspisanie.apk}"
