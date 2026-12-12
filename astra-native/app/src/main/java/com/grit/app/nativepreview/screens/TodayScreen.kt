@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.grit.app.nativepreview.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grit.app.nativepreview.data.AppState
import com.grit.app.nativepreview.data.DayStatus
import com.grit.app.nativepreview.data.RecordStatus
import com.grit.app.nativepreview.data.TimerState
import com.grit.app.nativepreview.data.TimerStatus
import com.grit.app.nativepreview.data.TodayItem
import com.grit.app.nativepreview.data.TrackingType
import com.grit.app.nativepreview.data.addDays
import com.grit.app.nativepreview.data.capitalizeName
import com.grit.app.nativepreview.data.formatClock
import com.grit.app.nativepreview.data.formatDuration
import com.grit.app.nativepreview.data.formatLongDate
import com.grit.app.nativepreview.data.jsRound
import com.grit.app.nativepreview.data.todayItem
import com.grit.app.nativepreview.data.todayKey
import com.grit.app.nativepreview.ui.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** `Za` + `Qa`: today's and yesterday's rows. */
private fun todayRows(s: AppState, now: Long): Pair<List<TodayItem>, List<TodayItem>> {
    val reset = s.settings.dailyResetHour; val day = todayKey(reset, now); val y = addDays(day, -1)
    val today = s.commitments.filter { it.startDate <= day && day <= it.endDate }
        .mapNotNull { c -> s.recordFor(c.id, day)?.let { todayItem(c, it, day, s.timer, now, reset) } }
    val yesterday = s.commitments.filter { it.startDate <= y && y <= it.endDate }
        .mapNotNull { c -> s.recordFor(c.id, y)?.takeIf { it.status != RecordStatus.DONE }?.let { todayItem(c, it, y, s.timer, now, reset) } }
    return today to yesterday
}
private val TodayItem.complete get() = status == DayStatus.DONE || status == DayStatus.COMPLETED_LATE

@Stable
private class TodayControls(val start: (String, String) -> Unit, val toggle: (String, String) -> Unit, val pause: () -> Unit,
                            val resume: () -> Unit, val stop: () -> Unit, val open: (String) -> Unit)

/** `uo` Today screen. */
@Composable
fun TodayScreen() {
    val store = LocalStore.current; val prefs = LocalPrefsStore.current
    val s by store.state.collectAsStateWithLifecycle(); val now by store.now.collectAsStateWithLifecycle()
    val c = astraColors(); val nav = LocalNav.current; val feedback = LocalFeedback.current
    val scope = rememberCoroutineScope()
    var localError by remember { mutableStateOf<String?>(null) }
    val day = todayKey(s.settings.dailyResetHour, now)
    val (items, yesterday) = remember(s, now) { todayRows(s, now) }
    val complete = items.filter { it.complete }
    val total = items.size; val done = complete.size; val pct = if (total > 0) jsRound(done * 100.0 / total) else 0
    val name = capitalizeName(prefs.userName).ifEmpty { "Today" }
    val completionItems = items.filter { it.trackingType == TrackingType.COMPLETION }
    val durationItems = items.filter { it.trackingType == TrackingType.DURATION }
    var chosenType by rememberSaveable(nav.todaySelection) { mutableStateOf<String?>(nav.todaySelection?.substringBefore(":")) }
    val selectedType = chosenType?.let { TrackingType.valueOf(it) } ?: TrackingType.DURATION
    val visibleItems = if (selectedType == TrackingType.COMPLETION) completionItems else durationItems
    val visibleComplete = visibleItems.filter { it.complete }
    val visibleInProgress = visibleItems.filter { it.isTimedHere && !it.complete }
    val visibleAttention = visibleItems.filter { !it.isTimedHere && !it.complete }
    val visibleYesterday = yesterday.filter { it.trackingType == selectedType }

    // All-done toast. The shell owns the single shared completion confetti.
    val prev = remember { arrayOfNulls<IntArray>(1) }; val prevDay = remember { arrayOf("") }
    LaunchedEffect(pct, total, done, day) {
        val p = prev[0]
        if (p != null && prevDay[0] == day && p[0] < 100 && pct == 100 && total > 0 && p[1] == total && done > p[2]) {
            feedback.toast("All daily commitments complete")
        }
        prev[0] = intArrayOf(pct, total, done); prevDay[0] = day
    }

    val controls = remember(store) {
        TodayControls(
            start = { id, d -> localError = null; scope.launch { runCatching { store.startTimer(id, d) }.onFailure { localError = it.message ?: "Could not start the timer." } } },
            toggle = { id, d -> localError = null; scope.launch { runCatching { store.toggleDayCompletion(id, d) }.onFailure { localError = it.message ?: "Could not update this habit." } } },
            pause = { scope.launch { store.pauseTimer() } }, resume = { scope.launch { store.resumeTimer() } }, stop = { scope.launch { store.stopTimer() } },
            open = { nav.go(it) },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp; val narrow = maxWidth < 380.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header: date eyebrow, greeting, completion meter.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Eyebrow(formatLongDate(day))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DisplayTitle("$name,", "", size = if (narrow) 27f else 32f, modifier = Modifier.weight(1f))
                    IconCircleButton(AstraIcons.Plus, "Add commitment", { nav.go(Routes.New) }, background = androidx.compose.ui.graphics.SolidColor(c.accentTint))
                }
                val isCompletion = selectedType == TrackingType.COMPLETION
                androidx.compose.runtime.key(selectedType) {
                    JourneyCard(if (isCompletion) "Completion" else "Duration", visibleItems.size,
                        visibleComplete.size, day, isCompletion)
                }
                JourneyTaskSelector(selectedType) { chosenType = it.name }

            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val err = localError ?: s.error
            if (err != null) Lens {
                Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(err, AstraType.body(c.danger, 13.sp), Modifier.weight(1f))
                    IconCircleButton(AstraIcons.Close, "Dismiss error", { localError = null; store.dismissError() }, iconSize = 12.dp, tint = c.muted)
                }
            }
            if (total == 0 && yesterday.isEmpty()) EmptyToday() else Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    val timer = s.timer
                    if (visibleItems.isEmpty() && visibleYesterday.isEmpty()) Lens {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Txt("No ${if (selectedType == TrackingType.COMPLETION) "completion" else "duration"} tasks today.", AstraType.body(c.muted))
                            AstraButton("New commitment", { nav.go(Routes.New) }, kind = BtnKind.Primary)
                        }
                    }
                    if (timer != null) { Group("In progress", visibleInProgress, controls, timer, false); Group("Needs attention", visibleAttention, controls, timer, false) }
                    else { Group("Needs attention", visibleAttention, controls, null, false); Group("In progress", visibleInProgress, controls, null, false) }
                    Group("Complete", visibleComplete, controls, timer, true)
                    Group("Yesterday", visibleYesterday, controls, timer, true)
                }
                if (wide) Lens(Modifier.width(300.dp)) {   // `.today-status-card` (hidden on phones, as in the web layout)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        FocusLens(pct.toDouble(), 132.dp, state = if (pct == 100) LensState.Done else LensState.Idle) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AnimatedNumber(pct, AstraType.serif(30.sp, c.ocean950(), 500), suffix = "%"); Label("of today")
                            }
                        }
                        Txt("$done of $total commitments complete", AstraType.body(c.muted, 13.sp), align = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            }
        }
    }
}

internal fun AstraColors.ocean950() = if (dark) Color(0xFFF5F1FF) else Color(0xFF242133)

@Composable
private fun Group(title: String, items: List<TodayItem>, controls: TodayControls, timer: TimerState?, compact: Boolean) {
    if (items.isEmpty()) return
    Column {
        GroupHead(title, items.size)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { items.forEach { androidx.compose.runtime.key(it.commitment.id) { TodayCard(it, controls, timer, compact) } } }
    }
}

/** `oo` today card + `so` buttons. */
@Composable
private fun TodayCard(item: TodayItem, controls: TodayControls, timer: TimerState?, compact: Boolean) {
    val c = astraColors()
    val completion = item.trackingType == TrackingType.COMPLETION
    val done = item.complete
    val running = item.isTimedHere && timer?.status == TimerStatus.running
    val paused = item.isTimedHere && timer?.status == TimerStatus.paused
    val another = timer != null && !item.isTimedHere
    Lens {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (completion) Box(Modifier.size(44.dp).clip(DropRadiusShape).background(if (done) Brush.linearGradient(listOf(c.accent, c.accentDeep))
                    else Brush.linearGradient(listOf(c.surfaceSunk, c.surfaceSunk))), contentAlignment = Alignment.Center) {
                    AstraIconView(AstraIcons.Check, if (done) (if (c.dark) Color(0xFF171326) else Color.White) else c.muted, 20.dp)
                } else if (done) Box(Modifier.size(44.dp).clip(DropRadiusShape).background(c.positive.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
                    AstraIconView(AstraIcons.Check, c.positive, 20.dp)
                } else FocusLens((100.0 - item.percent).coerceIn(0.0, 100.0), 44.dp, variant = LensVariant.Drop,
                    state = if (done) LensState.Done else if (running) LensState.Running else LensState.Idle) {
                    Txt((100.0 - item.percent).coerceIn(0.0, 100.0).roundToInt().toString() + "%", AstraType.body(if (item.percent < 50) c.ctaText else c.ink, 11.sp, FontWeight(750), 1.1f))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt(item.commitment.name, AstraType.serif(17.sp, c.ink), Modifier.weight(1f, fill = false)
                            .pressable(label = item.commitment.name, haptic = false) { controls.open(com.grit.app.nativepreview.ui.Routes.detail(item.commitment.id)) }, maxLines = 2)
                        StatusPill(item.status)
                    }
                    if (!completion) {
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Meta("Target", formatDuration(item.record.targetSeconds.toDouble()))
                            Meta("Elapsed", formatClock(item.liveElapsed))
                            if (!done) Meta("Left", formatClock(item.remaining))
                        }
                        if (!compact) ProgressTrack((1.0 - item.percent / 100).coerceIn(0.0, 1.0).toFloat(),
                            if (done) listOf(c.positive, c.accentDeep) else listOf(c.accentBright, c.accent))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                val d = item.record.date; val id = item.commitment.id
                val m = Modifier.weight(1f)
                when {
                    completion -> AstraButton(if (done) "Completed" else "Complete", { controls.toggle(id, d) }, m,
                        if (done) BtnKind.Ghost else BtnKind.Primary, BtnSize.Small, AstraIcons.Check, contentColor = if (done) c.positive else null)
                    done -> AstraButton("Progress", { controls.open(com.grit.app.nativepreview.ui.Routes.Progress) }, m, size = BtnSize.Small)
                    running -> { AstraButton("Pause", controls.pause, m, size = BtnSize.Small, icon = AstraIcons.Pause)
                        AstraButton("Stop", controls.stop, m, BtnKind.Danger, BtnSize.Small, AstraIcons.Stop)
                        AstraButton("Lens", { controls.open(com.grit.app.nativepreview.ui.Routes.Timer) }, m, size = BtnSize.Small) }
                    paused -> { AstraButton("Resume", controls.resume, m, BtnKind.Primary, BtnSize.Small, AstraIcons.Play)
                        AstraButton("Stop", controls.stop, m, BtnKind.Danger, BtnSize.Small, AstraIcons.Stop)
                        AstraButton("Lens", { controls.open(com.grit.app.nativepreview.ui.Routes.Timer) }, m, size = BtnSize.Small) }
                    else -> { AstraButton("Start", { controls.start(id, d) }, m, BtnKind.Primary, BtnSize.Small, AstraIcons.Play, enabled = !another)
                        if (item.isTimedHere) AstraButton("Lens", { controls.open(com.grit.app.nativepreview.ui.Routes.Timer) }, m, size = BtnSize.Small) }
                }
            }
        }
    }
}

@Composable
private fun Meta(label: String, value: String) {
    val c = astraColors()
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Txt(label, AstraType.body(c.muted, 13.sp, lineHeight = 1.3f)); Txt(value, AstraType.body(c.ink, 13.sp, FontWeight.SemiBold, 1.3f))
    }
}


/** `lo`: empty state with the Plan → Repeat loop. */
@Composable
private fun EmptyToday() {
    val c = astraColors(); val nav = LocalNav.current
    Lens {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            DisplayTitle("Begin your ", "journey.", size = 26f)
            AstraButton("New commitment", { nav.go(com.grit.app.nativepreview.ui.Routes.New) }, Modifier.padding(top = 3.dp), BtnKind.Primary)
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 0.dp).background(c.divider).size(1.dp))
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(c.accentWash, Color.Transparent))).padding(horizontal = 14.dp, vertical = 8.dp)) {
            listOf("Plan" to "Define a commitment and a daily target.", "Execute" to "Run the lens and do the work.",
                "Record" to "Time is logged automatically, every day.", "Repeat" to "Return tomorrow. Consistency compounds.").forEachIndexed { i, (k, d) ->
                Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(32.dp).clip(DropRadiusShape).background(Brush.linearGradient(listOf(c.accent, c.accentDeep))),
                        contentAlignment = Alignment.Center) {
                        Txt((i + 1).toString().padStart(2, '0'), AstraType.body(if (c.dark) Color(0xFF171326) else Color.White, 12.sp, FontWeight.Bold, 1.1f))
                    }
                    Column { Txt(k, AstraType.serif(17.sp, c.ink)); Txt(d, AstraType.body(c.muted, 13.sp, lineHeight = 1.35f)) }
                }
            }
        }
    }
}

