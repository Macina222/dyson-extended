package pl.mzych.dysonextended

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One slice of a [Donut]: its value (any unit, slices are scaled to the total) and colour. */
data class DonutSlice(val value: Double, val color: Color)

/**
 * Ring chart ("pie chart with a hole"). Slices start at 12 o'clock and go clockwise, with small gaps
 * and round ends; the ring sweeps in with the theme's spring when it first appears.
 * [center] is drawn in the hole (e.g. the main percentage).
 */
@Composable
fun Donut(
    slices: List<DonutSlice>,
    modifier: Modifier = Modifier,
    thickness: Dp = 14.dp,
    gapDegrees: Float = 4f,
    center: @Composable () -> Unit = {},
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val reveal = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { reveal.animateTo(1f, spec) }

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = thickness.toPx()
            val d = minOf(size.width, size.height) - stroke
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
            val arcSize = Size(d, d)
            drawArc(track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))

            val shown = slices.filter { it.value > 0 }
            val total = shown.sumOf { it.value }
            if (total <= 0) return@Canvas
            val gap = if (shown.size > 1) gapDegrees else 0f
            // Round caps stick out by half the stroke; leave room for them inside each slice.
            val capDeg = Math.toDegrees((stroke / 2 / (d / 2)).toDouble()).toFloat()
            var angle = -90f
            val sweepTotal = 360f * reveal.value
            for (s in shown) {
                val full = (s.value / total * 360.0).toFloat()
                val start = angle + gap / 2
                val sweep = (full - gap).coerceAtLeast(0f)
                val visible = (minOf(start + sweep, -90f + sweepTotal) - start).coerceAtLeast(0f)
                if (visible > 0f) {
                    val tooSmall = visible <= 2 * capDeg
                    drawArc(
                        s.color,
                        startAngle = if (tooSmall) start else start + capDeg,
                        sweepAngle = if (tooSmall) visible.coerceAtLeast(0.5f) else visible - 2 * capDeg,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(stroke, cap = if (tooSmall) StrokeCap.Butt else StrokeCap.Round),
                    )
                }
                angle += full
            }
        }
        center()
    }
}
