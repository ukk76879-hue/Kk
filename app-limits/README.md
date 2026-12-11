# GRIT Pearl — App Limits integration

Native source + Shield UI merge patch. This is **not an installable APK**. It is based on GRIT-Pearl-Layout.apk (Capacitor, package com.grit.app). Use the final Kiro notch-ring build as the base, if available. The original Reels/Shorts detection methods, timer, notifications, commitments, settings and app storage are not replaced.

## What is included
- AppLimits.java: local per-package limits, foreground usage-event accounting, daily reset, five-minute toast, return to home on reaching a limit. Shares the existing DistractionBlocker service; dynamically expands its original Instagram/YouTube package filter to include selected apps. No second accessibility service or overlay permission for limits.
- AppLimitsPlugin.java: Capacitor bridge for installed launcher-app selection, usage stats, independent limits, permission flows, removal and reset-hour sync. Limits stored locally in SharedPreferences. Essential packages (GRIT, home, Android Settings, default dialer, system UI, installers and permission controllers) excluded. Review additional OEM-specific essential apps during integration testing.
- app-limits-ui.js, app-limits.css: Shield section with independent hours/minutes, progress bars, search, edit, enable/disable, remove and explicit permission/status messages. Uses Pearl theme tokens and keeps existing blocker switches.
- apply_app_limits.py: guarded web-bundle patch. Run only after Pearl Layout UI has been applied. Does not overwrite the complete bundle. If anchors differ, adapt changes manually to the current source/bundle; preserve the notch ring.
- integrate_decoded.py: guarded APKTool decoded project patch. Merges manifest permission/launcher queries, plugin registration and lifecycle hooks only. Does not add the compiled classes: that is a separate mandatory step.

## Source project build (preferred)
1. Use current GRIT project including the notch-ring changes. Back up its APK and source.
2. Copy both native Java files under android/app/src/main/java/com/grit/app. Merge manifest-fragment.xml into AndroidManifest.xml. Keep existing service and notification declarations.
3. In existing DistractionBlocker.onServiceConnected(), call AppLimits.attach(this) after super; in onDestroy(), call AppLimits.detach(this) before super. Add overrides only if missing. Preserve all existing methods and event detection.
4. Register AppLimitsPlugin.class in MainActivity before super.onCreate (or add plugin class to assets/capacitor.plugins.json, not both). Keep the notch plugin and existing redirect plugin registered.
5. Run the existing web build and Capacitor sync, then apply any pending Pearl Layout patch, then run `python apply_app_limits.py <path-to-project-or-built-web-assets>`. Avoid running sync again if it would overwrite patched built assets. For original React source, port UI and the reset-hour effect instead of patching unknown minified anchors. The exact original bundle anchors were verified against GRIT-Pearl-Layout.apk.
6. Assemble the Android APK with the project's actual Android SDK and Capacitor dependencies. Use Android 9+ for App Limits accounting (existing app's minSdk may differ). Keep the rest of the app working on supported versions. Sign with the installed build's original key to install as an update; increment versionCode if necessary. Never expose the private signing key.

## Existing APK-only workflow (Kiro)
1. Decode the final APK using APKTool. Apply Pearl Layout first if needed; apply_app_limits.py to the decoded directory. Run integrate_decoded.py on that directory.
2. Compile the two Java classes against the actual Android SDK and compatible Capacitor Android library (prefer the original project's matching Capacitor version; do not invent API stubs for production). D8 must include generated lambda/desugared classes. Disassemble the resulting new DEX with baksmali and add it in a new smali_classesN directory; do not replace original DEX classes. Include only the new feature classes, not duplicate Capacitor or framework classes. Confirm AppLimitsPlugin and all its generated classes are present.
3. Rebuild with APKTool, zipalign, and apksigner. Use the same signing key as the installed APK. If missing, inform user about signature mismatch and data implications; do not silently uninstall.

## Test before shipping
- Grant usage access and existing GRIT accessibility permission. Check explicit missing-permission messages and safe behavior when either is revoked.
- Choose two distinct installed apps, set different 1- and 2-minute limits, switch between them, leave GRIT, confirm foreground-only accounting and automatic HOME action after expiry. Test reopening the exhausted app, editing/disabling/removing its limit, and no effect on unselected apps.
- Check screen-off/lock, reboot and daily reset (including changed Daily Refresh hour). Verify warnings and usage history persistence. Android event latency, OEM restrictions, multiple resumed activities/split-screen and usage-history retention may affect accuracy. The service polls at roughly 3s intervals while connected; enforcement is not instantaneous and is not guaranteed if Android kills the service or restricts events. This is a cooperative self-control tool, not a tamper-proof parental control.
- Test original Reels and Shorts switches, all native timer/reminder behavior, dark/light theme, progress pages and notch ring. Ensure the original accessibility service package filtering returns to normal when limits are disabled.

## Verification performed here
- Applied web patch twice to the actual GRIT-Pearl-Layout.apk extracted web assets; Node syntax validation passed, and the patch was idempotent.
- Native integration script tested twice with a representative decoded manifest, actual plugin list and representative blocker lifecycle smali. Not tested against an APKTool decode (tool unavailable here).
- Java source is not compiled or Android-device tested. Android SDK, D8 and APKTool are not installed in this environment. There is no new APK. Native compile errors, permission behavior and OEM compatibility must be verified by the build agent before delivering an installable file.
