package com.grit.app.nativepreview.platform

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import com.grit.app.NotchRingService
import com.grit.app.nativepreview.data.DayRecord
import com.grit.app.nativepreview.data.TimerState
import com.grit.app.nativepreview.data.notchStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Native replacement for the NotchRingPlugin bridge (getState / setEnabled / sync), same rules:
 * opt-in, disabled by default, requires "display over other apps", runs only for running/paused timers.
 */
object NotchRing {
    private val K_ENABLED = booleanPreferencesKey("enabled")
    private val K_X = floatPreferencesKey("pill_x_frac")
    private val K_Y = intPreferencesKey("pill_y_px")
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var loaded = false
    @Volatile private var enabledCache = false
    @Volatile private var xCache = .5f
    @Volatile private var yCache: Int? = null

    private fun ensure(c: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val p = runBlocking { c.applicationContext.notchStore.data.first() }
            enabledCache = p[K_ENABLED] ?: false; xCache = p[K_X] ?: .5f; yCache = p[K_Y]; loaded = true
        }
    }
    fun enabled(c: Context): Boolean { ensure(c); return enabledCache }
    fun permission(c: Context) = Settings.canDrawOverlays(c)
    fun position(c: Context): Pair<Float, Int?> { ensure(c); return xCache to yCache }
    fun savePosition(c: Context, xFrac: Float, y: Int) {
        xCache = xFrac; yCache = y
        io.launch { c.applicationContext.notchStore.edit { it[K_X] = xFrac; it[K_Y] = y } }
    }

    data class State(val enabled: Boolean, val permission: Boolean)
    fun state(c: Context) = State(enabled(c), permission(c))

    /** `setEnabled`: saves the choice; turning on without permission opens the overlay settings page. */
    fun setEnabled(activity: Activity, on: Boolean): State {
        val c = activity.applicationContext; ensure(c); enabledCache = on
        runBlocking { c.notchStore.edit { it[K_ENABLED] = on } }
        if (!on) c.stopService(Intent(c, NotchRingService::class.java))
        else if (!permission(c)) activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))
        return state(c)
    }

    /** `sync`: start/refresh the overlay for a running or paused timer, otherwise stop it. */
    fun sync(c: Context, timer: TimerState?, record: DayRecord?) {
        val ctx = c.applicationContext
        val status = if (timer != null && record != null) timer.status.name else "idle"
        if (!enabled(ctx) || !permission(ctx) || (status != "running" && status != "paused")) { ctx.stopService(Intent(ctx, NotchRingService::class.java)); return }
        val target = record!!.targetSeconds.toDouble(); val base = timer!!.baselineSeconds + timer.accumulatedSeconds
        val epoch = timer.runStartedAt ?: 0L
        if (target <= 0 || !base.isFinite() || (status == "running" && epoch <= 0)) { ctx.stopService(Intent(ctx, NotchRingService::class.java)); return }
        val i = Intent(ctx, NotchRingService::class.java).putExtra("status", status).putExtra("target", target).putExtra("base", base).putExtra("epoch", epoch)
        try { ctx.startForegroundService(i) } catch (_: Exception) { /* "Open Astra to restart the ring." — retried on next resume */ }
    }
}
