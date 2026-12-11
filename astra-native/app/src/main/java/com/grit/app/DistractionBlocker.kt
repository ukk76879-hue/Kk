package com.grit.app

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Kotlin port of the installed app's DistractionBlocker (decompiled from its dex), unchanged in
 * behaviour, and keeping the class name `com.grit.app.DistractionBlocker` so the user's existing
 * accessibility grant stays valid when shipped under the original package:
 *  - only Instagram and YouTube windows are inspected (plus app-limit packages added by AppLimits);
 *  - a blocker is off while its silent marker channel `grit-blocker-<app>-disabled` exists;
 *  - Reels/Shorts are detected by visible view ids, then BACK is performed, debounced 200 ms
 *    (Instagram) / 750 ms (YouTube); Instagram is re-checked 400 ms later.
 */
open class DistractionBlocker : AccessibilityService(), Runnable {
    private var lastBack = 0L
    private val retryHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() { super.onServiceConnected(); AppLimits.attach(this) }

    private fun hasVisible(root: AccessibilityNodeInfo, id: String): Boolean =
        root.findAccessibilityNodeInfosByViewId(id)?.any { it != null && it.isVisibleToUser } == true

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        retryHandler.removeCallbacks(this)
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName
        val youtube: Boolean; val marker: String
        when {
            TextUtils.equals(pkg, INSTAGRAM) -> { youtube = false; marker = "grit-blocker-instagram-disabled" }
            TextUtils.equals(pkg, YOUTUBE) -> { youtube = true; marker = "grit-blocker-youtube-disabled" }
            else -> return
        }
        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && nm.getNotificationChannel(marker) != null) return
        if (!youtube) retryHandler.postDelayed(this, 400)
        val now = SystemClock.uptimeMillis()
        if (now - lastBack < if (youtube) 750 else 200) return
        val ids = if (youtube) YOUTUBE_IDS else INSTAGRAM_IDS
        if (ids.any { hasVisible(root, it) }) { lastBack = now; performGlobalAction(GLOBAL_ACTION_BACK) }
    }

    override fun run() = onAccessibilityEvent(null)
    override fun onInterrupt() {}
    override fun onDestroy() { AppLimits.detach(this); retryHandler.removeCallbacks(this); super.onDestroy() }

    companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val YOUTUBE = "com.google.android.youtube"
        private val INSTAGRAM_IDS = listOf("clips_viewer_view_pager", "clips_viewer_pager", "clips_viewer_container", "root_clips_layout",
            "reel_viewer_fragment", "reel_pager").map { "$INSTAGRAM:id/$it" }
        private val YOUTUBE_IDS = listOf("reel_watch_fragment_root", "reel_player_page_container", "reel_progress_bar", "shorts_container")
            .map { "$YOUTUBE:id/$it" }
    }
}
