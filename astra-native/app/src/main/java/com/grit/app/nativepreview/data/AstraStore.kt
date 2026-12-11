package com.grit.app.nativepreview.data

import android.content.Context
import android.media.MediaPlayer
import android.os.VibrationEffect
import androidx.compose.runtime.Immutable
import com.grit.app.AppLimits
import com.grit.app.nativepreview.R
import com.grit.app.nativepreview.data.db.AstraDatabase
import com.grit.app.nativepreview.data.db.CommitmentEntity
import com.grit.app.nativepreview.data.db.DayRecordEntity
import com.grit.app.nativepreview.data.db.TimerStateEntity
import com.grit.app.nativepreview.platform.NotchRing
import com.grit.app.nativepreview.platform.Reminders
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first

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
 * Native port of the installed app's AppProvider (`xa`): same actions, guards, 1 s timer tick with
 * auto-completion, stale-timer cleanup and completion feedback. Persistence: Room (`the-architect`
 * stores) and DataStore (`settings`), written through on every action like the IndexedDB writes.
 * Side effects mirror the web app: reminder rescheduling on schedule-relevant changes (`da`,
 * debounced 250 ms) and on resume (`fa`), notch-ring sync, App Limits reset-hour sync (`Po`).
 */
class AstraStore private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dao = AstraDatabase.get(context).dao()
    private val prefs = LocalPrefs.get(context)
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()
    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()
    private var ticker: Job? = null
    private val loaded = CompletableDeferred<AppState>()
    private var reminderSignature: String? = null
    private var reminderJob: Job? = null

    init { scope.launch { load() } }

    /** For receivers started without UI (reboot restore). */
    suspend fun awaitLoaded(): AppState = loaded.await()

    private suspend fun load() {
        try {
            val s = withContext(Dispatchers.IO) {
                runCatching { LegacyImport.migratePhase2(context, dao, prefs) }   // a bad legacy file must not block startup
                runCatching { WebViewMigration.runIfNeeded(context, dao, prefs) } // Capacitor app data on update (production)
                AppState(loading = false, commitments = dao.commitments().map { it.toModel() }, dayRecords = dao.dayRecords().map { it.toModel() },
                    timer = dao.timer()?.toModel(), settings = prefs.readSettings() ?: AppSettings())
            }
            var timer = s.timer
            // A timer from an earlier day is discarded on load.
            if (timer != null && timer.dayDate < todayKey(s.settings.dailyResetHour)) { timer = null; withContext(Dispatchers.IO) { dao.clearTimer() } }
            _state.value = s.copy(timer = timer)
        } catch (e: Exception) {
            _state.value = AppState(loading = false, error = "Failed to load your data. Please refresh the page.")
        }
        loaded.complete(_state.value)
        syncTicker(); effects()
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    suspend fun createCommitment(n: NewCommitment): Commitment {
        val (c, records) = buildCommitment(n)
        io { dao.insertCommitment(CommitmentEntity.of(c), records.map(DayRecordEntity::of)) }
        _state.update { it.copy(commitments = listOf(c) + it.commitments, dayRecords = it.dayRecords + records) }
        effects(); return c
    }

    suspend fun deleteCommitment(id: String) {
        val clear = _state.value.timer?.commitmentId == id
        io { dao.deleteCommitmentCascade(id, clear) }
        _state.update { s -> s.copy(commitments = s.commitments.filter { it.id != id }, dayRecords = s.dayRecords.filter { it.commitmentId != id },
            timer = if (clear) null else s.timer) }
        syncTicker(); effects()
    }

    /** `startTimer`; throws with the app's messages. */
    suspend fun startTimer(commitmentId: String, date: String? = null) {
        val s = _state.value; val day = date ?: todayKey(s.settings.dailyResetHour)
        val r = s.recordFor(commitmentId, day)
        checkCanStart(s.timer, r)
        val now = System.currentTimeMillis(); val t = newTimer(commitmentId, day, r!!.elapsedSeconds, now)
        io { dao.upsertTimer(TimerStateEntity.of(t)) }
        _state.update { it.copy(timer = t) }; _now.value = now; syncTicker(); effects()
    }

    suspend fun pauseTimer() {
        val t = _state.value.timer ?: return
        if (t.status != TimerStatus.running || t.runStartedAt == null) return
        val now = System.currentTimeMillis(); val p = pauseTimer(t, now)
        val r = _state.value.recordFor(p.commitmentId, p.dayDate)?.let { recordAfterPause(p, it, now) }
        io { dao.saveTimerAndRecord(TimerStateEntity.of(p), r?.let(DayRecordEntity::of)) }
        _state.update { s -> s.copy(timer = p, dayRecords = if (r == null) s.dayRecords else s.dayRecords.replace(r)) }
        _now.value = now; syncTicker(); effects()
    }

    suspend fun resumeTimer() {
        val t = _state.value.timer ?: return
        if (t.status != TimerStatus.paused) return
        val now = System.currentTimeMillis(); val n = resumeTimer(t, now)
        io { dao.upsertTimer(TimerStateEntity.of(n)) }
        _state.update { it.copy(timer = n) }; _now.value = now; syncTicker(); effects()
    }

    suspend fun stopTimer() {
        val t = _state.value.timer ?: return
        val now = System.currentTimeMillis(); val old = _state.value.recordFor(t.commitmentId, t.dayDate)
        val n = old?.let { recordAfterStop(t, it, now) }
        io { dao.saveTimerAndRecord(null, n?.let(DayRecordEntity::of)) }
        _state.update { s -> s.copy(timer = null, dayRecords = if (n == null) s.dayRecords else s.dayRecords.replace(n)) }
        _now.value = now; syncTicker(); effects()
        if (old != null && n != null && old.status != RecordStatus.DONE && n.status == RecordStatus.DONE) completionFeedback()
    }

    suspend fun toggleDayCompletion(commitmentId: String, date: String? = null) {
        val s = _state.value; val day = date ?: todayKey(s.settings.dailyResetHour)
        val r = s.recordFor(commitmentId, day) ?: throw IllegalStateException("This commitment has no scheduled day for that date.")
        val n = toggleDone(r, System.currentTimeMillis())
        io { dao.upsertRecords(listOf(DayRecordEntity.of(n))) }
        _state.update { it.copy(dayRecords = it.dayRecords.replace(n)) }; effects()
    }

    suspend fun updateSettings(change: (AppSettings) -> AppSettings) {
        val n = change(_state.value.settings).normalized()
        io { prefs.writeSettings(n) }
        _state.update { it.copy(settings = n) }; effects()
    }

    /** App returned to the foreground (`resume` listener / `visibilitychange`). */
    fun onResume() {
        val s = _state.value; if (s.loading) return
        scope.launch(Dispatchers.IO) { runCatching { Reminders.schedule(context, s, prefs) }; syncNotch(s) }
    }

    private suspend fun io(block: suspend () -> Unit) = withContext(Dispatchers.IO) { block() }
    private fun List<DayRecord>.replace(r: DayRecord) = map { if (it.id == r.id) r else it }

    private fun effects() {
        val s = _state.value; if (s.loading) return
        // Service-side sync is disk/IPC work: keep it off the main thread.
        scope.launch(Dispatchers.IO) { AppLimits.setResetHour(context, s.settings.dailyResetHour.coerceIn(0, 23)); syncNotch(s) }
        val sig = Reminders.signature(s)
        if (sig != reminderSignature) {
            reminderJob?.cancel()
            // AlarmManager set/cancel are binder calls (24 per pending commitment): run on IO.
            reminderJob = scope.launch { delay(250); reminderSignature = sig; withContext(Dispatchers.IO) { runCatching { Reminders.schedule(context, _state.value, prefs) } } }
        }
    }
    private fun syncNotch(s: AppState) {
        val t = s.timer; NotchRing.sync(context, t, t?.let { s.recordFor(it.commitmentId, it.dayDate) })
    }

    /** 1 s tick while running; auto-completes when the target is reached (`S` in AppProvider). */
    private fun syncTicker() {
        val running = _state.value.timer?.status == TimerStatus.running
        if (!running) { ticker?.cancel(); ticker = null; return }
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                // While a screen observes the clock (lifecycle-aware collectors: only when visible), tick
                // every second; otherwise sleep until the target would be reached or the UI returns.
                val cur = _state.value.timer
                val rec = cur?.let { _state.value.recordFor(it.commitmentId, it.dayDate) }
                if (_now.subscriptionCount.value > 0 || cur == null || rec == null) delay(1000)
                else {
                    val leftMs = ((rec.targetSeconds - totalSeconds(cur, System.currentTimeMillis())) * 1000).toLong().coerceAtLeast(1000)
                    withTimeoutOrNull(leftMs) { _now.subscriptionCount.first { it > 0 } }
                }
                val t = _state.value.timer
                if (t == null || t.status != TimerStatus.running) break
                val now = System.currentTimeMillis(); _now.value = now
                val r = _state.value.recordFor(t.commitmentId, t.dayDate)
                if (r != null && targetReached(t, r, now)) {
                    val n = recordCompleted(t, r, now)
                    io { dao.saveTimerAndRecord(null, DayRecordEntity.of(n)) }
                    _state.update { it.copy(timer = null, dayRecords = it.dayRecords.replace(n)) }
                    effects(); completionFeedback(); break
                }
            }
            ticker = null
        }
    }

    /** `ba`: reminder sound and a 220 ms vibration, per the reminder settings. */
    private fun completionFeedback() {
        val s = _state.value.settings
        if (s.reminderSound) runCatching { MediaPlayer.create(context, R.raw.alert_tune)?.apply { setOnCompletionListener { it.release() }; start() } }
        if (s.reminderVibration) runCatching { Reminders.vibrator(context)?.vibrate(VibrationEffect.createOneShot(220, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    companion object {
        @Volatile private var instance: AstraStore? = null
        fun get(context: Context): AstraStore = instance ?: synchronized(this) {
            instance ?: AstraStore(context.applicationContext).also { instance = it }
        }
    }
}
