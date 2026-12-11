package com.grit.app

import android.accessibilityservice.AccessibilityService
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.grit.app.nativepreview.TimesUpActivity
import com.grit.app.nativepreview.data.appLimitsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.Calendar
import java.util.Collections
import java.util.TreeSet
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Per-package daily limits, enforced strictly by the existing DistractionBlocker accessibility
 * service (its package filter is widened only for enabled limits):
 *  - foreground usage comes from UsageStats events since the daily reset boundary; the highest
 *    value seen before the next reset is also kept per app (`usedUntil:<pkg>`), so a usage-history
 *    gap after a reboot can never lower it;
 *  - when an app reaches its limit it is blocked until the next reset boundary (`blockUntil:<pkg>`,
 *    persisted): every window it opens — launcher, recents, notification, deep link — shows the
 *    Time's up screen at once, without waiting for a usage query;
 *  - a block ends only when the limit is raised above today's usage, disabled or removed in
 *    Astra › Shield › App Limits, or at that reset time. Changing the daily refresh hour applies
 *    from the next reset, so it can neither shorten nor extend a running block;
 *  - while a limited app is in front, its exact remaining time is scheduled, so it is blocked
 *    when the budget runs out; the 3 s service tick is the fallback and re-reads usage at most
 *    once a minute per app.
 * Storage: DataStore `grit_app_limits_v1`, cached in memory for the service's synchronous checks.
 */
object AppLimits {
    private val K_LIMITS = stringPreferencesKey("limits")
    private val K_RESET = intPreferencesKey("resetHour")
    private fun kBlocked(pkg: String) = longPreferencesKey("blockUntil:$pkg")
    private fun kUsed(pkg: String) = stringPreferencesKey("usedUntil:$pkg")
    private const val REQUERY_MS = 60_000L
    private const val PERSIST_STEP_MS = 60_000L
    private val WORK = Executors.newSingleThreadScheduledExecutor()
    private val MAIN = Handler(Looper.getMainLooper())
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var task: ScheduledFuture<*>? = null
    @Volatile private var current = WeakReference<AccessibilityService>(null)
    private var originalPackages: Array<String>? = null

    @Volatile private var cache: JSONObject? = null
    @Volatile private var resetHourCache = 0
    private val warned = HashMap<String, Long>()
    /** pkg → time the block ends (the reset boundary after it started). */
    private val blockedUntil = HashMap<String, Long>()
    /** pkg → [valid until (reset boundary), highest usage ms seen before it, last persisted ms]. */
    private val usedFloor = HashMap<String, LongArray>()

    // Service-thread (main) state.
    private val inFlight = Collections.synchronizedSet(HashSet<String>())
    private val nextQuery = HashMap<String, Long>()
    private var lastForeground: String? = null
    private var lastBlockPkg: String? = null
    private var lastBlockAt = 0L
    private var deadline: Runnable? = null
    private val eligibleCache = HashMap<String, Pair<Long, Boolean>>()

    private fun ensure(c: Context) {
        if (cache != null) return
        synchronized(this) {
            if (cache != null) return
            val p = runBlocking { c.applicationContext.appLimitsStore.data.first() }
            resetHourCache = p[K_RESET] ?: 0
            p.asMap().forEach { (k, v) ->
                val n = k.name
                when {
                    n.startsWith("warnDay:") && v is Long -> warned[n] = v
                    n.startsWith("blockUntil:") && v is Long -> blockedUntil[n.removePrefix("blockUntil:")] = v
                    n.startsWith("usedUntil:") && v is String -> v.split(':').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 }
                        ?.let { (until, ms) -> usedFloor[n.removePrefix("usedUntil:")] = longArrayOf(until, ms, ms) }
                }
            }
            cache = runCatching { JSONObject(p[K_LIMITS] ?: "{}") }.getOrDefault(JSONObject())
        }
    }

    @Synchronized fun limits(c: Context): JSONObject { ensure(c); return JSONObject(cache.toString()) }
    /** Read-only view for the service's checks (no JSON copy; writers replace the whole object). */
    private fun view(c: Context): JSONObject { ensure(c); return cache!! }
    private fun enabledPackages(o: JSONObject): Set<String> = o.keys().asSequence().filter { o.optJSONObject(it)?.optBoolean("enabled") == true }.toSet()
    fun resetHour(c: Context): Int { ensure(c); return resetHourCache }

    @Synchronized fun put(c: Context, pkg: String, minutes: Int, enabled: Boolean) {
        require(eligible(c, pkg) && minutes in 1..1440) { "Choose an eligible app and a limit from 1 to 1440 minutes." }
        ensure(c); val all = JSONObject(cache.toString()).put(pkg, JSONObject().put("minutes", minutes).put("enabled", enabled))
        val unblock = !enabled || minutes * 60_000L > usedToday(c, pkg, System.currentTimeMillis())
        runBlocking {   // committed before resolving, like commit()
            c.applicationContext.appLimitsStore.edit {
                it[K_LIMITS] = all.toString()
                if (unblock) { it.remove(kBlocked(pkg)); it.remove(longPreferencesKey("warnDay:$pkg")) }
            }
        }
        cache = all
        // Raising the limit above today's usage (or disabling it) unlocks the app immediately.
        if (unblock) { blockedUntil.remove(pkg); warned.remove("warnDay:$pkg") }
        MAIN.post { nextQuery.remove(pkg); current.get()?.let { tick(it) } }   // filter + enforcement without waiting for the next tick
    }
    @Synchronized fun remove(c: Context, pkg: String) {
        ensure(c); val all = JSONObject(cache.toString()); all.remove(pkg); cache = all
        blockedUntil.remove(pkg); usedFloor.remove(pkg)
        io.launch { c.applicationContext.appLimitsStore.edit { it[K_LIMITS] = all.toString(); it.remove(kBlocked(pkg)); it.remove(kUsed(pkg)) } }
        MAIN.post { current.get()?.let { tick(it) } }
    }
    fun setResetHour(c: Context, hour: Int) {
        require(hour in 0..23) { "Invalid reset hour" }
        ensure(c); if (resetHourCache == hour) return
        resetHourCache = hour
        io.launch { c.applicationContext.appLimitsStore.edit { it[K_RESET] = hour } }
    }

    fun usageAllowed(c: Context): Boolean {
        val a = c.getSystemService(AppOpsManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    }
    fun connected() = current.get() != null
    fun accessibilityEnabled(c: Context): Boolean {
        val s = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(":").any { v -> ComponentName.unflattenFromString(v)?.let { it.packageName == c.packageName && it.className == DistractionBlocker::class.java.name } == true }
    }
    /** Launchable apps only; never Astra, the launcher, Settings, the phone/dialer, permission and installer UIs, or emergency apps. */
    fun eligible(c: Context, p: String?): Boolean {
        if (p == null || p == c.packageName || p == "android" || p.startsWith("com.android.systemui") || p == "com.android.settings" ||
            p.contains("permissioncontroller") || p.contains("packageinstaller") || p.contains("emergency") || p.contains("cellbroadcast") ||
            p == "com.android.phone" || p == "com.android.server.telecom" || p == "com.google.android.apps.safetyhub") return false
        val pm = c.packageManager
        if (pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).any { it.activityInfo.packageName == p }) return false
        try { if (p == c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage) return false } catch (_: Exception) {}
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).any { it.activityInfo.packageName == p }
    }
    /** [eligible] for the enforcement path (package-manager queries cached for a minute). */
    private fun eligibleCached(c: Context, p: String): Boolean = synchronized(eligibleCache) {
        val now = SystemClock.elapsedRealtime()
        eligibleCache[p]?.takeIf { now - it.first < 60_000L }?.second ?: eligible(c, p).also { eligibleCache[p] = now to it }
    }
    fun dayStart(c: Context, now: Long): Long {
        val d = Calendar.getInstance(); d.timeInMillis = now
        d.set(Calendar.HOUR_OF_DAY, resetHour(c).coerceIn(0, 23)); d.set(Calendar.MINUTE, 0); d.set(Calendar.SECOND, 0); d.set(Calendar.MILLISECOND, 0)
        if (d.timeInMillis > now) d.add(Calendar.DAY_OF_MONTH, -1)
        return d.timeInMillis
    }
    /** Next reset boundary after [now]. */
    fun nextReset(c: Context, now: Long): Long {
        val d = Calendar.getInstance(); d.timeInMillis = dayStart(c, now); d.add(Calendar.DAY_OF_MONTH, 1); return d.timeInMillis
    }

    /** Foreground intervals since the reset boundary, excluding screen-off/locked time. "@active:<pkg>" marks the current app. */
    fun usage(c: Context, packages: Set<String>, now: Long): Map<String, Long> {
        check(Build.VERSION.SDK_INT >= 28) { "App limits require Android 9 or later" }
        check(usageAllowed(c)) { "Usage access is not granted" }
        val start = dayStart(c, now); val from = start - 86_400_000L
        val events = c.getSystemService(UsageStatsManager::class.java).queryEvents(from, now) ?: throw IllegalStateException("Usage history unavailable")
        val out = HashMap<String, Long>(); var active: String? = null; var previous = from; var screen = true; var unlocked = true
        val e = UsageEvents.Event()
        fun add(a: String?, visible: Boolean, f: Long, t: Long) { if (visible && a != null && a in packages && t > f) out[a] = (out[a] ?: 0L) + t - f }
        while (events.hasNextEvent()) {
            events.getNextEvent(e); val ts = maxOf(previous, minOf(now, e.timeStamp))
            add(active, screen && unlocked, maxOf(start, previous), ts); previous = ts
            when (e.eventType) {
                1 -> active = e.packageName
                2 -> if (active == e.packageName) active = null
                15 -> screen = true; 16 -> screen = false
                17 -> unlocked = false; 18 -> unlocked = true
                26, 27 -> active = null
            }
        }
        add(active, screen && unlocked, maxOf(start, previous), now)
        if (active != null && screen && unlocked && active in packages) out["@active:$active"] = 1L
        return out
    }
    fun keys(o: JSONObject): Set<String> = o.keys().asSequence().toSet()

    /** Today's usage of [pkg]: the [queried] value or the highest value recorded since the last reset, whichever is larger. */
    @Synchronized fun usedToday(c: Context, pkg: String, now: Long, queried: Long = 0L): Long {
        ensure(c); val f = usedFloor[pkg]
        return if (f != null && now < f[0]) maxOf(f[1], queried) else queried
    }
    /** End of the running block of [pkg], or null when it is not blocked. */
    @Synchronized fun blockedUntil(c: Context, pkg: String, now: Long): Long? {
        ensure(c)
        val l = cache?.optJSONObject(pkg) ?: return null
        val until = blockedUntil[pkg] ?: return null
        return until.takeIf { l.optBoolean("enabled") && now < it && l.optInt("minutes") * 60_000L <= usedToday(c, pkg, now) }
    }
    fun isBlocked(c: Context, pkg: String, now: Long): Boolean = blockedUntil(c, pkg, now) != null
    @Synchronized private fun recordUsage(c: Context, pkg: String, until: Long, queried: Long, now: Long, force: Boolean): Long {
        val f = usedFloor[pkg]?.takeIf { now < it[0] }
        val end = f?.get(0) ?: until
        val ms = maxOf(f?.get(1) ?: 0L, queried); var persisted = f?.get(2) ?: -1L
        if (force || persisted < 0 || ms - persisted >= PERSIST_STEP_MS) {
            persisted = ms
            io.launch { c.applicationContext.appLimitsStore.edit { it[kUsed(pkg)] = "$end:$ms" } }
        }
        usedFloor[pkg] = longArrayOf(end, ms, persisted)
        return ms
    }
    @Synchronized private fun markBlocked(c: Context, pkg: String, until: Long, now: Long) {
        val current = blockedUntil[pkg]
        if (current != null && current > now) return      // a running block keeps its end time
        blockedUntil[pkg] = until
        io.launch { c.applicationContext.appLimitsStore.edit { it[kBlocked(pkg)] = until } }
    }

    @Synchronized fun attach(service: AccessibilityService) {
        if (current.get() === service && task?.isCancelled == false) return
        task?.cancel(false); current = WeakReference(service)
        originalPackages = service.serviceInfo?.packageNames?.clone()
        nextQuery.clear(); lastForeground = null; lastBlockPkg = null   // main thread (onServiceConnected)
        task = WORK.scheduleWithFixedDelay({ MAIN.post { try { tick(service) } catch (_: Exception) {} } }, 0, 3, TimeUnit.SECONDS)
    }
    @Synchronized fun detach(service: AccessibilityService) {
        if (current.get() !== service) return
        task?.cancel(false); task = null; current.clear()
        MAIN.post { deadline?.let(MAIN::removeCallbacks); deadline = null }
    }

    /** Window changes of a limited app (launcher, recents, notification, deep link): enforce at once. Main thread. */
    fun onEvent(s: AccessibilityService, e: AccessibilityEvent) {
        if (current.get() !== s || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (view(s).optJSONObject(pkg)?.optBoolean("enabled") != true) return
        if (isBlocked(s, pkg, System.currentTimeMillis())) { if (eligibleCached(s, pkg)) showBlock(s, pkg); return }
        if (pkg != lastForeground || SystemClock.elapsedRealtime() >= (nextQuery[pkg] ?: 0L)) { lastForeground = pkg; query(s, pkg, opened = true) }
    }

    private fun tick(s: AccessibilityService) {
        if (current.get() !== s) return
        val enabled = enabledPackages(view(s))
        // Widen the filter only for enabled limits; with none, keep the original Reels/Shorts filter and skip all binder calls.
        val info = s.serviceInfo; val orig = originalPackages
        if (info != null && orig != null) {
            val union = TreeSet(orig.toList()); union.addAll(enabled)
            if (info.packageNames == null || info.packageNames.toSet() != union) { info.packageNames = union.toTypedArray(); s.serviceInfo = info }
        }
        if (enabled.isEmpty()) { lastForeground = null; return }
        val p = s.getSystemService(PowerManager::class.java); val k = s.getSystemService(KeyguardManager::class.java)
        if (p == null || !p.isInteractive || k == null || k.isKeyguardLocked) return
        val fg = s.rootInActiveWindow?.packageName?.toString()
        if (fg == null || fg !in enabled) { if (fg != null) lastForeground = fg; return }
        if (isBlocked(s, fg, System.currentTimeMillis())) { if (eligibleCached(s, fg)) showBlock(s, fg); return }
        val due = fg != lastForeground || SystemClock.elapsedRealtime() >= (nextQuery[fg] ?: 0L)
        lastForeground = fg
        if (due) query(s, fg, opened = false)
    }

    /** Reads today's usage of [pkg] off the main thread, then decides on the main thread. */
    private fun query(s: AccessibilityService, pkg: String, opened: Boolean) {
        if (Build.VERSION.SDK_INT < 28 || !usageAllowed(s) || !inFlight.add(pkg)) return
        WORK.execute {
            try {
                if (!eligibleCached(s, pkg)) return@execute
                val now = System.currentTimeMillis(); val used = usage(s, Collections.singleton(pkg), now)
                MAIN.post { try { decide(s, pkg, now, used, opened) } catch (_: Exception) {} }
            } catch (_: Exception) {} finally { inFlight.remove(pkg) }
        }
    }

    private fun decide(s: AccessibilityService, pkg: String, queriedAt: Long, used: Map<String, Long>, opened: Boolean) {
        if (current.get() !== s) return
        val l = view(s).optJSONObject(pkg); if (l == null || !l.optBoolean("enabled")) return
        val limit = l.optInt("minutes", 0) * 60_000L; if (limit <= 0) return
        val now = System.currentTimeMillis()
        val day = dayStart(s, queriedAt); if (day != dayStart(s, now)) return
        val until = nextReset(s, queriedAt)
        val ms = recordUsage(s, pkg, until, used[pkg] ?: 0L, now, force = false)
        val remaining = limit - ms
        val active = used.containsKey("@active:$pkg")
        val fg = s.rootInActiveWindow?.packageName?.toString()
        if (remaining <= 0) {
            recordUsage(s, pkg, until, ms, now, force = true); markBlocked(s, pkg, usedFloor[pkg]?.get(0) ?: until, now)
            if (opened || active || fg == pkg) showBlock(s, pkg)
            return
        }
        nextQuery[pkg] = SystemClock.elapsedRealtime() + minOf(remaining, REQUERY_MS)
        if (!active || fg != pkg) return
        scheduleDeadline(s, pkg, remaining)
        if (remaining <= 300_000L) {
            val key = "warnDay:$pkg"
            if (warned[key] != day) {
                warned[key] = day
                io.launch { s.applicationContext.appLimitsStore.edit { it[longPreferencesKey(key)] = day } }
                Toast.makeText(s, "Astra · Less than 5 minutes remaining", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Exact re-check when the foreground app's budget runs out. */
    private fun scheduleDeadline(s: AccessibilityService, pkg: String, remaining: Long) {
        deadline?.let(MAIN::removeCallbacks)
        val r = Runnable { deadline = null; if (current.get() === s && s.rootInActiveWindow?.packageName?.toString() == pkg) query(s, pkg, opened = false) }
        deadline = r; MAIN.postDelayed(r, remaining + 250L)
    }

    /** Time's up screen over [pkg]. Falls back to HOME if the screen cannot be shown. */
    private fun showBlock(s: AccessibilityService, pkg: String) {
        val t = SystemClock.elapsedRealtime()
        if (TimesUpActivity.showing == pkg || (pkg == lastBlockPkg && t - lastBlockAt < 250L)) return
        lastBlockPkg = pkg; lastBlockAt = t
        try { s.startActivity(TimesUpActivity.intent(s, pkg)) } catch (_: Exception) { home(s); return }
        // Background-launch restrictions or a launch failure must not leave the app usable.
        MAIN.postDelayed({ if (current.get() === s && TimesUpActivity.showing != pkg && s.rootInActiveWindow?.packageName?.toString() == pkg) home(s) }, 1_500L)
    }
    private fun home(s: AccessibilityService) {
        if (s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)) Toast.makeText(s, "Astra · Daily app limit reached. Keep your promise.", Toast.LENGTH_SHORT).show()
    }
}
