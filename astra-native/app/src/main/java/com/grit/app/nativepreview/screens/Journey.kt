package com.grit.app.nativepreview.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.grit.app.nativepreview.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.cos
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
    Lens(modifier = Modifier.semantics { contentDescription = "$title journey: $done of $total complete" }, radius = 24.dp) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            if (total == 0) {
                Txt("No tasks scheduled", AstraType.body(c.muted, 12.sp), Modifier.padding(vertical = 8.dp))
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
    val walker = ImageBitmap.imageResource(R.drawable.astra_walker)
    val position by animateFloatAsState(done.toFloat(), motion.spec(1250), label = "journeyPosition")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val trackWidth = maxOf(maxWidth, 54.dp * (total + 1))
        val scroll = rememberScrollState()
        val viewport = with(LocalDensity.current) { maxWidth.toPx() }
        val trackPx = with(LocalDensity.current) { trackWidth.toPx() }
        LaunchedEffect(done, total, viewport, trackPx) {
            val target = (trackPx * (done + .5f) / (total + 1) - viewport / 2f).toInt().coerceAtLeast(0)
            if (motion.reduced) scroll.scrollTo(target.coerceAtMost(scroll.maxValue))
            else scroll.animateScrollTo(target.coerceAtMost(scroll.maxValue))
        }
        Column(Modifier.horizontalScroll(scroll).width(trackWidth)) {
            Canvas(Modifier.fillMaxWidth().height(86.dp)) {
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
                val walking = abs(marker - done.toFloat()) > .001f && !motion.reduced
                // Animate a four-step gait per checkpoint. Only the lower body alternates;
                // the original hair, face, hoodie and backpack remain unchanged.
                val phase = marker * 4.0 * PI
                val bob = if (walking) abs(sin(phase)).toFloat() * 2.dp.toPx() else 0f
                val h = 65.dp.toPx().toInt()
                val w = (h * walker.width.toFloat() / walker.height).toInt()
                val px = x(marker)
                val foot = y - 5.dp.toPx() - bob
                val left = (px - w / 2f).toInt()
                val top = (foot - h).toInt()
                if (!walking) {
                    drawImage(walker, dstOffset = IntOffset(left, top), dstSize = IntSize(w, h))
                } else {
                    val hip = (walker.height * .65f).toInt()
                    val upper = (h * hip.toFloat() / walker.height).toInt()
                    val swing = cos(phase).toFloat()
                    val stride = if (swing >= 0f) .27f + .73f * swing else -.27f + .73f * swing
                    scale(scaleX = stride, scaleY = 1f, pivot = Offset(px, (top + upper).toFloat())) {
                        drawImage(walker, srcOffset = IntOffset(0, hip),
                            srcSize = IntSize(walker.width, walker.height - hip),
                            dstOffset = IntOffset(left, top + upper), dstSize = IntSize(w, h - upper))
                    }
                    drawImage(walker, srcOffset = IntOffset.Zero, srcSize = IntSize(walker.width, hip),
                        dstOffset = IntOffset(left, top), dstSize = IntSize(w, upper))
                }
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
internal fun JourneyTaskSelector(selected: TrackingType, onSelect: (TrackingType) -> Unit) {
    val c = astraColors()
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(c.surfaceStrong.copy(alpha = .82f)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(TrackingType.DURATION to "Duration", TrackingType.COMPLETION to "Completion").forEach { (type, label) ->
            val active = type == selected
            val tint = c.accentDeep
            Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                .background(if (active) tint.copy(alpha = .14f) else Color.Transparent)
                .semantics { this.selected = active }
                .pressable(role = Role.Tab, label = "Show ${type.name.lowercase()} tasks") { onSelect(type) }
                .heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    AstraIconView(if (type == TrackingType.DURATION) AstraIcons.Clock else AstraIcons.Check, if (active) tint else c.muted, 18.dp)
                    Txt(label, AstraType.body(if (active) tint else c.ink, 13.sp, FontWeight.SemiBold), align = TextAlign.Center)
                }
            }
        }
    }
}
