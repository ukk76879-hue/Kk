# GRIT AXIOM — system-wide focus ring (source integration patch)

This is a source patch, **not an APK**. It is tailored to the GRIT-AXIOM-Theme.apk Capacitor bundle. It needs an Android Gradle/Capacitor build with compile SDK 34 or newer. The native source has not been compiled or device-tested here.

1. Back up the original project. Copy both Java files to android/app/src/main/java/com/grit/app/.
2. Merge the manifest additions below into the actual AndroidManifest.xml (do not overwrite it):

```xml
<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
<!-- Inside application: -->
<service android:name=".NotchRingService" android:exported="false" android:foregroundServiceType="specialUse">
  <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="User-enabled live focus timer progress ring around display camera cutout" />
</service>
```

3. Register `NotchRingPlugin.class` in the existing Capacitor MainActivity `onCreate` before `super.onCreate(savedInstanceState)` using `registerPlugin(NotchRingPlugin.class);`. Preserve other registrations. Do not change the existing accessibility blocker service.
4. Run `python patch_bundle.py PATH_TO/index-grit-axiom-polish.js` against the exact themed bundle (guarded against unexpected version). Copy it to the built web assets as appropriate. If rebuilding the original frontend from React sources, port the included hook and settings component to source instead of patching a different minified bundle. Keep the existing blocker settings and timer persistence logic.
5. Build and sign using the original signing key if available. Test installation and opt-in permission flow, start/pause/resume/stop, completion, home/Chrome/YouTube, portrait rotation, lock screen, permission revocation, and blocker regressions. Do not claim device verification before performing it.

## Implementation notes
- Uses existing timer record's `targetSeconds`, `baselineSeconds`, `accumulatedSeconds`, and `runStartedAt`. It never writes timer or blocker state.
- Native foreground service updates independently of WebView, with an ongoing notification. It calculates progress against elapsed realtime after initial sync, and shuts down at completion. A service kill/force stop requires reopening the app to re-sync. Android can restrict visibility over status bar, security-sensitive screens, some fullscreen apps, or OEM-specific cutouts; actual positioning requires device testing. No ring is drawn if no suitable cutout is reported, or in landscape. This implementation targets Android 11+ for cutout detection.
- Colors: violet while running, amber while paused, green at completion when native service reaches the target first. The existing timer is authoritative and may clear the ring before green is seen. No constant 60 FPS animations; 250ms redraws while running, 1s while paused. Permission is optional, disabled by default, and separate from accessibility.

## Binary patch build (no source rebuild)

`build-tools/build.sh` patches `GRIT-AXIOM-Theme.apk` in place and outputs `GRIT-Notch-Ring.apk`:

- Decodes the APK with apktool. Merges the permissions and `NotchRingService` above into the manifest, adds `registerPlugin(NotchRingPlugin.class)` before `super.onCreate` in `MainActivity`, and bumps `versionCode` to 2.
- Runs `patch_bundle.py` on `index-grit-axiom-polish.js` and checks the result with `verify_js.mjs`, which confirms the module parses and the injected code binds to the bundle's Capacitor and React variables.
- Compiles both Java files against android.jar plus signature-matched Capacitor stubs in `build-tools/stubs/`, which are never packaged. d8 turns them into `classes11.dex`.
- Rebuilds the APK from the original archive. Only `AndroidManifest.xml`, `classes8.dex` (MainActivity) and the JS bundle are replaced, and `classes11.dex` is added. `resources.arsc`, the themes, the blocker and every other entry stay byte-identical. The script then checks that the manifest resource IDs are unchanged, zipaligns the APK, signs it (v1, v2 and v3) and verifies it.

CI: `.github/workflows/build-notch-ring.yml` uploads the artifact `GRIT-Notch-Ring`. Set the repository secrets `GRIT_KEYSTORE_BASE64`, `GRIT_KEYSTORE_PASSWORD`, `GRIT_KEY_ALIAS` and `GRIT_KEY_PASSWORD` to sign with a persistent key. Without them, CI signs with a throwaway key.

Signing: the original APK is signed v2-only by `CN=GRIT AXIOM visual test build` (cert SHA-256 `4497…528a`). That private key is not in this repository, so no build can install over the original APK as an update. Android requires uninstalling first, and uninstalling erases the app's stored data. The original build has `debuggable="true"`, so you can back up the data first with `adb exec-out run-as com.grit.app tar c .` and restore it after installing.
