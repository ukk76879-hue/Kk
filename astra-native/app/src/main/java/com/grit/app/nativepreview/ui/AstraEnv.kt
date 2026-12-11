package com.grit.app.nativepreview.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Motion environment: system "Remove animations", the app's Fluid animations switch, and intensity. */
@Stable
class AstraMotionEnv(val reduced: Boolean, val scale: Float) {
    fun ms(base: Int): Int = if (reduced) 0 else (base * scale).toInt()
    fun <T> spec(base: Int, easing: Easing = AstraMotion.fluidEase): AnimationSpec<T> = if (reduced) snap() else tween(ms(base), easing = easing)
}
val LocalMotion = staticCompositionLocalOf { AstraMotionEnv(false, 1f) }

/** grit-fluid haptics: one light tick per deliberate tap/switch, throttled to 85 ms; off with the setting or reduced motion. */
@Stable
class AstraHaptics(private val view: View, private val enabled: Boolean) {
    private var last = 0L
    fun tap() {
        if (!enabled) return
        val now = SystemClock.uptimeMillis()
        if (now - last < 85) return
        last = now
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
}
val LocalHaptics = staticCompositionLocalOf<AstraHaptics?> { null }

/** GritPremium.toast / celebrate. */
@Stable
class AstraFeedback(val toast: (String) -> Unit, val celebrate: () -> Unit)
val LocalFeedback = staticCompositionLocalOf { AstraFeedback({}, {}) }

/** Typography classes of the installed app (.display, .accent, .serif, .label, .eyebrow, body). */
object AstraType {
    private val tnum = "tnum"
    fun display(size: TextUnit, color: Color, lineHeight: Float = 1.12f) = TextStyle(color = color, fontFamily = AstraFonts.Fraunces,
        fontWeight = FontWeight(560), fontSize = size, lineHeight = lineHeight.em, letterSpacing = (-0.028).em)
    fun accent(size: TextUnit, color: Color) = TextStyle(color = color, fontFamily = AstraFonts.Fraunces, fontStyle = FontStyle.Italic,
        fontWeight = FontWeight.Normal, fontSize = size)
    fun serif(size: TextUnit, color: Color, weight: Int = 550, lineHeight: Float = 1.2f) = TextStyle(color = color, fontFamily = AstraFonts.Fraunces,
        fontWeight = FontWeight(weight), fontSize = size, lineHeight = lineHeight.em, fontFeatureSettings = tnum)
    fun label(color: Color, size: TextUnit = 11.sp) = TextStyle(color = color, fontFamily = AstraFonts.Inter, fontWeight = FontWeight(650),
        fontSize = size, letterSpacing = .065.em, lineHeight = 1.3.em)
    fun eyebrow(color: Color) = TextStyle(color = color, fontFamily = AstraFonts.Inter, fontWeight = FontWeight.Bold, fontSize = 11.sp,
        letterSpacing = .12.em, lineHeight = 1.3.em)
    fun body(color: Color, size: TextUnit = 14.sp, weight: FontWeight = FontWeight.Normal, lineHeight: Float = 1.5f) = TextStyle(color = color,
        fontFamily = AstraFonts.Inter, fontWeight = weight, fontSize = size, lineHeight = lineHeight.em, fontFeatureSettings = tnum)
}

@Composable @ReadOnlyComposable
fun astraColors(): AstraColors = LocalAstraColors.current

val LocalStore = staticCompositionLocalOf<com.grit.app.nativepreview.data.AstraStore> { error("no store") }
val LocalPrefsStore = staticCompositionLocalOf<com.grit.app.nativepreview.data.LocalPrefs> { error("no prefs") }
