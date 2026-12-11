package com.grit.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.grit.app.nativepreview.platform.Blockers

/**
 * The installed app's DistractionBlocker (class name kept, so the existing accessibility grant stays
 * valid) with App Limits sharing the same service:
 *  - only Instagram and YouTube windows are inspected for Reels/Shorts (plus app-limit packages,
 *    which AppLimits adds to the filter and handles itself — the two features are independent);
 *  - a blocker is off while its silent marker channel `grit-blocker-<app>-disabled` exists;
 *  - Reels/Shorts are detected by visible view ids of the active window, re-read from the app
 *    (`refresh`) so a node cached from a closing screen never triggers BACK;
 *  - after a BACK the next one waits for the screen transition (Instagram 400 ms, YouTube 750 ms),
 *    so a closing player never causes a second BACK into normal content; instead of dropping the
 *    events inside that window (the old debounce), a re-check runs when it ends;
 *  - after each event up to three trailing re-checks run 400 ms apart (both apps), and they
 *    continue while Reels/Shorts stay visible, so content that appears without a further event,
 *    or a BACK the app swallowed, is still caught.
 */
open class DistractionBlocker : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastBack = 0L
    private var idleChecks = 0
    private val recheck = Runnable { idleChecks++; check() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lastBack = 0L; handler.removeCallbacks(recheck)
        Blockers.invalidate()          // reconnect (crash, update, toggle): re-read the switches
        AppLimits.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event != null) {
            AppLimits.onEvent(this, event)
            val pkg = event.packageName
            if (pkg != null && pkg != INSTAGRAM && pkg != YOUTUBE) return   // app-limit packages: nothing else to do
        }
        idleChecks = 0
        check()
    }

    private fun check() {
        handler.removeCallbacks(recheck)
        val root = rootInActiveWindow ?: return
        if (!root.refresh()) return                                          // window already gone
        val youtube = when (root.packageName?.toString()) { INSTAGRAM -> false; YOUTUBE -> true; else -> return }
        if (!Blockers.enabled(this, instagram = !youtube)) return
        val found = (if (youtube) YOUTUBE_IDS else INSTAGRAM_IDS).any { visible(root, it) }
        var next = RECHECK_MS
        if (found) {
            val guard = if (youtube) YOUTUBE_GUARD_MS else INSTAGRAM_GUARD_MS
            val since = SystemClock.uptimeMillis() - lastBack
            if (lastBack == 0L || since >= guard) { lastBack = SystemClock.uptimeMillis(); performGlobalAction(GLOBAL_ACTION_BACK); next = guard }
            else next = guard - since
        }
        if (found || idleChecks < TRAILING_CHECKS) handler.postDelayed(recheck, next)
    }

    private fun visible(root: AccessibilityNodeInfo, id: String): Boolean =
        root.findAccessibilityNodeInfosByViewId(id)?.any { it != null && it.refresh() && it.isVisibleToUser } == true

    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { stop(); return super.onUnbind(intent) }
    override fun onDestroy() { stop(); super.onDestroy() }
    private fun stop() { handler.removeCallbacks(recheck); AppLimits.detach(this) }

    companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val YOUTUBE = "com.google.android.youtube"
        /** Minimum gap between two BACK actions (screen transition), per app. */
        private const val INSTAGRAM_GUARD_MS = 400L
        private const val YOUTUBE_GUARD_MS = 750L
        /** Delay of the trailing re-checks. */
        private const val RECHECK_MS = 400L
        private const val TRAILING_CHECKS = 3
        private val INSTAGRAM_IDS = listOf("clips_viewer_view_pager", "clips_viewer_pager", "clips_viewer_container", "root_clips_layout",
            "reel_viewer_fragment", "reel_pager").map { "$INSTAGRAM:id/$it" }
        private val YOUTUBE_IDS = listOf("reel_watch_fragment_root", "reel_player_page_container", "reel_progress_bar", "shorts_container")
            .map { "$YOUTUBE:id/$it" }
    }
}
