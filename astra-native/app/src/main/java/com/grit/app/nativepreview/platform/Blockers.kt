package com.grit.app.nativepreview.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import com.grit.app.DistractionBlocker

/**
 * `GritInlineBlockerSettings` + `AccessibilityRedirectPlugin`: each blocker is ON unless its silent
 * marker channel exists — the same storage the installed app and DistractionBlocker use.
 */
object Blockers {
    const val INSTAGRAM = "grit-blocker-instagram-disabled"
    const val YOUTUBE = "grit-blocker-youtube-disabled"
    data class State(val instagram: Boolean, val youtube: Boolean)

    // The service checks the switches on every accessibility event (dozens per second while
    // scrolling): cache the marker lookup. Switch changes in Astra update it at once; anything else
    // (e.g. a channel deleted in system settings) is picked up within CACHE_MS.
    private const val CACHE_MS = 5_000L
    @Volatile private var cached: State? = null
    @Volatile private var cachedAt = 0L

    fun read(c: Context): State {
        val ids = c.getSystemService(NotificationManager::class.java).notificationChannels.map { it.id }.toSet()
        return State(INSTAGRAM !in ids, YOUTUBE !in ids).also { cached = it; cachedAt = SystemClock.elapsedRealtime() }
    }

    /** Cached switch state for the service's hot path. */
    fun enabled(c: Context, instagram: Boolean): Boolean {
        val s = cached?.takeIf { SystemClock.elapsedRealtime() - cachedAt < CACHE_MS } ?: runCatching { read(c) }.getOrElse { return true }
        return if (instagram) s.instagram else s.youtube
    }
    fun invalidate() { cached = null }

    fun setEnabled(c: Context, instagram: Boolean, enabled: Boolean) {
        val nm = c.getSystemService(NotificationManager::class.java); val id = if (instagram) INSTAGRAM else YOUTUBE
        invalidate()
        if (enabled) nm.deleteNotificationChannel(id)
        else nm.createNotificationChannel(NotificationChannel(id, if (instagram) "Instagram blocker disabled" else "YouTube blocker disabled",
            NotificationManager.IMPORTANCE_MIN).apply {
            description = "Silent internal marker for your Astra blocker setting. No notifications are sent."
            enableVibration(false); enableLights(false); setSound(null, null)
        })
    }

    fun serviceEnabled(c: Context): Boolean {
        val s = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val full = "${c.packageName}/${DistractionBlocker::class.java.name}"
        return s.contains(full) || s.contains("${c.packageName}/.DistractionBlocker")
    }

    /** `openSettings`: opens Accessibility settings only when the blocker service is not enabled yet. */
    fun openSettingsIfNeeded(c: Context) {
        if (serviceEnabled(c)) return
        c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
