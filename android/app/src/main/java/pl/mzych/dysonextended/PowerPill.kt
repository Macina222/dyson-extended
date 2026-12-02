package pl.mzych.dysonextended

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.mzych.dysonextended.data.NowData
import kotlin.math.sin

/** How an active status icon moves: air drifts sideways, the drop bobs, the moon rocks. */
private enum class Motion { DRIFT, BOB, ROCK }

/**
 * State tab: big pill "Power ON" in the light accent colour, with four status badges on the right —
 * fan setting ("A" = auto or the speed 1–10), airflow (purifier on), drop (misting right now),
 * moon (night mode). An icon that is off gets a
 * slash drawn across it (animated), and the active ones move gently.
 */
@Composable
fun PowerPill(data: NowData?, modifier: Modifier = Modifier) {
    if (data == null) {
        ShimmerBox(modifier.fillMaxWidth().height(96.dp), RoundedCornerShape(48.dp))
        return
    }
    val on = data.power.equals("ON", ignoreCase = true)
    val container = MaterialTheme.colorScheme.primaryContainer
    val content = MaterialTheme.colorScheme.onPrimaryContainer

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(48.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(50.dp).background(if (on) MaterialTheme.colorScheme.primary else content.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(28.dp),
                    tint = if (on) MaterialTheme.colorScheme.onPrimary else content)
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text("Power", style = MaterialTheme.typography.labelLarge)
                Text(data.power, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Auto purify ${data.device.autoMode}", style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FanBadge(data.fanSpeed, active = on, container = container, content = content)
                StatusIcon(Icons.Rounded.Air, "Airflow", active = on, motion = Motion.DRIFT, container = container, content = content)
                StatusIcon(Icons.Rounded.WaterDrop, "Mist", active = on && data.device.mistActive, motion = Motion.BOB,
                    container = container, content = content)
                StatusIcon(Icons.Rounded.Bedtime, "Night", active = data.device.nightMode, motion = Motion.ROCK,
                    container = container, content = content)
            }
        }
    }
}

private val BUBBLE = 38.dp

/**
 * Fan setting: "A" in AUTO, otherwise the manual speed 1–10. The new value slides in when it
 * changes; slashed (like the icons) while the purifier is off.
 */
@Composable
private fun FanBadge(fanSpeed: String, active: Boolean, container: Color, content: Color) {
    val raw = fanSpeed.trim().uppercase()
    val text = when {
        raw == "AUTO" -> "A"
        raw.toIntOrNull() != null -> raw.toInt().toString()   // "0004" → "4"
        else -> "—"
    }
    val slash by animateFloatAsState(if (active) 0f else 1f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "slash")
    val alpha by animateFloatAsState(if (active) 1f else 0.5f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "alpha")
    val motion = MaterialTheme.motionScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(BUBBLE).background(content.copy(alpha = if (active) 0.14f else 0.06f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = text,
                transitionSpec = {
                    (slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutVertically(motion.fastSpatialSpec()) { -it } + fadeOut(motion.fastEffectsSpec()))
                },
                label = "fan",
            ) { t ->
                Text(
                    t,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = content,
                    modifier = Modifier.graphicsLayer { this.alpha = alpha },
                )
            }
            Slash(slash, container, content)
        }
        Text(if (text == "A") "Auto" else "Fan", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
    }
}

/** The "off" slash, like Material's *_off icons: a gap line in the background colour under it. */
@Composable
private fun Slash(progress: Float, container: Color, content: Color) {
    Canvas(Modifier.size(26.dp)) {
        if (progress <= 0f) return@Canvas
        val start = Offset(size.width * 0.12f, size.height * 0.12f)
        val end = Offset(start.x + size.width * 0.76f * progress, start.y + size.height * 0.76f * progress)
        drawLine(container, start, end, strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
        drawLine(content, start, end, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
private fun StatusIcon(icon: ImageVector, label: String, active: Boolean, motion: Motion, container: Color, content: Color) {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // 0 = no slash, 1 = fully drawn slash.
    val slash by animateFloatAsState(if (active) 0f else 1f, spec, label = "slash")
    val alpha by animateFloatAsState(if (active) 1f else 0.5f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "alpha")

    // Gentle endless motion while active (phase 0..1).
    val phase by rememberInfiniteTransition(label = "motion").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(if (motion == Motion.ROCK) 3200 else 1800, easing = LinearEasing),
            RepeatMode.Restart,
        ),
        label = "phase",
    )
    val wave = if (active) sin(phase * 2 * Math.PI).toFloat() else 0f

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(BUBBLE).background(content.copy(alpha = if (active) 0.14f else 0.06f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = "$label ${if (active) "on" else "off"}",
                tint = content,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        this.alpha = alpha
                        when (motion) {
                            Motion.DRIFT -> translationX = wave * 2.5.dp.toPx()
                            Motion.BOB -> {
                                translationY = -kotlin.math.abs(wave) * 3.dp.toPx()
                                scaleY = 1f - kotlin.math.abs(wave) * 0.06f
                            }
                            Motion.ROCK -> rotationZ = wave * 12f
                        }
                    },
            )
            Slash(slash, container, content)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
    }
}
