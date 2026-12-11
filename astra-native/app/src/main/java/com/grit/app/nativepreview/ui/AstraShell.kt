package com.grit.app.nativepreview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp

/** Routes of the installed app (hash router), in its nav order; Settings lives in the header. */
enum class AstraRoute(val label: String, val icon: AstraIcon, val inNav: Boolean) {
    Today("Today", AstraIcons.Today, true),
    Commitments("Commitments", AstraIcons.Commitments, true),
    Progress("Progress", AstraIcons.Progress, true),
    Shield("Shield", AstraIcons.Shield, true),
    Settings("Settings", AstraIcons.Gear, false),
}
private val NavRoutes = AstraRoute.entries.filter { it.inNav }

/** Matte "fluid" surface: 145deg card gradient, soft elevation and the 1px inset highlight. */
private fun Modifier.astraSurface(c: AstraColors, shape: Shape, elevation: Dp, shadowAlpha: Float): Modifier = this
    .shadow(elevation, shape, clip = false, ambientColor = c.shadow.copy(alpha = shadowAlpha), spotColor = c.shadow.copy(alpha = shadowAlpha))
    .clip(shape)
    .background(cssLinearGradient(145f, c.cardTop, c.cardBottom))
    .drawWithContent {
        drawContent()
        // inset 0 1px 0 #ffffffa0 (light) / inset 0 0 0 1px #ffffff0b (dark)
        if (c.dark) drawRect(c.highlight.copy(alpha = .043f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        else drawLine(c.highlight.copy(alpha = .63f), Offset(0f, .5.dp.toPx()), Offset(size.width, .5.dp.toPx()), 1.dp.toPx())
    }

/** scale(.975) while pressed: 95ms press, 155ms release (fluid tokens); none with reduced motion. */
@Composable
private fun Modifier.pressable(reducedMotion: Boolean, label: String, role: Role, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && !reducedMotion) .975f else 1f,
        if (reducedMotion) snap() else tween(if (pressed) AstraMotion.PRESS_MS else AstraMotion.RELEASE_MS, easing = AstraMotion.fluidEase),
        label = "press",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(source, indication = null, role = role, onClickLabel = label, onClick = onClick)
}

@Composable
fun AstraShell(
    colors: AstraColors,
    reducedMotion: Boolean,
    onToggleTheme: () -> Unit,
) {
    var stack by rememberSaveable { androidx.compose.runtime.mutableStateOf(listOf(AstraRoute.Today.name)) }
    val route = AstraRoute.valueOf(stack.last())
    fun go(r: AstraRoute) {
        if (r == route) return
        // Tabs reset to Today → tab (system Back returns to Today, then exits). Settings stacks on top.
        stack = if (r.inNav) (if (r == AstraRoute.Today) listOf(r.name) else listOf(AstraRoute.Today.name, r.name)) else stack + r.name
    }
    BackHandler(enabled = stack.size > 1) { stack = stack.dropLast(1) }

    val top = min(WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), AstraDimens.maxSafeInset)
    val bottom = min(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(), AstraDimens.maxSafeInset)
    val headerTop = AstraDimens.headerTop + top
    val navBottom = AstraDimens.navBottom + bottom

    Box(Modifier.fillMaxSize().background(colors.fieldA)) {
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                val d = if (reducedMotion) 0 else AstraMotion.ROUTE_MS
                fadeIn(tween(d, easing = AstraMotion.interactionEase)) togetherWith fadeOut(tween(if (reducedMotion) 0 else 90))
            },
            label = "route",
        ) { r ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(top = headerTop + AstraDimens.headerHeight + 14.dp, bottom = navBottom + AstraDimens.navHeight + 32.dp)
                    .padding(horizontal = 16.dp),
            ) { RoutePlaceholder(r, colors, reducedMotion) }
        }
        Header(colors, reducedMotion, route, Modifier.align(Alignment.TopCenter).padding(top = headerTop), onToggleTheme) { go(AstraRoute.Settings) }
        BottomNav(colors, reducedMotion, route, Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom), ::go)
    }
}

@Composable
private fun Header(
    c: AstraColors, reducedMotion: Boolean, route: AstraRoute, modifier: Modifier,
    onToggleTheme: () -> Unit, onSettings: () -> Unit,
) {
    val shape = RoundedCornerShape(AstraDimens.headerRadius)
    Row(
        modifier.padding(horizontal = AstraDimens.headerSide).fillMaxWidth().height(AstraDimens.headerHeight)
            .astraSurface(c, shape, 3.dp, .08f).padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AstraIconView(AstraIcons.Star, c.astraInk, 20.dp)
            BasicText("Astra", style = TextStyle(color = c.astraInk, fontFamily = AstraFonts.Fraunces, fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 1.1.em, letterSpacing = (-0.045).em))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderButton(c, reducedMotion, if (c.dark) AstraIcons.Moon else AstraIcons.Sun, 19.dp,
                if (c.dark) "Switch to Daylight theme" else "Switch to Deep theme", active = false, onToggleTheme)
            HeaderButton(c, reducedMotion, AstraIcons.Gear, 20.dp, "Settings", active = route == AstraRoute.Settings, onSettings)
        }
    }
}

@Composable
private fun HeaderButton(c: AstraColors, reducedMotion: Boolean, icon: AstraIcon, size: Dp, label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(AstraDimens.touch).clip(CircleShape)
            .background(if (active) c.accentTint else androidx.compose.ui.graphics.Color.Transparent)
            .pressable(reducedMotion, label, Role.Button, onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { AstraIconView(icon, c.accentDeep, size) }
}

@Composable
private fun BottomNav(c: AstraColors, reducedMotion: Boolean, route: AstraRoute, modifier: Modifier, onSelect: (AstraRoute) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = min(AstraDimens.navMaxWidth, maxWidth - AstraDimens.navSideTotal)
        val shape = RoundedCornerShape(AstraDimens.navRadius)
        val index = NavRoutes.indexOf(route)
        val slot = (width - AstraDimens.navPadding * 2) / NavRoutes.size
        val spec = if (reducedMotion) snap<Dp>() else tween(AstraMotion.NAV_MS, easing = AstraMotion.fluidEase)
        val indicatorX by animateDpAsState(slot * index.coerceAtLeast(0), spec, label = "navIndicator")
        val indicatorAlpha by animateFloatAsState(if (index >= 0) 1f else 0f, if (reducedMotion) snap() else tween(150), label = "navIndicatorAlpha")
        Box(Modifier.width(width).height(AstraDimens.navHeight).astraSurface(c, shape, 6.dp, .11f).padding(AstraDimens.navPadding)) {
            // Sliding active pill (.grit-fluid-nav:before).
            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(indicatorX.roundToPx(), 0) }.width(slot).fillMaxHeight()
                .graphicsLayer { alpha = indicatorAlpha }
                .background(c.accentTint, RoundedCornerShape(AstraDimens.navIndicatorRadius)))
            Row(Modifier.fillMaxSize()) {
                NavRoutes.forEach { r ->
                    val active = r == route
                    val lift by animateDpAsState(if (active) (-1).dp else 0.dp, if (reducedMotion) snap() else tween(160, easing = AstraMotion.fluidEase), label = "lift")
                    val tint = if (active) c.accentDeep else c.muted
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(AstraDimens.navIndicatorRadius))
                            .pressable(reducedMotion, r.label, Role.Tab) { onSelect(r) }
                            .semantics { selected = active }
                            .padding(horizontal = 2.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        AstraIconView(r.icon, tint, 20.dp, Modifier.offset { androidx.compose.ui.unit.IntOffset(0, lift.roundToPx()) })
                        BasicText(r.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = tint,
                            fontFamily = AstraFonts.Inter, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 1.2.em))
                    }
                }
            }
        }
    }
}

/**
 * Phase 1 only: each route shows that it is not migrated yet. No sample or fake data is shown;
 * the real screens are ported from the installed app in Phase 2.
 */
@Composable
private fun RoutePlaceholder(r: AstraRoute, c: AstraColors, reducedMotion: Boolean) {
    BasicText(r.label, style = TextStyle(color = c.ink, fontFamily = AstraFonts.Fraunces, fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp, lineHeight = 1.15.em, letterSpacing = (-0.02).em))
    Spacer(Modifier.height(14.dp))
    Column(
        Modifier.fillMaxWidth().astraSurface(c, RoundedCornerShape(AstraDimens.radiusLg), 3.dp, .08f).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText("NATIVE FOUNDATION PREVIEW", style = TextStyle(color = c.faint, fontFamily = AstraFonts.Inter,
            fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = .09.em))
        BasicText("This screen has not been migrated yet. Use the installed Astra app for your commitments, timer, blockers and limits.",
            style = TextStyle(color = c.muted, fontFamily = AstraFonts.Inter, fontSize = 14.sp, lineHeight = 1.45.em))
        if (r == AstraRoute.Settings) {
            Spacer(Modifier.height(4.dp))
            FactRow(c, "Theme", if (c.dark) "Deep" else "Daylight")
            FactRow(c, "Reduced motion", if (reducedMotion) "On (system)" else "Off")
            FactRow(c, "Package", "com.grit.app.nativepreview")
        }
    }
}

@Composable
private fun FactRow(c: AstraColors, label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        BasicText(label, style = TextStyle(color = c.ink, fontFamily = AstraFonts.Inter, fontWeight = FontWeight.Medium, fontSize = 14.sp))
        BasicText(value, style = TextStyle(color = c.muted, fontFamily = AstraFonts.Inter, fontSize = 14.sp))
    }
}
