package com.grit.app.nativepreview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import kotlin.math.max

/** True inside fixed chrome (header, nav, FAB, toast, sheets): glass there samples the content backdrop. */
val LocalGlassOverContent = staticCompositionLocalOf { false }

/**
 * Builds the two shared backdrops once and provides [LocalGlass]. [content] (page background +
 * scrolling routes) is recorded into the content backdrop; [chrome] is drawn above it, outside
 * the recorded layers, so nothing ever samples itself.
 */
@Composable
fun GlassScaffold(mode: GlassMode, content: @Composable BoxScope.() -> Unit, chrome: @Composable BoxScope.() -> Unit) {
    val c = astraColors()
    val resolved = GlassEnv.resolve(mode)
    val page = rememberLayerBackdrop(); val contentLayer = rememberLayerBackdrop()
    val env = remember(resolved, page, contentLayer) { GlassEnv(resolved, page, contentLayer) }
    val host = remember { SheetHost() }
    CompositionLocalProvider(LocalGlass provides env, LocalSheetHost provides host) {
        Box(Modifier.fillMaxSize().background(c.fieldA)) {
            Box(Modifier.fillMaxSize().then(if (env.on) Modifier.layerBackdrop(contentLayer) else Modifier)) {
                PageBackground(c, Modifier.fillMaxSize().then(if (env.on) Modifier.layerBackdrop(page) else Modifier))
                content()
            }
            CompositionLocalProvider(LocalGlassOverContent provides true) {
                chrome()
                SheetOverlay(host)
            }
        }
    }
}

private val Fold1 = PathParser().parsePathString("M0 0H400V82C294 69 246 177 110 220C67 233 32 241 0 240Z").toPath()
private val Fold2 = PathParser().parsePathString("M0 850V740C94 731 155 656 226 574C295 494 350 479 400 470V850Z").toPath()
private val Fold3 = PathParser().parsePathString("M67 850C163 807 232 693 307 675C343 665 377 662 400 655V850Z").toPath()

/**
 * The installed app's fixed page backdrop: Pearl light = 160deg gradient with the static
 * "pearl-white paper folds" SVG (viewBox 400×850, xMidYMid slice); dark = matte #141519.
 */
@Composable
fun PageBackground(c: AstraColors, modifier: Modifier) {
    Canvas(modifier) {
        if (c.dark) { drawRect(Color(0xFF141519)); return@Canvas }
        drawRect(cssLinearGradientStops(160f, size, listOf(0f to Color(0xFFF8F7FC), .55f to Color(0xFFEEEDF5), 1f to Color(0xFFE8E5F0))))
        val s = max(size.width / 400f, size.height / 850f)
        translate((size.width - 400f * s) / 2f, (size.height - 850f * s) / 2f) {
            withTransform({ scale(s, s, Offset.Zero) }) {
                fun grad(p: Path, a: Boolean): Brush {
                    val b = p.getBounds()
                    return if (a) Brush.linearGradient(listOf(Color.White.copy(alpha = .86f), Color(0xFFDDD9ED).copy(alpha = .35f)),
                        Offset(b.left, b.top), Offset(b.left + b.width * .7f, b.bottom))
                    else Brush.linearGradient(0f to Color(0xFFD8D4E9).copy(alpha = .2f), .58f to Color.White.copy(alpha = .88f),
                        1f to Color(0xFFDDD8ED).copy(alpha = .45f), start = Offset(b.left, b.top), end = Offset(b.right, b.bottom))
                }
                drawPath(Fold1, grad(Fold1, true)); drawPath(Fold1, Color.White.copy(alpha = .75f), style = Stroke(1f))
                drawPath(Fold2, grad(Fold2, false)); drawPath(Fold2, Color.White.copy(alpha = .75f), style = Stroke(1f))
                drawPath(Fold3, grad(Fold3, true)); drawPath(Fold3, Color.White.copy(alpha = .6f), style = Stroke(1f))
            }
        }
    }
}

/** CSS linear-gradient with explicit stops over [size]. */
private fun cssLinearGradientStops(angleDeg: Float, size: androidx.compose.ui.geometry.Size, stops: List<Pair<Float, Color>>): Brush {
    val a = Math.toRadians(angleDeg.toDouble()); val dx = kotlin.math.sin(a).toFloat(); val dy = -kotlin.math.cos(a).toFloat()
    val half = (kotlin.math.abs(size.width * dx) + kotlin.math.abs(size.height * dy)) / 2f
    val cx = size.width / 2f; val cy = size.height / 2f
    return Brush.linearGradient(*stops.toTypedArray(), start = Offset(cx - dx * half, cy - dy * half), end = Offset(cx + dx * half, cy + dy * half))
}

// ---------------------------------------------------------------- in-window sheets

/** Sheets render inside the app window (not a Dialog window) so their glass can sample the shared backdrop. */
@Stable
class SheetHost { internal val entries = mutableStateListOf<SheetEntry>() }
internal class SheetEntry(val onDismiss: State<() -> Unit>, val title: State<String?>, val content: State<@Composable ColumnScope.() -> Unit>) {
    val visible = MutableTransitionState(false).apply { targetState = true }
}
val LocalSheetHost = staticCompositionLocalOf<SheetHost?> { null }

/** Registers a sheet with the host; it stays open while this call stays in composition. */
@Composable
internal fun HostedSheet(host: SheetHost, onDismiss: () -> Unit, title: String?, content: @Composable ColumnScope.() -> Unit) {
    val d = rememberUpdatedState(onDismiss); val t = rememberUpdatedState(title); val ct = rememberUpdatedState(content)
    DisposableEffect(host) { val e = SheetEntry(d, t, ct); host.entries.add(e); onDispose { host.entries.remove(e) } }
}

@Composable
private fun SheetOverlay(host: SheetHost) {
    val entries = host.entries; if (entries.isEmpty()) return
    val c = astraColors(); val motion = LocalMotion.current; val env = LocalGlass.current
    BackHandler { entries.lastOrNull()?.onDismiss?.value?.invoke() }
    entries.toList().forEach { e ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(e.visible, enter = fadeIn(tween(motion.ms(200)))) {
                Box(Modifier.fillMaxSize().background(Color(0x66151122)).clickable(remember { MutableInteractionSource() }, null) { e.onDismiss.value() })
            }
            AnimatedVisibility(e.visible, enter = fadeIn(tween(motion.ms(200))) + slideInVertically(tween(motion.ms(200), easing = AstraMotion.interactionEase)) { it / 6 }) {
                val shape = RoundedRectangle(20.dp)
                val surface = if (env.on) Modifier.glass(env, GlassRole.Sheet, shape, c, fromContent = true)
                    else Modifier.shadow(10.dp, shape, ambientColor = Color(0x40151122), spotColor = Color(0x40151122)).clip(shape).background(c.sheet)
                Column(
                    Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(12.dp).widthIn(max = 460.dp).fillMaxWidth()
                        .then(surface).border(1.dp, c.divider, shape)
                        .clickable(remember { MutableInteractionSource() }, null) {}.padding(14.dp),
                ) {
                    e.title.value?.let { Txt(it, AstraType.serif(22.sp, c.ink, 600), Modifier.padding(bottom = 12.dp)) }
                    e.content.value(this)
                }
            }
        }
    }
}
