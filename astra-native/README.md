# Astra Native 2.0 — foundation and migration handoff

## Phase 2 status (built)
- All screens recreated natively in Compose (no WebView): onboarding, Today, Lens (timer), Commitments, New commitment, Commitment detail, Progress, Shield, Settings. Cards, status pills, focus lenses (water and Pearl ring), inline confirmations, accordions, select bottom sheets, wheel time pickers, platform date picker, toggles, toasts and the compact/standard/detailed Progress layouts.
- Business logic is a line-for-line Kotlin port of the bundle (`data/Logic.kt`, `data/AstraStore.kt`): same validation messages, timer start/pause/resume/stop, 1 s tick with auto-completion and capped time, day status, summaries, daily refresh hour, completion sound/vibration. The preview keeps its own local data with the original field names; it does not read or change the installed app's data (Phase 4 migration).
- Local appearance prefs (`grit_premium_appearance_v1`, `grit_progress_display_v1`, `grit_user_name`, `grit_theme_cache`) are honoured: Fluid animations/intensity drive motion, Haptic feedback drives the light tap haptic, Celebration effects drive the completion burst.
- Fixed header and bottom nav; each route scrolls independently and keeps its scroll position in history. Layouts widen on tablets (Today status card, two-column detail/progress).
- Cold-only 2 s launch kept; never replayed from recents or resume.
- **Not connected (labelled "NOT CONNECTED" in the UI):** Instagram/YouTube blockers, per-app limits, focus pill overlay, reminder scheduling + notification permission, test reminder, glass navigation. These need the native services in Phase 3.
- Not tested on a device.

## Phase 1 status (built)
- Builds with JDK 17, Android SDK 35 (build-tools 35.0.0), Gradle 8.9 wrapper, AGP 8.7.2, Kotlin 2.1.0, Compose BOM 2024.12.01: `./gradlew :app:assembleDebug :app:lintDebug` (0 lint errors). CI: `.github/workflows/build-astra-native.yml`.
- Preview package `com.grit.app.nativepreview`, debug-signed. It installs beside the working app (`com.grit.app`) and cannot replace it or touch its data.
- Design tokens (`ui/AstraTokens.kt`) are the effective CSS custom properties of the installed bundle, light and dark. Real Fraunces/Inter fonts (`FONTS.md`). Icons are the app's own SVG paths.
- Cold-only launch (`ui/AstraLaunch.kt`): 2 s hold, star turns 360° (cubic-bezier .4,0,.2,1), linear progress fill, wordmark/tagline entry, 200 ms fade, touches blocked. Runs once per process; never on resume, recents to a live process, rotation or recreation; leaving mid-animation dismisses it. System "Remove animations" = static frame, same hold, no fade. Android 12+ system splash matches the launch colour with no icon.
- Shell (`ui/AstraShell.kt`): fixed header (star + wordmark, Daylight/Deep toggle saved locally, Settings), floating bottom nav (Today, Commitments, Progress, Shield) with sliding indicator, press scale, safe-area insets, Back handling. Every screen is a labelled "not migrated" placeholder with no fake data.
- Not done (Phase 2+): all features, data migration, native sheets, haptics, the app's own Motion setting, glass. Not tested on a device.

**Status: source-only prototype, NOT a complete app or an installable APK.** The existing Astra Cold Launch APK was inspected without modifying it. This separate Kotlin/Compose project implements only a native brand/splash foundation, system-based light/dark colors and an explicit preview screen. It has not been compiled here (Android SDK and Gradle absent). Generic system serif is a temporary stand-in for the existing Fraunces wordmark. No native blockers, commitments, timers, profile, limits, ring or glass are claimed implemented here. No private signing material is included.

## Build in Kiro / Android Studio
Install JDK 17, Android SDK 35, Gradle 8.9. The pinned dependencies are a proposed starting configuration, not a verified build. Generate the wrapper using installed Gradle: `gradle wrapper --gradle-version 8.9`. Run `./gradlew :app:assembleDebug` (Windows: `gradlew.bat :app:assembleDebug`). Resolve actual dependency/build errors. The preview ID is `com.grit.app.nativepreview`, deliberately distinct from the working `com.grit.app` so testing cannot replace or erase it. Do not change the installed application until feature parity is verified.

## Reference material
- `reference/` contains inspected APK metadata and extracted web source/bundles (not original React source; not embedded in the new app). Existing binary fonts not exported; obtain original project assets from the owner.
- `reference/patches/` contains earlier App Limits and notch-ring source patches; they are references, not proven identical to the final installed implementations.
- Original baseline: Astra-Cold-Launch.apk already in owner's Google Drive. Use the original complete Android project from Kiro/GitHub if available.

## Next implementation order
1. Establish working Compose project and build. Implement exact Astra design tokens, real Fraunces assets from existing project, cold-only splash, fixed header/nav and native sheets. Respect reduced motion; no animated splash on ordinary resume. Verify cold launch, recreation and return from recents.
2. Port existing Today, Commitments, Progress, Shield, Settings, and onboarding from the actual source; do not invent the proposed profile feature. Native screens must use original behavior and real data. Preserve compact graph controls, saved settings, haptics, daily refresh, reminders and timer semantics.
3. Reuse the existing native Android services, removing only Capacitor bridges after equivalent Kotlin interfaces work. Preserve Instagram/YouTube blockers, one accessibility service, per-app limits, overlay permissions, notch-ring lifetime and foreground-service behavior. Inspect actual source/DEX rather than relying on older patches alone.
4. Migrate the existing WebView IndexedDB `the-architect` version 1 stores `commitments`, `dayRecords`, `timerState`, `settings`; migrate localStorage settings and SharedPreferences after checking actual formats. Use a transactional import with schema validation, counts, idempotence and rollback; do not wipe original data. A temporary WebView migration bridge may be needed, not for UI rendering. Room and DataStore are proposed targets, not mandatory rewrites of functioning native storage.
5. Genuine Kyant0 Compose glass, after baseline parity and build verification. Lite default; Full/Off optional. No fake effects or heavy rendering. Profile page is not approved as part of migration; defer it.
6. Test exact parity, performance and battery, then release with original package ID and original signing key, verified certificate and versionCode greater than installed. Never publish signing secrets. Keep the original build as backup.

## Acceptance
No missing features, no fake data, no destructive migration, and no claims of on-device testing until performed. Test fresh installation, existing-data update, reboots, permissions denied/revoked, app limits reset, simultaneous blocker enforcement, notch overlay and notifications. Benchmark scroll, popup, keyboard and startup on actual Android hardware.
