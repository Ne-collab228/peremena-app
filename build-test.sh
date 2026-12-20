#!/bin/bash
# Тестовая сборка «Перемена ТЕСТ»: ставится РЯДОМ с основным приложением (пакет com.schedulewidget.test, свои данные),
# debuggable (adb run-as), все экраны доступны из adb, стартовый экран DemoActivity с демо-тестами. Основной build.sh не затрагивает.
# Использование: VER=2.9.1 bash build-test.sh   → Peremena-TEST.apk
set -e
T=/c/Users/user/Tools/apkbuild
BT=$T/sdk/build-tools/34.0.0
AJ=$T/sdk/platforms/android-34/android.jar
export JAVA_HOME=$T/jdk/jdk-17.0.21+9
J=$JAVA_HOME/bin
cd "$(dirname "$0")"
W=out-test
rm -rf $W && mkdir -p $W/gen/com/schedulewidget $W/classes $W/dex
cp -r res $W/res
cp -r src $W/src
sed -i 's/TEST = false/TEST = true/' $W/src/com/schedulewidget/Flavor.java
printf 'package com.schedulewidget;
class Secrets { static final String TOKEN = ""; }
' > $W/gen/com/schedulewidget/Secrets.java
python - <<'PY'
import re
s = open('AndroidManifest.xml', encoding='utf-8').read()
s = s.replace('android:label="Перемена" android:icon', 'android:label="Перемена ТЕСТ" android:icon', 1)
# основной экран больше не лаунчер: стартует DemoActivity
s = re.sub(r'(<activity android:name="\.MainActivity" android:exported="true">)\s*<intent-filter>.*?</intent-filter>\s*(</activity>)', r'\1\2', s, count=1, flags=re.S)
s = s.replace('<activity android:name=".TimesActivity"', '''<activity android:name=".DemoActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN"/>
                <category android:name="android.intent.category.LAUNCHER"/>
            </intent-filter>
        </activity>
        <activity android:name=".TimesActivity"''', 1)
# ссылка peremena://key не должна перехватываться тестовой копией
s = re.sub(r'(<activity android:name="\.KeyImportActivity"[^>]*>)\s*<intent-filter>.*?</intent-filter>\s*(</activity>)', r'\1\2', s, count=1, flags=re.S)
# все экраны открываются из adb (для отладки)
s = re.sub(r'(<activity android:name="\.\w+" android:exported=)"false"', r'\1"true"', s)
s = s.replace('android:label="Перемена: ', 'android:label="ТЕСТ: ').replace('android:label="Расписание уроков"', 'android:label="ТЕСТ: расписание"')
open('out-test/AndroidManifest.xml', 'w', encoding='utf-8').write(s)
PY
$BT/aapt2.exe compile --dir $W/res -o $W/res.zip
$BT/aapt2.exe link -o $W/base.apk -I $AJ --manifest $W/AndroidManifest.xml --java $W/gen --rename-manifest-package com.schedulewidget.test --debug-mode --min-sdk-version 26 --target-sdk-version 34 --version-code 1 --version-name "${VER:-test}-test" $W/res.zip
$J/javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath $AJ:$BT/core-lambda-stubs.jar -d $W/classes $(find $W/gen $W/src -name "*.java")
$BT/d8.bat --lib $AJ --min-api 26 --output $W/dex $(find $W/classes -name "*.class")
python -c "
import zipfile
z=zipfile.ZipFile('out-test/base.apk','a'); z.write('out-test/dex/classes.dex','classes.dex'); z.close()"
$BT/zipalign.exe -f 4 $W/base.apk $W/aligned.apk
$BT/apksigner.bat sign --ks debug.keystore --ks-pass pass:android --out Peremena-TEST.apk $W/aligned.apk
ls -l Peremena-TEST.apk
