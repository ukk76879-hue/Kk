package com.grit.app.nativepreview.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The installed app's inline SVG icons (24×24 viewBox), ported path-for-path. */
@androidx.compose.runtime.Immutable
class AstraIcon internal constructor(
    val strokeWidth: Float,
    val strokes: List<String>,
    val fills: List<Pair<String, Float>> = emptyList(),   // path, alpha
    val roundCaps: Boolean = true,
)

private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r} $cy A$r $r 0 1 0 ${cx + r} $cy A$r $r 0 1 0 ${cx - r} $cy Z"

object AstraIcons {
    /** Four-point Astra star (header, launch). */
    val Star = AstraIcon(1.45f, listOf("M12 2 C13.4 7.8 16.2 10.6 22 12 C16.2 13.4 13.4 16.2 12 22 C10.6 16.2 7.8 13.4 2 12 C7.8 10.6 10.6 7.8 12 2 Z"), roundCaps = false)
    val Today = AstraIcon(1.7f, listOf("M4 5 H20 V20 H4 Z", "M4 10 H20 M8 3 V6 M16 3 V6"))
    val Commitments = AstraIcon(1.7f, listOf("M3.5 4 H20.5 V20 H3.5 Z", "M3.5 9 H20.5 M8 4 V9"))
    val Progress = AstraIcon(1.7f, listOf(circle(12f, 12f, 8f)), fills = listOf("M12 12 L12 5.5 A6.5 6.5 0 0 1 18 12 Z" to .8f))
    val Shield = AstraIcon(1.8f, listOf("M12 3 L4 6 V12 C4 16.5 7.5 19.4 12 21 C16.5 19.4 20 16.5 20 12 V6 L12 3 Z M8.8 12 L11 14.2 L15.2 9.8"))
    val Gear = AstraIcon(1.8f, listOf(circle(12f, 12f, 3f),
        "M10 3h4l.7 2.4 2 .9 2.3-1.1 2 3.5-1.8 1.8v2.3l1.8 1.8-2 3.5-2.3-1.1-2 .9L14 21h-4l-.7-2.4-2-.9L5 18.8l-2-3.5 1.8-1.8v-2.3L3 9.4l2-3.5 2.3 1.1 2-.9L10 3z"))
    val Sun = AstraIcon(1.7f, listOf(circle(12f, 12f, 4.2f),
        "M12 3 V5.4 M12 18.6 V21 M4.4 4.4 L6.1 6.1 M17.9 17.9 L19.6 19.6 M3 12 H5.4 M18.6 12 H21 M4.4 19.6 L6.1 17.9 M17.9 6.1 L19.6 4.4"))
    val Moon = AstraIcon(1.7f, listOf("M20 14.3A8.5 8.5 0 1 1 9.7 4 7 7 0 0 0 20 14.3Z"))
    val Check = AstraIcon(1.7f, listOf("M4 12.5 L9.5 18 L20 5"))
    val Close = AstraIcon(1.7f, listOf("M5 5 L19 19 M19 5 L5 19"))
    val ArrowLeft = AstraIcon(1.7f, listOf("M19 12 H5 M11 6 L5 12 L11 18"))
    val ArrowRight = AstraIcon(1.7f, listOf("M5 12 H19 M13 6 L19 12 L13 18"))
    val ChevronDown = AstraIcon(1.7f, listOf("M5 9 L12 16 L19 9"))
    val Play = AstraIcon(1.7f, emptyList(), fills = listOf("M7 5 L19 12 L7 19 Z" to 1f))
    val Pause = AstraIcon(2.4f, listOf("M8 5 V19 M16 5 V19"), roundCaps = false)
    val Stop = AstraIcon(1.7f, emptyList(), fills = listOf("M6 6 H18 V18 H6 Z" to 1f))
    val Trash = AstraIcon(1.7f, listOf(
        "M4 7 H20 M9 7 V4.6 C9 4.3 9.3 4 9.6 4 H14.4 C14.7 4 15 4.3 15 4.6 V7 M6.5 7 L7.3 19.4 C7.3 19.7 7.6 20 8 20 H16 C16.4 20 16.7 19.7 16.7 19.4 L17.5 7",
        "M10.3 11 V16 M13.7 11 V16"))
    val Bell = AstraIcon(1.7f, listOf("M6 10.5 C6 7 8.5 4.5 12 4.5 C15.5 4.5 18 7 18 10.5 V13.5 C18 14.5 18.4 15.4 19 16 H5 C5.6 15.4 6 14.5 6 13.5 Z",
        "M10 18.5 C10 19.6 10.9 20.5 12 20.5 C13.1 20.5 14 19.6 14 18.5"))
    val Vibration = AstraIcon(1.7f, listOf("M9.6 5 H14.4 A1.6 1.6 0 0 1 16 6.6 V17.4 A1.6 1.6 0 0 1 14.4 19 H9.6 A1.6 1.6 0 0 1 8 17.4 V6.6 A1.6 1.6 0 0 1 9.6 5 Z",
        "M3 9 V15 M21 9 V15"))
    val Clock = AstraIcon(1.7f, listOf(circle(12f, 12f, 8f), "M12 8 V12 L15 14"))
    val Plus = AstraIcon(2f, listOf("M12 5v14M5 12h14"))
}

private fun AstraIcon.toVector(): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        for (d in strokes) addPath(
            pathData = addPathNodes(d), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = strokeWidth,
            strokeLineCap = if (roundCaps) StrokeCap.Round else StrokeCap.Butt, strokeLineJoin = StrokeJoin.Round,
        )
        for ((d, a) in fills) addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black), fillAlpha = a)
    }.build()

@Composable
fun AstraIconView(icon: AstraIcon, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    val vector = remember(icon) { icon.toVector() }
    Image(rememberVectorPainter(vector), contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(tint))
}
