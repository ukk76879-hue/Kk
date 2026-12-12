package com.grit.app.nativepreview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlin.math.max
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/**
 * App surface: fixed page background, scrolling [content], fixed [chrome] above it and the
 * in-window sheet layer on top.
 */
@Composable
fun AstraScaffold(content: @Composable BoxScope.() -> Unit, chrome: @Composable BoxScope.() -> Unit) {
    val c = astraColors()
    val host = remember { SheetHost() }
    val appearance by LocalPrefsStore.current.appearance.collectAsStateWithLifecycle()
    val mode = GlassEnv.resolve(if (appearance.glassEnabled) GlassMode.Full else GlassMode.Off)
    val page = rememberLayerBackdrop(); val contentLayer = rememberLayerBackdrop()
    val env = remember(mode, page, contentLayer) { GlassEnv(mode, page, contentLayer) }
    CompositionLocalProvider(LocalSheetHost provides host, LocalGlass provides env) {
        Box(Modifier.fillMaxSize().background(c.fieldA)) {
            Box(Modifier.fillMaxSize().then(if (env.on) Modifier.layerBackdrop(contentLayer) else Modifier)) {
                PageBackground(c, Modifier.fillMaxSize().then(if (env.on) Modifier.layerBackdrop(page) else Modifier))
                content()
            }
            chrome()
            SheetOverlay(host)
        }
    }
}

/** Airy sky and mint daylight, or quiet Midnight navy. */
@Composable
fun PageBackground(c: AstraColors, modifier: Modifier) {
    androidx.compose.foundation.layout.Spacer(modifier.drawWithCache {
        val base = Brush.verticalGradient(listOf(c.fieldA, c.fieldB, c.fieldC), endY = size.height)
        val w = size.width; val h = size.height
        fun hill(start: Float, peak: Float, end: Float) = Path().apply {
            moveTo(0f, h * start)
            quadraticBezierTo(w * .30f, h * peak, w * .61f, h * (start + .015f))
            quadraticBezierTo(w * .81f, h * (start - .018f), w, h * end)
            lineTo(w, h); lineTo(0f, h); close()
        }
        val far = hill(.91f, .85f, .84f)
        val near = hill(.94f, .88f, .89f)
        onDrawBehind {
            drawRect(base)
            if (!c.dark) {
                drawPath(far, Color(0xFFB3DDE8).copy(alpha = .32f))
                drawPath(near, Color(0xFFB1DED5).copy(alpha = .28f))
            }
        }
    })
}

/** CSS linear-gradient with explicit stops over [size]. */
private fun cssLinearGradientStops(angleDeg: Float, size: androidx.compose.ui.geometry.Size, stops: List<Pair<Float, Color>>): Brush {
    val a = Math.toRadians(angleDeg.toDouble()); val dx = kotlin.math.sin(a).toFloat(); val dy = -kotlin.math.cos(a).toFloat()
    val half = (kotlin.math.abs(size.width * dx) + kotlin.math.abs(size.height * dy)) / 2f
    val cx = size.width / 2f; val cy = size.height / 2f
    return Brush.linearGradient(*stops.toTypedArray(), start = Offset(cx - dx * half, cy - dy * half), end = Offset(cx + dx * half, cy + dy * half))
}

// ---------------------------------------------------------------- in-window sheets

/** Sheets render inside the app window (not a Dialog window), above the shell chrome. */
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
    val c = astraColors(); val motion = LocalMotion.current
    BackHandler { entries.lastOrNull()?.onDismiss?.value?.invoke() }
    entries.toList().forEach { e ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(e.visible, enter = fadeIn(tween(motion.ms(200)))) {
                Box(Modifier.fillMaxSize().background(Color(0x66151122)).clickable(remember { MutableInteractionSource() }, null) { e.onDismiss.value() })
            }
            AnimatedVisibility(e.visible, enter = fadeIn(tween(motion.ms(200))) + slideInVertically(tween(motion.ms(200), easing = AstraMotion.interactionEase)) { it / 6 }) {
                val shape = RoundedCornerShape(20.dp)
                val surface = Modifier.shadow(10.dp, shape, ambientColor = Color(0x40151122), spotColor = Color(0x40151122)).clip(shape).background(c.sheet)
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
