package pl.mzych.dysonextended

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp

/**
 * Expressive sparkline: thick rounded line, soft gradient fill, a dot on the latest value and an
 * optional dashed guide line (e.g. the "Good" limit) when it sits within view.
 * The line "draws itself" with the theme's spring motion when it first appears.
 */
@Composable
fun Sparkline(
    values: List<Double?>,
    color: Color,
    modifier: Modifier = Modifier,
    guide: Double? = null,
    minSpan: Double = 0.0,
) {
    val points = values.withIndex().filter { it.value != null }.map { it.index to it.value!! }
    if (points.size < 2) return

    val surface = MaterialTheme.colorScheme.surfaceContainer
    val guideColor = MaterialTheme.colorScheme.outline
    val reveal = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { reveal.animateTo(1f, spec) }

    Canvas(modifier) {
        val lo = points.minOf { it.second }
        val hi = points.maxOf { it.second }
        // Show the guide only if it's near the data, otherwise it would squash the line flat.
        val showGuide = guide != null && guide <= hi * 1.5 && guide >= lo
        var yMin = lo
        var yMax = if (showGuide) maxOf(hi, guide!!) else hi
        // Keep a minimum visible range so tiny sensor noise doesn't look like big swings.
        val span = maxOf(yMax - yMin, minSpan, 1e-6)
        val mid = (yMax + yMin) / 2
        if (yMax - yMin < span) { yMin = maxOf(0.0, mid - span / 2); yMax = yMin + span }
        val pad = (yMax - yMin) * 0.12
        yMin -= pad; yMax += pad

        val stroke = 3.dp.toPx()
        val lastIndex = (values.size - 1).coerceAtLeast(1)
        fun x(i: Int) = i / lastIndex.toFloat() * (size.width - stroke) + stroke / 2
        fun y(v: Double) = (size.height - ((v - yMin) / (yMax - yMin) * size.height)).toFloat()

        // Smooth curve through the points (horizontal cubic segments).
        val line = Path().apply {
            moveTo(x(points[0].first), y(points[0].second))
            for (k in 1 until points.size) {
                val (i0, v0) = points[k - 1]
                val (i1, v1) = points[k]
                val midX = (x(i0) + x(i1)) / 2
                cubicTo(midX, y(v0), midX, y(v1), x(i1), y(v1))
            }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(x(points.last().first), size.height)
            lineTo(x(points.first().first), size.height)
            close()
        }

        clipRect(right = size.width * reveal.value) {
            drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), color.copy(alpha = 0f))))
            if (showGuide) {
                val gy = y(guide!!)
                drawLine(
                    guideColor.copy(alpha = 0.7f), Offset(0f, gy), Offset(size.width, gy),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                )
            }
            drawPath(line, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (reveal.value > 0.98f) {
            val end = Offset(x(points.last().first), y(points.last().second))
            drawCircle(surface, radius = 6.dp.toPx(), center = end)
            drawCircle(color, radius = 4.dp.toPx(), center = end)
        }
    }
}

/**
 * Comfort range bar (temperature / humidity): a rounded track on [scale], the comfort zone
 * highlighted, and a marker at the current value.
 */
@Composable
fun ComfortBar(
    value: Double?,
    comfort: ClosedFloatingPointRange<Double>,
    scale: ClosedFloatingPointRange<Double>,
    markerColor: Color,
    modifier: Modifier = Modifier,
) {
    val span = scale.endInclusive - scale.start
    fun frac(v: Double) = ((v - scale.start) / span).coerceIn(0.0, 1.0).toFloat()
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val zone = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val ring = MaterialTheme.colorScheme.surfaceContainer

    BoxWithConstraints(modifier.fillMaxWidth().height(22.dp), contentAlignment = Alignment.CenterStart) {
        val w = maxWidth
        Box(Modifier.fillMaxWidth().height(10.dp).background(track, RoundedCornerShape(50)))
        Box(
            Modifier
                .offset(x = w * frac(comfort.start))
                .size(width = w * (frac(comfort.endInclusive) - frac(comfort.start)), height = 10.dp)
                .background(zone, RoundedCornerShape(50))
        )
        if (value != null) {
            Box(
                Modifier
                    .offset(x = w * frac(value) - 11.dp)
                    .size(22.dp)
                    .background(ring, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(14.dp).background(markerColor, CircleShape))
            }
        }
    }
}
