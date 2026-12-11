package com.grit.app.nativepreview.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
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

    fun read(c: Context): State {
        val ids = c.getSystemService(NotificationManager::class.java).notificationChannels.map { it.id }.toSet()
        return State(INSTAGRAM !in ids, YOUTUBE !in ids)
    }

    fun setEnabled(c: Context, instagram: Boolean, enabled: Boolean) {
        val nm = c.getSystemService(NotificationManager::class.java); val id = if (instagram) INSTAGRAM else YOUTUBE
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
