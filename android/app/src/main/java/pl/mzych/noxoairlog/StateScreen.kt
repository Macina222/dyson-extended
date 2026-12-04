package pl.mzych.noxoairlog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.mzych.noxoairlog.data.AppSettings
import pl.mzych.noxoairlog.data.HowKind
import pl.mzych.noxoairlog.data.HowLine
import pl.mzych.noxoairlog.data.MaintenanceInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import pl.mzych.noxoairlog.data.NowData

/** Airflow of the PH2 per fan speed, m³/h (same table as DYSON_PH2_FLOW_M3H in app.py). */
private val FLOW_M3H = mapOf(
    1 to 45.0, 2 to 70.0, 3 to 100.0, 4 to 135.0, 5 to 175.0,
    6 to 215.0, 7 to 255.0, 8 to 290.0, 9 to 325.0, 10 to 360.0,
)


/** One small settings card: icon + label, big value, grey subtitle. */
private data class StateItem(val icon: ImageVector, val label: String, val value: String, val subtitle: String)

/**
 * The State tab: what the purifier is set to right now, plus filter / water / deep-clean status.
 * Mirrors the dashboard's "Current state" section. Uses the same cached [NowModel] as the Now tab.
 */
@Composable
fun StateScreen(model: NowModel, onOpenSettings: () -> Unit, modifier: Modifier = Modifier, scroll: ScrollState = rememberScrollState()) {
    val data = model.data
    val error = model.error
    if (data == null && error != null) {
        ErrorMessage(message = error, onRetry = model::retry, onOpenSettings = onOpenSettings, modifier = modifier)
        return
    }

    RefreshBox(isRefreshing = model.refreshing, onRefresh = model::refresh, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ScreenTitle("Purifier state")
            Text(
                if (data == null) "Connecting to the collector…" else "Updated ${data.updatedAt} · ${data.ageSeconds} s ago",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionTitle("Settings")
            // Big accent pill: power + airflow / mist / night-mode icons.
            PowerPill(data)
            // The other 6 cards, two per row; while loading show shimmering ones with the same labels.
            val items = data?.let(::stateItems) ?: PLACEHOLDER_ITEMS
            items.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // A lone last card (odd count, e.g. "Air changes" hidden) spans the full width.
                    pair.forEach { StateCard(it, loading = data == null, modifier = Modifier.weight(1f)) }
                }
            }

            SectionTitle("Maintenance")
            // Same predictions as the dashboard (data/Predictions.kt), computed from the local history.
            val m = model.maintenance
            // Tap a card to see where its numbers come from (one open at a time, like on Now).
            var open by rememberSaveable { mutableStateOf<String?>(null) }
            fun toggle(k: String) { open = if (open == k) null else k }
            MaintenanceCard(Icons.Rounded.FilterAlt, "HEPA + Carbon + De-NOx filter", m?.let { it.filter ?: NOT_LOGGED },
                expanded = open == "filter", onToggle = { toggle("filter") })
            MaintenanceCard(Icons.Rounded.WaterDrop, "Water tank", m?.water,
                expanded = open == "water", onToggle = { toggle("water") })
            MaintenanceCard(Icons.Rounded.CleaningServices, "Deep clean cycle", m?.deepClean,
                expanded = open == "clean", onToggle = { toggle("clean") })
            BottomBarSpacer()
        }
    }
}

private val PLACEHOLDER_ITEMS = listOf(
    StateItem(Icons.Rounded.Speed, "Fan speed", "", ""),
    StateItem(Icons.Rounded.Autorenew, "Air changes", "", ""),
    StateItem(Icons.Rounded.Opacity, "Humidifier", "", ""),
    StateItem(Icons.Rounded.Adjust, "Humidity target", "", ""),
    StateItem(Icons.Rounded.Air, "Airflow", "", ""),
    StateItem(Icons.Rounded.SwapHoriz, "Oscillation", "", ""),
)

/** Builds the 7 cards from /api/now — same wording as the dashboard. */
private fun stateItems(d: NowData): List<StateItem> {
    val s = d.device
    val fan = d.fanSpeed.trimStart('0').ifEmpty { d.fanSpeed }
    val fanSub = when {
        s.nightMode -> "Night mode: ON (max 4)"
        s.nightModeKnown -> "Night mode: OFF"
        else -> "1–10 or AUTO"
    }
    val (achValue, achSub) = estimateAch(d.power, fan, s.nightMode)
    val (flowValue, flowSub) = when (s.airflow) {
        "front" -> "Front" to "Cooling jet towards you"
        "back" -> "Back" to "Diffused, no draught"
        else -> "—" to "Not reported yet"
    }
    val (oscValue, oscSub) = oscillationText(s.oscillation)
    return listOfNotNull(
        StateItem(Icons.Rounded.Speed, "Fan speed", fan, fanSub),
        // Needs the room size: hidden when Settings says "I don't know my room's volume".
        StateItem(Icons.Rounded.Autorenew, "Air changes", achValue, achSub).takeIf { AppSettings.roomVolumeKnown },
        StateItem(Icons.Rounded.Opacity, "Humidifier", if (s.humidifierOn) "ON" else "OFF",
            "Mist active: ${if (s.mistActive) "YES" else "NO"}"),
        StateItem(Icons.Rounded.Adjust, "Humidity target",
            d.targetHumidityPct?.let { "%.0f%%".format(it) } ?: "—",
            if (s.autoHumidity) "Auto (rect)" else "Manual (humt)"),
        StateItem(Icons.Rounded.Air, "Airflow", flowValue, flowSub),
        StateItem(Icons.Rounded.SwapHoriz, "Oscillation", oscValue, oscSub),
    )
}

/** Air changes per hour from fan speed and room volume (port of estimate_ach in app.py). */
private fun estimateAch(power: String, fan: String, night: Boolean): Pair<String, String> {
    if (!power.equals("ON", ignoreCase = true)) return "0.0 ACH" to "Purifier standby (OFF)"
    val vol = AppSettings.roomVolumeM3   // from Settings
    if (fan.equals("AUTO", ignoreCase = true)) {
        val maxSpeed = if (night) 4 else 10
        val lo = FLOW_M3H.getValue(1) / vol
        val hi = FLOW_M3H.getValue(maxSpeed) / vol
        val mode = if (night) "AUTO · Night (max 4)" else "AUTO speed"
        return "%.1f–%.1f ACH".format(lo, hi) to "$mode · %.0f m³ room".format(vol)
    }
    val speed = fan.toIntOrNull()?.coerceIn(1, 10) ?: return "—" to "Speed unknown"
    val flow = FLOW_M3H.getValue(speed)
    val ach = flow / vol
    return "%.1f ACH".format(ach) to "%.0f m³/h · ~%.0f min/exchange".format(flow, 60.0 / ach)
}

/** API label ("off", "breeze", "90°", "custom 120°") → card value + subtitle. */
private fun oscillationText(label: String?): Pair<String, String> = when {
    label == null -> "—" to "Not reported yet"
    label == "off" -> "Off" to "Fixed direction"
    label == "breeze" -> "Breeze" to "Natural breeze pattern"
    label.startsWith("custom") -> label.removePrefix("custom ").trim() to "Custom sweep"
    label == "on" -> "On" to "Oscillating"
    else -> label to "Preset sweep"
}

@Composable
private fun StateCard(item: StateItem, loading: Boolean, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp))
                Text(item.label, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
            }
            if (loading) {
                ShimmerBox(Modifier.padding(top = 8.dp, bottom = 6.dp).width(72.dp).height(24.dp))
                ShimmerBox(Modifier.width(110.dp).height(12.dp))
            } else {
                Text(item.value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Text(item.subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

/** Wide card: wavy progress ring on the left, title / headline / detail on the right. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RingCard(
    icon: ImageVector,
    title: String,
    progress: Float?,          // 0..1; null → still loading
    ringText: String,
    ringSub: String?,
    color: Color,
    headline: String,
    detail: String,
    how: List<HowLine> = emptyList(),
    expanded: Boolean = false,
    onToggle: () -> Unit = {},
) {
    val motion = MaterialTheme.motionScheme
    val canOpen = progress != null && how.isNotEmpty()
    Card(
        onClick = { if (canOpen) onToggle() },
        modifier = Modifier.fillMaxWidth().animateContentSize(motion.defaultSpatialSpec()),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
      Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                if (progress == null) {
                    ShimmerBox(Modifier.size(68.dp), RoundedCornerShape(50))
                } else {
                    CircularWavyProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        color = color,
                        modifier = Modifier.size(76.dp),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(ringText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        if (ringSub != null) {
                            Text(ringSub, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
                }
                if (progress == null) {
                    ShimmerBox(Modifier.padding(top = 8.dp, bottom = 6.dp).width(140.dp).height(20.dp))
                    ShimmerBox(Modifier.width(180.dp).height(12.dp))
                } else {
                    Text(headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp))
                    Text(detail, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (canOpen) ExpandArrow(expanded)
        }
        // "How is this worked out?" — where the data comes from and the calculation with its numbers.
        AnimatedVisibility(
            visible = expanded && canOpen,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column(Modifier.padding(top = 12.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                how.forEach { line ->
                    DetailRow(
                        when (line.kind) {
                            HowKind.SOURCE -> Icons.Rounded.Sensors
                            HowKind.METHOD -> Icons.Rounded.Calculate
                            HowKind.NUMBERS -> Icons.Rounded.Functions
                            HowKind.NOTE -> Icons.Rounded.Info
                        },
                        line.text,
                    )
                }
            }
        }
      }
    }
}

private val NOT_LOGGED = MaintenanceInfo("", 0f, "—", null, "#94A3B8", "Not logged", "")

/** One maintenance prediction as a ring card; [info] == null → still loading (shimmer). */
@Composable
private fun MaintenanceCard(
    icon: ImageVector,
    loadingTitle: String,
    info: MaintenanceInfo?,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    RingCard(
        icon = icon,
        title = info?.title?.ifEmpty { loadingTitle } ?: loadingTitle,
        progress = info?.progress,
        ringText = info?.ringMain.orEmpty(),
        ringSub = info?.ringSub,
        color = info?.let { hexColor(it.colorHex) } ?: MaterialTheme.colorScheme.outline,
        headline = info?.headline.orEmpty(),
        detail = info?.detail.orEmpty(),
        how = info?.how.orEmpty(),
        expanded = expanded,
        onToggle = onToggle,
    )
}
