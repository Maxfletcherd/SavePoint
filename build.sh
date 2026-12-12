#!/usr/bin/env bash
set -euo pipefail
sdk="${ANDROID_HOME:?Set ANDROID_HOME}"
tools="$sdk/build-tools/35.0.0"
api="$sdk/platforms/android-35/android.jar"
w=$(mktemp -d)
trap 'rm -rf "$w"' EXIT
mkdir -p "$w/classes" "$w/res/drawable"
cp icon.xml "$w/res/drawable/"
"$tools/aapt2" compile --dir "$w/res" -o "$w/res.zip"
"$tools/aapt2" link -A assets -I "$api" --manifest AndroidManifest.xml -o "$w/base.apk" "$w/res.zip"
javac -encoding UTF-8 --release 8 -classpath "$api" -d "$w/classes" Main.java Wire.java app/*.java core/*.java
"$tools/d8" --lib "$api" --min-api 28 --output "$w" "$w"/classes/uk/savepoint/local/*.class
(cd "$w" && zip -q base.apk classes.dex)
"$tools/zipalign" -f 4 "$w/base.apk" "$w/aligned.apk"
key="${SAVEPOINT_KEY:-$w/test.p12}"
if [[ -z "${SAVEPOINT_KEY:-}" ]]; then
 export SIGN_PASS="$(openssl rand -hex 24)"
 keytool -genkeypair -keystore "$key" -storepass:env SIGN_PASS -alias savepoint -keyalg RSA -keysize 3072 -validity 10000 -dname CN=SavePoint
fi
"$tools/apksigner" sign --v4-signing-enabled false --ks "$key" --ks-pass env:SIGN_PASS --out SavePoint.apk "$w/aligned.apk"
"$tools/apksigner" verify --verbose --print-certs SavePoint.apk
shasum -a 256 SavePoint.apk > SHA256SUMS
