#!/usr/bin/env bash
# Run Robolectric tests against classes taken from the BUILT APK (dist/GRIT-Notch-Ring.apk):
# the patched DistractionBlocker (Reels/Shorts blocker + App Limits hooks) and the new
# AppLimits classes, converted back from dex. Requires DEX2JAR, ANDROID_JAR and JAVA_HOME (JDK 17).
set -euo pipefail
REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK="${APK:-$REPO/dist/GRIT-Notch-Ring.apk}"
: "${DEX2JAR:?}" "${ANDROID_JAR:?}" "${JAVA_HOME:?JAVA_HOME must point to a JDK 17}"
LIBS="$REPO/build/test-libs"; rm -rf "$LIBS" && mkdir -p "$LIBS/dex" "$LIBS/x"
(cd "$LIBS/dex" && unzip -q -o "$APK" 'classes*.dex')
# Only the dex files holding com/grit/app classes (blocker, feature classes).
for f in "$LIBS"/dex/*.dex; do
  if grep -q "Lcom/grit/app/\(DistractionBlocker\|AppLimits\);" "$f"; then
    "$DEX2JAR/d2j-dex2jar.sh" -f -o "${f%.dex}.jar" "$f" >/dev/null 2>&1
    (cd "$LIBS/x" && unzip -q -o "${f%.dex}.jar" 'com/grit/app/*')
  fi
done
rm -f "$LIBS"/x/com/grit/app/R*.class
(cd "$LIBS/x" && jar cf "$LIBS/apk-classes.jar" com)
aar() { # group/path artifact version
  curl -fsSL -o "$LIBS/$2.aar" "https://dl.google.com/dl/android/maven2/$1/$2/$3/$2-$3.aar"
  unzip -q -o -p "$LIBS/$2.aar" classes.jar > "$LIBS/$2-$3.jar"; }
cp "$ANDROID_JAR" "$LIBS/android.jar"
aar androidx/test monitor 1.7.2
aar androidx/test/espresso espresso-idling-resource 3.6.1
ls "$LIBS/x/com/grit/app" | sed 's/^/  test class: /'
cd "$REPO/tests/robolectric" && mvn -q -B -Dtest.jvm="$JAVA_HOME/bin/java" ${TEST_HOME:+-Dtest.home="$TEST_HOME"} test
