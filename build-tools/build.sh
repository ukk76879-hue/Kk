#!/usr/bin/env bash
# Patch GRIT-AXIOM-Theme.apk with the floating focus pill and independent App Limits,
# then compile, align and sign it. Original dex/resources are kept byte-identical except
# for the dex files whose classes are patched (MainActivity, DistractionBlocker).
#
# Required env:
#   BUILD_TOOLS       Android build-tools dir (d8, zipalign, apksigner, aapt2)
#   ANDROID_JAR       platforms/android-XX/android.jar (compile SDK >= 34)
#   APKTOOL_JAR       apktool jar
#   DEX2JAR           dex-tools dir (d2j-dex2jar.sh): the APK's own Capacitor/AndroidX
#                     classes become the compile classpath, so no API stubs are used.
# Signing env (passwords are passed to apksigner via env:, never on the command line):
#   SIGN_KEYSTORE, SIGN_KEY_ALIAS, SIGN_KEYSTORE_PASS, SIGN_KEY_PASS
# Optional: VERSION_CODE (default 6), OUT (default dist/GRIT-Notch-Ring.apk), WORK (default build/)
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC_APK="$REPO/GRIT-AXIOM-Theme.apk"
WORK="${WORK:-$REPO/build}"
OUT="${OUT:-$REPO/dist/GRIT-Notch-Ring.apk}"
VERSION_CODE="${VERSION_CODE:-6}"
JS_REL="assets/public/assets/index-grit-axiom-polish.js"
: "${BUILD_TOOLS:?}" "${ANDROID_JAR:?}" "${APKTOOL_JAR:?}" "${DEX2JAR:?}"
: "${SIGN_KEYSTORE:?}" "${SIGN_KEY_ALIAS:?}" "${SIGN_KEYSTORE_PASS:?}" "${SIGN_KEY_PASS:?}"

rm -rf "$WORK" && mkdir -p "$WORK"/{fw,cp,classes,dex} "$(dirname "$OUT")"
apktool() { java -jar "$APKTOOL_JAR" "$@"; }
smali_sums() { (cd "$WORK/decoded" && for d in smali*; do echo "$d $(find "$d" -type f -name '*.smali' | sort | xargs cat | sha256sum | cut -c1-16)"; done); }

echo "==> Decode original APK"
apktool d -f -p "$WORK/fw" -o "$WORK/decoded" "$SRC_APK" >/dev/null
smali_sums > "$WORK/smali.before"

echo "==> Native integration: focus pill (manifest, MainActivity, versionCode)"
python3 "$REPO/build-tools/patch_decoded.py" "$WORK/decoded" "$VERSION_CODE"
echo "==> Native integration: App Limits (usage permission, queries, plugin, blocker lifecycle)"
python3 "$REPO/app-limits/integrate_decoded.py" "$WORK/decoded"
python3 "$REPO/app-limits/integrate_decoded.py" "$WORK/decoded" >/dev/null   # idempotency check
grep -q 'AppLimits;->attach' "$WORK/decoded"/smali*/com/grit/app/DistractionBlocker.smali
grep -q 'AppLimits;->detach' "$WORK/decoded"/smali*/com/grit/app/DistractionBlocker.smali

echo "==> Web bundle: focus pill + App Limits UI"
python3 "$REPO/patch_bundle.py" "$WORK/decoded/$JS_REL"
python3 "$REPO/build-tools/apply_app_limits_axiom.py" "$WORK/decoded"
python3 "$REPO/build-tools/apply_app_limits_axiom.py" "$WORK/decoded" >/dev/null # idempotency check
node "$REPO/build-tools/verify_js.mjs" "$WORK/decoded/$JS_REL"

smali_sums > "$WORK/smali.after"
CHANGED_DEX=$({ diff "$WORK/smali.before" "$WORK/smali.after" || true; } | sed -n 's/^> smali_\{0,1\}\([a-z0-9]*\) .*/\1/p' | sed 's/^$/classes/;s/^smali$/classes/' | sed 's/$/.dex/' | tr '\n' ' ')
echo "patched dex: $CHANGED_DEX"

echo "==> Rebuild manifest + patched smali with apktool"
apktool b -p "$WORK/fw" -o "$WORK/rebuilt.apk" "$WORK/decoded" >/dev/null

echo "==> Compile native classes against the APK's own libraries"
(cd "$WORK/cp" && unzip -q -o "$SRC_APK" 'classes*.dex' && for f in classes*.dex; do
  "$DEX2JAR/d2j-dex2jar.sh" -f -o "${f%.dex}.jar" "$f" >/dev/null 2>&1; rm "$f"; done)
CP="$ANDROID_JAR:$(ls "$WORK"/cp/*.jar | tr '\n' ':')"
javac -Xlint:-options -Xlint:-deprecation -Xlint:-removal --release 11 -d "$WORK/classes" -cp "$CP" \
  "$REPO/NotchRingPlugin.java" "$REPO/NotchRingService.java" \
  "$REPO/app-limits/native/com/grit/app/AppLimits.java" "$REPO/app-limits/native/com/grit/app/AppLimitsPlugin.java"
# Only the new feature classes are dexed; Capacitor/AndroidX stay as classpath (not packaged).
"$BUILD_TOOLS/d8" --release --min-api 24 --lib "$ANDROID_JAR" $(printf -- '--classpath %s ' "$WORK"/cp/*.jar) \
  --output "$WORK/dex" $(find "$WORK/classes" -name '*.class')
[ "$(ls "$WORK/dex")" = "classes.dex" ] || { echo "unexpected d8 output"; exit 1; }
"$BUILD_TOOLS/dexdump" "$WORK/dex/classes.dex" | sed -n "s/.*Class descriptor  : 'L\(.*\);'/\1/p" | tee "$WORK/new-classes.txt"
for c in com/grit/app/NotchRingPlugin com/grit/app/NotchRingService com/grit/app/AppLimits com/grit/app/AppLimitsPlugin; do
  grep -qx "$c" "$WORK/new-classes.txt" || { echo "missing $c in new dex"; exit 1; }; done
grep -v '^com/grit/app/' "$WORK/new-classes.txt" && { echo "non-feature classes leaked into new dex"; exit 1; } || true

echo "==> Assemble from original archive"
python3 "$REPO/build-tools/assemble.py" "$SRC_APK" "$WORK/rebuilt.apk" "$WORK/decoded" "$WORK/dex/classes.dex" "$WORK/unsigned.apk" $CHANGED_DEX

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
               "PROPERTY_SPECIAL_USE_FGS_SUBTYPE", "com.grit.app.DistractionBlocker", "PACKAGE_USAGE_STATS",
               "E: queries", "android.intent.category.HOME"):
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
"$BUILD_TOOLS/aapt2" dump badging "$OUT" | grep -E "^package:|SYSTEM_ALERT|FOREGROUND|USAGE_STATS" || true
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
