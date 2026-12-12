package com.grit.app.nativepreview.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.grit.app.nativepreview.R

/**
 * Astra design tokens, taken from the effective CSS custom properties of the installed app
 * (index-axiom-polish → grit-app-limits → grit-fluid-v1 → grit-layout-v1 → grit-premium-v1,
 * later sheets winning). See reference/assets/public/assets. Values are not approximations.
 */
@Immutable
data class AstraColors(
    val dark: Boolean,
    // Page field and surfaces
    val fieldA: Color, val fieldB: Color, val fieldC: Color,
    val surface: Color, val surface2: Color, val surfaceStrong: Color, val surfaceSunk: Color,
    val cardTop: Color, val cardBottom: Color,          // --fluid-card-top/bottom (header, nav, lenses)
    val sheet: Color, val pearlRing: Color, val pearlFocus: Color,
    // Text
    val ink: Color, val muted: Color, val faint: Color,
    // Accent
    val accent: Color, val accentBright: Color, val accentDeep: Color,
    val accentSoft: Color, val accentTint: Color, val accentWash: Color,
    val cta: Color, val ctaText: Color, val ctaTop: Color, val ctaBottom: Color,
    // Status
    val positive: Color, val warning: Color, val danger: Color, val dangerSoft: Color,
    val divider: Color, val highlight: Color,
    // Brand and launch
    val astraInk: Color, val astraTag: Color,
    val launchStart: Color, val launchEnd: Color,       // --astra-launch-bg, 145deg
    val launchTrack: Color,
    // Elevation shadow colour (--fluid-elevation / --fluid-nav-shadow)
    val shadow: Color,
)

val AstraLight = AstraColors(
    dark = false,
    fieldA = Color(0xFFBDE3F4), fieldB = Color(0xFFE1F2FA), fieldC = Color(0xFFEAF6F5),
    surface = Color(0xFFF0F8FB), surface2 = Color(0xFFE4F2F4), surfaceStrong = Color(0xFFF6FCFF), surfaceSunk = Color(0x1A43747C),
    cardTop = Color(0xFFF9FDFF), cardBottom = Color(0xFFF1F9FC),
    sheet = Color(0xFFF6FBFC), pearlRing = Color(0xFFC6E0E5), pearlFocus = Color(0xFFE7F4F8),
    ink = Color(0xFF172C36), muted = Color(0xFF48636D), faint = Color(0xFF647D85),
    accent = Color(0xFF3B9290), accentBright = Color(0xFF64B9B0), accentDeep = Color(0xFF087D70),
    accentSoft = Color(0xFFBEE5DD), accentTint = Color(0xFFD1F1E7), accentWash = Color(0xFFE6F5F1),
    cta = Color(0xFF278781), ctaText = Color(0xFFFFFFFF), ctaTop = Color(0xFF328D88), ctaBottom = Color(0xFF237D79),
    positive = Color(0xFF008963), warning = Color(0xFFB77C32), danger = Color(0xFFC65349), dangerSoft = Color(0x24C65349),
    divider = Color(0x28598690), highlight = Color(0xFFFFFFFF),
    astraInk = Color(0xFF287F81), astraTag = Color(0xFF48636D),
    launchStart = Color(0xFFF5FCFF), launchEnd = Color(0xFFCDEBF0),
    launchTrack = Color(0x24287F81),
    shadow = Color(0xFF315964),
)

val AstraDark = AstraColors(
    dark = true,
    fieldA = Color(0xFF171E2D), fieldB = Color(0xFF1C2435), fieldC = Color(0xFF151B28),
    surface = Color(0xFF252D3E), surface2 = Color(0xFF323A4B), surfaceStrong = Color(0xFF293142), surfaceSunk = Color(0xFF171D2A),
    cardTop = Color(0xFF2C3547), cardBottom = Color(0xFF272E3F),
    sheet = Color(0xFF293142), pearlRing = Color(0xFF444F66), pearlFocus = Color(0xFF303A4D),
    ink = Color(0xFFF4F4FA), muted = Color(0xFFC0C5D5), faint = Color(0xFFA0A9BF),
    accent = Color(0xFFA58ADF), accentBright = Color(0xFFD0BDF2), accentDeep = Color(0xFFCAB4F0),
    accentSoft = Color(0xFF4C4267), accentTint = Color(0xFF4B3A73), accentWash = Color(0xFF302A45),
    cta = Color(0xFFB29AE4), ctaText = Color(0xFF181729), ctaTop = Color(0xFFBDA7E9), ctaBottom = Color(0xFFAA94DA),
    positive = Color(0xFF43DCAE), warning = Color(0xFFE5B56A), danger = Color(0xFFFF8A6B), dangerSoft = Color(0x29FF8A6B),
    divider = Color(0x20D7DDF5), highlight = Color(0x18FFFFFF),
    astraInk = Color(0xFFE9DFFF), astraTag = Color(0xFFB9BDD1),
    launchStart = Color(0xFF171E2D), launchEnd = Color(0xFF283149),
    launchTrack = Color(0x2BCAB4F0),
    shadow = Color(0xFF000000),
)

/** Geometry from grit-premium-v1 / grit-app-limits (CSS px == dp). */
object AstraDimens {
    val headerTop = 8.dp            // + status-bar inset (capped at 48dp, as in CSS)
    val headerHeight = 50.dp
    val headerSide = 12.dp
    val headerRadius = 25.dp
    val navBottom = 20.dp           // + navigation-bar inset (capped at 48dp)
    val navHeight = 58.dp
    val navMaxWidth = 460.dp
    val navSideTotal = 28.dp
    val navRadius = 29.dp
    val navPadding = 5.dp
    val navIndicatorRadius = navRadius - navPadding
    val radiusMd = 15.dp
    val radiusLg = 22.dp
    val radiusXl = 30.dp
    val touch = 44.dp
    val maxSafeInset = 48.dp
}

/** Motion tokens. */
object AstraMotion {
    val fluidEase = CubicBezierEasing(.22f, .68f, .25f, 1f)          // --fluid-ease
    val interactionEase = CubicBezierEasing(.22f, .72f, .25f, 1f)    // --grit-interaction-ease
    val launchTurnEase = CubicBezierEasing(.4f, 0f, .2f, 1f)         // astra-launch-turn
    val launchOutEase = CubicBezierEasing(.22f, 1f, .36f, 1f)        // splash fade / word-in
    val liquidEase = CubicBezierEasing(.2f, .75f, .25f, 1f)          // --ease-liquid / --ease-settle
    const val NAV_MS = 230                                           // --fluid-nav
    const val PRESS_MS = 95                                          // --fluid-press
    const val RELEASE_MS = 155                                       // --fluid-release
    const val THEME_MS = 240                                         // --fluid-theme
    const val ROUTE_MS = 160                                         // grit-stable-enter
    const val LAUNCH_HOLD_MS = 2000
    const val LAUNCH_FADE_MS = 200
}

/** Fraunces (wordmark, display) and Inter (UI), the same variable fonts the installed app ships. */
@OptIn(ExperimentalTextApi::class)
object AstraFonts {
    private fun fraunces(weight: Int, italic: Boolean) = Font(
        if (italic) R.font.fraunces_italic_variable else R.font.fraunces_variable,
        weight = FontWeight(weight),
        style = if (italic) FontStyle.Italic else FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )
    private fun inter(weight: Int) = Font(
        R.font.inter_variable, weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )
    val Fraunces = FontFamily(
        fraunces(380, false), fraunces(400, false), fraunces(500, false), fraunces(550, false), fraunces(560, false),
        fraunces(600, false), fraunces(650, false), fraunces(700, false),
        fraunces(400, true), fraunces(500, true), fraunces(700, true),
    )
    val Inter = FontFamily(inter(400), inter(500), inter(600), inter(650), inter(700), inter(750))
}

val LocalAstraColors = staticCompositionLocalOf { AstraLight }
