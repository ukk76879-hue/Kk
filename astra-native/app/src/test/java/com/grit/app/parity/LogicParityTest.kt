package com.grit.app.parity

import com.grit.app.nativepreview.data.*
import com.grit.app.nativepreview.platform.Reminders
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.TimeZone

/**
 * Feeds the scenarios of parity/generate-fixtures.js to the Kotlin port and compares with the
 * results the ORIGINAL JavaScript logic (extracted verbatim from the reference APK bundle) produced.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class LogicParityTest {
    private lateinit var fx: JSONObject
    private var now = 0L

    @Before fun load() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC")); Locale.setDefault(Locale.US)
        fx = JSONObject(javaClass.classLoader!!.getResource("parity-fixtures.json").readText()); now = fx.getLong("now")
    }

    private fun JSONArray.objs() = (0 until length()).map { getJSONObject(it) }
    private fun rec(o: JSONObject) = DayRecord(o.getString("id"), o.getString("commitmentId"), o.getString("date"), o.getLong("targetSeconds"),
        o.getDouble("elapsedSeconds"), RecordStatus.valueOf(o.getString("status")), if (o.has("completedAt") && !o.isNull("completedAt")) o.getLong("completedAt") else null)
    private fun com(o: JSONObject) = Commitment(o.getString("id"), o.getString("name"), o.getLong("dailyTargetSeconds"), o.getInt("durationDays"),
        TrackingType.valueOf(o.getString("trackingType")), o.getString("startDate"), o.getString("endDate"), o.getLong("createdAt"))
    private fun timer(o: JSONObject?) = o?.let { TimerState(it.getString("commitmentId"), it.getString("dayDate"), TimerStatus.valueOf(it.getString("status")),
        it.getDouble("baselineSeconds"), it.getDouble("accumulatedSeconds"), if (it.isNull("runStartedAt")) null else it.getLong("runStartedAt")) }
    private fun assertRec(e: JSONObject, a: DayRecord) = assertEquals(rec(e), a)
    private fun assertTimer(e: JSONObject, a: TimerState) = assertEquals(timer(e), a)

    @Test fun todayKeyAndFormatting() {
        fx.getJSONArray("todayKey").objs().forEach { assertEquals(it.getString("v"), todayKey(it.getInt("h"), now)) }
        fx.getJSONArray("clock").objs().forEach { assertEquals("Mr(${it.getDouble("s")})", it.getString("v"), formatClock(it.getDouble("s"))) }
        fx.getJSONArray("duration").objs().forEach { assertEquals("Nr(${it.getDouble("s")})", it.getString("v"), formatDuration(it.getDouble("s"))) }
    }

    @Test fun validation() = fx.getJSONArray("validate").objs().forEach { c ->
        val f = c.getJSONObject("f"); val expected = c.getJSONObject("v")
        val actual = validateNewCommitment(f.getString("name"), TrackingType.valueOf(f.getString("trackingType")), f.getString("hours"),
            f.getString("minutes"), f.getString("duration"), f.getString("startDate"))
        assertEquals(f.toString(), expected.keys().asSequence().associateWith { expected.getString(it) }, actual)
    }

    @Test fun buildCommitments() {
        val inputs = listOf(Triple("  Study  ", 5400L, Triple(10, "2026-12-05", TrackingType.DURATION)) to ("c1" to now - 10 * 86_400_000L),
            Triple("Walk", 1800L, Triple(3, "2026-12-10", TrackingType.COMPLETION)) to ("c2" to now - 2 * 86_400_000L),
            Triple("Edge", 60L, Triple(1, "2026-12-31", TrackingType.DURATION)) to ("c3" to now))
        fx.getJSONArray("build").objs().forEachIndexed { i, e ->
            val (n, meta) = inputs[i]
            val (c, rs) = buildCommitment(NewCommitment(n.first, n.second, n.third.first, n.third.second, n.third.third), meta.second, meta.first)
            assertEquals(com(e.getJSONObject("habit")), c)
            assertEquals(e.getJSONArray("dayRecords").objs().map(::rec), rs)
        }
    }

    @Test fun timerLifecycle() {
        val t = fx.getJSONObject("timer"); val r = rec(t.getJSONObject("rec")); val m = 60_000L
        val start = newTimer("c1", "2026-12-11", r.elapsedSeconds, now - 40 * m); assertTimer(t.getJSONObject("start"), start)
        val paused = pauseTimer(start, now - 25 * m); assertTimer(t.getJSONObject("paused"), paused)
        val afterPause = recordAfterPause(paused, r, now - 25 * m); assertRec(t.getJSONObject("afterPause"), afterPause)
        val resumed = resumeTimer(paused, now - 10 * m); assertTimer(t.getJSONObject("resumed"), resumed)
        assertRec(t.getJSONObject("stopped"), recordAfterStop(resumed, afterPause, now))
        assertEquals(t.getDouble("totalAtT3"), totalSeconds(resumed, now), 1e-9)
        assertEquals(t.getDouble("cappedAtT3"), cappedSeconds(resumed, r.targetSeconds, now), 1e-9)
        val long = timer(t.getJSONObject("longRun"))!!
        assertEquals(t.getBoolean("reached"), targetReached(long, r, now)); assertRec(t.getJSONObject("completed"), recordCompleted(long, r, now))
        val g = fx.getJSONArray("guards")
        val cases = listOf<Pair<TimerState?, DayRecord?>>(null to null, start to r, null to r.copy(status = RecordStatus.DONE), null to r)
        cases.forEachIndexed { i, (tt, rr) -> assertEquals(g.getString(i), runCatching { checkCanStart(tt, rr); "ok" }.getOrElse { it.message }) }
        val tg = fx.getJSONArray("toggle")
        assertRec(tg.getJSONObject(0), toggleDone(r.copy(status = RecordStatus.DONE, completedAt = 5), 9))
        assertRec(tg.getJSONObject(1), toggleDone(r, 9))
    }

    @Test fun summariesStatusesCalendarAndToday() {
        val mixed = fx.getJSONArray("mixed").objs().map(::rec)
        fx.getJSONArray("summary").objs().forEach { s -> val v = s.getJSONObject("v")
            assertEquals(Summary(v.getInt("totalPlanned"), v.getInt("completedDays"), v.getInt("partialDays"), v.getInt("missedDays"),
                v.getInt("notStartedFuture"), v.getInt("completionPercent"), v.getInt("consistencyPercent")), summarize(mixed, s.getInt("h"), now)) }
        val running = newTimer("c1", "2026-12-11", 300.0, now - 60_000)
        fx.getJSONArray("status").objs().forEachIndexed { i, s ->
            assertEquals(s.getString("none"), dayStatus(mixed[i], null, 0, now).name)
            assertEquals(s.getString("timed"), dayStatus(mixed[i], running, 0, now).name)
            assertEquals(s.getString("reset16"), dayStatus(mixed[i], null, 16, now).name)
        }
        val weeks = fx.getJSONArray("weeks")
        assertEquals((0 until weeks.length()).map { w -> weeks.getJSONArray(w).let { a -> (0 until a.length()).map { if (a.isNull(it)) null else a.getString(it) } } },
            calendarWeeks(mixed).map { w -> w.map { it?.date } })
        val c = com(fx.getJSONArray("build").getJSONObject(0).getJSONObject("habit")); val r = mixed.first { it.date == "2026-12-11" }
        fx.getJSONArray("todayItems").objs().forEach { e ->
            val i = todayItem(c, r, "2026-12-11", timer(e.optJSONObject("timer")), now, 0)
            assertEquals(e.getString("status"), i.status.name); assertEquals(e.getBoolean("isTimedHere"), i.isTimedHere)
            assertEquals(e.getDouble("liveElapsed"), i.liveElapsed, 1e-9); assertEquals(e.getDouble("remaining"), i.remaining, 1e-9); assertEquals(e.getDouble("percent"), i.percent, 1e-9)
        }
    }

    @Test fun reminders() = fx.getJSONArray("reminders").objs().forEach { e ->
        val c = com(e.getJSONObject("c")); val r = rec(e.getJSONObject("r"))
        val a = Reminders.reminderFor(c, r, "2026-12-11", 0, e.getBoolean("timed"), now)
        val v = e.optJSONObject("v")
        if (v == null) assertEquals(null, a) else {
            assertEquals(v.getString("title"), a!!.title); assertEquals(v.getString("actionLabel"), a.action)
            if (v.getString("type") != "DEADLINE") assertEquals(v.getString("body"), a.body)
            else assertEquals(v.getString("body").substringBefore(", ends"), a.body.substringBefore(", ends"))
        }
    }
}
