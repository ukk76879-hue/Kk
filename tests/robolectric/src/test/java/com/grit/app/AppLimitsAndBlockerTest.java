package com.grit.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.AppOpsManager;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;
import org.robolectric.RuntimeEnvironment;
import java.util.*;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAccessibilityService;
import org.robolectric.shadows.ShadowToast;

/**
 * Exercises the classes extracted from the built APK: App Limits accounting/enforcement through
 * the shared DistractionBlocker accessibility service, and the original Reels/Shorts blocking.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, shadows = {ServiceInfoShadow.class, ViewIdLookupShadow.class})
public class AppLimitsAndBlockerTest {
    static final String A = "com.example.alpha", B = "com.example.beta", C = "com.example.unlimited";
    static final String HOME_APP = "com.example.launcher";
    static final String INSTAGRAM = "com.instagram.android", YOUTUBE = "com.google.android.youtube";
    static final int GLOBAL_BACK = AccessibilityService.GLOBAL_ACTION_BACK, GLOBAL_HOME = AccessibilityService.GLOBAL_ACTION_HOME;

    Context ctx;
    UsageStatsManager usm;
    long now;

    /** The shipped blocker with a controllable foreground window (the only test seam). */
    public static class TestBlocker extends DistractionBlocker {
        volatile AccessibilityNodeInfo root;
        @Override public AccessibilityNodeInfo getRootInActiveWindow() { return root == null ? null : AccessibilityNodeInfo.obtain(root); }
        void connect() throws Exception {
            java.lang.reflect.Method m = DistractionBlocker.class.getDeclaredMethod("onServiceConnected");
            m.setAccessible(true); m.invoke(this);
        }
        List<Integer> actions() { return ((ShadowAccessibilityService) org.robolectric.shadow.api.Shadow.extract(this)).getGlobalActionsPerformed(); }
    }

    @Before public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
        now = System.currentTimeMillis();
        for (String p : new String[] {A, B, C, INSTAGRAM, YOUTUBE}) addLauncherApp(p);
        addHomeApp(HOME_APP);
        // Day boundary 1-2h in the past so the test never straddles a reset.
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        AppLimits.prefs(ctx).edit().clear().putInt("resetHour", (hour + 23) % 24).commit();
        grantUsageAccess(true);
    }

    @After public void tearDown() { AppLimits.prefs(ctx).edit().clear().commit(); }

    // ---------- helpers ----------
    void addLauncherApp(String pkg) {
        ComponentName cn = new ComponentName(pkg, pkg + ".Main");
        shadowOf(ctx.getPackageManager()).addActivityIfNotPresent(cn);
        IntentFilter f = new IntentFilter(Intent.ACTION_MAIN); f.addCategory(Intent.CATEGORY_LAUNCHER);
        shadowOf(ctx.getPackageManager()).addIntentFilterForActivity(cn, f);
    }
    void addHomeApp(String pkg) {
        ComponentName cn = new ComponentName(pkg, pkg + ".Home");
        shadowOf(ctx.getPackageManager()).addActivityIfNotPresent(cn);
        IntentFilter f = new IntentFilter(Intent.ACTION_MAIN); f.addCategory(Intent.CATEGORY_HOME); f.addCategory(Intent.CATEGORY_LAUNCHER);
        shadowOf(ctx.getPackageManager()).addIntentFilterForActivity(cn, f);
    }
    void grantUsageAccess(boolean on) {
        AppOpsManager ops = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName(),
            on ? AppOpsManager.MODE_ALLOWED : AppOpsManager.MODE_IGNORED);
    }
    void event(String pkg, long secondsAgo, int type) {
        shadowOf(usm).addEvent(pkg, now - secondsAgo * 1000L, type);
    }
    static AccessibilityNodeInfo window(String pkg) {
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(); n.setPackageName(pkg); n.setVisibleToUser(true); return n;
    }
    static AccessibilityNodeInfo windowWithView(String pkg, String viewId) {
        AccessibilityNodeInfo root = window(pkg), child = AccessibilityNodeInfo.obtain();
        child.setPackageName(pkg); child.setViewIdResourceName(viewId); child.setVisibleToUser(true);
        shadowOf(root).addChild(child);
        return root;
    }
    /**
     * Robolectric's uptime clock starts near 0; the blocker debounces BACK by 200ms (Instagram) /
     * 750ms (YouTube) since lastBack=0, as on a device where uptime is large. Advance it.
     */
    static void advanceUptime() { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); }
    /** Lets the 3s fixed-delay scheduler, the worker thread and main-looper posts run. */
    static void pump(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); }
        shadowOf(Looper.getMainLooper()).idle();
    }
    TestBlocker connectedBlocker(String foreground) throws Exception {
        TestBlocker s = Robolectric.setupService(TestBlocker.class);
        AccessibilityServiceInfo info = new AccessibilityServiceInfo();
        info.packageNames = new String[] {INSTAGRAM, YOUTUBE};
        s.setServiceInfo(info);   // what res/xml/grit_instagram_blocker.xml declares
        s.root = window(foreground);
        s.connect();
        return s;
    }

    // ---------- storage, eligibility, accounting ----------
    @Test public void limitsAreStoredPerAppAndValidated() throws Exception {
        AppLimits.put(ctx, A, 1, true);
        AppLimits.put(ctx, B, 2, true);
        assertEquals(1, AppLimits.limits(ctx).getJSONObject(A).getInt("minutes"));
        assertEquals(2, AppLimits.limits(ctx).getJSONObject(B).getInt("minutes"));
        AppLimits.put(ctx, A, 45, false);  // editing A leaves B untouched
        assertEquals(45, AppLimits.limits(ctx).getJSONObject(A).getInt("minutes"));
        assertFalse(AppLimits.limits(ctx).getJSONObject(A).getBoolean("enabled"));
        assertEquals(2, AppLimits.limits(ctx).getJSONObject(B).getInt("minutes"));
        AppLimits.remove(ctx, A);
        assertFalse(AppLimits.limits(ctx).has(A));
        assertTrue(AppLimits.limits(ctx).has(B));
        for (int bad : new int[] {0, 1441}) {
            try { AppLimits.put(ctx, B, bad, true); fail("accepted " + bad); } catch (IllegalArgumentException expected) {}
        }
    }

    @Test public void essentialAppsAreNotEligible() {
        assertTrue(AppLimits.eligible(ctx, A));
        assertFalse("GRIT itself", AppLimits.eligible(ctx, ctx.getPackageName()));
        assertFalse("home launcher", AppLimits.eligible(ctx, HOME_APP));
        assertFalse("settings", AppLimits.eligible(ctx, "com.android.settings"));
        assertFalse("system ui", AppLimits.eligible(ctx, "com.android.systemui"));
        assertFalse("not installed", AppLimits.eligible(ctx, "com.example.missing"));
        try { AppLimits.put(ctx, HOME_APP, 10, true); fail("home app accepted"); } catch (Exception expected) {}
    }

    @Test public void usageIsForegroundOnlyAndIndependentPerApp() {
        event(A, 600, UsageEvents.Event.ACTIVITY_RESUMED);  // A: 600..480 = 120s
        event(A, 480, UsageEvents.Event.ACTIVITY_PAUSED);
        event(C, 480, UsageEvents.Event.ACTIVITY_RESUMED);  // C (no limit): 480..300
        event(C, 300, UsageEvents.Event.ACTIVITY_PAUSED);
        event(B, 300, UsageEvents.Event.ACTIVITY_RESUMED);  // B: 300..240 = 60s, then screen off 240..120
        event("android", 240, UsageEvents.Event.SCREEN_NON_INTERACTIVE);
        event("android", 120, UsageEvents.Event.SCREEN_INTERACTIVE);  // B visible again 120..0 = 120s
        Map<String, Long> u = AppLimits.usage(ctx, new HashSet<>(Arrays.asList(A, B)), now);
        assertEquals(120_000L, (long) u.get(A));
        assertEquals(180_000L, (long) u.get(B));
        assertFalse("unselected app not counted", u.containsKey(C));
        assertTrue("B is the active app", u.containsKey("@active:" + B));
        assertFalse(u.containsKey("@active:" + A));
    }

    @Test public void usageBeforeDailyResetIsIgnored() {
        long dayStart = AppLimits.dayStart(ctx, now);
        shadowOf(usm).addEvent(A, dayStart - 600_000L, UsageEvents.Event.ACTIVITY_RESUMED);  // started 10 min before reset
        shadowOf(usm).addEvent(A, dayStart + 60_000L, UsageEvents.Event.ACTIVITY_PAUSED);    // ended 60s after reset
        assertEquals(60_000L, (long) AppLimits.usage(ctx, Collections.singleton(A), now).get(A));
    }

    @Test public void resetHourIsHonoured() {
        AppLimits.prefs(ctx).edit().putInt("resetHour", 5).commit();
        Calendar c = Calendar.getInstance(); c.set(2026, Calendar.DECEMBER, 11, 4, 30, 0);
        Calendar expected = Calendar.getInstance(); expected.setTimeInMillis(AppLimits.dayStart(ctx, c.getTimeInMillis()));
        assertEquals(10, expected.get(Calendar.DAY_OF_MONTH));  // 04:30 belongs to the previous GRIT day
        assertEquals(5, expected.get(Calendar.HOUR_OF_DAY));
    }

    @Test public void usageRequiresPermission() {
        grantUsageAccess(false);
        assertFalse(AppLimits.usageAllowed(ctx));
        try { AppLimits.usage(ctx, Collections.singleton(A), now); fail(); } catch (IllegalStateException expected) {}
    }

    // ---------- enforcement through the shared accessibility service ----------
    @Test public void exhaustedAppIsSentHomeWhileOtherLimitIsIndependent() throws Exception {
        AppLimits.put(ctx, A, 1, true);
        AppLimits.put(ctx, B, 2, true);
        event(A, 90, UsageEvents.Event.ACTIVITY_RESUMED);  // A: 90s used of 60s, in foreground
        TestBlocker s = connectedBlocker(A);
        try {
            pump(800);
            assertTrue("HOME after A's 1-minute limit", s.actions().contains(GLOBAL_HOME));
            assertEquals("GRIT · Daily app limit reached. Keep your promise.", ShadowToast.getTextOfLatestToast());
            // Package filter of the shared service widened to the limited apps, originals kept.
            assertEquals(new TreeSet<>(Arrays.asList(A, B, INSTAGRAM, YOUTUBE)), new TreeSet<>(Arrays.asList(s.getServiceInfo().packageNames)));
        } finally { s.onDestroy(); }
    }

    @Test public void appUnderItsLimitIsNotBlockedAndGetsFiveMinuteWarning() throws Exception {
        AppLimits.put(ctx, A, 1, true);
        AppLimits.put(ctx, B, 2, true);
        event(B, 90, UsageEvents.Event.ACTIVITY_RESUMED);  // B: 90s of 120s
        TestBlocker s = connectedBlocker(B);
        try {
            pump(800);
            assertFalse("B within its own 2-minute limit", s.actions().contains(GLOBAL_HOME));
            assertEquals("GRIT · Less than 5 minutes remaining", ShadowToast.getTextOfLatestToast());
        } finally { s.onDestroy(); }
    }

    @Test public void unselectedDisabledAndUnpermittedAppsAreLeftAlone() throws Exception {
        AppLimits.put(ctx, A, 1, false);  // disabled
        event(A, 900, UsageEvents.Event.ACTIVITY_RESUMED);
        TestBlocker s = connectedBlocker(A);
        try {
            pump(500);
            assertFalse("disabled limit", s.actions().contains(GLOBAL_HOME));
            s.root = window(C);  // unselected app, long use
            pump(3300);
            assertFalse("unselected app", s.actions().contains(GLOBAL_HOME));
            assertEquals("filter restored when no limit is enabled", new TreeSet<>(Arrays.asList(INSTAGRAM, YOUTUBE)),
                new TreeSet<>(Arrays.asList(s.getServiceInfo().packageNames)));
            AppLimits.put(ctx, A, 1, true);
            grantUsageAccess(false);
            s.root = window(A);
            pump(3300);
            assertFalse("no enforcement without usage access", s.actions().contains(GLOBAL_HOME));
        } finally { s.onDestroy(); }
    }

    @Test public void enforcementStopsAfterServiceDestroyed() throws Exception {
        AppLimits.put(ctx, A, 1, true);
        event(A, 600, UsageEvents.Event.ACTIVITY_RESUMED);
        TestBlocker s = connectedBlocker(C);
        pump(300);
        assertTrue(AppLimits.connected());
        s.onDestroy();
        assertFalse(AppLimits.connected());
        s.root = window(A);
        pump(3300);
        assertFalse(s.actions().contains(GLOBAL_HOME));
    }

    // ---------- original Reels / Shorts blocker ----------
    @Test public void instagramReelsStillBlocked() throws Exception {
        TestBlocker s = connectedBlocker(INSTAGRAM);
        try {
            s.root = windowWithView(INSTAGRAM, "com.instagram.android:id/clips_viewer_view_pager");
            advanceUptime();
            s.onAccessibilityEvent(null);
            assertEquals(Collections.singletonList(GLOBAL_BACK), s.actions());
        } finally { s.onDestroy(); }
    }

    @Test public void youtubeShortsStillBlocked() throws Exception {
        TestBlocker s = connectedBlocker(YOUTUBE);
        try {
            s.root = windowWithView(YOUTUBE, "com.google.android.youtube:id/reel_watch_fragment_root");
            advanceUptime();
            s.onAccessibilityEvent(null);
            assertEquals(Collections.singletonList(GLOBAL_BACK), s.actions());
        } finally { s.onDestroy(); }
    }

    @Test public void normalFeedsAndOtherAppsNotBlocked() throws Exception {
        TestBlocker s = connectedBlocker(INSTAGRAM);
        try {
            s.root = windowWithView(INSTAGRAM, "com.instagram.android:id/feed_tab");
            advanceUptime();
            s.onAccessibilityEvent(null);
            s.root = windowWithView(A, "com.instagram.android:id/clips_viewer_view_pager"); // other package
            s.onAccessibilityEvent(null);
            assertTrue(s.actions().isEmpty());
        } finally { s.onDestroy(); }
    }

    @Test public void reelsSwitchOffStillRespected() throws Exception {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("grit-blocker-instagram-disabled", "off", NotificationManager.IMPORTANCE_MIN));
        TestBlocker s = connectedBlocker(INSTAGRAM);
        try {
            s.root = windowWithView(INSTAGRAM, "com.instagram.android:id/reel_viewer_fragment");
            advanceUptime();
            s.onAccessibilityEvent(null);
            assertTrue("Instagram blocker disabled by user", s.actions().isEmpty());
            s.root = windowWithView(YOUTUBE, "com.google.android.youtube:id/shorts_container");
            advanceUptime();
            s.onAccessibilityEvent(null);
            assertEquals("YouTube switch independent", Collections.singletonList(GLOBAL_BACK), s.actions());
        } finally { s.onDestroy(); nm.deleteNotificationChannel("grit-blocker-instagram-disabled"); }
    }
}
