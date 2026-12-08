#!/bin/sh -e
# Сборка APK. Нужны JDK 17+, python3 и папка tools (aapt2, android-framework.jar, dex-tools, uber-apk-signer).
set -e
EK="${EK:-/home/claude/ek/src}"; export EK
rm -rf build/stubs build/classes build/out build/res.zip; mkdir -p build/stubs build/classes build/out build/assets
python3 web/build.py
cp build/index.html "$EK/voice-en.zip" "$EK/voice-ru.zip" "$EK"/voice-ru-*.zip build/assets/
javac -nowarn --release 8 -encoding utf-8 -d build/stubs $(find stubs -name '*.java')
javac -nowarn --release 8 -encoding utf-8 -cp build/stubs -d build/classes src/app/englishkids/*.java
(cd build/classes && jar cf ../classes.jar .)
java -cp 'tools/dex-tools-v2.4/lib/*' com.android.dx.command.Main --dex --min-sdk-version=26 --output=build/classes.dex build/classes.jar
tools/aapt2 compile --dir res -o build/res.zip
tools/aapt2 link -o build/unsigned.apk -I tools/android-framework.jar --manifest AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 10 --version-name 1.8.1 -A build/assets -0 zip build/res.zip
python3 -c "import zipfile; zipfile.ZipFile('build/unsigned.apk','a',zipfile.ZIP_DEFLATED).write('build/classes.dex','classes.dex')"
java -jar tools/uber-apk-signer-1.3.0.jar -a build/unsigned.apk -o build/out --ks signing.keystore --ksAlias ek --ksPass "$(cat signing.pass)" --ksKeyPass "$(cat signing.pass)"
cp build/out/*.apk EnglishKids.apk
