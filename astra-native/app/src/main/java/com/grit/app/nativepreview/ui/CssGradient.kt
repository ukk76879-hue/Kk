package com.grit.app.nativepreview.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * CSS `linear-gradient(<angle>deg, from, to)` with the CSS gradient-line geometry: the line runs
 * through the centre in the angle's direction (0deg = up, clockwise) and its length is
 * |w·sin a| + |h·cos a|, so the end colours land exactly on the corners, as in the browser.
 */
fun cssLinearGradient(angleDeg: Float, from: Color, to: Color): ShaderBrush = CssGradientBrush(angleDeg, from, to)

/** Value-equal brush, so modifiers keyed on it are reused across recompositions. */
private data class CssGradientBrush(val angleDeg: Float, val from: Color, val to: Color) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val a = Math.toRadians(angleDeg.toDouble())
        val dx = sin(a).toFloat(); val dy = -cos(a).toFloat()
        val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        return LinearGradientShader(Offset(c.x - dx * half, c.y - dy * half), Offset(c.x + dx * half, c.y + dy * half), listOf(from, to))
    }
}
