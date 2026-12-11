package com.grit.app.nativepreview.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------- surfaces

/** Matte "fluid" surface: 145deg card gradient, soft elevation and the 1px inset highlight (remembered per call site). */
@Composable
fun Modifier.astraSurface(c: AstraColors, shape: Shape, elevation: Dp = 3.dp, shadowAlpha: Float = .08f): Modifier =
    this.then(remember(c, shape, elevation, shadowAlpha) { Modifier.astraSurfaceUncached(c, shape, elevation, shadowAlpha) })

private fun Modifier.astraSurfaceUncached(c: AstraColors, shape: Shape, elevation: Dp, shadowAlpha: Float): Modifier = this
    .shadow(elevation, shape, clip = false, ambientColor = c.shadow.copy(alpha = shadowAlpha), spotColor = c.shadow.copy(alpha = shadowAlpha))
    .clip(shape)
    .background(cssLinearGradient(145f, c.cardTop, c.cardBottom))
    .drawWithContent {
        drawContent()
        if (c.dark) drawRect(c.highlight.copy(alpha = .043f), style = Stroke(1.dp.toPx()))
        else drawLine(c.highlight.copy(alpha = .63f), Offset(0f, .5.dp.toPx()), Offset(size.width, .5.dp.toPx()), 1.dp.toPx())
    }

/** `.lens` card. */
@Composable
fun Lens(modifier: Modifier = Modifier, radius: Dp = AstraDimens.radiusLg, content: @Composable ColumnScope.() -> Unit) {
    val c = astraColors(); val env = LocalGlass.current
    val surface = if (env.on) Modifier.glass(env, GlassRole.Card, RoundedRectangle(radius), c, fromContent = LocalGlassOverContent.current)
        else Modifier.astraSurface(c, RoundedCornerShape(radius))
    Column(modifier.fillMaxWidth().then(surface), content = content)
}

/** scale(.975) press feedback (95 ms press / 155 ms release) + one haptic tick per click. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, role: Role = Role.Button, label: String? = null, haptic: Boolean = true, scale: Boolean = true, onClick: () -> Unit): Modifier {
    val motion = LocalMotion.current; val haptics = LocalHaptics.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (scale && pressed && enabled && !motion.reduced) .975f else 1f,
        if (motion.reduced) snap() else tween(motion.ms(if (pressed) AstraMotion.PRESS_MS else AstraMotion.RELEASE_MS), easing = AstraMotion.fluidEase), label = "press")
    return this.graphicsLayer { scaleX = s; scaleY = s }
        .clickable(source, indication = null, enabled = enabled, role = role, onClickLabel = label) { if (haptic) haptics?.tap(); onClick() }
}

// ---------------------------------------------------------------- text

@Composable
fun Txt(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    BasicText(text, modifier, style = if (align != null) style.copy(textAlign = align) else style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable fun Eyebrow(text: String, modifier: Modifier = Modifier) = Txt(text.uppercase(), AstraType.eyebrow(astraColors().accentDeep), modifier)
@Composable fun Label(text: String, modifier: Modifier = Modifier, color: Color = astraColors().muted, size: Float = 11f) =
    Txt(text.uppercase(), AstraType.label(color, size.sp), modifier, maxLines = 2)

/** `.lens-head` */
@Composable
fun LensHead(title: String, modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 14.dp), trailing: String? = null) {
    Row(modifier.fillMaxWidth().padding(padding), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Label(title); if (trailing != null) Label(trailing)
    }
}

/** Display heading with an italic accent part: "Your " + "progress." */
@Composable
fun DisplayTitle(lead: String, accent: String, trailing: String = "", size: Float = 30f, italicAccent: Boolean = true, accentScale: Float = 1f, modifier: Modifier = Modifier) {
    val c = astraColors()
    val text = androidx.compose.ui.text.buildAnnotatedString {
        append(lead)
        pushStyle(androidx.compose.ui.text.SpanStyle(color = c.accentDeep, fontStyle = if (italicAccent) androidx.compose.ui.text.font.FontStyle.Italic else null,
            fontWeight = if (italicAccent) FontWeight.Normal else null, fontSize = (size * accentScale).sp))
        append(accent); pop(); append(trailing)
    }
    BasicText(text, modifier, style = AstraType.display(size.sp, c.ink))
}

// ---------------------------------------------------------------- buttons

enum class BtnKind { Primary, Ghost, Danger, Plain }
enum class BtnSize { Small, Normal, Large }

/** `.btn` / `.btn-primary` / `.btn-ghost` / `.btn-danger`, `.today-btn-sm`, `.btn-large`. */
@Composable
fun AstraButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: BtnKind = BtnKind.Ghost, size: BtnSize = BtnSize.Normal,
    icon: AstraIcon? = null, enabled: Boolean = true, contentColor: Color? = null,
) {
    val c = astraColors(); val shape = RoundedCornerShape(50); val env = LocalGlass.current
    val fg = contentColor ?: when (kind) { BtnKind.Primary -> c.ctaText; BtnKind.Danger -> c.danger; else -> c.accentDeep }
    val elastic = if (env.on && enabled && kind != BtnKind.Plain) rememberElastic() else null
    val full = env.mode == GlassMode.Full
    val bg: Modifier = if (env.on && kind != BtnKind.Plain) Modifier.glass(env, GlassRole.Control, Capsule(), c, LocalGlassOverContent.current,
        tint = when (kind) {
            BtnKind.Primary -> cssLinearGradient(155f, c.ctaTop.copy(alpha = if (full) .78f else .88f), c.ctaBottom.copy(alpha = if (full) .78f else .88f))
            BtnKind.Danger -> Brush.linearGradient(listOf(defaultTint(c, GlassRole.Control, full).compositeTint(c.dangerSoft), defaultTint(c, GlassRole.Control, full).compositeTint(c.dangerSoft)))
            else -> null
        }, elastic = elastic) else when (kind) {
        BtnKind.Primary -> Modifier.shadow(if (enabled) 3.dp else 0.dp, shape, ambientColor = c.accent.copy(alpha = .3f), spotColor = c.accent.copy(alpha = .3f))
            .background(cssLinearGradient(155f, c.ctaTop, c.ctaBottom), shape)
        BtnKind.Ghost -> Modifier.background(c.surface2, shape)
        BtnKind.Danger -> Modifier.background(c.dangerSoft, shape).border(1.dp, c.danger.copy(alpha = .2f), shape)
        BtnKind.Plain -> Modifier
    }
    val (fs, ph, pv, w) = when (size) {
        BtnSize.Small -> Quad(11f, 14.dp, 9.dp, 650); BtnSize.Normal -> Quad(13f, 18.dp, 11.dp, 600); BtnSize.Large -> Quad(14f, 30.dp, 15.dp, 600)
    }
    Row(
        modifier.defaultMinSize(minHeight = AstraDimens.touch).graphicsLayer { alpha = if (enabled) 1f else .42f }
            .then(bg).clip(shape).pressable(enabled, label = text, scale = elastic == null) { onClick() }.padding(horizontal = ph, vertical = pv),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) AstraIconView(icon, fg, if (size == BtnSize.Large) 15.dp else 13.dp)
        Txt(text, AstraType.body(fg, fs.sp, FontWeight(w), 1.2f).copy(letterSpacing = .01.em), maxLines = 1)
    }
}
private data class Quad(val a: Float, val b: Dp, val c: Dp, val d: Int)

/** Round icon button (`.btn-icon`, header actions). */
@Composable
fun IconCircleButton(icon: AstraIcon, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = AstraDimens.touch,
                     iconSize: Dp = 20.dp, tint: Color = astraColors().accentDeep, background: Brush? = null, enabled: Boolean = true) {
    val c = astraColors(); val env = LocalGlass.current
    val elastic = if (env.on && background != null && enabled) rememberElastic() else null
    val surface = if (background == null) Modifier else if (env.on) Modifier.glass(env, GlassRole.Control, Capsule(), c, LocalGlassOverContent.current,
        tint = background, tintAlpha = if (env.mode == GlassMode.Full) .8f else .9f, elastic = elastic) else Modifier.background(background, CircleShape)
    Box(modifier.size(size).graphicsLayer { alpha = if (enabled) 1f else .42f }.then(surface).clip(CircleShape)
        .pressable(enabled, label = label, scale = elastic == null, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) { AstraIconView(icon, tint, iconSize) }
}

// ---------------------------------------------------------------- status

/** `.status-pill.aqua.tone-*` */
@Composable
fun StatusPill(status: com.grit.app.nativepreview.data.DayStatus, modifier: Modifier = Modifier) {
    val c = astraColors()
    val (fg, bg, bead) = when (status) {
        com.grit.app.nativepreview.data.DayStatus.NOT_STARTED -> Triple(c.muted, c.surface2, c.faint)
        com.grit.app.nativepreview.data.DayStatus.IN_PROGRESS -> Triple(c.accentDeep, c.accentTint, c.accent)
        com.grit.app.nativepreview.data.DayStatus.PARTIAL -> Triple(c.warning, c.warning.copy(alpha = .14f), c.warning)
        com.grit.app.nativepreview.data.DayStatus.DONE -> Triple(c.positive, c.positive.copy(alpha = .14f), c.positive)
        com.grit.app.nativepreview.data.DayStatus.COMPLETED_LATE -> Triple(c.positive, c.positive.copy(alpha = .10f), Color.Transparent)
        com.grit.app.nativepreview.data.DayStatus.MISSED -> Triple(c.danger, c.dangerSoft, c.danger)
    }
    Pill(status.label, fg, bg, bead, ringBead = status == com.grit.app.nativepreview.data.DayStatus.COMPLETED_LATE, modifier = modifier)
}

@Composable
fun Pill(text: String, fg: Color, bg: Color, bead: Color, ringBead: Boolean = false, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(50)).background(bg).padding(start = 9.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).then(if (ringBead) Modifier.border(2.dp, fg, CircleShape) else Modifier.background(bead)))
        Txt(text.uppercase(), AstraType.body(fg, 9.sp, FontWeight(750), 1.2f).copy(letterSpacing = .1.em), maxLines = 1)
    }
}

// ---------------------------------------------------------------- toggles & rows

/** `.settings-switch` (46×26, 20 dp thumb). */
@Composable
fun AstraSwitch(checked: Boolean, onChange: (Boolean) -> Unit, label: String, enabled: Boolean = true) {
    val c = astraColors(); val motion = LocalMotion.current; val haptics = LocalHaptics.current; val env = LocalGlass.current
    val track by animateColorAsState(if (checked) c.accent else c.surfaceSunk, motion.spec(200), label = "track")
    val x by animateDpAsState(if (checked) 20.dp else 0.dp, motion.spec(200), label = "thumb")
    val trackLayer = rememberLayerBackdrop()
    val base = (if (LocalGlassOverContent.current) env.content else env.page)
    val elastic = if (env.on && enabled) rememberElastic() else null
    Box(
        Modifier.size(46.dp, 26.dp).graphicsLayer { alpha = if (enabled) 1f else .5f }
            .clickable(remember { MutableInteractionSource() }, null, enabled = enabled, role = Role.Switch) { haptics?.tap(); onChange(!checked) }
            .then(elastic?.gesture ?: Modifier)
            .semantics { contentDescription = label; stateDescription = if (checked) "On" else "Off" },
    ) {
        Box(Modifier.matchParentSize().then(if (env.on) Modifier.layerBackdrop(trackLayer) else Modifier).clip(RoundedCornerShape(50)).background(track))
        val thumb = Modifier.padding(3.dp).offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), 0) }.size(20.dp)
        if (env.on && base != null) {
            // Kyant LiquidToggle pattern: the glass thumb refracts page + track (combined backdrop) and swells while pressed.
            val combined = rememberCombinedBackdrop(base, trackLayer)
            Box(thumb.glass(env, GlassRole.Control, Capsule(), c, tint = androidx.compose.ui.graphics.SolidColor(Color.White),
                tintAlpha = if (env.mode == GlassMode.Full) .55f else .75f, elastic = elastic, elasticStrength = 2.5f, source = combined))
        } else Box(thumb.shadow(2.dp, CircleShape, ambientColor = c.shadow.copy(alpha = .17f), spotColor = c.shadow.copy(alpha = .17f)).background(Color.White, CircleShape))
    }
}

/** `.settings-row` with the gradient divider above every row after the first. */
@Composable
fun SettingsRow(label: String, modifier: Modifier = Modifier, icon: AstraIcon? = null, divider: Boolean = true, trailing: @Composable RowScope.() -> Unit) {
    val c = astraColors()
    Row(
        modifier.fillMaxWidth().drawBehind {
            if (divider) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, c.divider, Color.Transparent), 16.dp.toPx(), size.width - 16.dp.toPx()),
                Offset(16.dp.toPx(), 0f), Size(size.width - 32.dp.toPx(), 1.dp.toPx()))
        }.padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) AstraIconView(icon, c.accentDeep, 16.dp)
            Txt(label, AstraType.body(c.ink, 13.sp))
        }
        trailing()
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true, icon: AstraIcon? = null, divider: Boolean = true) =
    SettingsRow(label, icon = icon, divider = divider) { AstraSwitch(checked, onChange, label, enabled) }

/** `.settings-capability-note` (+ warning variant). */
@Composable
fun Note(text: String, warning: Boolean = false, modifier: Modifier = Modifier) {
    val c = astraColors()
    Txt(text, AstraType.body(if (warning) c.warning else c.muted, 11.sp, lineHeight = 1.45f), modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
}

/** Group heading: label + count chip + fading rule (`.today-group-head`, `.commitments-section-head`). */
@Composable
fun GroupHead(title: String, count: Int, modifier: Modifier = Modifier) {
    val c = astraColors()
    Row(modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(title, color = c.ink)
        Txt(count.toString(), AstraType.body(c.accentDeep, 11.sp, FontWeight.Bold, 1.3f),
            Modifier.clip(RoundedCornerShape(50)).background(c.accentTint).padding(horizontal = 10.dp, vertical = 2.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(c.divider, Color.Transparent))))
    }
}

// ---------------------------------------------------------------- progress

/** Rounded track with a transform-only fill (`.today-fluid-track`, `.commitment-row-track`, `.today-meter-track`). */
@Composable
fun ProgressTrack(fraction: Float, colors: List<Color>, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val c = astraColors(); val motion = LocalMotion.current
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), motion.spec(300, AstraMotion.liquidEase), label = "track")
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(c.surfaceSunk)) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f) }
            .clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(colors)))
    }
}

/** `no`: count-up number (600 ms, cubic out); instant with reduced motion. */
@Composable
fun AnimatedNumber(value: Int, style: TextStyle, modifier: Modifier = Modifier, suffix: String = "") {
    val motion = LocalMotion.current
    val anim = remember { Animatable(value.toFloat()) }
    LaunchedEffect(value, motion.reduced) {
        if (motion.reduced) anim.snapTo(value.toFloat()) else anim.animateTo(value.toFloat(), tween(600, easing = CubicBezierEasing(.33f, 1f, .68f, 1f)))
    }
    val shown by remember { derivedStateOf { anim.value.roundToInt() } }
    Txt("$shown$suffix", style, modifier, maxLines = 1)
}

/** CSS `border-radius` with separate horizontal/vertical percentages per corner (the "drop" lens). */
class CssEllipseShape(private val h: FloatArray, private val v: FloatArray) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val f = min(1f, min(100f / (h[0] + h[1]), min(100f / (h[3] + h[2]), min(100f / (v[0] + v[3]), 100f / (v[1] + v[2])))))
        val rx = FloatArray(4) { h[it] / 100f * size.width * f }; val ry = FloatArray(4) { v[it] / 100f * size.height * f }
        val w = size.width; val ht = size.height
        val p = Path().apply {
            moveTo(rx[0], 0f); lineTo(w - rx[1], 0f)
            arcTo(Rect(w - 2 * rx[1], 0f, w, 2 * ry[1]), -90f, 90f, false); lineTo(w, ht - ry[2])
            arcTo(Rect(w - 2 * rx[2], ht - 2 * ry[2], w, ht), 0f, 90f, false); lineTo(rx[3], ht)
            arcTo(Rect(0f, ht - 2 * ry[3], 2 * rx[3], ht), 90f, 90f, false); lineTo(0f, ry[0])
            arcTo(Rect(0f, 0f, 2 * rx[0], 2 * ry[0]), 180f, 90f, false); close()
        }
        return Outline.Generic(p)
    }
}
/** `.focus-lens.variant-drop`: 49% 51% 46% 54% / 58% 42% 63% 37%. */
val DropShape = CssEllipseShape(floatArrayOf(49f, 51f, 46f, 54f), floatArrayOf(58f, 42f, 63f, 37f))
/** `--drop-radius`: 52% 48% 57% 43% / 47% 58% 42% 53%. */
val DropRadiusShape = CssEllipseShape(floatArrayOf(52f, 48f, 57f, 43f), floatArrayOf(47f, 58f, 42f, 53f))

enum class LensVariant { Round, Drop }
enum class LensState { Idle, Running, Paused, Done }

/**
 * `$a` focus lens. Water fills from the bottom (pearl surface, sheen, crest band). [ring] draws the
 * Pearl timer instrument instead: a 5 dp progress ring inset 8 dp, accent-bright → accent.
 */
@Composable
fun FocusLens(percent: Double, size: Dp, modifier: Modifier = Modifier, variant: LensVariant = LensVariant.Round, state: LensState = LensState.Idle,
              ring: Boolean = false, content: @Composable BoxScope.() -> Unit = {}) {
    val c = astraColors(); val motion = LocalMotion.current
    val target = (percent.coerceIn(0.0, 100.0) / 100.0).toFloat()
    val p by animateFloatAsState(target, motion.spec(300, AstraMotion.liquidEase), label = "lens")
    val shape = if (variant == LensVariant.Round) CircleShape else DropShape
    Box(
        modifier.size(size).shadow(6.dp, shape, ambientColor = c.shadow.copy(alpha = .11f), spotColor = c.shadow.copy(alpha = .11f)).clip(shape)
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(c.surfaceStrong, c.pearlFocus), Offset(this.size.width * .35f, this.size.height * .28f),
                    max(this.size.width, this.size.height) * .75f))
                if (ring) {
                    val inset = 8.dp.toPx() + 2.5.dp.toPx(); val stroke = 5.dp.toPx()
                    val tl = Offset(inset, inset); val sz = Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
                    drawArc(c.pearlRing, -90f, 360f, false, tl, sz, style = Stroke(stroke))
                    if (p > 0f) rotate(-90f) { drawArc(Brush.sweepGradient(listOf(c.accentBright, c.accent, c.accent), center),
                        0f, 360f * p, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Butt)) }
                } else if (p > 0f) {
                    val top = this.size.height * (1f - p)
                    val colors = if (state == LensState.Done) listOf(c.positive, c.accentDeep) else listOf(c.accentBright, c.accent, c.accentDeep)
                    drawRect(Brush.verticalGradient(colors, top, this.size.height + 8.dp.toPx()), Offset(0f, top), Size(this.size.width, this.size.height - top))
                    // Crest band (grit-layout: 8 px accent-bright wave on the water line).
                    val band = 8.dp.toPx(); val w = this.size.width
                    val crest = Path().apply {
                        moveTo(0f, top + band * .2f); lineTo(w * .15f, top); lineTo(w * .32f, top + band * .3f); lineTo(w * .5f, top + band * .65f)
                        lineTo(w * .68f, top + band * .4f); lineTo(w * .85f, top + band * .1f); lineTo(w, top + band * .35f)
                        lineTo(w, top + band); lineTo(0f, top + band); close()
                    }
                    drawPath(crest, c.accentBright)
                }
                if (!ring) rotate(-28f, Offset(this.size.width * .36f, this.size.height * .24f)) {
                    drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = if (c.dark) .08f else .55f), Color.Transparent),
                        Offset(this.size.width * .36f, this.size.height * .24f), this.size.width * .22f),
                        Offset(this.size.width * .16f, this.size.height * .15f), Size(this.size.width * .4f, this.size.height * .18f))
                }
            },
        contentAlignment = Alignment.Center,
    ) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Box(contentAlignment = Alignment.Center, content = content) } }
}

// ---------------------------------------------------------------- accordion

/** `GritAccordion`: collapsed by default; 240 ms height animation; chevron turns 90°. */
@Composable
fun Accordion(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = astraColors(); val motion = LocalMotion.current
    var open by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, motion.spec(220), label = "chevron")
    Lens(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).pressable(label = title, haptic = true) { open = !open }
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }.padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Label(title); AstraIconView(AstraIcons.ArrowRight, c.accentDeep, 18.dp, Modifier.rotate(turn))
        }
        AnimatedVisibility(open, enter = expandVertically(tween(motion.ms(240), easing = AstraMotion.liquidEase)) + fadeIn(tween(motion.ms(180))),
            exit = shrinkVertically(tween(motion.ms(240), easing = AstraMotion.liquidEase)) + fadeOut(tween(motion.ms(120)))) {
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), content = content)
        }
    }
}

// ---------------------------------------------------------------- sheets

/** Bottom sheet used by selects and wheels (`.aqua-select-panel` mobile, `.grit-wheel-dialog`). */
@Composable
fun AstraSheet(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    // Inside the app shell sheets render in-window (glass can sample the shared backdrop).
    LocalSheetHost.current?.let { HostedSheet(it, onDismiss, title, content); return }
    val c = astraColors(); val motion = LocalMotion.current
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        val visible = remember { MutableTransitionState(false).apply { targetState = true } }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(visible, enter = fadeIn(tween(motion.ms(200)))) {
                Box(Modifier.fillMaxSize().background(Color(0x66151122)).clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss))
            }
            AnimatedVisibility(visible, enter = fadeIn(tween(motion.ms(200))) + slideInVertically(tween(motion.ms(200), easing = AstraMotion.interactionEase)) { it / 6 }) {
                Column(
                    Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(12.dp).widthIn(max = 460.dp).fillMaxWidth()
                        .shadow(10.dp, RoundedCornerShape(20.dp), ambientColor = Color(0x40151122), spotColor = Color(0x40151122))
                        .clip(RoundedCornerShape(20.dp)).background(c.sheet).border(1.dp, c.divider, RoundedCornerShape(20.dp))
                        .clickable(remember { MutableInteractionSource() }, null) {}.padding(14.dp),
                ) {
                    if (title != null) Txt(title, AstraType.serif(22.sp, c.ink, 600), Modifier.padding(bottom = 12.dp))
                    content()
                }
            }
        }
    }
}

@androidx.compose.runtime.Immutable
data class Option<T>(val value: T, val label: String)

/** `Eo` aqua-select: pill trigger + option sheet. */
@Composable
fun <T> SelectField(value: T, options: List<Option<T>>, onChange: (T) -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = astraColors(); val motion = LocalMotion.current
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, motion.spec(160), label = "chev")
    val current = options.firstOrNull { it.value == value } ?: options.firstOrNull()
    val env = LocalGlass.current; val elastic = if (env.on && enabled) rememberElastic() else null
    Row(
        modifier.defaultMinSize(minWidth = 150.dp, minHeight = AstraDimens.touch).graphicsLayer { alpha = if (enabled) 1f else .5f }
            .controlSurface(env, c, elastic).border(1.dp, if (open) c.accentGlowRing() else c.surfaceSunk, RoundedCornerShape(50))
            .pressable(enabled, label = label, scale = elastic == null) { open = true }.semantics { contentDescription = "$label: ${current?.label}" }
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(current?.label ?: "", AstraType.body(c.ink, 13.sp, lineHeight = 1.3f), Modifier.weight(1f, fill = false), maxLines = 1)
        AstraIconView(AstraIcons.ChevronDown, c.accentDeep, 14.dp, Modifier.rotate(turn))
    }
    if (open) AstraSheet({ open = false }) {
        // Lazy + keyed: long lists (24 hours, every commitment) compose only the visible rows.
        LazyColumn(Modifier.heightIn(max = 360.dp), state = rememberLazyListState(max(0, options.indexOfFirst { it.value == value } - 2)),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(options, key = { it.value.toString() }, contentType = { 0 }) { o ->
                val sel = o.value == value
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(AstraDimens.radiusMd))
                    .background(if (sel) c.accentTint else Color.Transparent).pressable(label = o.label) { onChange(o.value); open = false }
                    .padding(horizontal = 14.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    Txt(o.label, AstraType.body(if (sel) c.accentDeep else c.ink, 13.sp, if (sel) FontWeight.Bold else FontWeight.Normal, 1.3f))
                }
            }
        }
    }
}
private fun AstraColors.accentGlowRing() = accent.copy(alpha = .35f)

/** Select / wheel trigger surface: glass control (Lite/Full) or the solid pill (Off). */
@Composable
private fun Modifier.controlSurface(env: GlassEnv, c: AstraColors, elastic: ElasticPress?): Modifier =
    if (env.on) this.glass(env, GlassRole.Control, Capsule(), c, LocalGlassOverContent.current,
        tint = androidx.compose.ui.graphics.SolidColor(c.surfaceStrong), tintAlpha = if (env.mode == GlassMode.Full) .45f else .6f, elastic = elastic).clip(RoundedCornerShape(50))
    else this.clip(RoundedCornerShape(50)).background(c.surfaceStrong)

/** Glass tint with a translucent overlay colour mixed in (src-over). */
fun Color.compositeTint(over: Color): Color {
    val a = over.alpha + alpha * (1 - over.alpha); if (a == 0f) return Color.Transparent
    fun ch(o: Float, b: Float) = (o * over.alpha + b * alpha * (1 - over.alpha)) / a
    return Color(ch(over.red, red), ch(over.green, green), ch(over.blue, blue), a)
}

/** `GritWheel`: trigger + snapping wheel sheet (44 dp rows, 220 dp list), Cancel / Done. */
@Composable
fun <T> WheelField(value: T, options: List<Option<T>>, onChange: (T) -> Unit, label: String, modifier: Modifier = Modifier) {
    val c = astraColors()
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.value == value }
    val env = LocalGlass.current; val elastic = if (env.on) rememberElastic() else null
    Row(
        modifier.fillMaxWidth().heightIn(min = AstraDimens.touch).controlSurface(env, c, elastic)
            .border(1.dp, c.surfaceSunk, RoundedCornerShape(50)).pressable(label = label, scale = elastic == null) { open = true }
            .semantics { contentDescription = "$label: ${current?.label ?: value}" }.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(current?.label ?: value.toString(), AstraType.body(c.ink, 13.sp, lineHeight = 1.3f), maxLines = 1)
        AstraIconView(AstraIcons.ChevronDown, c.accentDeep, 14.dp)
    }
    if (open) {
        val start = max(0, options.indexOfFirst { it.value == value })
        val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
        val rowPx = with(LocalDensity.current) { 44.dp.toPx() }
        val centered by remember { derivedStateOf {
            (list.firstVisibleItemIndex + if (list.firstVisibleItemScrollOffset > rowPx / 2) 1 else 0).coerceIn(0, options.lastIndex)
        } }
        val scope = rememberCoroutineScope()
        AstraSheet({ open = false }, title = label) {
            LazyColumn(Modifier.fillMaxWidth().height(220.dp), state = list, contentPadding = PaddingValues(vertical = 88.dp),
                flingBehavior = rememberSnapFlingBehavior(list)) {
                itemsIndexed(options, key = { i, _ -> i }, contentType = { _, _ -> 0 }) { i, o ->
                    val sel = i == centered
                    Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(13.dp)).background(if (sel) c.accentTint else Color.Transparent)
                        .pressable(label = o.label) { scope.launch { list.animateScrollToItem(i) } }, contentAlignment = Alignment.Center) {
                        Txt(o.label, AstraType.body(if (sel) c.accentDeep else c.muted, 17.sp, if (sel) FontWeight.Bold else FontWeight.Medium, 1.2f))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AstraButton("Cancel", { open = false }, Modifier.weight(1f))
                AstraButton("Done", { onChange(options[centered].value); open = false }, Modifier.weight(1f), kind = BtnKind.Primary)
            }
        }
    }
}

/** Inline destructive confirmation (`.commitment-row-confirm`, `.timer-stop-confirm`). */
@Composable
fun InlineConfirm(message: @Composable () -> Unit, confirm: String, onConfirm: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    Lens(modifier) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            message()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                AstraButton(confirm, onConfirm, Modifier.weight(1f), kind = BtnKind.Danger)
                AstraButton("Cancel", onCancel, Modifier.weight(1f))
            }
        }
    }
}

@Composable fun VSpace(h: Dp) = Spacer(Modifier.height(h))

/**
 * Segmented choice (`.new-commitment-type-row`, `.grit-premium-segments`): sunk track with the
 * active option on a glass pill (Lite/Full) or the solid surface pill (Off).
 */
@Composable
fun <T> Segmented(options: List<Option<T>>, selected: T, onSelect: (T) -> Unit, label: String, uppercase: Boolean = false, modifier: Modifier = Modifier) {
    val c = astraColors(); val env = LocalGlass.current
    Row(modifier.clip(RoundedCornerShape(50)).background(c.surfaceSunk).padding(3.dp).semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { o ->
            val on = o.value == selected; val isOn = on
            val elastic = if (env.on && on) rememberElastic() else null
            val pill = if (!on) Modifier else if (env.on) Modifier.glass(env, GlassRole.Control, Capsule(), c, LocalGlassOverContent.current,
                tint = androidx.compose.ui.graphics.SolidColor(c.surfaceStrong), tintAlpha = if (env.mode == GlassMode.Full) .55f else .75f, elastic = elastic)
                else Modifier.background(c.surfaceStrong, RoundedCornerShape(50))
            val text = if (uppercase) o.label.uppercase() else o.label
            Txt(text, AstraType.body(if (on) c.accentDeep else c.muted, if (uppercase) 11.sp else 12.sp, if (uppercase) FontWeight.Bold else FontWeight.SemiBold, 1.2f)
                .let { if (uppercase) it.copy(letterSpacing = .06.em) else it },
                Modifier.then(pill).clip(RoundedCornerShape(50)).pressable(role = Role.RadioButton, label = o.label, scale = elastic == null) { onSelect(o.value) }
                    .semantics { this.selected = isOn }.padding(horizontal = if (uppercase) 16.dp else 12.dp, vertical = if (uppercase) 10.dp else 8.dp))
        }
    }
}
