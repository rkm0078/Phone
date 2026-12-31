#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
BT=${BT:-${ANDROID_HOME:-$HOME/Android/Sdk}/build-tools/35.0.0}
JAR=${JAR:-${ANDROID_HOME:-$HOME/Android/Sdk}/platforms/android-35/android.jar}
BT=$(realpath "$BT")
JAR=$(realpath "$JAR")
source_dir=app/src/main
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mkdir -p "$out"/{classes,gen,dex}
sed 's/<manifest /<manifest package="in.rkm.obsidian" /' "$source_dir/AndroidManifest.xml" > "$out/AndroidManifest.xml"
"$BT/aapt2" compile --dir "$source_dir/res" -o "$out/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest "$out/AndroidManifest.xml" -o "$out/base.apk" --java "$out/gen" "$out/res.zip"
find "$source_dir/java" "$out/gen" -name '*.java' -print0 | xargs -0 java com.sun.tools.javac.Main -encoding UTF-8 -Xlint:-options -source 8 -target 8 -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" -d "$out/classes"
(cd "$out/classes"; zip -qr "$out/classes.jar" .)
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --release --lib "$JAR" --output "$out/dex" "$out/classes.jar"
(cd "$out/dex"; zip -q "$out/base.apk" classes*.dex)
"$BT/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
: "${KEYSTORE:=$HOME/.android/obsidian.p12}"
: "${STORE_PASS:?Provide STORE_PASS as an environment variable}"
export STORE_PASS
if [[ ! -f "$KEYSTORE" ]]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    (umask 077; keytool -genkeypair -alias obsidian -keystore "$KEYSTORE" -storepass:env STORE_PASS -keypass:env STORE_PASS -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Obsidian Personal Build')
fi
java -jar "$BT/lib/apksigner.jar" sign --ks "$KEYSTORE" --ks-pass env:STORE_PASS --v4-signing-enabled false --out Obsidian.apk "$out/aligned.apk"
java -jar "$BT/lib/apksigner.jar" verify --verbose --print-certs Obsidian.apk
"$BT/zipalign" -c 4 Obsidian.apk
"$BT/aapt2" dump badging Obsidian.apk | head -30
