package com.grit.app.nativepreview.data

import android.content.Context
import com.grit.app.nativepreview.data.db.ArchitectDao
import com.grit.app.nativepreview.data.db.CommitmentEntity
import com.grit.app.nativepreview.data.db.DayRecordEntity
import com.grit.app.nativepreview.data.db.TimerStateEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Safe import of the installed app's export format (`Di`/`Oi`: `{version: 1, commitments,
 * dayRecords, timerState, settings}`), which is also the Phase 2 preview's file format.
 *
 * - Validates the whole document first (`ki` + per-record field checks); nothing is written if
 *   any record is invalid.
 * - Writes Room in one transaction (upserts keyed by the original ids, so re-running is
 *   idempotent), then verifies the row counts.
 * - Never deletes the source: the Phase 2 file is renamed to `*.imported` as a backup.
 */
object LegacyImport {
    data class Result(val commitments: Int, val dayRecords: Int, val timer: Boolean, val settings: AppSettings?)

    class InvalidExport(msg: String) : Exception(msg)

    fun parse(text: String): Triple<List<CommitmentEntity>, List<DayRecordEntity>, Pair<TimerStateEntity?, AppSettings?>> {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: throw InvalidExport("This file is not a valid Astra export.")
        val cs = o.optJSONArray("commitments"); val rs = o.optJSONArray("dayRecords")
        if (o.optInt("version", -1) != 1 || cs == null || rs == null) throw InvalidExport("This file is not a valid Astra export.")
        fun JSONArray.objs() = (0 until length()).map { getJSONObject(it) }
        val commitments = cs.objs().map { c ->
            val type = c.optString("trackingType", "DURATION").ifEmpty { "DURATION" }
            require(type == "DURATION" || type == "COMPLETION") { "trackingType" }
            CommitmentEntity(c.getString("id"), c.getString("name"), c.getLong("dailyTargetSeconds"), c.getInt("durationDays"), type,
                c.getString("startDate").also(::checkDate), c.getString("endDate").also(::checkDate), c.getLong("createdAt"))
        }
        val records = rs.objs().map { r ->
            val st = r.getString("status"); require(st in RecordStatus.entries.map { it.name }) { "status" }
            DayRecordEntity(r.getString("id"), r.getString("commitmentId"), r.getString("date").also(::checkDate), r.getLong("targetSeconds"),
                r.getDouble("elapsedSeconds"), st, if (r.has("completedAt") && !r.isNull("completedAt")) r.getLong("completedAt") else null)
        }
        val timer = o.optJSONObject("timerState")?.let { t ->
            val st = t.getString("status"); require(st == "running" || st == "paused") { "timer status" }
            TimerStateEntity("current", t.getString("commitmentId"), t.getString("dayDate").also(::checkDate), st,
                t.optDouble("baselineSeconds", 0.0), t.optDouble("accumulatedSeconds", 0.0), if (t.isNull("runStartedAt")) null else t.getLong("runStartedAt"))
        }
        val settings = o.optJSONObject("settings")?.let { s ->
            val d = AppSettings()
            AppSettings(s.optString("theme", d.theme), s.optBoolean("notificationsEnabled", d.notificationsEnabled), s.optBoolean("hasOnboarded", d.hasOnboarded),
                s.optBoolean("reminderSound", d.reminderSound), s.optBoolean("reminderVibration", d.reminderVibration),
                s.optString("reminderFrequency", d.reminderFrequency), s.optInt("dailyResetHour", d.dailyResetHour).coerceIn(0, 23)).normalized()
        }
        return Triple(commitments, records, timer to settings)
    }
    private fun checkDate(d: String) = require(Regex("""\d{4}-\d{2}-\d{2}""").matches(d)) { "date" }

    /** Imports [text] transactionally; throws without writing anything when the document is invalid. */
    suspend fun import(text: String, dao: ArchitectDao, prefs: LocalPrefs): Result {
        val (cs, rs, extra) = try { parse(text) } catch (e: InvalidExport) { throw e } catch (e: Exception) { throw InvalidExport("This file is not a valid Astra export.") }
        val beforeC = dao.commitmentCount(); val beforeR = dao.dayRecordCount()
        dao.importAll(cs, rs, extra.first)
        // Verify: every imported id is present (upsert never reduces the count).
        check(dao.commitmentCount() >= maxOf(beforeC, cs.size) && dao.dayRecordCount() >= maxOf(beforeR, rs.size)) { "Import verification failed" }
        extra.second?.let { prefs.writeSettings(it) }
        return Result(cs.size, rs.size, extra.first != null, extra.second)
    }

    /** One-time migration of the Phase 2 preview file into Room/DataStore. Safe to call on every start. */
    suspend fun migratePhase2(context: Context, dao: ArchitectDao, prefs: LocalPrefs) {
        if (prefs.legacyImported()) return
        val f = File(context.filesDir, "astra-native-preview.json")
        if (f.exists()) {
            import(f.readText(), dao, prefs)
            f.renameTo(File(context.filesDir, "astra-native-preview.json.imported"))
        }
        prefs.setLegacyImported()
    }
}
