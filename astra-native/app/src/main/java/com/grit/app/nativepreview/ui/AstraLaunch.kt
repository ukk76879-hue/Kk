package com.grit.app.nativepreview.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Cold-launch gate. Matches the installed app's #astra-launch script: the two-second animation
 * runs once per process start (a cold launch). Returning from the background, from recents to a
 * live process, rotation or other activity recreation never restarts it. If the app is left while
 * the animation is running, it is dismissed (the web version hides it on `visibilitychange`).
 */
object LaunchGate {
    private var startedAt = -1L
    /** Snapshot state, so a dismissal while the app is in the background removes the overlay. */
    var finished by mutableStateOf(false)
        private set

    /** Milliseconds already elapsed for this process's launch, starting the clock on first call. */
    fun elapsedMs(): Long {
        if (startedAt < 0) startedAt = SystemClock.elapsedRealtime()
        return SystemClock.elapsedRealtime() - startedAt
    }
    fun finish() { finished = true }
}

private val CssEase: Easing = CubicBezierEasing(.25f, .1f, .25f, 1f)

/** 0..1 progress of a CSS keyframe animation with [delay] and [duration] at time [t] (ms). */
private fun phase(t: Float, delay: Float, duration: Float, easing: Easing): Float =
    easing.transform(((t - delay) / duration).coerceIn(0f, 1f))

@Composable
fun AstraLaunchOverlay(colors: AstraColors, reducedMotion: Boolean, onDone: () -> Unit) {
    val hold = AstraMotion.LAUNCH_HOLD_MS.toFloat()
    val start = remember { LaunchGate.elapsedMs().toFloat().coerceAtMost(hold) }
    val clock = remember { Animatable(start) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        // The hold applies in reduced motion too (as in the web script); only the motion is removed.
        clock.animateTo(hold, tween((hold - start).toInt().coerceAtLeast(0), easing = LinearEasing))
        if (!reducedMotion) fade.animateTo(0f, tween(AstraMotion.LAUNCH_FADE_MS, easing = AstraMotion.launchOutEase))
        LaunchGate.finish()
        onDone()
    }
    val t = clock.value
    val turn = if (reducedMotion) 0f else 360f * phase(t, 0f, hold, AstraMotion.launchTurnEase)
    val fill = if (reducedMotion) 1f else phase(t, 0f, hold, LinearEasing)
    val word = if (reducedMotion) 1f else phase(t, 90f, 450f, AstraMotion.launchOutEase)
    val tag = if (reducedMotion) 1f else phase(t, 270f, 300f, CssEase)

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(cssLinearGradient(145f, colors.launchStart, colors.launchEnd))
            // pointer-events:auto; touch-action:none — the launch screen swallows touches.
            .pointerInput(Unit) { awaitEachGesture { while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } } }
            .semantics { contentDescription = "Loading Astra" },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            AstraIconView(AstraIcons.Star, colors.astraInk, 43.dp, Modifier.graphicsLayer { rotationZ = turn })
            BasicText(
                "Astra",
                Modifier.graphicsLayer { alpha = .3f + .7f * word; translationY = (1f - word) * 6.dp.toPx() },
                style = TextStyle(
                    color = colors.astraInk, fontFamily = AstraFonts.Fraunces, fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Bold, fontSize = 65.sp, lineHeight = 1.08.em, letterSpacing = (-0.045).em,
                ),
            )
            BasicText(
                "Every promise you keep.",
                Modifier.padding(top = 8.dp).graphicsLayer { alpha = .15f + .85f * tag },
                style = TextStyle(color = colors.astraTag, fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,
                    fontSize = 12.sp, lineHeight = 1.4.em, letterSpacing = .06.em),
            )
            Box(
                Modifier.padding(top = 23.dp).width(144.dp).height(4.dp).clip(RoundedCornerShape(99.dp)).background(colors.launchTrack),
            ) {
                // Transform-only fill (scaleX from the left), as in astra-launch-fill.
                Box(Modifier.fillMaxSize().graphicsLayer {
                    scaleX = fill; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f)
                }.background(colors.astraInk, RoundedCornerShape(99.dp)))
            }
        }
    }
}
