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
            Canvas(Modifier.fillMaxWidth().height(84.dp)) {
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
                // One shared illustrated backpack walker for both tracking modes.
                val u = 1.dp.toPx()
                val px = x(marker); val foot = y - 7*u
                val walking = abs(marker - done.toFloat()) > .001f && !motion.reduced
                val stride = if (walking) sin(marker * 4.0 * PI).toFloat() * 7*u else 4*u
                val ink = Color(0xFF292538)
                val hair = Color(0xFF40302F)
                val skin = Color(0xFFF1C2A1)
                val pants = Color(0xFF35405B)
                val bag = Color(0xFF8763C3)
                fun p(dx: Float, dy: Float) = Offset(px + dx*u, foot + dy*u)
                fun line(a: Offset, b: Offset, color: Color = ink, width: Float = 1.3f) =
                    drawLine(color, a, b, width*u, StrokeCap.Round)
                fun poly(color: Color, points: List<Offset>) {
                    val path = Path().apply {
                        moveTo(points[0].x, points[0].y)
                        points.drop(1).forEach { lineTo(it.x, it.y) }; close()
                    }
                    drawPath(path, color); drawPath(path, ink, style = Stroke(0.85f*u))
                }
                // Rear leg and shoe.
                line(p(-1f,-20f),p(-stride/u,-9f),pants,5f)
                line(p(-stride/u,-9f),p(-stride/u-4f,-1f),pants,4.5f)
                line(p(-stride/u-5f,-1f),p(-stride/u+1f,-1f),ink,3.5f)
                line(p(-stride/u-5f,0f),p(-stride/u+1f,0f),Color.White,1.4f)
                // Front leg and shoe.
                line(p(3f,-20f),p(stride/u+3f,-10f),pants,5.5f)
                line(p(stride/u+3f,-10f),p(stride/u+7f,-1f),pants,4.5f)
                line(p(stride/u+5f,-1f),p(stride/u+12f,-1f),ink,3.5f)
                line(p(stride/u+5f,0f),p(stride/u+12f,0f),Color.White,1.4f)
                // Backpack, light hoodie, face, hair and arm.
                drawOval(bag,p(-12f,-39f),Size(12*u,22*u))
                drawOval(ink,p(-12f,-39f),Size(12*u,22*u),style=Stroke(1.1f*u))
                line(p(-9f,-28f),p(-4f,-28f),Color(0xFFBBA6EA),1f)
                poly(Color(0xFFF7F4F4), listOf(p(-3f,-41f),p(5f,-40f),p(9f,-22f),p(-4f,-20f),p(-6f,-34f)))
                line(p(-2f,-38f),p(3f,-29f),bag,1.5f)
                drawCircle(skin,7.5f*u,p(3f,-47f))
                drawCircle(ink,7.5f*u,p(3f,-47f),style=Stroke(.9f*u))
                poly(hair, listOf(p(-5f,-44f),p(-7f,-51f),p(-3f,-56f),p(0f,-55f),p(3f,-58f),p(5f,-55f),p(10f,-54f),p(12f,-49f),p(7f,-51f),p(5f,-47f),p(1f,-49f),p(-1f,-43f)))
                drawCircle(ink,1f*u,p(8f,-46f))
                line(p(5f,-35f),p(8f,-28f),ink,4.7f)
                line(p(5f,-35f),p(8f,-28f),Color(0xFFF7F4F4),3f)
                line(p(8f,-28f),p(11f,-25f),skin,3.5f)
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
