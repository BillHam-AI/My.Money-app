#!/bin/sh
# Ubuntu: apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
set -e
: "${KS_PASS:?Isi KS_PASS dengan kata sandi keystore}"
cd "$(dirname "$0")"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf build && mkdir -p build/classes build/res
aapt2 compile --dir res -o build/res.zip
aapt2 link -o build/base.apk -I $JAR --manifest AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 35 build/res.zip
javac -nowarn -encoding utf8 -source 8 -target 8 -classpath $JAR -d build/classes src/id/mymoney/*.java
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes
(cd build && zip -q base.apk classes.dex)
zipalign -f 4 build/base.apk build/aligned.apk
[ -f mymoney.keystore ] || keytool -genkeypair -keystore mymoney.keystore -storepass "$KS_PASS" -keypass "$KS_PASS" -alias mymoney -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=My.Money"
apksigner sign --ks mymoney.keystore --ks-pass env:KS_PASS --out My.Money-1.0.apk build/aligned.apk
apksigner verify --min-sdk-version 26 My.Money-1.0.apk
