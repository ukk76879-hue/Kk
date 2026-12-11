package com.grit.app.nativepreview.data

import android.content.Context
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.AtomicFile
import androidx.compose.runtime.Immutable
import com.grit.app.nativepreview.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Immutable
data class AppState(
    val loading: Boolean = true,
    val error: String? = null,
    val commitments: List<Commitment> = emptyList(),
    val dayRecords: List<DayRecord> = emptyList(),
    val timer: TimerState? = null,
    val settings: AppSettings = AppSettings(),
) {
    fun recordsFor(id: String) = dayRecords.filter { it.commitmentId == id }.sortedBy { it.date }
    fun recordFor(id: String, date: String) = dayRecords.firstOrNull { it.commitmentId == id && it.date == date }
}

/**
 * Native port of the installed app's AppProvider (`xa`): the same actions, guards, 1 s timer
 * tick with auto-completion, stale-timer cleanup and completion feedback. Data is the preview
 * package's own local file — it does not read or change the installed app's data (Phase 4).
 */
class AstraStore private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val file = AtomicFile(File(context.filesDir, "astra-native-preview.json"))
    private val ioLock = Mutex()
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()
    /** `p` in AppProvider: clock re-published every second while a timer runs. */
    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()
    private var ticker: Job? = null

    init { scope.launch { load() } }

    private suspend fun load() {
        try {
            val loaded = withContext(Dispatchers.IO) { read() }
            var timer = loaded.timer
            // A timer from an earlier GRIT day is discarded on load.
            if (timer != null && timer.dayDate < todayKey(loaded.settings.dailyResetHour)) timer = null
            _state.value = loaded.copy(loading = false, timer = timer)
            if (timer !== loaded.timer) persist()
        } catch (e: Exception) {
            _state.value = AppState(loading = false, error = "Failed to load your data. Please refresh the page.")
        }
        syncTicker()
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    suspend fun createCommitment(n: NewCommitment): Commitment {
        val (c, records) = buildCommitment(n)
        _state.update { it.copy(commitments = listOf(c) + it.commitments, dayRecords = it.dayRecords + records) }
        persist(); return c
    }

    suspend fun deleteCommitment(id: String) {
        _state.update { s -> s.copy(commitments = s.commitments.filter { it.id != id }, dayRecords = s.dayRecords.filter { it.commitmentId != id },
            timer = if (s.timer?.commitmentId == id) null else s.timer) }
        persist(); syncTicker()
    }

    /** `startTimer`; throws with the app's messages. */
    suspend fun startTimer(commitmentId: String, date: String? = null) {
        val s = _state.value; val day = date ?: todayKey(s.settings.dailyResetHour)
        val r = s.recordFor(commitmentId, day)
        checkCanStart(s.timer, r)
        val now = System.currentTimeMillis()
        _state.update { it.copy(timer = newTimer(commitmentId, day, r!!.elapsedSeconds, now)) }
        _now.value = now; persist(); syncTicker()
    }

    suspend fun pauseTimer() {
        val t = _state.value.timer ?: return
        if (t.status != TimerStatus.running || t.runStartedAt == null) return
        val now = System.currentTimeMillis(); val p = pauseTimer(t, now)
        _state.update { s ->
            val r = s.recordFor(p.commitmentId, p.dayDate)
            s.copy(timer = p, dayRecords = if (r == null) s.dayRecords else s.dayRecords.replace(recordAfterPause(p, r, now)))
        }
        _now.value = now; persist(); syncTicker()
    }

    suspend fun resumeTimer() {
        val t = _state.value.timer ?: return
        if (t.status != TimerStatus.paused) return
        val now = System.currentTimeMillis()
        _state.update { it.copy(timer = resumeTimer(t, now)) }
        _now.value = now; persist(); syncTicker()
    }

    suspend fun stopTimer() {
        val t = _state.value.timer ?: return
        val now = System.currentTimeMillis(); var completed = false
        _state.update { s ->
            val r = s.recordFor(t.commitmentId, t.dayDate)
            if (r == null) s.copy(timer = null) else {
                val n = recordAfterStop(t, r, now); completed = r.status != RecordStatus.DONE && n.status == RecordStatus.DONE
                s.copy(timer = null, dayRecords = s.dayRecords.replace(n))
            }
        }
        _now.value = now; persist(); syncTicker()
        if (completed) completionFeedback()
    }

    suspend fun toggleDayCompletion(commitmentId: String, date: String? = null) {
        val s = _state.value; val day = date ?: todayKey(s.settings.dailyResetHour)
        val r = s.recordFor(commitmentId, day) ?: throw IllegalStateException("This commitment has no scheduled day for that date.")
        _state.update { it.copy(dayRecords = it.dayRecords.replace(toggleDone(r, System.currentTimeMillis()))) }
        persist()
    }

    suspend fun updateSettings(change: (AppSettings) -> AppSettings) {
        _state.update { it.copy(settings = change(it.settings).normalized()) }
        persist()
    }

    private fun List<DayRecord>.replace(r: DayRecord) = map { if (it.id == r.id) r else it }

    /** 1 s tick while running; auto-completes when the target is reached (`S` in AppProvider). */
    private fun syncTicker() {
        val running = _state.value.timer?.status == TimerStatus.running
        if (!running) { ticker?.cancel(); ticker = null; return }
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                delay(1000)
                val t = _state.value.timer
                if (t == null || t.status != TimerStatus.running) break
                val now = System.currentTimeMillis(); _now.value = now
                val r = _state.value.recordFor(t.commitmentId, t.dayDate)
                if (r != null && targetReached(t, r, now)) {
                    _state.update { it.copy(timer = null, dayRecords = it.dayRecords.replace(recordCompleted(t, r, now))) }
                    persist(); completionFeedback(); break
                }
            }
            ticker = null
        }
    }

    /** `ba`: reminder sound and a 220 ms vibration, per the reminder settings. */
    private fun completionFeedback() {
        val s = _state.value.settings
        if (s.reminderSound) runCatching {
            MediaPlayer.create(context, R.raw.alert_tune)?.apply { setOnCompletionListener { it.release() }; start() }
        }
        if (s.reminderVibration) runCatching {
            val v = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java).defaultVibrator
                else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
            v?.vibrate(VibrationEffect.createOneShot(220, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    // ---- persistence (same field names as the IndexedDB stores) ----

    private suspend fun persist() {
        val snapshot = _state.value
        withContext(Dispatchers.IO) { ioLock.withLock { write(snapshot) } }
    }

    private fun write(s: AppState) {
        val root = JSONObject()
            .put("version", 1)
            .put("commitments", JSONArray(s.commitments.map { c -> JSONObject().put("id", c.id).put("name", c.name)
                .put("dailyTargetSeconds", c.dailyTargetSeconds).put("durationDays", c.durationDays).put("trackingType", c.trackingType.name)
                .put("startDate", c.startDate).put("endDate", c.endDate).put("createdAt", c.createdAt) }))
            .put("dayRecords", JSONArray(s.dayRecords.map { r -> JSONObject().put("id", r.id).put("commitmentId", r.commitmentId)
                .put("date", r.date).put("targetSeconds", r.targetSeconds).put("elapsedSeconds", r.elapsedSeconds).put("status", r.status.name)
                .apply { r.completedAt?.let { put("completedAt", it) } } }))
            .put("timerState", s.timer?.let { t -> JSONObject().put("id", "current").put("commitmentId", t.commitmentId).put("dayDate", t.dayDate)
                .put("status", t.status.name).put("baselineSeconds", t.baselineSeconds).put("accumulatedSeconds", t.accumulatedSeconds)
                .put("runStartedAt", t.runStartedAt ?: JSONObject.NULL) } ?: JSONObject.NULL)
            .put("settings", s.settings.let { st -> JSONObject().put("id", "app").put("theme", st.theme).put("notificationsEnabled", st.notificationsEnabled)
                .put("hasOnboarded", st.hasOnboarded).put("reminderSound", st.reminderSound).put("reminderVibration", st.reminderVibration)
                .put("reminderFrequency", st.reminderFrequency).put("dailyResetHour", st.dailyResetHour) })
        val out = file.startWrite()
        try { out.write(root.toString().toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }

    private fun read(): AppState {
        if (!file.baseFile.exists()) return AppState()
        val o = JSONObject(String(file.readFully()))
        val cs = o.optJSONArray("commitments") ?: JSONArray()
        val rs = o.optJSONArray("dayRecords") ?: JSONArray()
        val commitments = (0 until cs.length()).map { i -> cs.getJSONObject(i).let { c -> Commitment(c.getString("id"), c.getString("name"),
            c.getLong("dailyTargetSeconds"), c.getInt("durationDays"), TrackingType.valueOf(c.optString("trackingType", "DURATION")),
            c.getString("startDate"), c.getString("endDate"), c.getLong("createdAt")) } }.sortedByDescending { it.createdAt }
        val records = (0 until rs.length()).map { i -> rs.getJSONObject(i).let { r -> DayRecord(r.getString("id"), r.getString("commitmentId"),
            r.getString("date"), r.getLong("targetSeconds"), r.getDouble("elapsedSeconds"), RecordStatus.valueOf(r.getString("status")),
            if (r.has("completedAt") && !r.isNull("completedAt")) r.getLong("completedAt") else null) } }
        val t = o.optJSONObject("timerState")?.let { t -> TimerState(t.getString("commitmentId"), t.getString("dayDate"),
            TimerStatus.valueOf(t.getString("status")), t.getDouble("baselineSeconds"), t.getDouble("accumulatedSeconds"),
            if (t.isNull("runStartedAt")) null else t.getLong("runStartedAt")) }
        val st = o.optJSONObject("settings")?.let { s -> AppSettings(s.optString("theme", "light"), s.optBoolean("notificationsEnabled"),
            s.optBoolean("hasOnboarded"), s.optBoolean("reminderSound", true), s.optBoolean("reminderVibration", true),
            s.optString("reminderFrequency", "EVERY_1H"), s.optInt("dailyResetHour", 0)).normalized() } ?: AppSettings()
        return AppState(commitments = commitments, dayRecords = records, timer = t, settings = st)
    }

    companion object {
        @Volatile private var instance: AstraStore? = null
        fun get(context: Context): AstraStore = instance ?: synchronized(this) {
            instance ?: AstraStore(context.applicationContext).also { instance = it }
        }
    }
}
