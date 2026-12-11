package com.grit.app.nativepreview.data

import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/*
 * Line-for-line port of the installed app's pure business logic (index-grit-axiom-polish.js,
 * functions wr…ui). Behaviour is intentionally unchanged; comments name the original function.
 */

private val Iso = DateTimeFormatter.ISO_LOCAL_DATE
private fun parse(d: String): LocalDate = LocalDate.parse(d, Iso)

/** `wr`: today's date string, rolled back by the daily reset hour. */
fun todayKey(resetHour: Int = 0, nowMs: Long = System.currentTimeMillis()): String {
    var t = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
    if (resetHour > 0) t = t.minusHours(resetHour.toLong())
    return t.toLocalDate().format(Iso)
}
/** `Tr` for an epoch timestamp. */
fun dateKeyOf(epochMs: Long): String = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate().format(Iso)
/** `Dr` */
fun addDays(d: String, n: Int): String = parse(d).plusDays(n.toLong()).format(Iso)
/** `Or` */
fun endDateFor(start: String, days: Int): String = addDays(start, max(1, days) - 1)
/** `kr` */
fun dateRange(from: String, to: String): List<String> {
    val out = ArrayList<String>(); var d = from; var i = 0
    while (d <= to && i < 100_000) { out += d; d = addDays(d, 1); i++ }
    return out
}
/** `Ar` / `jr` */
fun isPast(d: String, resetHour: Int, nowMs: Long = System.currentTimeMillis()) = d < todayKey(resetHour, nowMs)
fun isToday(d: String, resetHour: Int, nowMs: Long = System.currentTimeMillis()) = d == todayKey(resetHour, nowMs)
/** `li` */
fun daysBetween(a: String, b: String): Int = ChronoUnit.DAYS.between(parse(a), parse(b)).toInt()
/** Day of week, Sunday = 0 (JS getDay). */
fun weekdaySun0(d: String): Int = parse(d).dayOfWeek.value % 7
fun dayOfMonth(d: String): Int = parse(d).dayOfMonth

/** `Mr`: h:mm:ss or m:ss. */
fun formatClock(seconds: Double): String {
    val t = max(0.0, floor(seconds)).toLong(); val h = t / 3600; val m = t % 3600 / 60; val s = t % 60
    return if (h > 0) "$h:${m.pad()}:${s.pad()}" else "$m:${s.pad()}"
}
/** `Nr`: 1h 30m / 1h / 30m. */
fun formatDuration(seconds: Double): String {
    val t = max(0.0, seconds).roundToLong(); val h = t / 3600; val m = (t % 3600 / 60.0).roundToInt()
    return if (h > 0 && m > 0) "${h}h ${m}m" else if (h > 0) "${h}h" else "${m}m"
}
private fun Long.pad() = toString().padStart(2, '0')

/** `Pr`: weekday short, day 2-digit, month short, year — in the device locale (like Intl). */
fun formatLongDate(d: String, locale: Locale = Locale.getDefault()): String =
    parse(d).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEddMMMyyyy"), locale))
/** `Fr`: day 2-digit, month short. */
fun formatShortDate(d: String, locale: Locale = Locale.getDefault()): String =
    parse(d).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "ddMMM"), locale))

/** `Lr` */
fun targetLabel(c: Commitment) = if (c.trackingType == TrackingType.COMPLETION) "Completion" else "${formatDuration(c.dailyTargetSeconds.toDouble())} / day"

/** `Rr`: form validation. Keys: name, hours, minutes, duration, startDate. */
fun validateNewCommitment(name: String, type: TrackingType, hours: String, minutes: String, duration: String, startDate: String): Map<String, String> {
    val completion = type == TrackingType.COMPLETION
    val c = hours.toDoubleOrNull() ?: Double.NaN; val l = minutes.toDoubleOrNull() ?: Double.NaN; val u = duration.toDoubleOrNull() ?: Double.NaN
    val d = if (completion) 0.0 else (c.orZero()) * 3600 + (l.orZero()) * 60
    val f = LinkedHashMap<String, String>()
    if (name.isBlank()) f["name"] = "Commitment name is required."
    if (!completion) {
        if (hours.isEmpty() && minutes.isEmpty()) f["hours"] = "Daily target is required."
        if (c < 0 || l < 0 || l > 59) f["minutes"] = "Enter a valid duration."
        if (d <= 0) f["hours"] = "Daily target must be greater than zero."
    }
    if (duration.isEmpty() || !(u >= 1) || u != floor(u)) f["duration"] = "Duration must be a whole number of at least 1 day."
    if (startDate.isEmpty()) f["startDate"] = "Start date is required."
    return f
}
private fun Double.orZero() = if (isNaN() || this == 0.0) 0.0 else this

fun recordId(commitmentId: String, date: String) = "${commitmentId}_$date"

/** `Br`: build a commitment and all its scheduled day records. */
fun buildCommitment(n: NewCommitment, nowMs: Long = System.currentTimeMillis(), id: String = UUID.randomUUID().toString()): Pair<Commitment, List<DayRecord>> {
    val end = endDateFor(n.startDate, n.durationDays)
    val target = if (n.trackingType == TrackingType.COMPLETION) 0L else n.dailyTargetSeconds
    val c = Commitment(id, n.name.trim(), target, n.durationDays, n.trackingType, n.startDate, end, nowMs)
    return c to dateRange(n.startDate, end).map { DayRecord(recordId(id, it), id, it, target, 0.0, RecordStatus.NOT_STARTED) }
}

/** `Vr` / `Hr` / `Ur` */
fun markDone(r: DayRecord, nowMs: Long) = if (r.status == RecordStatus.DONE) r else r.copy(status = RecordStatus.DONE, completedAt = nowMs)
fun unmarkDone(r: DayRecord) = if (r.status == RecordStatus.DONE) r.copy(status = RecordStatus.NOT_STARTED, completedAt = null) else r
fun toggleDone(r: DayRecord, nowMs: Long) = if (r.status == RecordStatus.DONE) unmarkDone(r) else markDone(r, nowMs)

/** `Wr` */
fun percentAndRemaining(elapsed: Double, target: Double): Pair<Double, Double> =
    (if (target > 0) min(100.0, elapsed / target * 100) else 0.0) to max(0.0, target - elapsed)

/** `Gr` / `Kr` / `qr` */
fun sessionSeconds(t: TimerState, nowMs: Long): Double =
    t.accumulatedSeconds + if (t.status == TimerStatus.running && t.runStartedAt != null) max(0.0, (nowMs - t.runStartedAt) / 1000.0) else 0.0
fun totalSeconds(t: TimerState, nowMs: Long) = t.baselineSeconds + sessionSeconds(t, nowMs)
fun cappedSeconds(t: TimerState, target: Long, nowMs: Long) = min(target.toDouble(), totalSeconds(t, nowMs))

/** `Jr`: start guards, with the app's exact messages. */
fun checkCanStart(timer: TimerState?, record: DayRecord?) {
    if (timer != null) throw IllegalStateException("Another timer is already running. Stop it before starting a new one.")
    if (record == null) throw IllegalStateException("This commitment has no scheduled target for today.")
    if (record.status == RecordStatus.DONE) throw IllegalStateException("Today’s target is already complete.")
}
/** `Yr` */
fun newTimer(commitmentId: String, day: String, baseline: Double, nowMs: Long) =
    TimerState(commitmentId, day, TimerStatus.running, baseline, 0.0, nowMs)
/** `Xr` */
fun pauseTimer(t: TimerState, nowMs: Long): TimerState {
    if (t.status != TimerStatus.running || t.runStartedAt == null) return t
    return t.copy(status = TimerStatus.paused, accumulatedSeconds = t.accumulatedSeconds + max(0.0, (nowMs - t.runStartedAt) / 1000.0), runStartedAt = null)
}
/** `Zr` */
fun resumeTimer(t: TimerState, nowMs: Long) = if (t.status == TimerStatus.paused) t.copy(status = TimerStatus.running, runStartedAt = nowMs) else t
/** `Qr`: record after pause. */
fun recordAfterPause(t: TimerState, r: DayRecord, nowMs: Long): DayRecord {
    val e = cappedSeconds(t, r.targetSeconds, nowMs)
    return r.copy(elapsedSeconds = e, status = if (e > 0) RecordStatus.PARTIAL else r.status)
}
/** `$r`: record after stop. */
fun recordAfterStop(t: TimerState, r: DayRecord, nowMs: Long): DayRecord {
    val e = cappedSeconds(t, r.targetSeconds, nowMs); val done = e >= r.targetSeconds
    return r.copy(elapsedSeconds = e, status = if (done) RecordStatus.DONE else if (e > 0) RecordStatus.PARTIAL else r.status,
        completedAt = if (done) r.completedAt ?: nowMs else r.completedAt)
}
/** `ei` */
fun targetReached(t: TimerState, r: DayRecord, nowMs: Long) = totalSeconds(t, nowMs) >= r.targetSeconds
/** `ti`: record when the running timer reaches the target. */
fun recordCompleted(t: TimerState, r: DayRecord, nowMs: Long) =
    r.copy(elapsedSeconds = cappedSeconds(t, r.targetSeconds, nowMs), status = RecordStatus.DONE, completedAt = r.completedAt ?: nowMs)

/** `ni` */
fun summarize(records: List<DayRecord>, resetHour: Int, nowMs: Long = System.currentTimeMillis()): Summary {
    var done = 0; var partial = 0; var missed = 0; var future = 0
    val today = todayKey(resetHour, nowMs)
    for (o in records) {
        val due = o.date < today || o.date == today
        if (o.status == RecordStatus.DONE) { done++; continue }
        if (!due) { future++; continue }
        if (o.date == today) { if (o.elapsedSeconds > 0) partial++ else future++; continue }
        if (o.elapsedSeconds > 0) partial++ else missed++
    }
    val total = records.size; val counted = done + partial + missed
    return Summary(total, done, partial, missed, future,
        if (total > 0) jsRound(done * 100.0 / total) else 0, if (counted > 0) jsRound(done * 100.0 / counted) else 0)
}
/** JavaScript Math.round (half up, towards +∞). */
fun jsRound(v: Double): Int = floor(v + 0.5).toInt()

/** `ri` */
fun dayStatus(r: DayRecord, timer: TimerState?, resetHour: Int, nowMs: Long = System.currentTimeMillis()): DayStatus {
    val timed = timer != null && timer.commitmentId == r.commitmentId && timer.dayDate == r.date
    if (r.status == RecordStatus.DONE) return if (r.completedAt != null && dateKeyOf(r.completedAt) > r.date) DayStatus.COMPLETED_LATE else DayStatus.DONE
    if (timed && timer!!.status == TimerStatus.running) return DayStatus.IN_PROGRESS
    val past = isPast(r.date, resetHour, nowMs)
    return if (r.elapsedSeconds > 0) (if (past) DayStatus.MISSED else DayStatus.PARTIAL) else if (past) DayStatus.MISSED else DayStatus.NOT_STARTED
}

/** `ai`: calendar weeks (Sunday-first) with leading/trailing blanks. */
fun calendarWeeks(records: List<DayRecord>): List<List<DayRecord?>> {
    if (records.isEmpty()) return emptyList()
    val weeks = ArrayList<List<DayRecord?>>(); var row = ArrayList<DayRecord?>()
    repeat(weekdaySun0(records[0].date)) { row += null }
    for (r in records) { row += r; if (row.size == 7) { weeks += row; row = ArrayList() } }
    if (row.isNotEmpty()) { while (row.size < 7) row += null; weeks += row }
    return weeks
}

/** `oi` */
fun todayItem(c: Commitment, r: DayRecord, day: String, timer: TimerState?, nowMs: Long, resetHour: Int): TodayItem {
    val type = c.trackingType
    val here = timer?.commitmentId == c.id && timer.dayDate == day
    val live = if (here && timer != null) cappedSeconds(timer, r.targetSeconds, nowMs) else r.elapsedSeconds
    val (pct, rem) = if (type == TrackingType.COMPLETION) (if (r.status == RecordStatus.DONE) 100.0 else 0.0) to 0.0
        else percentAndRemaining(live, r.targetSeconds.toDouble())
    return TodayItem(c, type, r, dayStatus(r, timer, resetHour, nowMs), live, rem, pct, here)
}

/** `Ka`: name capitalisation used by onboarding and the Today greeting. */
fun capitalizeName(s: String): String { val t = s.trim(); return if (t.isEmpty()) "" else t[0].uppercase() + t.substring(1).lowercase() }

/** `Mo`: 0 → 12:00 AM. */
fun hourLabel(h: Int) = "${if (h % 12 == 0) 12 else h % 12}:00 ${if (h < 12) "AM" else "PM"}"
