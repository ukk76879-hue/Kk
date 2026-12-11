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
