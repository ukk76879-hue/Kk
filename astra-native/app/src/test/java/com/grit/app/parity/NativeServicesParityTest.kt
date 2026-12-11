package com.grit.app.parity

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.os.Process
import android.view.accessibility.AccessibilityNodeInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.grit.app.AppLimits
import com.grit.app.DistractionBlocker
import com.grit.app.nativepreview.data.LegacyImport
import com.grit.app.nativepreview.data.LocalPrefs
import com.grit.app.nativepreview.data.WebViewMigration
import com.grit.app.nativepreview.data.db.AstraDatabase
import com.grit.app.nativepreview.platform.Blockers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityNodeInfo
import org.robolectric.shadows.ShadowAccessibilityService
import org.robolectric.shadows.ShadowToast
import java.time.Duration
import java.util.Calendar

/** Keeps the service info the system holds for a connected accessibility service. */
@Implements(AccessibilityService::class)
class ServiceInfoShadow : ShadowAccessibilityService() {
    private var info: AccessibilityServiceInfo? = null
    @Implementation protected fun getServiceInfo(): AccessibilityServiceInfo? = info
    @Implementation protected fun setServiceInfo(i: AccessibilityServiceInfo) { info = i }
}

/** findAccessibilityNodeInfosByViewId over the test node tree, as the system resolves it for a window. */
@Implements(AccessibilityNodeInfo::class)
class ViewIdLookupShadow : ShadowAccessibilityNodeInfo() {
    @RealObject private lateinit var self: AccessibilityNodeInfo
    @Implementation protected fun findAccessibilityNodeInfosByViewId(id: String): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) { if (n == null) return; if (n.viewIdResourceName == id) out += n; for (i in 0 until n.childCount) walk(n.getChild(i)) }
        walk(self); return out
    }
}

/**
 * Same behavioural checks previously run (tests/robolectric) against the classes of the installed
 * app's DistractionBlocker and AppLimits, now against the native Kotlin ports; plus the Room import.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, shadows = [ServiceInfoShadow::class, ViewIdLookupShadow::class])
class NativeServicesParityTest {
    private val a = "com.example.alpha"; private val b = "com.example.beta"; private val c = "com.example.unlimited"
    private val home = "com.example.launcher"; private val ig = DistractionBlocker.INSTAGRAM; private val yt = DistractionBlocker.YOUTUBE
    private lateinit var ctx: Context; private lateinit var usm: UsageStatsManager; private var now = 0L

    class TestBlocker : DistractionBlocker() {
        @Volatile var root: AccessibilityNodeInfo? = null
        override fun getRootInActiveWindow(): AccessibilityNodeInfo? = root?.let { AccessibilityNodeInfo.obtain(it) }
        fun connect() = DistractionBlocker::class.java.getDeclaredMethod("onServiceConnected").let { it.isAccessible = true; it.invoke(this) }
        fun actions(): List<Int> = (Shadow.extract<Any>(this) as ShadowAccessibilityService).globalActionsPerformed
    }

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext(); usm = ctx.getSystemService(UsageStatsManager::class.java); now = System.currentTimeMillis()
        listOf(a, b, c, ig, yt).forEach { addApp(it, Intent.CATEGORY_LAUNCHER) }; addApp(home, Intent.CATEGORY_HOME, Intent.CATEGORY_LAUNCHER)
        AppLimits.keys(AppLimits.limits(ctx)).forEach { AppLimits.remove(ctx, it) }
        AppLimits.setResetHour(ctx, (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) + 23) % 24)   // reset boundary ~1 h ago
        usage(true)
    }
    @After fun tearDown() { AppLimits.keys(AppLimits.limits(ctx)).forEach { AppLimits.remove(ctx, it) } }

    private fun addApp(pkg: String, vararg cats: String) {
        val cn = ComponentName(pkg, "$pkg.Main"); val pm = shadowOf(ctx.packageManager)
        pm.addActivityIfNotPresent(cn); pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { cats.forEach(::addCategory) })
    }
    private fun usage(on: Boolean) = shadowOf(ctx.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName, if (on) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED)
    private fun event(pkg: String, secondsAgo: Long, type: Int) = shadowOf(usm).addEvent(pkg, now - secondsAgo * 1000, type)
    private fun window(pkg: String, viewId: String? = null) = AccessibilityNodeInfo.obtain().apply {
        packageName = pkg; isVisibleToUser = true
        if (viewId != null) shadowOf(this).addChild(AccessibilityNodeInfo.obtain().apply { packageName = pkg; viewIdResourceName = viewId; isVisibleToUser = true })
    }
    private fun pump(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25) }; shadowOf(Looper.getMainLooper()).idle() }
    private fun uptime() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    private fun blocker(fg: String) = Robolectric.setupService(TestBlocker::class.java).apply {
        serviceInfo = AccessibilityServiceInfo().apply { packageNames = arrayOf(ig, yt) }; root = window(fg); connect()
    }

    // ---------- App Limits ----------
    @Test fun limitsStoredPerAppAndValidated() {
        AppLimits.put(ctx, a, 1, true); AppLimits.put(ctx, b, 2, true)
        AppLimits.put(ctx, a, 45, false)
        assertEquals(45, AppLimits.limits(ctx).getJSONObject(a).getInt("minutes")); assertFalse(AppLimits.limits(ctx).getJSONObject(a).getBoolean("enabled"))
        assertEquals(2, AppLimits.limits(ctx).getJSONObject(b).getInt("minutes"))
        AppLimits.remove(ctx, a); assertFalse(AppLimits.limits(ctx).has(a))
        for (bad in listOf(0, 1441)) try { AppLimits.put(ctx, b, bad, true); fail("accepted $bad") } catch (_: IllegalArgumentException) {}
    }
    @Test fun essentialAppsNotEligible() {
        assertTrue(AppLimits.eligible(ctx, a)); assertFalse(AppLimits.eligible(ctx, ctx.packageName)); assertFalse(AppLimits.eligible(ctx, home))
        assertFalse(AppLimits.eligible(ctx, "com.android.settings")); assertFalse(AppLimits.eligible(ctx, "com.example.missing"))
    }
    @Test fun usageForegroundOnlyAndIndependent() {
        event(a, 600, UsageEvents.Event.ACTIVITY_RESUMED); event(a, 480, UsageEvents.Event.ACTIVITY_PAUSED)
        event(c, 480, UsageEvents.Event.ACTIVITY_RESUMED); event(c, 300, UsageEvents.Event.ACTIVITY_PAUSED)
        event(b, 300, UsageEvents.Event.ACTIVITY_RESUMED); event("android", 240, UsageEvents.Event.SCREEN_NON_INTERACTIVE); event("android", 120, UsageEvents.Event.SCREEN_INTERACTIVE)
        val u = AppLimits.usage(ctx, setOf(a, b), now)
        assertEquals(120_000L, u[a]); assertEquals(180_000L, u[b]); assertFalse(u.containsKey(c)); assertTrue(u.containsKey("@active:$b"))
    }
    @Test fun exhaustedAppGoesHomeOtherIndependent() {
        AppLimits.put(ctx, a, 1, true); AppLimits.put(ctx, b, 2, true); event(a, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(a)
        try {
            pump(800)
            assertTrue(s.actions().contains(AccessibilityService.GLOBAL_ACTION_HOME))
            assertEquals("Astra · Daily app limit reached. Keep your promise.", ShadowToast.getTextOfLatestToast())
            assertEquals(sortedSetOf(a, b, ig, yt), s.serviceInfo.packageNames.toSortedSet())
        } finally { s.onDestroy() }
    }
    @Test fun underLimitWarnsAndUnselectedIgnored() {
        AppLimits.put(ctx, b, 2, true); event(b, 90, UsageEvents.Event.ACTIVITY_RESUMED)
        val s = blocker(b)
        try {
            pump(800); assertFalse(s.actions().contains(AccessibilityService.GLOBAL_ACTION_HOME))
            assertEquals("Astra · Less than 5 minutes remaining", ShadowToast.getTextOfLatestToast())
            s.root = window(c); pump(3300); assertFalse(s.actions().contains(AccessibilityService.GLOBAL_ACTION_HOME))
        } finally { s.onDestroy() }
        assertFalse(AppLimits.connected())
    }

    // ---------- Reels / Shorts blocker ----------
    @Test fun reelsAndShortsBlockedFeedsNot() {
        val s = blocker(ig)
        try {
            // Each step: neutral window first, so the Instagram 400 ms re-check never sees the next step's view.
            fun step(w: AccessibilityNodeInfo) { s.root = window(c); uptime(); s.root = w; s.onAccessibilityEvent(null) }
            step(window(ig, "$ig:id/feed_tab")); assertTrue(s.actions().isEmpty())
            step(window(ig, "$ig:id/clips_viewer_view_pager")); assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), s.actions())
            step(window(yt, "$yt:id/reel_watch_fragment_root")); assertEquals(2, s.actions().size)
            step(window(c, "$ig:id/clips_viewer_view_pager")); assertEquals("other packages ignored", 2, s.actions().size)
        } finally { s.onDestroy() }
    }
    @Test fun switchMarkersRespectedAndIndependent() {
        Blockers.setEnabled(ctx, instagram = true, enabled = false)
        assertEquals(Blockers.State(instagram = false, youtube = true), Blockers.read(ctx))
        val s = blocker(ig)
        try {
            s.root = window(ig, "$ig:id/reel_viewer_fragment"); uptime(); s.onAccessibilityEvent(null); assertTrue(s.actions().isEmpty())
            s.root = window(c); uptime(); s.root = window(yt, "$yt:id/shorts_container"); s.onAccessibilityEvent(null)
            assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), s.actions())
        } finally { s.onDestroy(); Blockers.setEnabled(ctx, instagram = true, enabled = true) }
        assertEquals(null, ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(Blockers.INSTAGRAM))
    }

    // ---------- Room migration ----------
    @Test fun legacyImportTransactionalAndIdempotent() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx, AstraDatabase::class.java).allowMainThreadQueries().build(); val dao = db.dao()
        val prefs = LocalPrefs.get(ctx)
        val doc = """{"version":1,"commitments":[{"id":"c1","name":"Study","dailyTargetSeconds":3600,"durationDays":2,"trackingType":"DURATION",
            "startDate":"2026-12-10","endDate":"2026-12-11","createdAt":1}],"dayRecords":[
            {"id":"c1_2026-12-10","commitmentId":"c1","date":"2026-12-10","targetSeconds":3600,"elapsedSeconds":3600,"status":"DONE","completedAt":2},
            {"id":"c1_2026-12-11","commitmentId":"c1","date":"2026-12-11","targetSeconds":3600,"elapsedSeconds":12.5,"status":"PARTIAL"}],
            "timerState":{"id":"current","commitmentId":"c1","dayDate":"2026-12-11","status":"paused","baselineSeconds":0,"accumulatedSeconds":12.5,"runStartedAt":null},
            "settings":{"id":"app","theme":"dark","notificationsEnabled":false,"hasOnboarded":true,"reminderSound":true,"reminderVibration":false,"reminderFrequency":"EVERY_9H","dailyResetHour":4}}"""
        val r = LegacyImport.import(doc, dao, prefs)
        assertEquals(1, r.commitments); assertEquals(2, r.dayRecords); assertTrue(r.timer)
        LegacyImport.import(doc, dao, prefs)                                   // idempotent
        assertEquals(1, dao.commitmentCount()); assertEquals(2, dao.dayRecordCount()); assertEquals(12.5, dao.timer()!!.accumulatedSeconds, 0.0)
        val s = prefs.readSettings()!!; assertEquals("dark", s.theme); assertEquals("EVERY_1H", s.reminderFrequency); assertEquals(4, s.dailyResetHour)
        try { LegacyImport.import(doc.replace("\"PARTIAL\"", "\"BOGUS\"").replace("c1_2026-12-10", "x"), dao, prefs); fail() } catch (_: LegacyImport.InvalidExport) {}
        assertEquals(2, dao.dayRecordCount())                                   // invalid document wrote nothing
        db.close()
    }

    /** Launcher entry keeps the installed app's component name, so home-screen icons survive the update. */
    @Test fun launcherComponentMatchesInstalledApp() {
        val launch = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(ctx.packageName)
        val r = ctx.packageManager.queryIntentActivities(launch, 0).map { it.activityInfo }
        assertEquals(listOf("com.grit.app.MainActivity"), r.map { it.name })
        assertEquals("com.grit.app.nativepreview.MainActivity", r.single().targetActivity)
    }

    /** Output of webview-migration.js on the original app's storage (parity/migration-test.js) → Room + prefs. */
    @Test fun webViewDumpImportsDataAndLocalStorage() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx, AstraDatabase::class.java).allowMainThreadQueries().build(); val dao = db.dao()
        val prefs = LocalPrefs.get(ctx)
        val raw = javaClass.getResourceAsStream("/webview-dump.json")!!.bufferedReader().use { it.readText() }
        WebViewMigration.apply(raw, dao, prefs)
        WebViewMigration.apply(raw, dao, prefs)                                 // idempotent
        assertEquals(2, dao.commitmentCount()); assertEquals(8, dao.dayRecordCount())
        val expected = org.json.JSONObject(raw).getJSONObject("export").getJSONObject("timerState")   // ids are regenerated by the Node test
        val t = dao.timer()!!; assertEquals(expected.getString("commitmentId"), t.commitmentId); assertEquals(20.25, t.accumulatedSeconds, 0.0)
        val s = prefs.readSettings()!!; assertEquals("dark", s.theme); assertTrue(s.hasOnboarded); assertEquals(4, s.dailyResetHour)
        assertEquals("Tester", prefs.userName); assertEquals("dark", prefs.themeCache)
        prefs.appearance.value.let { assertFalse(it.glass); assertEquals("off", it.glassMode); assertFalse(it.haptics) }
        prefs.progress.value.let { assertEquals(14, it.period); assertFalse(it.graph) }
        try { WebViewMigration.apply("""{"status":"error:blocked"}""", dao, prefs); fail() } catch (_: IllegalStateException) {}
        db.close()
    }
}
