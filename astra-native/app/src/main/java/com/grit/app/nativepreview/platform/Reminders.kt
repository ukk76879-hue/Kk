package com.grit.app.nativepreview.platform

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.grit.app.nativepreview.MainActivity
import com.grit.app.nativepreview.R
import com.grit.app.nativepreview.data.AppState
import com.grit.app.nativepreview.data.AstraStore
import com.grit.app.nativepreview.data.Commitment
import com.grit.app.nativepreview.data.DayRecord
import com.grit.app.nativepreview.data.DayStatus
import com.grit.app.nativepreview.data.LocalPrefs
import com.grit.app.nativepreview.data.TrackingType
import com.grit.app.nativepreview.data.dayStatus
import com.grit.app.nativepreview.data.daysBetween
import com.grit.app.nativepreview.data.formatDuration
import com.grit.app.nativepreview.data.formatShortDate
import com.grit.app.nativepreview.data.percentAndRemaining
import com.grit.app.nativepreview.data.todayKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Native port of the reminder pipeline (`ui`, `na`, `oa`, `aa`, `Ji`, `Gi`/`Ki`) that the
 * installed app ran through Capacitor LocalNotifications: channel `grit-reminders`, 24 alarms per
 * pending commitment at the chosen frequency, ids `hash(commitmentId) + n`, previous alarms
 * cancelled before rescheduling, restored after reboot.
 */
object Reminders {
    const val CHANNEL = "grit-reminders"
    private val FREQ_HOURS = mapOf("EVERY_1H" to 1, "EVERY_2H" to 2, "EVERY_3H" to 3, "EVERY_4H" to 4, "EVERY_5H" to 5)
    private const val COUNT = 24
    private val TITLES = mapOf("NOT_STARTED" to "Your commitment is waiting.", "BEHIND" to "You're still short today.", "DEADLINE" to "Deadline approaching.")

    data class Reminder(val commitmentId: String, val title: String, val body: String, val action: String)

    /** `ui`: reminder content for one commitment today, or null. */
    fun reminderFor(c: Commitment, r: DayRecord, day: String, resetHour: Int, timedHere: Boolean, nowMs: Long = System.currentTimeMillis()): Reminder? {
        if (r.date != day || timedHere) return null
        val st = dayStatus(r, null, resetHour, nowMs)
        if (st == DayStatus.DONE || st == DayStatus.COMPLETED_LATE || st == DayStatus.MISSED) return null
        val left = daysBetween(day, c.endDate); val deadline = left in 0..1
        if (c.trackingType == TrackingType.COMPLETION) {
            val t = if (deadline) "DEADLINE" else "NOT_STARTED"
            return Reminder(c.id, TITLES.getValue(t), if (deadline) "${c.name} — not done yet, ends ${formatShortDate(c.endDate)}." else "${c.name} — not completed yet today.", "Complete")
        }
        val (_, remaining) = percentAndRemaining(r.elapsedSeconds, r.targetSeconds.toDouble())
        val started = r.elapsedSeconds > 0
        val t = if (deadline) "DEADLINE" else if (started) "BEHIND" else "NOT_STARTED"
        val f = formatDuration(remaining)
        return Reminder(c.id, TITLES.getValue(t), if (deadline) "${c.name} — $f remaining, ends ${formatShortDate(c.endDate)}." else "${c.name} — $f remaining today.",
            if (started) "Continue" else "Start")
    }

    /** `na` */
    fun pending(s: AppState): List<Reminder> {
        if (!s.settings.notificationsEnabled) return emptyList()
        val day = todayKey(s.settings.dailyResetHour)
        return s.commitments.filter { it.startDate <= day && day <= it.endDate }.mapNotNull { c ->
            val r = s.recordFor(c.id, day) ?: return@mapNotNull null
            reminderFor(c, r, day, s.settings.dailyResetHour, s.timer?.commitmentId == c.id && s.timer.dayDate == day)
        }
    }

    /** `ua`: signature of everything that affects the schedule. */
    fun signature(s: AppState): String {
        val st = s.settings; if (!st.notificationsEnabled) return "off"
        val day = todayKey(st.dailyResetHour); val t = s.timer
        val parts = mutableListOf(st.reminderFrequency, st.dailyResetHour.toString(), if (st.reminderSound) "1" else "0", if (st.reminderVibration) "1" else "0",
            if (t != null) "${t.commitmentId}:${t.dayDate}:${t.status.name}" else "-")
        for (c in s.commitments) {
            if (!(c.startDate <= day && day <= c.endDate)) continue
            val r = s.recordFor(c.id, day) ?: continue
            parts += "${c.id}|${c.endDate}|${r.status.name}|${if (r.elapsedSeconds > 0) "1" else "0"}"
        }
        return parts.joinToString("~")
    }

    /** `ta` */
    fun baseId(commitmentId: String): Int { var t = 0L; for (ch in commitmentId) t = (t * 31 + ch.code) % 100_000; return (t * 10).toInt() }

    // ---- permission (`Gi` / `Ki`) ----
    enum class Permission { granted, denied, default }
    fun granted(c: Context) = Build.VERSION.SDK_INT < 33 ||
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    suspend fun permission(c: Context, prefs: LocalPrefs): Permission {
        val enabled = NotificationManagerCompat.from(c).areNotificationsEnabled()
        return when {
            granted(c) && enabled -> Permission.granted
            granted(c) -> Permission.denied                       // blocked in system settings
            prefs.notificationsRequested() -> Permission.denied   // asked before and refused
            else -> Permission.default
        }
    }

    fun ensureChannel(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Astra Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Scheduled reminders for your active commitments."
            enableVibration(true); enableLights(true)
            setSound(Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${c.packageName}/${R.raw.alert_tune}"),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        })
    }

    private fun pi(c: Context, id: Int, title: String = "", body: String = "", commitmentId: String? = null, action: String? = null, flag: Int = PendingIntent.FLAG_UPDATE_CURRENT) =
        PendingIntent.getBroadcast(c, id, Intent(c, ReminderReceiver::class.java).setAction("com.grit.app.REMINDER.$id")
            .putExtra("id", id).putExtra("title", title).putExtra("body", body).putExtra("commitmentId", commitmentId).putExtra("action", action),
            flag or PendingIntent.FLAG_IMMUTABLE)

    private fun at(c: Context, whenMs: Long, op: PendingIntent) {
        val am = c.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, op)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, op)
    }

    /** `aa`: cancel every previously scheduled reminder (pending and shown). */
    suspend fun cancelAll(c: Context, prefs: LocalPrefs) {
        val ids = prefs.reminderIds(); if (ids.isEmpty()) return
        val am = c.getSystemService(AlarmManager::class.java); val nm = NotificationManagerCompat.from(c)
        ids.forEach { id -> am.cancel(pi(c, id)); nm.cancel(id) }
        prefs.setReminderIds(emptyList())
    }

    /** `oa` */
    suspend fun schedule(c: Context, s: AppState, prefs: LocalPrefs, now: Long = System.currentTimeMillis()) {
        cancelAll(c, prefs)
        if (!s.settings.notificationsEnabled || permission(c, prefs) != Permission.granted) return
        val list = pending(s); if (list.isEmpty()) return
        ensureChannel(c)
        val step = FREQ_HOURS.getValue(s.settings.reminderFrequency) * 3_600_000L
        val ids = ArrayList<Int>()
        for (r in list) {
            val base = baseId(r.commitmentId)
            for (n in 1..COUNT) { val id = base + (n - 1); ids += id; at(c, now + n * step, pi(c, id, r.title, r.body, r.commitmentId, r.action)) }
        }
        prefs.setReminderIds(ids)
    }

    /** `Ji`: test reminder 0.8 s from now, plus a 200 ms vibration when vibration is on. */
    fun sendTest(c: Context, vibrate: Boolean) {
        ensureChannel(c)
        val id = (System.currentTimeMillis() % 2_147_483_647L).toInt()
        at(c, System.currentTimeMillis() + 800, pi(c, id, "Astra", "This is what your daily reminder will look like.", flag = PendingIntent.FLAG_ONE_SHOT))
        if (vibrate) vibrator(c)?.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    fun vibrator(c: Context): Vibrator? = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)

    internal fun post(c: Context, i: Intent) {
        if (!granted(c)) return
        ensureChannel(c)
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.astra_star).setContentTitle(i.getStringExtra("title"))
            .setContentText(i.getStringExtra("body")).setStyle(NotificationCompat.BigTextStyle().bigText(i.getStringExtra("body")))
            .setContentIntent(open).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        try { NotificationManagerCompat.from(c).notify(i.getIntExtra("id", 0), n) } catch (_: SecurityException) {}
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders.post(context, intent)
}

/** Reschedules reminders after reboot / app update (Capacitor's LocalNotificationRestoreReceiver equivalent). */
class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = LocalPrefs.get(context)
                Reminders.schedule(context, AstraStore.get(context).awaitLoaded(), prefs)
            } catch (_: Exception) {} finally { pending.finish() }
        }
    }
}
