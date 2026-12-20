#!/bin/bash
set -e
ROOT=$(cd "$(dirname "$0")" && pwd)
SDK=${SDK:-/home/user/.doubao/agent_mode/workspace/sdk}
JDK=${JDK:-$SDK/jdk-17.0.9+9}
BT=$SDK/bt/android-14
AJ=$SDK/plat/android-34/android.jar
export JAVA_HOME=$JDK
export PATH=$JDK/bin:$BT:$PATH
OUT=$ROOT/build
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"
echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$OUT/res.zip"
echo "[2/6] aapt2 link"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$AJ" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  --java "$OUT/gen" --auto-add-overlay \
  -A "$ROOT/app/src/main/assets" "$OUT/res.zip"
echo "[3/6] javac"
find "$ROOT/app/src/main/java" -name '*.java' > "$OUT/sources.txt"
find "$OUT/gen" -name '*.java' >> "$OUT/sources.txt"
if ! javac -source 8 -target 8 -encoding UTF-8 -nowarn \
  -bootclasspath "$AJ:$BT/core-lambda-stubs.jar" \
  -d "$OUT/classes" @"$OUT/sources.txt" > "$OUT/javac.log" 2>&1; then
  cat "$OUT/javac.log"; echo "COMPILE FAILED"; exit 1
fi
grep -v "^Note:" "$OUT/javac.log" || true
echo "[4/6] d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --release --min-api 21 --lib "$AJ" --output "$OUT/dex" @"$OUT/classes.txt"
echo "[5/6] package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -j "$OUT/unsigned.apk" classes.dex)
echo "[6/6] align + sign"
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KS=$ROOT/keystore.jks
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass wanyuime -keypass wanyuime \
    -alias wanyu -keyalg RSA -keysize 2048 -validity 36500 \
    -dname "CN=WanYu IME, OU=Watch, O=Independent, L=Baoji, ST=Shaanxi, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:wanyuime --key-pass pass:wanyuime \
  --out "$OUT/WanYuIME.apk" "$OUT/aligned.apk"
"$BT/zipalign" -c 4 "$OUT/WanYuIME.apk"
ls -lh "$OUT/WanYuIME.apk"
