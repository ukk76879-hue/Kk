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
