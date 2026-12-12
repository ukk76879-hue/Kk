package com.grit.app.nativepreview.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/** Appearance › Glass: Off (solid surfaces), Lite (default), Full. */
enum class GlassMode { Off, Lite, Full }

/** Strength class: strongest on navigation and buttons, lightest on cards. */
enum class GlassRole { Bar, Control, Card, Sheet }

/**
 * Glass environment. Two shared Kyant0 [LayerBackdrop]s are recorded once per frame for the whole app:
 *  - [page]: the fixed Pearl / charcoal page background only — sampled by glass inside the
 *    scrolling content (cards, buttons, toggles), so content never samples itself;
 *  - [content]: page + scrolling route content — sampled by the fixed chrome (header, nav,
 *    FAB, toast, sheets), so it refracts what scrolls beneath it.
 * [mode] is already resolved for the device: lens refraction needs RuntimeShader (API 33+),
 * blur needs RenderEffect (API 31+); below API 31 glass falls back to the solid Off surfaces.
 */
@Stable
class GlassEnv(val mode: GlassMode, val page: LayerBackdrop?, val content: LayerBackdrop?) {
    val on get() = mode != GlassMode.Off && page != null && content != null
    companion object {
        fun resolve(requested: GlassMode): GlassMode = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) GlassMode.Off else requested
    }
}
val LocalGlass = staticCompositionLocalOf { GlassEnv(GlassMode.Off, null, null) }

/** Elastic touch feedback (Kyant catalog InteractiveHighlight behaviour): spring swell + drag-follow. Never consumes input. */
@Stable
class ElasticPress(private val scope: CoroutineScope) {
    private val pressSpec = spring(0.5f, 300f, 0.001f)
    private val posSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)
    private val press = Animatable(0f, 0.001f)
    private val pos = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var start = Offset.Zero
    val progress: Float get() = press.value
    private val offset: Offset get() = pos.value - start

    val gesture: Modifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            start = down.position
            scope.launch { pos.snapTo(start) }; scope.launch { press.animateTo(1f, pressSpec) }
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) break
                scope.launch { pos.snapTo(ch.position) }
            }
            scope.launch { press.animateTo(0f, pressSpec) }; scope.launch { pos.animateTo(start, posSpec) }
        }
    }

    /** Subtle: at most +4 dp swell and a tanh-damped follow of the finger. */
    fun GraphicsLayerScope.apply(strength: Float = 1f) {
        val p = press.value; if (p == 0f && offset == Offset.Zero) return
        val w = size.width; val h = size.height; if (w <= 0f || h <= 0f) return
        val scale = lerp(1f, 1f + 4.dp.toPx() * strength / h, p)
        val maxOffset = size.minDimension; val o = offset
        translationX = maxOffset * tanh(0.05f * strength * o.x / maxOffset)
        translationY = maxOffset * tanh(0.05f * strength * o.y / maxOffset)
        val drag = 4.dp.toPx() * strength / h; val ang = atan2(o.y, o.x)
        scaleX = scale + drag * abs(cos(ang) * o.x / size.maxDimension) * (w / h).coerceAtMost(1f)
        scaleY = scale + drag * abs(sin(ang) * o.y / size.maxDimension) * (h / w).coerceAtMost(1f)
    }
}

@Composable
fun rememberElastic(): ElasticPress? {
    val scope = rememberCoroutineScope(); val motion = LocalMotion.current
    return if (motion.reduced) null else remember(scope) { ElasticPress(scope) }
}

/**
 * Kyant0 glass surface. [tint] is drawn as the glass surface (Pearl white / charcoal / CTA) so
 * the theme identity stays, with natural refraction from `lens` and a subtle edge highlight.
 *
 * The modifier chain is remembered per call site and keyed on its inputs: `drawBackdrop` builds a
 * fresh ShapeProvider each call, so an un-remembered chain would re-apply effects (new
 * RenderEffect, new draw cache) on every recomposition of the caller. Remembered, a recomposition
 * with unchanged inputs reuses the same elements and the node is not touched at all.
 */
@Composable
fun Modifier.glass(
    env: GlassEnv, role: GlassRole, shape: Shape, c: AstraColors, fromContent: Boolean = false,
    tint: Brush? = null, tintAlpha: Float = 1f, elastic: ElasticPress? = null, elasticStrength: Float = 1f, source: Backdrop? = null,
): Modifier = this.then(remember(env, role, shape, c, fromContent, tint, tintAlpha, elastic, elasticStrength, source) {
    Modifier.glassUncached(env, role, shape, c, fromContent, tint, tintAlpha, elastic, elasticStrength, source)
})

private fun Modifier.glassUncached(
    env: GlassEnv, role: GlassRole, shape: Shape, c: AstraColors, fromContent: Boolean = false,
    tint: Brush? = null, tintAlpha: Float = 1f, elastic: ElasticPress? = null, elasticStrength: Float = 1f, source: Backdrop? = null,
): Modifier {
    val backdrop: Backdrop = source ?: (if (fromContent) env.content else env.page) ?: return this
    val full = env.mode == GlassMode.Full
    val surface: Brush = tint ?: Brush.linearGradient(listOf(defaultTint(c, role, full), defaultTint(c, role, full)))
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            when (role) {
                GlassRole.Bar -> { vibrancy(); blur(2.dp.toPx()); if (full) lens(16.dp.toPx(), 32.dp.toPx(), depthEffect = true, chromaticAberration = true) else lens(12.dp.toPx(), 24.dp.toPx()) }
                GlassRole.Control -> { vibrancy(); blur(1.5.dp.toPx()); if (full) lens(12.dp.toPx(), 24.dp.toPx(), depthEffect = true) else lens(10.dp.toPx(), 18.dp.toPx()) }
                // Cards: no blur pass in Lite — refraction only, the lightest effect.
                GlassRole.Card -> if (full) { vibrancy(); blur(1.dp.toPx()); lens(10.dp.toPx(), 16.dp.toPx(), depthEffect = true) } else lens(6.dp.toPx(), 10.dp.toPx())
                GlassRole.Sheet -> if (full) { colorControls(brightness = if (c.dark) 0f else .1f, saturation = 1.5f); blur(10.dp.toPx()); lens(24.dp.toPx(), 48.dp.toPx(), depthEffect = true) }
                    else { vibrancy(); blur(6.dp.toPx()); lens(16.dp.toPx(), 24.dp.toPx()) }
            }
        },
        highlight = { Highlight(width = if (full) 1.dp else 0.5.dp, alpha = if (c.dark) .35f else if (full) .9f else .7f) },
        shadow = { Shadow(radius = if (role == GlassRole.Card) 12.dp else 20.dp, color = c.shadow.copy(alpha = if (c.dark) .28f else .10f)) },
        layerBlock = if (elastic != null) ({ with(elastic) { apply(elasticStrength) } }) else null,
        onDrawSurface = { drawRect(surface, alpha = tintAlpha) },
    ).then(elastic?.gesture ?: Modifier)
}

/** Surface tints that keep Pearl (white veil) and matte charcoal readable over refraction. */
fun defaultTint(c: AstraColors, role: GlassRole, full: Boolean): Color = if (c.dark) when (role) {
    GlassRole.Bar -> Color(0xFF222329).copy(alpha = if (full) .50f else .62f)
    GlassRole.Control -> Color(0xFF25262C).copy(alpha = if (full) .45f else .58f)
    GlassRole.Card -> Color(0xFF222329).copy(alpha = if (full) .48f else .60f)
    GlassRole.Sheet -> Color(0xFF222329).copy(alpha = if (full) .66f else .78f)
} else when (role) {
    GlassRole.Bar -> Color.White.copy(alpha = if (full) .38f else .52f)
    GlassRole.Control -> Color(0xFFEAE8F2).copy(alpha = if (full) .40f else .55f)
    GlassRole.Card -> Color.White.copy(alpha = if (full) .34f else .46f)
    GlassRole.Sheet -> Color(0xFFF9F7FC).copy(alpha = if (full) .56f else .70f)
}

