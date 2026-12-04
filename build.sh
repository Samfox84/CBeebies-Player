#!/usr/bin/env bash
# Builds, signs and stages an OTA release in update/.
# Bump VERSION_CODE (and VERSION_NAME/NOTES) in version.properties first, then: ./build.sh && git add -A && git commit && git push
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_SDK:-$HOME/sdk}"
[ -d "$SDK/build-tools/35.0.0" ] || SDK=/home/claude/sdk
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-34/android.jar"
source version.properties

rm -rf build && mkdir -p build/classes build/dex build/gen
"$BT/aapt2" compile --dir app/res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest app/AndroidManifest.xml \
  --min-sdk-version 21 --target-sdk-version 23 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --java build/gen build/res.zip
javac -nowarn -Xlint:-options --release 8 -classpath "$JAR" -d build/classes \
  $(find app/src build/gen -name '*.java')
"$BT/d8" --min-api 21 --lib "$JAR" --release --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks signing/cbeebies.jks --ks-pass pass:cbeebies --key-pass pass:cbeebies \
  --out build/CBeebiesPlayer.apk build/aligned.apk

APK="CBeebiesPlayer-v${VERSION_CODE}.apk"
rm -f update/CBeebiesPlayer-v*.apk
cp build/CBeebiesPlayer.apk "update/$APK"
cp build/CBeebiesPlayer.apk CBeebiesPlayer.apk
python3 - "$VERSION_CODE" "$VERSION_NAME" "$APK" "$NOTES" > update/version.json <<'PY'
import json,sys
print(json.dumps({"versionCode":int(sys.argv[1]),"versionName":sys.argv[2],"apk":sys.argv[3],"notes":sys.argv[4]},indent=2))
PY
echo "Built $APK"
