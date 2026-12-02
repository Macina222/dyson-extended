package pl.mzych.dysonextended

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

/** What the "outside" shape on the Outside tab looks like, from the current weather. */
enum class SkyShape { SUN, CLOUD, RAIN, SNOW, STORM }

/** WMO weather code → shape: clear = sun, cloud/fog = cloud, rain = drop, snow = flower, storm = burst. */
fun skyShapeFor(weatherCode: Int?): SkyShape = when (weatherCode) {
    0, 1 -> SkyShape.SUN
    in 51..67, in 80..82 -> SkyShape.RAIN
    in 71..77, 85, 86 -> SkyShape.SNOW
    in 95..99 -> SkyShape.STORM
    else -> SkyShape.CLOUD          // 2, 3, 45, 48 and unknown
}

/** A rain drop in the same shape language: sharp-ish tip on top, round belly. */
private val RAIN_DROP: RoundedPolygon by lazy {
    RoundedPolygon(
        vertices = floatArrayOf(0.5f, 0.0f, 0.9f, 0.58f, 0.5f, 1.0f, 0.1f, 0.58f),
        perVertexRounding = listOf(CornerRounding(0.08f), CornerRounding(0.42f), CornerRounding(0.5f), CornerRounding(0.42f)),
    ).normalized()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun polygonFor(shape: SkyShape): RoundedPolygon = when (shape) {
    SkyShape.SUN -> MaterialShapes.Sunny
    SkyShape.CLOUD -> MaterialShapes.Puffy
    SkyShape.RAIN -> RAIN_DROP
    SkyShape.SNOW -> MaterialShapes.Flower
    SkyShape.STORM -> MaterialShapes.SoftBurst
}

/**
 * A square tile filled with a shape that morphs (Material Expressive) from the previous polygon to
 * [polygon] whenever it changes; [content] is centred on top.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MorphTile(polygon: RoundedPolygon, color: Color, modifier: Modifier, content: @Composable () -> Unit) {
    var from by remember { mutableStateOf(polygon) }
    var to by remember { mutableStateOf(polygon) }
    val progress = remember { Animatable(1f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val target by rememberUpdatedState(polygon)
    // Morphs run one after another: a new shape arriving mid-morph waits for the current one to
    // finish instead of jumping, then morphs on from there.
    LaunchedEffect(Unit) {
        snapshotFlow { target }.collect { next ->
            if (next !== to) {
                from = to
                to = next
                progress.snapTo(0f)
                progress.animateTo(1f, spec)
            }
        }
    }
    val morph = remember(from, to) { Morph(from, to) }
    val fill by animateColorAsState(color, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "fill")
    val path = remember { Path() }
    val matrix = remember { Matrix() }

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            // Library shapes are normalized to a 1×1 box: scale them up to the tile.
            morph.toPath(progress.value, path)
            matrix.reset()
            matrix.scale(size.width, size.height)
            path.transform(matrix)
            drawPath(path, fill)
        }
        content()
    }
}

/** The house: Material Expressive Pentagon (point up). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HouseTile(color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    MorphTile(MaterialShapes.Pentagon, color, modifier, content)

/** The outside shape, following the weather and morphing when it changes. */
@Composable
fun SkyTile(shape: SkyShape, color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    MorphTile(polygonFor(shape), color, modifier, content)
