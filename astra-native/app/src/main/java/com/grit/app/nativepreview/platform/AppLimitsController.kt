package com.grit.app.nativepreview.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.runtime.Immutable
import com.grit.app.AppLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Native replacement for AppLimitsPlugin (listApps / getState / save / remove / openPermission). */
object AppLimitsController {
    @Immutable data class App(val packageName: String, val name: String)
    @Immutable data class Limit(val packageName: String, val name: String, val minutes: Int, val enabled: Boolean, val eligible: Boolean, val usedSeconds: Long?,
                                val blockedUntil: Long? = null)
    @Immutable data class State(val limits: List<Limit>, val usageAccess: Boolean, val usageAvailable: Boolean, val accessibility: Boolean,
                                val serviceConnected: Boolean, val resetHour: Int)

    private fun label(c: Context, pkg: String) = try { val pm = c.packageManager; pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }

    suspend fun listApps(c: Context): List<App> = withContext(Dispatchers.IO) {
        val seen = HashSet<String>()
        c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
            .mapNotNull { r -> val p = r.activityInfo.packageName; if (!seen.add(p) || !AppLimits.eligible(c, p)) null else App(p, label(c, p)) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    suspend fun state(c: Context): State = withContext(Dispatchers.IO) {
        val all = AppLimits.limits(c); val now = System.currentTimeMillis(); val access = AppLimits.usageAllowed(c)
        val used = if (access) runCatching { AppLimits.usage(c, AppLimits.keys(all), now) }.getOrNull() else null
        val rows = AppLimits.keys(all).mapNotNull { pkg -> all.optJSONObject(pkg)?.let { l ->
            Limit(pkg, label(c, pkg), l.optInt("minutes"), l.optBoolean("enabled"), AppLimits.eligible(c, pkg),
                used?.let { AppLimits.usedToday(c, pkg, now, it[pkg] ?: 0L) / 1000 }, AppLimits.blockedUntil(c, pkg, now))
        } }
        State(rows, access, used != null, AppLimits.accessibilityEnabled(c), AppLimits.connected(), AppLimits.resetHour(c))
    }

    suspend fun save(c: Context, pkg: String, minutes: Int, enabled: Boolean) = withContext(Dispatchers.IO) { AppLimits.put(c, pkg, minutes, enabled) }
    suspend fun remove(c: Context, pkg: String) = withContext(Dispatchers.IO) { AppLimits.remove(c, pkg) }

    fun openPermission(c: Context, usage: Boolean) =
        c.startActivity(Intent(if (usage) Settings.ACTION_USAGE_ACCESS_SETTINGS else Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
