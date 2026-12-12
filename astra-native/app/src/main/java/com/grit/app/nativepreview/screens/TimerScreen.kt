package com.grit.app.nativepreview.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.grit.app.nativepreview.data.RecordStatus
import com.grit.app.nativepreview.data.TimerStatus
import com.grit.app.nativepreview.data.formatClock
import com.grit.app.nativepreview.data.formatDuration
import com.grit.app.nativepreview.data.formatLongDate
import com.grit.app.nativepreview.data.todayItem
import com.grit.app.nativepreview.ui.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val Captions = mapOf("running" to "The current is flowing. Stay in it.", "paused" to "Held still. Return when you are ready.",
    "done" to "The lens is full. Consistency builds freedom.")

/** `po` Lens (timer) screen. */
@Composable
fun TimerScreen() {
    val store = LocalStore.current; val nav = LocalNav.current; val c = astraColors(); val scope = rememberCoroutineScope()
    val s by store.state.collectAsStateWithLifecycle(); val now by store.now.collectAsStateWithLifecycle()
    var confirmStop by remember { mutableStateOf(false) }
    val t = s.timer; val cm = t?.let { x -> s.commitments.firstOrNull { it.id == x.commitmentId } }; val r = t?.let { s.recordFor(it.commitmentId, it.dayDate) }
    if (t == null || cm == null || r == null) {
        Lens { Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Eyebrow("Still water")
            Txt("No current is running right now. Begin one from Today.", AstraType.body(c.muted, 14.sp), align = TextAlign.Center)
            AstraButton("Go to Today", { nav.go(Routes.Today) }, kind = BtnKind.Primary)
        } }
        return
    }
    val item = todayItem(cm, r, t.dayDate, t, now, s.settings.dailyResetHour)
    val running = t.status == TimerStatus.running; val done = r.status == RecordStatus.DONE
    val state = if (done) "done" else if (running) "running" else "paused"
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val lensSize = min(min(306.dp, maxWidth * .82f), (maxHeight - (if (done) 260.dp else if (confirmStop) 250.dp else 205.dp)).coerceIn(96.dp, 306.dp))
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            AstraButton("Today", { nav.go(Routes.Today) }, icon = AstraIcons.ArrowLeft, size = BtnSize.Small)
            Label(formatLongDate(t.dayDate))
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val (fg, bg) = when (state) { "done" -> c.positive to c.positive.copy(alpha = .14f); "running" -> c.accentDeep to c.accentTint; else -> c.warning to c.warning.copy(alpha = .14f) }
            Pill(if (done) "Complete" else if (running) "Flowing" else "On hold", fg, bg, fg)
            Txt(cm.name, AstraType.serif(24.sp, c.ink), align = TextAlign.Center)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            FocusLens(if (done) 0.0 else (100.0 - item.percent).coerceIn(0.0, 100.0), lensSize, ring = true, state = if (done) LensState.Done else if (running) LensState.Running else LensState.Paused) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Txt(if (done) "0:00" else formatClock(item.remaining), AstraType.serif(if (lensSize < 180.dp) 27.sp else 42.sp, c.ink, 600, 1.15f),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 1)
                    Txt("Remaining", AstraType.body(c.muted, 13.sp))
                    val badge = if (done) "✓ Complete" else "${(100.0 - item.percent).coerceIn(0.0, 100.0).roundToInt()}% remaining"
                    Txt(badge, AstraType.body(if (done) c.positive else c.accentDeep, 11.sp, FontWeight.Bold, 1.2f),
                        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(if (done) c.positive.copy(alpha = .14f) else c.accentTint)
                            .padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
        Lens {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Readout("Elapsed", formatClock(item.liveElapsed), Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(30.dp).background(c.divider))
                Readout("Target", formatDuration(r.targetSeconds.toDouble()), Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(30.dp).background(c.divider))
                Readout("Remaining", if (done) "—" else formatClock(item.remaining), Modifier.weight(1f))
            }
        }
        if (done) {
            Lens { Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(50)).background(Brush.linearGradient(listOf(c.ctaTop, c.ctaBottom))), contentAlignment = Alignment.Center) {
                    AstraIconView(AstraIcons.Check, c.ctaText, 18.dp)
                }
                Column { Txt("Daily target completed", AstraType.serif(17.sp, c.ink)); Txt("Capped at 100% — bonus time never over-counts.", AstraType.body(c.muted, 12.sp)) }
            } }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AstraButton("Back to Today", { nav.go(Routes.Today) }, Modifier.weight(1f))
                AstraButton("View progress", { nav.go(Routes.Progress) }, Modifier.weight(1f), BtnKind.Primary)
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (running) AstraButton("Pause", { scope.launch { store.pauseTimer() } }, Modifier.fillMaxWidth(), size = BtnSize.Large, icon = AstraIcons.Pause)
            else AstraButton("Resume", { scope.launch { store.resumeTimer() } }, Modifier.fillMaxWidth(), BtnKind.Primary, BtnSize.Large, AstraIcons.Play)
            if (confirmStop) InlineConfirm({ Label("Stop and save this current?") }, "Confirm stop", { scope.launch { store.stopTimer() }; confirmStop = false }, { confirmStop = false })
            else AstraButton("Stop", { confirmStop = true }, Modifier.fillMaxWidth(), BtnKind.Danger, BtnSize.Large, AstraIcons.Stop)
        }
    }
    }
}

@Composable
private fun Readout(label: String, value: String, modifier: Modifier) {
    val c = astraColors()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(label); Txt(value, AstraType.serif(18.sp, c.ink, 650), maxLines = 1)
    }
}
