package com.grit.app.nativepreview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** Routes of the installed app's hash router. */
object Routes {
    const val Today = "today"; const val Timer = "timer"; const val Commitments = "commitments"; const val New = "new-commitment"
    const val Progress = "progress"; const val Shield = "shield"; const val Settings = "settings"
    fun detail(id: String) = "commitments/$id"
}
private data class NavTab(val route: String, val label: String, val icon: AstraIcon)
private val Tabs = listOf(NavTab(Routes.Today, "Today", AstraIcons.Today), NavTab(Routes.Commitments, "Commitments", AstraIcons.Commitments),
    NavTab(Routes.Progress, "Progress", AstraIcons.Progress), NavTab(Routes.Shield, "Shield", AstraIcons.Shield))
/** NavLink isActive: /commitments/:id and /new-commitment keep their owning tab highlighted only when the path matches. */
private fun tabIndex(route: String) = Tabs.indexOfFirst { it.route == route }

@Stable
class AstraNav(val current: String, private val push: (String) -> Unit, private val pop: () -> Unit, private val replaceTop: (String) -> Unit) {
    fun go(route: String) { if (route != current) push(route) }
    fun back() = pop()
    fun replace(route: String) = replaceTop(route)
}
val LocalNav = staticCompositionLocalOf<AstraNav> { error("no nav") }

/** Insets the screens need to keep content clear of the fixed header and nav. */
data class ShellInsets(val top: Dp, val bottom: Dp, val navBottom: Dp)
val LocalShellInsets = staticCompositionLocalOf { ShellInsets(0.dp, 0.dp, 0.dp) }

/**
 * Fixed header and floating bottom nav over an independently scrolling route area. History is a
 * saveable stack like the web router; system Back pops it and exits from Today (`Ca`).
 * Each route keeps its own saved state (scroll position) while it stays in history.
 */
@Composable
fun AstraShell(dark: Boolean, glass: GlassMode, onToggleTheme: () -> Unit, screen: @Composable (route: String) -> Unit) {
    val c = astraColors(); val motion = LocalMotion.current
    var stack by rememberSaveable { mutableStateOf(listOf(Routes.Today)) }
    val route = stack.last()
    val holder = rememberSaveableStateHolder()
    // A route that leaves the history drops its saved state, so it opens fresh next time (a remounted web route).
    fun setStack(next: List<String>) { (stack.toSet() - next.toSet()).forEach(holder::removeState); stack = next }
    val nav = remember(stack) {
        AstraNav(route, { r -> setStack((stack + r).takeLast(50)) }, { setStack(if (stack.size > 1) stack.dropLast(1) else listOf(Routes.Today)) },
            { r -> setStack(stack.dropLast(1) + r) })
    }
    BackHandler(enabled = route != Routes.Today) { nav.back() }

    val top = min(WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), AstraDimens.maxSafeInset)
    val bottom = min(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(), AstraDimens.maxSafeInset)
    val headerTop = AstraDimens.headerTop + top
    val navBottom = AstraDimens.navBottom + bottom
    // Keyboard open: nav and FAB hide (`.grit-keyboard-open`).
    // derivedStateOf: the IME inset changes every frame of the keyboard animation, but the shell
    // only needs to recompose when "keyboard open" flips.
    val ime = WindowInsets.ime; val density = LocalDensity.current
    val keyboard by remember(ime, density) { derivedStateOf { ime.getBottom(density) > with(density) { 100.dp.roundToPx() } } }
    val insets = ShellInsets(headerTop + AstraDimens.headerHeight + 14.dp, navBottom + AstraDimens.navHeight + 32.dp, navBottom)

    var toast by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var burst by remember { mutableIntStateOf(0) }
    val feedback = remember { AstraFeedback({ m -> toast = m to ((toast?.second ?: 0) + 1) }, { burst++ }) }

    CompositionLocalProvider(LocalNav provides nav, LocalShellInsets provides insets, LocalFeedback provides feedback) {
        GlassScaffold(glass, content = {
            AnimatedContent(route, transitionSpec = {
                fadeIn(tween(motion.ms(AstraMotion.ROUTE_MS), easing = AstraMotion.interactionEase)) togetherWith fadeOut(tween(motion.ms(90)))
            }, label = "route") { r ->
                holder.SaveableStateProvider(r) {
                    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        // imePadding: the scroll area shrinks with the keyboard animation so focused fields scroll into view.
                        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                            .padding(top = insets.top, bottom = insets.bottom).padding(horizontal = if (maxWidth > 600.dp) 28.dp else 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.widthIn(max = if (r == Routes.Progress || r == Routes.Today) 980.dp else 760.dp).fillMaxWidth()) { screen(r) }
                        }
                    }
                }
            }
        }) {
            Header(c, route, Modifier.align(Alignment.TopCenter).padding(top = headerTop), dark, onToggleTheme) { nav.go(Routes.Settings) }
            if (route == Routes.Commitments && !keyboard) CommitmentFab(Modifier.align(Alignment.BottomEnd).padding(end = 24.dp,
                bottom = navBottom + AstraDimens.navHeight + 12.dp)) { nav.go(Routes.New) }
            if (!keyboard) BottomNav(c, route, Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom), nav::go)
            Toast(toast, Modifier.align(Alignment.BottomCenter).padding(bottom = 86.dp + bottom)) { toast = null }
            Celebration(burst)
        }
    }
}

@Composable
private fun Header(c: AstraColors, route: String, modifier: Modifier, dark: Boolean, onToggleTheme: () -> Unit, onSettings: () -> Unit) {
    Row(
        modifier.padding(horizontal = AstraDimens.headerSide).fillMaxWidth().height(AstraDimens.headerHeight)
            .barSurface(c, AstraDimens.headerRadius, 3.dp, .08f).padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AstraIconView(AstraIcons.Star, c.astraInk, 20.dp)
            Txt("Astra", TextStyle(color = c.astraInk, fontFamily = AstraFonts.Fraunces, fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 1.1.em, letterSpacing = (-0.045).em))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(if (dark) AstraIcons.Moon else AstraIcons.Sun, if (dark) "Switch to Daylight theme" else "Switch to Deep theme",
                onToggleTheme, iconSize = 19.dp)
            IconCircleButton(AstraIcons.Gear, "Settings", onSettings,
                background = if (route == Routes.Settings) androidx.compose.ui.graphics.SolidColor(c.accentTint) else null)
        }
    }
}

@Composable
private fun BottomNav(c: AstraColors, route: String, modifier: Modifier, onSelect: (String) -> Unit) {
    val motion = LocalMotion.current
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = min(AstraDimens.navMaxWidth, maxWidth - AstraDimens.navSideTotal)
        val index = tabIndex(route)
        val slot = (width - AstraDimens.navPadding * 2) / Tabs.size
        val x by animateDpAsState(slot * index.coerceAtLeast(0), motion.spec(AstraMotion.NAV_MS), label = "navIndicator")
        val a by animateFloatAsState(if (index >= 0) 1f else 0f, motion.spec(150), label = "navAlpha")
        val env = LocalGlass.current
        Box(Modifier.width(width).height(AstraDimens.navHeight).barSurface(c, AstraDimens.navRadius, 6.dp, .11f).padding(AstraDimens.navPadding)) {
            // Sliding selection indicator: a glass lens pill (accent tint) over the nav in Lite/Full.
            val ind = Modifier.offset { IntOffset(x.roundToPx(), 0) }.width(slot).fillMaxHeight().graphicsLayer { alpha = a }
            if (env.on) Box(ind.glass(env, GlassRole.Control, com.kyant.shapes.RoundedRectangle(AstraDimens.navIndicatorRadius), c, fromContent = true,
                tint = androidx.compose.ui.graphics.SolidColor(c.accentTint), tintAlpha = if (env.mode == GlassMode.Full) .62f else .78f))
            else Box(ind.background(c.accentTint, RoundedCornerShape(AstraDimens.navIndicatorRadius)))
            Row(Modifier.fillMaxSize()) {
                Tabs.forEachIndexed { i, t ->
                    val active = i == index
                    val lift by animateDpAsState(if (active) (-1).dp else 0.dp, motion.spec(160), label = "lift")
                    val tint = if (active) c.accentDeep else c.muted
                    val elastic = if (env.on) rememberElastic() else null
                    Column(
                        Modifier.weight(1f).fillMaxHeight().graphicsLayer { if (elastic != null) with(elastic) { apply(.6f) } }.then(elastic?.gesture ?: Modifier)
                            .pressable(role = Role.Tab, label = t.label, scale = elastic == null) { onSelect(t.route) }
                            .semantics { selected = active }.padding(horizontal = 2.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        AstraIconView(t.icon, tint, 20.dp, Modifier.offset { IntOffset(0, lift.roundToPx()) })
                        Txt(t.label, AstraType.body(tint, 10.sp, FontWeight.SemiBold, 1.2f), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** `.grit-commitment-fab` */
@Composable
private fun CommitmentFab(modifier: Modifier, onClick: () -> Unit) {
    val c = astraColors(); val env = LocalGlass.current; val elastic = if (env.on) rememberElastic() else null
    val surface = if (env.on) Modifier.glass(env, GlassRole.Bar, com.kyant.shapes.Capsule(), c, fromContent = true,
        tint = cssLinearGradient(155f, c.ctaTop, c.ctaBottom), tintAlpha = if (env.mode == GlassMode.Full) .8f else .9f, elastic = elastic) else Modifier.astraSurfaceCta(c)
    Row(modifier.height(50.dp).then(surface).pressable(label = "New commitment", scale = elastic == null, onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        AstraIconView(AstraIcons.Plus, c.ctaText, 19.dp)
        Txt("New commitment", AstraType.body(c.ctaText, 13.sp, FontWeight.SemiBold, 1.2f), maxLines = 1)
    }
}
private fun Modifier.astraSurfaceCta(c: AstraColors) = this
    .graphicsLayer { shadowElevation = 8f; shape = RoundedCornerShape(28.dp); clip = true }
    .background(cssLinearGradient(155f, c.ctaTop, c.ctaBottom), RoundedCornerShape(28.dp))

/** `GritPremium.toast`: 2.3 s status pill above the nav. */
@Composable
private fun Toast(toast: Pair<String, Int>?, modifier: Modifier, onDone: () -> Unit) {
    val c = astraColors(); val motion = LocalMotion.current
    LaunchedEffect(toast?.second) { if (toast != null) { delay(2300); onDone() } }
    AnimatedVisibility(toast != null, modifier, enter = fadeIn(tween(motion.ms(180))) + slideInVertically(tween(motion.ms(180))) { it / 3 },
        exit = fadeOut(tween(motion.ms(150)))) {
        Txt(toast?.first ?: "", AstraType.body(c.ink, 13.sp, FontWeight.Medium, 1.3f),
            Modifier.padding(horizontal = 16.dp).toastSurface(c).border(1.dp, c.divider, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 10.dp))
    }
}

/** `GritPremium.celebrate`: 12 particles, 650 ms; only with Fluid animations + Celebration effects and no reduced motion. */
@Composable
private fun Celebration(trigger: Int) {
    val c = astraColors(); val motion = LocalMotion.current
    val t = remember { Animatable(1f) }
    LaunchedEffect(trigger) { if (trigger > 0 && !motion.reduced) { t.snapTo(0f); t.animateTo(1f, tween(650)) } }
    if (t.value >= 1f) return
    val d = LocalDensity.current
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val o = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * .4f); val p = 1 - (1 - t.value) * (1 - t.value)
        for (i in 0 until 12) {
            val a = i * Math.PI / 6
            drawCircle(c.accent.copy(alpha = 1f - t.value), with(d) { 3.dp.toPx() },
                o + androidx.compose.ui.geometry.Offset((cos(a) * with(d) { 115.dp.toPx() } * p).toFloat(), (sin(a) * with(d) { 95.dp.toPx() } * p).toFloat()))
        }
    }
}

/** Loading state of the app (`.app-loading`). */
@Composable
fun AppLoading() {
    val c = astraColors()
    Box(Modifier.fillMaxSize().background(cssLinearGradient(145f, c.launchStart, c.launchEnd)), contentAlignment = Alignment.Center) {
        Txt("LOADING…", AstraType.body(c.muted, 12.sp, FontWeight.Medium).copy(letterSpacing = .1.em))
    }
}


/** Fixed chrome surface (header, nav): strongest glass, sampling the scrolling content; solid fluid surface when Off. */
@Composable
private fun Modifier.barSurface(c: AstraColors, radius: Dp, elevation: Dp, shadowAlpha: Float): Modifier {
    val env = LocalGlass.current
    return if (env.on) this.glass(env, GlassRole.Bar, com.kyant.shapes.RoundedRectangle(radius), c, fromContent = true)
    else this.astraSurface(c, RoundedCornerShape(radius), elevation, shadowAlpha)
}

@Composable
private fun Modifier.toastSurface(c: AstraColors): Modifier {
    val env = LocalGlass.current
    return if (env.on) this.glass(env, GlassRole.Sheet, com.kyant.shapes.RoundedRectangle(18.dp), c, fromContent = true)
    else this.graphicsLayer { shadowElevation = 12f; shape = RoundedCornerShape(18.dp); clip = true }.background(c.sheet)
}
