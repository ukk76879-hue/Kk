package com.grit.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import com.grit.app.nativepreview.platform.NotchRing
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Kotlin port of the installed app's NotchRingService (floating focus line): a slim green
 * progress line over other apps while a timer is active, draggable, position remembered.
 * Started/stopped by [NotchRing.sync]; reads timer values from the intent only. Class name kept.
 */
class NotchRingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var ui: Context
    private var view: LineView? = null
    private var params: WindowManager.LayoutParams? = null
    private var target = 0.0; private var base = 0.0; private var anchor = 0L
    private var running = false; private var complete = false

    private val tick = object : Runnable {
        override fun run() {
            if (!Settings.canDrawOverlays(this@NotchRingService) || !NotchRing.enabled(this@NotchRingService)) { stopSelf(); return }
            val elapsed = base + if (running) max(0L, SystemClock.elapsedRealtime() - anchor) / 1000.0 else 0.0
            val progress = (elapsed / target).coerceIn(0.0, 1.0).toFloat()
            // Battery: redraw only when the fill moves by at least one pixel (or the state changes),
            // and wake only as often as that can happen (0.5–2 s while running; 1 s while paused).
            val v = view; val px = v?.fillPx(progress) ?: -1
            if (v != null && (px != v.drawnPx || running != v.running || progress >= 1f)) { v.progress = progress; v.running = running; v.drawnPx = px; v.invalidate() }
            if (progress >= 1f) { complete = true; handler.postDelayed({ stopSelf() }, 1500); return }
            val next = if (!running) 1000L else {
                val perPx = target * 1000.0 / max(1, v?.lineWidthPx() ?: 1)
                val toComplete = (target - elapsed) * 1000.0
                minOf(perPx, toComplete).toLong().coerceIn(500L, 2000L)
            }
            handler.postDelayed(this, next)
        }
    }

    override fun onCreate() {
        super.onCreate(); ui = this
        if (Build.VERSION.SDK_INT >= 30) getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.let { d ->
            ui = try { createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null) } catch (_: RuntimeException) { this }
        }
        wm = ui.getSystemService(WINDOW_SERVICE) as WindowManager
    }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Focus pill", NotificationManager.IMPORTANCE_LOW))
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val b = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Focus pill")
            .setContentText("Your focus progress line is showing. Drag it to move it.").setOngoing(true).setShowWhen(false)
        if (launch != null) b.setContentIntent(PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        startForeground(7021, b.build())
        if (i == null || !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        target = i.getDoubleExtra("target", 0.0); base = i.getDoubleExtra("base", 0.0); running = i.getStringExtra("status") == "running"; complete = false
        if (target <= 0 || !target.isFinite() || !base.isFinite()) { stopSelf(); return START_NOT_STICKY }
        if (running) base += max(0L, System.currentTimeMillis() - i.getLongExtra("epoch", System.currentTimeMillis())) / 1000.0
        anchor = SystemClock.elapsedRealtime()
        handler.removeCallbacksAndMessages(null)
        if (view == null) attach()   // keep the existing window (and any drag in progress) on re-sync
        tick.run(); return START_NOT_STICKY
    }

    private fun dp(d: Float) = (d * resources.displayMetrics.density).roundToInt()
    @Suppress("DEPRECATION")
    private fun screen(): Point {
        if (Build.VERSION.SDK_INT >= 30) try { val b = wm.maximumWindowMetrics.bounds; return Point(b.width(), b.height()) } catch (_: RuntimeException) {}
        return Point().also { wm.defaultDisplay.getRealSize(it) }
    }
    /** Bottom edge of the top camera cutout, used only for the default position. */
    private fun cutoutBottom(): Int {
        if (Build.VERSION.SDK_INT < 29) return 0
        val c = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.cutout ?: return 0
        return c.boundingRects.filter { it.top <= dp(40f) && it.height() <= dp(80f) }.maxOfOrNull { it.bottom } ?: 0
    }
    private fun attach() {
        val w = dp(132f) + 2 * dp(10f); val h = dp(24f)   // 4dp line inside a 24dp transparent grab area
        val p = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.LEFT
        if (Build.VERSION.SDK_INT >= 30) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) { p.fitInsetsTypes = 0; p.fitInsetsSides = 0 }
        params = p; placeFromPrefs()
        val v = LineView(ui)
        view = try { wm.addView(v, p); v } catch (_: RuntimeException) { null }
    }
    /** Restores the saved position (x as a fraction of screen width so it survives rotation). */
    private fun placeFromPrefs() {
        val p = params ?: return; val s = screen(); val (xf, y) = NotchRing.position(this)
        p.x = (xf * s.x - p.width / 2f).roundToInt(); p.y = y ?: (max(cutoutBottom(), dp(24f)) + dp(2f)); clamp()
    }
    private fun clamp() { val p = params ?: return; val s = screen(); p.x = p.x.coerceIn(0, max(0, s.x - p.width)); p.y = p.y.coerceIn(0, max(0, s.y - p.height)) }
    private fun savePosition() { val p = params ?: return; val s = screen(); NotchRing.savePosition(this, (p.x + p.width / 2f) / max(1, s.x), p.y) }
    private fun detach() { view?.let { try { wm.removeViewImmediate(it) } catch (_: RuntimeException) {} }; view = null }
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        val v = view; val p = params
        if (v != null && p != null) { placeFromPrefs(); try { wm.updateViewLayout(v, p) } catch (_: RuntimeException) {} }
    }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); detach(); stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy() }

    /** Slim rounded line: dark track, green fill for progress. Drag to move. */
    @SuppressLint("ViewConstructor")
    private inner class LineView(c: Context) : View(c) {
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x9918201B.toInt() }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1f).toFloat(); color = 0x5522C55E }
        private val line = RectF(); private val done = RectF()
        private val touchSlop = ViewConfiguration.get(c).scaledTouchSlop
        var progress = 0f; var running = false; var drawnPx = -1
        fun lineWidthPx() = line.width().toInt().takeIf { it > 0 } ?: (dp(132f))
        fun fillPx(p: Float) = (p.coerceIn(0f, 1f) * lineWidthPx()).toInt()
        private var downX = 0f; private var downY = 0f; private var startX = 0; private var startY = 0; private var dragging = false
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh); val thick = dp(4f).toFloat(); val pad = dp(10f).toFloat()
            line.set(pad, (h - thick) / 2f, w - pad, (h + thick) / 2f)
        }
        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            val r = line.height() / 2f; val p = progress.coerceIn(0f, 1f)
            c.save(); c.scale(1f, if (dragging) 1.15f else 1f, line.centerX(), line.centerY())
            c.drawRoundRect(line, r, r, track); c.drawRoundRect(line, r, r, glow)
            if (p > 0f) {
                fill.color = if (running || p >= 1f) GREEN else GREEN_PAUSED
                done.set(line.left, line.top, max(line.left + line.height(), line.left + line.width() * p), line.bottom)
                c.drawRoundRect(done, r, r, fill)
            }
            c.restore()
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val p = params ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; dragging = false; return true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!dragging && hypot(dx, dy) > touchSlop) { dragging = true; invalidate() }
                    if (dragging) { p.x = startX + dx.roundToInt(); p.y = startY + dy.roundToInt(); clamp(); try { wm.updateViewLayout(this, p) } catch (_: RuntimeException) {} }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (dragging) { dragging = false; savePosition(); invalidate() }; return true }
            }
            return super.onTouchEvent(e)
        }
    }

    private companion object {
        const val CHANNEL = "grit_notch_progress"
        const val GREEN = 0xff22C55E.toInt(); const val GREEN_PAUSED = 0xff86EFAC.toInt()
    }
}

