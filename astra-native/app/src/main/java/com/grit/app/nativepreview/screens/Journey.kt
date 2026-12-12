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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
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
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))) {
            // The scenery fills the entire rounded card, including the checkpoint labels.
            // It stays fixed when the foreground checkpoint track scrolls.
            Canvas(Modifier.matchParentSize()) {
                drawJourneyLandscape(c)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                key(day, total == 0) {
                    // An empty journey is still visible: one unearned Aim, boy at Start.
                    JourneyPath(total.coerceAtLeast(1), done.coerceIn(0, total), accent)
                }
            }
        }
    }
}

private fun DrawScope.drawJourneyLandscape(c: AstraColors) {
    val y = 78.dp.toPx().coerceAtMost(size.height)
    // Minimal illustrated landscape behind the live progress track.
    val width = size.width; val height = size.height
    fun ridge(base: Float, a: Float, b: Float, color: Color) {
        val hills = Path().apply {
            moveTo(0f, height * base)
            quadraticBezierTo(width * .14f, height * a, width * .31f, height * (base - .12f))
            quadraticBezierTo(width * .42f, height * b, width * .58f, height * (base - .04f))
            quadraticBezierTo(width * .78f, height * a, width, height * (base - .06f))
            lineTo(width, height); lineTo(0f, height); close()
        }
        drawPath(hills, color)
    }
    val sky = if (c.dark) Color(0xFF354360) else Color(0xFFC1E5F4)
    val horizon = if (c.dark) Color(0xFF293449) else Color(0xFFF5FCFD)
    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
        listOf(sky.copy(alpha = if (c.dark) .40f else .25f), horizon.copy(alpha = .18f))))
    val sun = Offset(width * .49f, height * .29f)
    val sr = 10.dp.toPx()
    if (c.dark) {
        drawCircle(Color(0xFFE5DAFF), sr, sun)
        drawCircle(Color(0xFF303C54), sr * .91f, sun + Offset(sr * .49f, -sr * .30f))
        for (i in 0..5) {
            drawCircle(Color(0xFFB8C6E8).copy(alpha = .60f), .65.dp.toPx(),
                Offset(width * (.11f + i * .145f), height * (.13f + (i % 3) * .075f)))
        }
    } else {
        drawCircle(Color(0xFFFFFDF2).copy(alpha = .94f), sr, sun)
        for (i in 0..1) {
            val bx = width * (.24f + i * .034f)
            val by = height * (.20f + i * .085f)
            val bird = Path().apply {
                moveTo(bx - 4.dp.toPx(), by)
                quadraticBezierTo(bx - 1.dp.toPx(), by - 3.dp.toPx(), bx, by + 1.dp.toPx())
                quadraticBezierTo(bx + 3.dp.toPx(), by - 3.dp.toPx(), bx + 6.dp.toPx(), by)
            }
            drawPath(bird, Color(0xFF699EA9).copy(alpha = .65f), style = Stroke(1.dp.toPx(), cap = StrokeCap.Round))
        }
    }
    ridge(.69f, .40f, .32f, if (c.dark) Color(0xFF3B4963) else Color(0xFFC0E0EA))
    ridge(.85f, .60f, .53f, if (c.dark) Color(0xFF303D53) else Color(0xFFCCE8E3))
    ridge(.94f, .80f, .76f, if (c.dark) Color(0xFF273348) else Color(0xFFE2F2EE))
    val tx = width * .085f; val ty = y - 3.dp.toPx()
    val trunk = if (c.dark) Color(0xFF60708B) else Color(0xFF87ACA2)
    val leaf = if (c.dark) Color(0xFF526681) else Color(0xFF8FC9AA)
    drawLine(trunk, Offset(tx, ty), Offset(tx, ty - 25.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
    drawLine(trunk, Offset(tx, ty - 12.dp.toPx()), Offset(tx - 7.dp.toPx(), ty - 22.dp.toPx()), 1.dp.toPx())
    drawCircle(leaf, 9.dp.toPx(), Offset(tx - 5.dp.toPx(), ty - 25.dp.toPx()))
    drawCircle(leaf, 11.dp.toPx(), Offset(tx + 2.dp.toPx(), ty - 31.dp.toPx()))
    drawCircle(leaf.copy(alpha = .86f), 8.dp.toPx(), Offset(tx + 10.dp.toPx(), ty - 24.dp.toPx()))

    // Fade scenery behind labels without introducing a rectangular inner edge.
    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
        colors = listOf(Color.Transparent, c.cardBottom.copy(alpha = .72f)),
        startY = y, endY = size.height.coerceAtLeast(y + 1f)))
}

@Composable
private fun JourneyPath(total: Int, done: Int, accent: Color) {
    val c = astraColors()
    val motion = LocalMotion.current
    val walker = ImageBitmap.imageResource(R.drawable.astra_walker)
    val position by animateFloatAsState(done.toFloat(), motion.spec(2200), label = "journeyPosition")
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
                val track = c.pearlRing
                val r = 5.dp.toPx()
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
                // Two independently articulated legs. No negative scaling or sprite mirroring.
                val phase = marker * 4.0 * PI
                val swing = if (walking) cos(phase).toFloat() else 0f
                val rearAngle = -29f + 29f * swing
                val frontAngle = 26f - 26f * swing
                val rearLift = if (walking) (sin(phase).toFloat()).coerceAtLeast(0f) else 0f
                val frontLift = if (walking) (-sin(phase).toFloat()).coerceAtLeast(0f) else 0f
                val h = 65.dp.toPx().toInt()
                val w = (h * walker.width.toFloat() / walker.height).toInt()
                val px = x(marker)
                val left = (px - w / 2f).toInt()
                // The sprite is 48 x 92. Anchor the lowest shoe to the path, so the
                // planted foot stays on the ground while the other foot swings.
                fun toeY(angle: Float, dx: Float, dy: Float, lift: Float): Float {
                    val rad = Math.toRadians(angle.toDouble())
                    return 63f + (dx * sin(rad) + dy * cos(rad) * (1f - .13f * lift)).toFloat()
                }
                val ground = maxOf(toeY(rearAngle, -15f, 24f, rearLift),
                    toeY(frontAngle, 17f, 26f, frontLift))
                val top = (y - 5.dp.toPx() - ground * h / 92f).toInt()
                fun point(sx: Float, sy: Float) = Offset(left + sx * w / 48f, top + sy * h / 92f)
                fun polygon(vararg xy: Float) = Path().apply {
                    val first = point(xy[0], xy[1]); moveTo(first.x, first.y)
                    for (i in 2 until xy.size step 2) {
                        val q = point(xy[i], xy[i + 1]); lineTo(q.x, q.y)
                    }
                    close()
                }
                val rear = polygon(0f,61f, 28f,61f, 25f,68f, 22f,73f, 19f,92f, 0f,92f)
                val front = polygon(27f,61f, 32f,61f, 48f,78f, 48f,92f, 25f,92f, 22f,73f, 25f,68f)
                val torso = polygon(0f,0f, 48f,0f, 48f,61f, 37f,65f, 30f,65f, 29f,62f, 0f,62f)
                val origin = IntOffset(left, top)
                val dimensions = IntSize(w, h)
                rotate(rearAngle, point(20f,63f)) {
                    scale(1f, 1f - .13f * rearLift, point(20f,63f)) {
                        clipPath(rear) { drawImage(walker, dstOffset = origin, dstSize = dimensions) }
                    }
                }
                rotate(frontAngle, point(26f,63f)) {
                    scale(1f, 1f - .13f * frontLift, point(26f,63f)) {
                        clipPath(front) { drawImage(walker, dstOffset = origin, dstSize = dimensions) }
                    }
                }
                clipPath(torso) { drawImage(walker, dstOffset = origin, dstSize = dimensions) }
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
