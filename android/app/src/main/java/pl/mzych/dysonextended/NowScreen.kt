package pl.mzych.dysonextended

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Chair
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pl.mzych.dysonextended.data.History
import pl.mzych.dysonextended.data.NowData
import pl.mzych.dysonextended.data.Pollutant
import pl.mzych.dysonextended.data.fetchHistory
import pl.mzych.dysonextended.data.fetchNow

/** The three things the Now screen can be showing. */
sealed interface NowState {
    data object Loading : NowState
    data class Ready(val data: NowData, val history: History) : NowState
    data class Failed(val message: String) : NowState
}

private const val REFRESH_MS = 30_000L
private const val HISTORY_HOURS = 6

private val GOOD = Color(0xFF22C55E)
private val WARN = Color(0xFFF59E0B)
private val COLD = Color(0xFF38BDF8)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NowScreen(modifier: Modifier = Modifier) {
    var state by remember { mutableStateOf<NowState>(NowState.Loading) }
    var retryCount by remember { mutableIntStateOf(0) }

    // Fetch now, then again every 30 s. Restarts when "Try again" bumps retryCount.
    LaunchedEffect(retryCount) {
        while (true) {
            state = try {
                val now = fetchNow()
                // Charts are a bonus: if history fails, still show the live values.
                val history = runCatching { fetchHistory(HISTORY_HOURS) }.getOrDefault(emptyMap())
                NowState.Ready(now, history)
            } catch (e: Exception) {
                NowState.Failed(e.message ?: e.javaClass.simpleName)
            }
            delay(REFRESH_MS)
        }
    }

    when (val s = state) {
        NowState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }
        is NowState.Failed -> ErrorMessage(
            message = s.message,
            onRetry = { state = NowState.Loading; retryCount++ },
            modifier = modifier,
        )
        is NowState.Ready -> NowContent(data = s.data, history = s.history, modifier = modifier)
    }
}

@Composable
private fun NowContent(data: NowData, history: History, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Right now", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Updated ${data.updatedAt} · ${data.ageSeconds} s ago",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        AirQualityCard(data)

        SectionTitle("Climate")
        ComfortPill(
            icon = Icons.Rounded.Thermostat,
            title = "Temperature",
            valueText = data.temperatureC?.let { "%.1f".format(it) } ?: "—",
            unit = "°C",
            value = data.temperatureC,
            comfort = data.tempComfort,
            scale = 14.0..30.0,
            comfortText = "Comfort %.0f–%.0f °C".format(data.tempComfort.start, data.tempComfort.endInclusive),
        )
        ComfortPill(
            icon = Icons.Rounded.WaterDrop,
            title = "Humidity",
            valueText = data.humidityPct?.let { "%.0f".format(it) } ?: "—",
            unit = "%",
            value = data.humidityPct,
            comfort = data.humidityComfort,
            scale = 20.0..80.0,
            comfortText = "Optimal %.0f–%.0f %%".format(data.humidityComfort.start, data.humidityComfort.endInclusive) +
                (data.targetHumidityPct?.let { " · target %.0f %%".format(it) } ?: ""),
        )

        SectionTitle("Sensors · last $HISTORY_HOURS h")
        data.pollutants.forEach { p -> PollutantPill(p, history[p.key].orEmpty()) }

        SectionTitle("Purifier")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(Icons.Rounded.PowerSettingsNew, "Power", data.power,
                "fan ${data.fanSpeed.trimStart('0').ifEmpty { data.fanSpeed }}", Modifier.weight(1f))
            StatCard(Icons.Rounded.FilterAlt, "Filter", data.filterPct?.let { "%.0f%%".format(it) } ?: "—",
                null, Modifier.weight(1f))
            StatCard(Icons.Rounded.WaterDrop, "Water",
                when (data.waterTankOk) { true -> "OK"; false -> "Empty"; null -> "—" }, null, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
}

/** Hero card: overall air quality in its tier colour. */
@Composable
private fun AirQualityCard(data: NowData) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = hexColor(data.aqiColor), contentColor = Color(0xFF0B1220)),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Air quality", style = MaterialTheme.typography.titleMedium)
                Text(data.aqiTier, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                Text("Dominant: ${data.dominantLabel}", style = MaterialTheme.typography.bodyLarge)
            }
            Box(
                Modifier.size(64.dp).background(Color.White.copy(alpha = 0.28f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Air, contentDescription = null, modifier = Modifier.size(36.dp))
            }
        }
    }
}

/** One full-width pill: DATA | CHART. */
@Composable
private fun PollutantPill(p: Pollutant, values: List<Double?>) {
    val color = hexColor(p.color)
    val valueText = when {
        p.value == null -> "—"
        p.unit == "mg/m³" -> "%.3f".format(p.value)
        p.unit == "index" -> "%.1f".format(p.value)
        else -> "%.0f".format(p.value)
    }
    val known = values.filterNotNull()
    val rangeText = if (known.isNotEmpty()) {
        val fmt = if (p.unit == "mg/m³") "%.3f" else if (p.unit == "index") "%.1f" else "%.0f"
        "${fmt.format(known.min())}–${fmt.format(known.max())}"
    } else "no history"

    Pill {
        Column(Modifier.width(132.dp)) {
            IconLabel(pollutantIcon(p.key), p.label, color)
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                Text(valueText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(" ${p.unit}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
            }
            Text(p.tier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Sparkline(
                values = values,
                color = color,
                guide = p.goodBelow,
                minSpan = minChartSpan(p.key),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            )
            Text(
                rangeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
            )
        }
    }
}

/** Full-width pill: DATA | COMFORT BAR (temperature, humidity). */
@Composable
private fun ComfortPill(
    icon: ImageVector,
    title: String,
    valueText: String,
    unit: String,
    value: Double?,
    comfort: ClosedFloatingPointRange<Double>,
    scale: ClosedFloatingPointRange<Double>,
    comfortText: String,
) {
    val (status, color) = when {
        value == null -> "—" to MaterialTheme.colorScheme.outline
        value < comfort.start -> "Below comfort" to COLD
        value > comfort.endInclusive -> "Above comfort" to WARN
        else -> "Optimal" to GOOD
    }
    Pill {
        Column(Modifier.width(132.dp)) {
            IconLabel(icon, title, color)
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                Text(valueText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(" $unit", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
            }
            Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            ComfortBar(value = value, comfort = comfort, scale = scale, markerColor = color)
            Text(
                comfortText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.End).padding(top = 8.dp),
            )
        }
    }
}

/** Rounded container shared by all data rows. */
@Composable
private fun Pill(content: @Composable RowScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            content()
        }
    }
}

/** Small tinted icon bubble + label. */
@Composable
private fun IconLabel(icon: ImageVector, label: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).background(tint.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun StatCard(icon: ImageVector, title: String, value: String, subtitle: String?, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(14.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle ?: " ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Smallest y-range a sparkline shows, per sensor (same idea as the dashboard's min_spans). */
private fun minChartSpan(key: String): Double = when (key) {
    "pm25", "pm10" -> 8.0
    "voc", "nox" -> 2.0
    "hcho" -> 0.04
    else -> 0.0
}

private fun pollutantIcon(key: String): ImageVector = when (key) {
    "pm25" -> Icons.Rounded.Grain                 // fine particles
    "pm10" -> Icons.Rounded.BlurOn                // coarser dust
    "voc" -> Icons.Rounded.Science                // chemicals / aerosols
    "nox" -> Icons.Rounded.LocalFireDepartment    // combustion (gas stove, traffic)
    "hcho" -> Icons.Rounded.Chair                 // formaldehyde: furniture, boards
    else -> Icons.Rounded.Air
}

@Composable
private fun ErrorMessage(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(48.dp))
        Text("Can't reach the collector", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        Button(onClick = onRetry) { Text("Try again") }
    }
}

/** "#22C55E" → Color. Falls back to grey if the API ever sends something odd. */
private fun hexColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF94A3B8))
