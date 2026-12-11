#!/usr/bin/env bash
# Patch GRIT-AXIOM-Theme.apk with the camera-notch focus ring, then compile, align and sign it.
#
# Required env:
#   BUILD_TOOLS       Android build-tools dir (d8, zipalign, apksigner, aapt2)
#   ANDROID_JAR       platforms/android-XX/android.jar (compile SDK >= 34)
#   APKTOOL_JAR       apktool jar
# Signing env (passwords are passed to apksigner via env:, never on the command line):
#   SIGN_KEYSTORE, SIGN_KEY_ALIAS, SIGN_KEYSTORE_PASS, SIGN_KEY_PASS
# Optional: VERSION_CODE (default 2), OUT (default dist/GRIT-Notch-Ring.apk), WORK (default build/)
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC_APK="$REPO/GRIT-AXIOM-Theme.apk"
WORK="${WORK:-$REPO/build}"
OUT="${OUT:-$REPO/dist/GRIT-Notch-Ring.apk}"
VERSION_CODE="${VERSION_CODE:-2}"
JS_REL="assets/public/assets/index-grit-axiom-polish.js"
: "${BUILD_TOOLS:?}" "${ANDROID_JAR:?}" "${APKTOOL_JAR:?}"
: "${SIGN_KEYSTORE:?}" "${SIGN_KEY_ALIAS:?}" "${SIGN_KEYSTORE_PASS:?}" "${SIGN_KEY_PASS:?}"

rm -rf "$WORK" && mkdir -p "$WORK"/{fw,stubs,classes,dex} "$(dirname "$OUT")"
apktool() { java -jar "$APKTOOL_JAR" "$@"; }

echo "==> Decode original APK"
apktool d -f -p "$WORK/fw" -o "$WORK/decoded" "$SRC_APK" >/dev/null

echo "==> Patch manifest, MainActivity registration, versionCode"
python3 "$REPO/build-tools/patch_decoded.py" "$WORK/decoded" "$VERSION_CODE"

echo "==> Patch themed JS bundle (settings toggle + timer sync hook)"
cp "$WORK/decoded/$JS_REL" "$WORK/bundle.js"
python3 "$REPO/patch_bundle.py" "$WORK/bundle.js"
node "$REPO/build-tools/verify_js.mjs" "$WORK/bundle.js"
cp "$WORK/bundle.js" "$WORK/decoded/$JS_REL"

echo "==> Rebuild manifest + MainActivity dex with apktool"
apktool b -p "$WORK/fw" -o "$WORK/rebuilt.apk" "$WORK/decoded" >/dev/null

echo "==> Compile NotchRingPlugin/NotchRingService"
javac -nowarn -Xlint:-options --release 11 -d "$WORK/stubs" -cp "$ANDROID_JAR" $(find "$REPO/build-tools/stubs" -name '*.java')
javac -Xlint:-options -Xlint:-deprecation --release 11 -d "$WORK/classes" -cp "$ANDROID_JAR:$WORK/stubs" \
  "$REPO/NotchRingPlugin.java" "$REPO/NotchRingService.java"
"$BUILD_TOOLS/d8" --release --min-api 24 --lib "$ANDROID_JAR" --classpath "$WORK/stubs" \
  --output "$WORK/dex" $(find "$WORK/classes" -name '*.class')
[ "$(ls "$WORK/dex")" = "classes.dex" ] || { echo "unexpected d8 output"; exit 1; }

echo "==> Assemble from original archive"
python3 "$REPO/build-tools/assemble.py" "$SRC_APK" "$WORK/rebuilt.apk" "$WORK/bundle.js" "$WORK/dex/classes.dex" "$WORK/unsigned.apk"

echo "==> Verify manifest resource IDs match the original resources.arsc"
"$BUILD_TOOLS/aapt2" dump xmltree --file AndroidManifest.xml "$SRC_APK" > "$WORK/manifest.orig.txt"
"$BUILD_TOOLS/aapt2" dump xmltree --file AndroidManifest.xml "$WORK/unsigned.apk" > "$WORK/manifest.new.txt"
python3 - "$WORK/manifest.orig.txt" "$WORK/manifest.new.txt" <<'PY'
import re, sys
orig, new = (open(p).read() for p in sys.argv[1:3])
ids = lambda s: set(re.findall(r"@0x7f[0-9a-f]{6}", s))
if not ids(new) <= ids(orig):
    sys.exit(f"manifest references new resource ids: {sorted(ids(new) - ids(orig))}")
norm = lambda s: [re.sub(r"\s*\(line=\d+\)", "", l.strip()) for l in s.splitlines()
                  if "versionCode" not in l and "platformBuild" not in l]
missing = [l for l in norm(orig) if l not in set(norm(new))]
if missing:
    sys.exit("manifest lost original entries:\n" + "\n".join(missing[:20]))
for needle in ("com.grit.app.NotchRingService", "SYSTEM_ALERT_WINDOW", "FOREGROUND_SERVICE_SPECIAL_USE",
               "PROPERTY_SPECIAL_USE_FGS_SUBTYPE", "com.grit.app.DistractionBlocker"):
    if needle not in new:
        sys.exit(f"manifest missing {needle}")
print("manifest check: original entries preserved, resource ids unchanged")
PY

echo "==> Align and sign"
"$BUILD_TOOLS/zipalign" -P 16 -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
"$BUILD_TOOLS/apksigner" sign --ks "$SIGN_KEYSTORE" --ks-key-alias "$SIGN_KEY_ALIAS" \
  --ks-pass env:SIGN_KEYSTORE_PASS --key-pass env:SIGN_KEY_PASS \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT" "$WORK/aligned.apk"

echo "==> Verify"
"$BUILD_TOOLS/zipalign" -c -P 16 4 "$OUT"
"$BUILD_TOOLS/apksigner" verify --print-certs "$OUT" 2>/dev/null | grep -E "Signer #1 certificate (DN|SHA-256)"
"$BUILD_TOOLS/aapt2" dump badging "$OUT" | grep -E "^package:|NotchRing|SYSTEM_ALERT|FOREGROUND" || true
"$BUILD_TOOLS/dexdump" -f "$WORK/dex/classes.dex" >/dev/null
python3 - "$SRC_APK" "$OUT" <<'PY'
import sys, zipfile
a, b = (zipfile.ZipFile(p) for p in sys.argv[1:3])
bad = b.testzip()
if bad: sys.exit(f"corrupt entry {bad}")
missing = set(a.namelist()) - set(b.namelist())
if missing: sys.exit(f"entries missing: {sorted(missing)[:10]}")
changed = sorted(n for n in a.namelist() if a.read(n) != b.read(n))
print("entries changed vs original:", changed)
print("entries added:", sorted(n for n in set(b.namelist()) - set(a.namelist()) if not n.startswith("META-INF/")))
PY
echo "Built $OUT"
