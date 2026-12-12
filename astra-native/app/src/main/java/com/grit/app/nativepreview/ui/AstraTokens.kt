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
    fieldA = Color(0xFFE1DEF9), fieldB = Color(0xFFDCE5F6), fieldC = Color(0xFFF0E6F5),
    surface = Color(0xFFF5F4FA), surface2 = Color(0xFFEAE8F2), surfaceStrong = Color(0xFFFCFBFF), surfaceSunk = Color(0x1257516C),
    cardTop = Color(0xFFFFFFFF), cardBottom = Color(0xFFF5F3F9),
    sheet = Color(0xFFF9F7FC), pearlRing = Color(0xFFDDD7EB), pearlFocus = Color(0xFFF9F7FF),
    ink = Color(0xFF201D2A), muted = Color(0xFF575364), faint = Color(0xFF767181),
    accent = Color(0xFF7961C3), accentBright = Color(0xFFA58AE8), accentDeep = Color(0xFF6047AE),
    accentSoft = Color(0xFFDED4F6), accentTint = Color(0xFFEAE3FA), accentWash = Color(0xFFF3EFFC),
    cta = Color(0xFF745BB6), ctaText = Color(0xFFFFFFFF), ctaTop = Color(0xFFA28BDF), ctaBottom = Color(0xFF624B9E),
    positive = Color(0xFF16A58C), warning = Color(0xFFD79A52), danger = Color(0xFFD9694E), dangerSoft = Color(0x24D9694E),
    divider = Color(0x1B7561A5), highlight = Color(0xFFFFFFFF),
    astraInk = Color(0xFF7052AE), astraTag = Color(0xFF70677D),
    launchStart = Color(0xFFFCFBFF), launchEnd = Color(0xFFE7DEF6),
    launchTrack = Color(0x247052AE),                    // rgba(112,82,174,.14)
    shadow = Color(0xFF3D3154),
)

val AstraDark = AstraColors(
    dark = true,
    fieldA = Color(0xFF141519), fieldB = Color(0xFF18191E), fieldC = Color(0xFF1C1D22),
    surface = Color(0xFF1D1E23), surface2 = Color(0xFF25262C), surfaceStrong = Color(0xFF222329), surfaceSunk = Color(0xFF131419),
    cardTop = Color(0xFF222329), cardBottom = Color(0xFF222329),
    sheet = Color(0xFF222329), pearlRing = Color(0xFF393940), pearlFocus = Color(0xFF24252B),
    ink = Color(0xFFF2F0F5), muted = Color(0xFFB9B6C2), faint = Color(0xFFA19CAB),
    accent = Color(0xFFB29AE4), accentBright = Color(0xFFD0BDF2), accentDeep = Color(0xFFC4AFEA),
    accentSoft = Color(0xFF484052), accentTint = Color(0xFF36313F), accentWash = Color(0xFF292631),
    cta = Color(0xFFB29AE4), ctaText = Color(0xFF17131E), ctaTop = Color(0xFFBDA7E9), ctaBottom = Color(0xFFAB94D9),
    positive = Color(0xFF43DCAE), warning = Color(0xFFE5B56A), danger = Color(0xFFFF8A6B), dangerSoft = Color(0x29FF8A6B),
    divider = Color(0x18FFFFFF), highlight = Color(0x14FFFFFF),
    astraInk = Color(0xFFBBA6EB), astraTag = Color(0xFFAAA4B6),
    launchStart = Color(0xFF191820), launchEnd = Color(0xFF252331),
    launchTrack = Color(0x2BBBA6EB),                    // rgba(187,166,235,.17)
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
