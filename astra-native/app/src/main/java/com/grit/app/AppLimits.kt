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
import android.widget.Toast
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Kotlin port of the installed app's AppLimits.java: local per-package daily limits, foreground
 * usage-event accounting, daily reset, five-minute warning and HOME when a limit is reached.
 * Shares the existing DistractionBlocker accessibility service and widens its package filter only
 * for enabled limits. Storage: DataStore `grit_app_limits_v1` (migrated from the SharedPreferences
 * of the same name), cached in memory for the service's synchronous checks.
 */
object AppLimits {
    private val K_LIMITS = stringPreferencesKey("limits")
    private val K_RESET = intPreferencesKey("resetHour")
    private val WORK = Executors.newSingleThreadScheduledExecutor()
    private val MAIN = Handler(Looper.getMainLooper())
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var task: ScheduledFuture<*>? = null
    @Volatile private var current = WeakReference<AccessibilityService>(null)
    private var lastHome = 0L
    private var originalPackages: Array<String>? = null
    private val scanning = AtomicBoolean()

    @Volatile private var cache: JSONObject? = null
    @Volatile private var resetHourCache = 0
    private val warned = HashMap<String, Long>()

    private fun ensure(c: Context) {
        if (cache != null) return
        synchronized(this) {
            if (cache != null) return
            val p = runBlocking { c.applicationContext.appLimitsStore.data.first() }
            cache = runCatching { JSONObject(p[K_LIMITS] ?: "{}") }.getOrDefault(JSONObject())
            resetHourCache = p[K_RESET] ?: 0
            p.asMap().forEach { (k, v) -> if (k.name.startsWith("warnDay:") && v is Long) warned[k.name] = v }
        }
    }

    @Synchronized fun limits(c: Context): JSONObject { ensure(c); return JSONObject(cache.toString()) }
    /** Read-only view for the 3 s service tick (no JSON copy; writers replace the whole object). */
    private fun view(c: Context): JSONObject { ensure(c); return cache!! }
    private fun enabledPackages(o: JSONObject): Set<String> = o.keys().asSequence().filter { o.optJSONObject(it)?.optBoolean("enabled") == true }.toSet()
    fun resetHour(c: Context): Int { ensure(c); return resetHourCache }

    @Synchronized fun put(c: Context, pkg: String, minutes: Int, enabled: Boolean) {
        require(eligible(c, pkg) && minutes in 1..1440) { "Choose an eligible app and a limit from 1 to 1440 minutes." }
        ensure(c); val all = JSONObject(cache.toString()).put(pkg, JSONObject().put("minutes", minutes).put("enabled", enabled))
        runBlocking { c.applicationContext.appLimitsStore.edit { it[K_LIMITS] = all.toString() } }   // committed before resolving, like commit()
        cache = all
    }
    @Synchronized fun remove(c: Context, pkg: String) {
        ensure(c); val all = JSONObject(cache.toString()); all.remove(pkg); cache = all
        io.launch { c.applicationContext.appLimitsStore.edit { it[K_LIMITS] = all.toString() } }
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
    fun eligible(c: Context, p: String?): Boolean {
        if (p == null || p == c.packageName || p == "android" || p.startsWith("com.android.systemui") || p == "com.android.settings" ||
            p.contains("permissioncontroller") || p.contains("packageinstaller") || p.contains("emergency")) return false
        val pm = c.packageManager
        if (pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).any { it.activityInfo.packageName == p }) return false
        try { if (p == c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage) return false } catch (_: Exception) {}
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).any { it.activityInfo.packageName == p }
    }
    fun dayStart(c: Context, now: Long): Long {
        val d = Calendar.getInstance(); d.timeInMillis = now
        d.set(Calendar.HOUR_OF_DAY, resetHour(c).coerceIn(0, 23)); d.set(Calendar.MINUTE, 0); d.set(Calendar.SECOND, 0); d.set(Calendar.MILLISECOND, 0)
        if (d.timeInMillis > now) d.add(Calendar.DAY_OF_MONTH, -1)
        return d.timeInMillis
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

    @Synchronized fun attach(service: AccessibilityService) {
        if (current.get() === service && task?.isCancelled == false) return
        task?.cancel(false); current = WeakReference(service)
        originalPackages = service.serviceInfo?.packageNames?.clone()
        task = WORK.scheduleWithFixedDelay({ MAIN.post { try { tick(service) } catch (_: Exception) {} } }, 0, 3, TimeUnit.SECONDS)
    }
    @Synchronized fun detach(service: AccessibilityService) {
        if (current.get() !== service) return
        task?.cancel(false); task = null; current.clear()
    }

    private fun tick(s: AccessibilityService) {
        if (current.get() !== s) return
        val enabled = enabledPackages(view(s))
        // Same outcome as the original, cheaper: with no enabled limit there is nothing to enforce, so
        // skip the AppOps / window-root binder calls and only make sure the filter is the original one.
        val allowed = enabled.isNotEmpty() && Build.VERSION.SDK_INT >= 28 && usageAllowed(s)
        val info = s.serviceInfo; val orig = originalPackages
        if (info != null && orig != null) {
            val union = TreeSet(orig.toList())
            if (allowed) union.addAll(enabled)
            if (info.packageNames == null || info.packageNames.toSet() != union) { info.packageNames = union.toTypedArray(); s.serviceInfo = info }
        }
        if (!allowed) return
        val p = s.getSystemService(PowerManager::class.java); val k = s.getSystemService(KeyguardManager::class.java)
        if (p == null || !p.isInteractive || k == null || k.isKeyguardLocked) return
        val initial = s.rootInActiveWindow ?: return
        val target = initial.packageName?.toString() ?: ""
        if (target !in enabled) return
        if (!scanning.compareAndSet(false, true)) return
        WORK.execute {
            try {
                if (!eligible(s, target)) return@execute
                val now = System.currentTimeMillis(); val used = usage(s, Collections.singleton(target), now)
                MAIN.post {
                    try {
                        if (current.get() !== s || !usageAllowed(s) || !p.isInteractive || k.isKeyguardLocked || dayStart(s, now) != dayStart(s, System.currentTimeMillis())) return@post
                        val pkg = s.rootInActiveWindow?.packageName?.toString() ?: return@post
                        val l = view(s).optJSONObject(pkg)
                        if (target != pkg || l == null || !l.optBoolean("enabled") || !used.containsKey("@active:$pkg")) return@post
                        val limit = l.optInt("minutes", 0) * 60_000L; if (limit <= 0) return@post
                        val remaining = limit - (used[pkg] ?: 0L)
                        if (remaining <= 0) {
                            if (SystemClock.elapsedRealtime() - lastHome > 1500 || lastHome == 0L) {
                                lastHome = SystemClock.elapsedRealtime()
                                if (s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)) Toast.makeText(s, "Astra · Daily app limit reached. Keep your promise.", Toast.LENGTH_SHORT).show()
                            }
                        } else if (remaining <= 300_000L) {
                            val key = "warnDay:$pkg"; val day = dayStart(s, now)
                            if (warned[key] != day) {
                                warned[key] = day
                                io.launch { s.applicationContext.appLimitsStore.edit { it[longPreferencesKey(key)] = day } }
                                Toast.makeText(s, "Astra · Less than 5 minutes remaining", Toast.LENGTH_SHORT).show()
                            }
                        }
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {} finally { scanning.set(false) }
        }
    }
}
