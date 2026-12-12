package com.grit.app.nativepreview.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grit.app.nativepreview.data.TrackingType
import com.grit.app.nativepreview.ui.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** A journey advances once per finished task, never per elapsed minute. */
@Composable
internal fun JourneyCard(title: String, total: Int, done: Int, day: String, completion: Boolean) {
    val c = astraColors()
    val accent = if (completion) c.positive else c.accentDeep
    Lens(radius = 24.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
                    AstraIconView(if (completion) AstraIcons.Check else AstraIcons.Clock, accent, 24.dp)
                }
                Column(Modifier.weight(1f)) {
                    Txt(title, AstraType.body(c.ink, 18.sp, FontWeight.Bold, 1.2f))
                    Txt("Tasks · $done/$total done", AstraType.body(c.muted, 12.sp))
                }
                val pill = RoundedCornerShape(40.dp)
                Box(Modifier.clip(pill).background(accent.copy(alpha = .09f)).border(1.dp, accent.copy(alpha = .45f), pill).padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Txt("$done / $total", AstraType.body(accent, 16.sp, FontWeight.Bold))
                }
            }
            if (total == 0) {
                Txt("No tasks scheduled", AstraType.body(c.muted, 12.sp), Modifier.padding(vertical = 9.dp))
            } else key(day) {
                JourneyPath(total, done.coerceIn(0, total), accent)
            }
        }
    }
}

@Composable
private fun JourneyPath(total: Int, done: Int, accent: Color) {
    val c = astraColors()
    val motion = LocalMotion.current
    val position by animateFloatAsState(done.toFloat(), motion.spec(650), label = "journeyPosition")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val trackWidth = maxOf(maxWidth, 44.dp * (total + 1))
        Column(Modifier.horizontalScroll(rememberScrollState()).width(trackWidth)) {
            Canvas(Modifier.fillMaxWidth().height(67.dp)) {
                val cell = size.width / (total + 1)
                val y = size.height - 14.dp.toPx()
                fun x(i: Float) = cell * (i + .5f)
                val marker = position.coerceIn(0f, total.toFloat())
                val track = if (c.dark) c.pearlRing else Color(0xFFC5BFD6)
                val r = 5.dp.toPx()
                val wave = Path().apply {
                    moveTo(0f, y + 4.dp.toPx())
                    for (i in 0..8) {
                        val left = size.width * i / 8f
                        val right = size.width * (i + 1) / 8f
                        quadraticBezierTo((left + right) / 2f, y + if (i % 2 == 0) -5.dp.toPx() else 9.dp.toPx(), right, y + 4.dp.toPx())
                    }
                    lineTo(size.width, size.height); lineTo(0f, size.height); close()
                }
                drawPath(wave, accent.copy(alpha = .055f))
                drawLine(track, Offset(x(0f), y), Offset(x(total.toFloat()), y), 2.dp.toPx(), StrokeCap.Round)
                if (marker > 0) drawLine(accent, Offset(x(0f), y), Offset(x(marker), y), 2.dp.toPx(), StrokeCap.Round)
                for (i in 0..total) {
                    val at = Offset(x(i.toFloat()), y)
                    val reached = marker >= i - .001f && (i > 0 || done > 0)
                    val isCurrent = abs(marker - i) < .001f
                    if (i == total) {
                        val goal = if (reached) accent else track
                        drawCircle(goal, 10.dp.toPx(), at, style = Stroke(1.8.dp.toPx()))
                        drawCircle(goal, 6.dp.toPx(), at, style = Stroke(1.5.dp.toPx()))
                        drawCircle(if (reached) accent else c.muted, 2.5.dp.toPx(), at)
                    } else {
                        drawCircle(if (reached && !isCurrent) accent else c.surfaceStrong, r, at)
                        drawCircle(if (reached || isCurrent) accent else track, r, at, style = Stroke(1.7.dp.toPx()))
                        if (reached && !isCurrent) {
                            drawLine(Color.White, at + Offset(-2.5.dp.toPx(), 0f), at + Offset(-.6.dp.toPx(), 2.dp.toPx()), 1.1.dp.toPx(), StrokeCap.Round)
                            drawLine(Color.White, at + Offset(-.6.dp.toPx(), 2.dp.toPx()), at + Offset(3.dp.toPx(), -2.5.dp.toPx()), 1.1.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
                // Simple vector backpack walker, animated only as the checkpoint count changes.
                val u = 1.dp.toPx()
                val px = x(marker); val foot = y - 7*u
                val walking = abs(marker - done.toFloat()) > .001f && !motion.reduced
                val stride = if (walking) sin(marker * 4.0 * PI).toFloat() * 5*u else 3*u
                val ink = c.ink
                fun line(a: Offset, b: Offset) = drawLine(ink, a, b, 1.7f*u, StrokeCap.Round)
                val head = Offset(px + 2*u, foot - 31*u)
                val neck = Offset(px, foot - 25*u)
                val hip = Offset(px - 1*u, foot - 12*u)
                drawOval(accent.copy(alpha = .65f), Offset(px - 9*u, foot - 25*u), Size(7*u, 13*u))
                drawCircle(c.surfaceStrong, 5*u, head)
                drawCircle(ink, 5*u, head, style = Stroke(1.5f*u))
                line(neck, hip)
                line(neck + Offset(0f, 4*u), Offset(px + 7*u, foot - 15*u))
                line(hip, Offset(px + stride, foot - 5*u))
                line(Offset(px + stride, foot - 5*u), Offset(px + stride + 3*u, foot))
                line(hip, Offset(px - stride, foot - 5*u))
                line(Offset(px - stride, foot - 5*u), Offset(px - stride - 3*u, foot))
            }
            Row(Modifier.fillMaxWidth()) {
                for (i in 0..total) {
                    val label = when (i) { 0 -> "Start"; total -> "Aim"; else -> "CP$i" }
                    Txt(label, AstraType.body(if (i == done) accent else c.muted, 10.sp,
                        if (i == done) FontWeight.Bold else FontWeight.Medium), Modifier.weight(1f),
                        maxLines = 1, align = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun JourneyTaskSelector(selected: TrackingType, completionCount: Int, durationCount: Int, onSelect: (TrackingType) -> Unit) {
    val c = astraColors()
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(c.surfaceStrong.copy(alpha = .82f)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(TrackingType.COMPLETION to "Completion · $completionCount", TrackingType.DURATION to "Duration · $durationCount").forEach { (type, label) ->
            val active = type == selected
            val tint = if (type == TrackingType.COMPLETION) c.positive else c.accentDeep
            Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                .background(if (active) tint.copy(alpha = .14f) else Color.Transparent)
                .semantics { this.selected = active }
                .pressable(role = Role.Tab, label = "Show ${type.name.lowercase()} tasks") { onSelect(type) }
                .heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                Txt(label, AstraType.body(if (active) tint else c.muted, 12.sp, FontWeight.SemiBold), align = TextAlign.Center)
            }
        }
    }
}
