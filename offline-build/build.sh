#!/usr/bin/env bash
# Android SDK/Gradle'siz oflayn yig'ish skripti (aapt-lite + javac + dx + APK v2 imzo).
# Talablar: JDK 17+, Python 3 (+cryptography), android.jar (API 30), dx (AOSP manbasidan yig'ilgan).
#   ANDROID_JAR=/path/android.jar DX_CLASSES=/path/dxbuild ./build.sh
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
APP="$ROOT/app/src/main"
OUT="$ROOT/build-out"
PKG="uz.model3d.market"
: "${ANDROID_JAR:?ANDROID_JAR ni ko'rsating}"
: "${DX_CLASSES:?DX_CLASSES (dx klasslari papkasi yoki dx.jar) ni ko'rsating}"

rm -rf "$OUT"; mkdir -p "$OUT"/{res,gen,classes}
python3 "$HERE/arsc_fw.py" "$ANDROID_JAR" "$OUT/fw.json" >/dev/null

# Gradle build.gradle dagi qiymatlarni manifestga qo'shamiz (applicationId, versiya, SDK)
python3 "$HERE/prep_manifest.py" "$APP/AndroidManifest.xml" "$OUT/AndroidManifest.xml"

echo "[1/4] Resurslar (XML) kompilyatsiyasi..."
python3 "$HERE/aapt_lite.py" --fw "$OUT/fw.json" --res "$APP/res" --manifest "$OUT/AndroidManifest.xml" \
    --package "$PKG" --out "$OUT/res" --rjava "$OUT/gen"

echo "[2/4] Java kompilyatsiyasi..."
find "$APP/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 --release 8 -nowarn -Xlint:-options -classpath "$ANDROID_JAR" \
    -d "$OUT/classes" @"$OUT/sources.txt"

echo "[3/4] DEX (dx)..."
java -cp "$DX_CLASSES" com.android.dx.command.Main --dex --min-sdk-version=24 --output="$OUT/classes.dex" "$OUT/classes"

echo "[4/4] APK yig'ish va imzolash (APK Signature Scheme v2)..."
python3 "$HERE/apk_pack_sign.py" "$OUT/res" "$OUT/classes.dex" "$APP/assets" "$HERE/signing/market3d" "$OUT/3DMarket.apk"
