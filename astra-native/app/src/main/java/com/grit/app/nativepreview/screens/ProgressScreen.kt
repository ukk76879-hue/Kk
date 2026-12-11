package com.grit.app.nativepreview.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grit.app.nativepreview.data.RecordStatus
import com.grit.app.nativepreview.data.formatShortDate
import com.grit.app.nativepreview.data.summarize
import com.grit.app.nativepreview.ui.*

/** `Do` Progress screen, honouring the saved Progress layout / period / graph / height preferences. */
@Composable
fun ProgressScreen() {
    val store = LocalStore.current; val prefs = LocalPrefsStore.current; val c = astraColors(); val motion = LocalMotion.current
    val s by store.state.collectAsStateWithLifecycle(); val gp by prefs.progress.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("all") }
    val compact = gp.layout == "compact"
    val ring: Dp = when (gp.layout) { "compact" -> 76.dp; "standard" -> 104.dp; else -> 128.dp }
    val records = remember(s.dayRecords, filter) { if (filter == "all") s.dayRecords else s.recordsFor(filter) }
    val sum = remember(records, s.settings.dailyResetHour) { summarize(records, s.settings.dailyResetHour) }
    val options = remember(s.commitments) { listOf(Option("all", "Overall progress")) + s.commitments.map { Option(it.id, it.name) } }
    val bars = remember(records, gp.period) { records.sortedBy { it.date }.takeLast(gp.period) }
    val maxTarget = remember(bars) { maxOf(1L, bars.maxOfOrNull { it.targetSeconds } ?: 1L) }
    val chartHeight = when (gp.height) { "small" -> 70.dp; "medium" -> 116.dp; "large" -> 168.dp; else -> if (compact) 76.dp else if (gp.layout == "standard") 116.dp else 168.dp }

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Eyebrow("Analysis"); DisplayTitle("Your ", "progress.", size = if (compact) 27f else 32f)
            }
            SelectField(filter, options, { filter = it }, "Filter by commitment", Modifier.padding(start = 4.dp))
        }
        BoxWithConstraints {
            val wide = maxWidth >= 720.dp
            val rings: @Composable (Modifier) -> Unit = { m -> Lens(m) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (compact) 10.dp else 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 28.dp else 38.dp)) {
                        RingUnit(sum.completionPercent, "done", "Completion", ring, compact, sum.completionPercent == 100)
                        RingUnit(sum.consistencyPercent, "kept", "Consistency", ring, compact, false)
                    }
                    Txt("${sum.completedDays} of ${sum.totalPlanned} planned days complete", AstraType.body(c.muted, if (compact) 12.sp else 13.sp), align = TextAlign.Center)
                }
            } }
            val stats: @Composable (Modifier) -> Unit = { m -> Lens(m) {
                if (compact) {
                    Label("Breakdown", Modifier.padding(start = 14.dp, top = 9.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        CompactStat("Planned", sum.totalPlanned, c.faint); CompactStat("Done", sum.completedDays, c.positive)
                        CompactStat("Partial", sum.partialDays, c.warning); CompactStat("Missed", sum.missedDays, c.danger)
                    }
                } else {
                    LensHead("Breakdown")
                    StatRow("Total planned days", sum.totalPlanned, c.faint, false); StatRow("Completed", sum.completedDays, c.positive)
                    StatRow("Partial", sum.partialDays, c.warning); StatRow("Missed", sum.missedDays, c.danger)
                }
            } }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { rings(Modifier.weight(1.15f)); stats(Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 16.dp)) { rings(Modifier); stats(Modifier) }
        }
        if (gp.graph) Lens {
            LensHead("Last ${gp.period} scheduled days", trailing = "recorded vs target",
                padding = if (compact) androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 4.dp)
                    else androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 14.dp))
            if (bars.isEmpty()) Txt("No scheduled days yet.", AstraType.body(c.muted, 13.sp), Modifier.padding(20.dp))
            else Row(Modifier.fillMaxWidth().height(chartHeight).padding(horizontal = if (compact) 12.dp else 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp), verticalAlignment = Alignment.Bottom) {
                bars.forEachIndexed { i, r ->
                    val h = (r.elapsedSeconds / maxTarget * 100).coerceIn(3.0, 100.0).toFloat() / 100f
                    val fill: Brush? = when { r.status == RecordStatus.DONE -> Brush.verticalGradient(listOf(c.accentBright, c.accentDeep))
                        r.elapsedSeconds > 0 -> Brush.verticalGradient(listOf(c.accentSoft, c.accent)); else -> null }
                    val rise = remember { androidx.compose.animation.core.Animatable(if (motion.reduced) 1f else 0f) }
                    androidx.compose.runtime.LaunchedEffect(Unit) { if (!motion.reduced) { kotlinx.coroutines.delay(i * 16L)
                        rise.animateTo(1f, androidx.compose.animation.core.tween(motion.ms(300), easing = AstraMotion.liquidEase)) } }
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50)).background(c.surfaceSunk)
                        .semantics { contentDescription = "${formatShortDate(r.date)} — ${r.status.name}" }, contentAlignment = Alignment.BottomCenter) {
                        if (fill != null) Box(Modifier.fillMaxWidth().fillMaxHeight(h).graphicsLayer {
                            scaleY = rise.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f) }.clip(RoundedCornerShape(50)).background(fill))
                    }
                }
            }
            Row(Modifier.padding(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 6.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 18.dp)) {
                Legend(Brush.verticalGradient(listOf(c.accentBright, c.accentDeep)), "Done")
                Legend(Brush.verticalGradient(listOf(c.accentSoft, c.accent)), "Partial")
                Legend(Brush.linearGradient(listOf(c.surfaceSunk, c.surfaceSunk)), "None")
            }
        }
    }
}

@Composable
private fun RingUnit(value: Int, inner: String, caption: String, size: Dp, compact: Boolean, done: Boolean) {
    val c = astraColors()
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 12.dp)) {
        FocusLens(value.toDouble(), size, state = if (done) LensState.Done else LensState.Idle) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedNumber(value, AstraType.serif(if (compact) 22.sp else 26.sp, c.ocean950(), 500), suffix = "%")
                Label(inner, size = if (compact) 9f else 11f)
            }
        }
        Label(caption)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.CompactStat(label: String, value: Int, dot: Color) {
    val c = astraColors()
    Column(Modifier.weight(1f).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
        AnimatedNumber(value, AstraType.body(c.ink, 17.sp, androidx.compose.ui.text.font.FontWeight.SemiBold, 1.2f))
        Txt(label, AstraType.body(c.muted, 10.sp, lineHeight = 1.2f), align = TextAlign.Center)
    }
}

@Composable
private fun StatRow(label: String, value: Int, dot: Color, divider: Boolean = true) {
    val c = astraColors()
    SettingsRow(label, divider = divider) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
        AnimatedNumber(value, AstraType.body(c.ink, 15.sp, androidx.compose.ui.text.font.FontWeight.SemiBold, 1.2f))
    }
}

@Composable
private fun Legend(brush: Brush, label: String) {
    val c = astraColors()
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(brush)); Txt(label.uppercase(), AstraType.label(c.muted, 10.sp))
    }
}

