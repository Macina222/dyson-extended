package pl.mzych.dysonextended

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.mzych.dysonextended.data.AppSettings
import pl.mzych.dysonextended.data.NowData
import pl.mzych.dysonextended.data.Pollutant
import pl.mzych.dysonextended.data.TIERS
import pl.mzych.dysonextended.data.dysonCutoffs
import pl.mzych.dysonextended.data.severityScore

/*
 * What the Now cards show when tapped: what the metric is, how its colours / ranges are worked out
 * and where the number comes from. Text in English, like the rest of the UI.
 */

private val ABOUT = mapOf(
    "pm25" to "Fine dust under 2.5 µm — from cooking, candles, smoking and smog from outside. " +
        "Small enough to reach deep into the lungs.",
    "pm10" to "Coarser dust up to 10 µm — house dust, pollen, cooking. Settles faster than PM2.5 " +
        "but irritates the nose and airways.",
    "voc" to "Volatile organic compounds — gases from cleaning products, cosmetics, cooking, paint " +
        "and new furniture. Dyson reports them as an index, not a concentration.",
    "nox" to "Nitrogen dioxide and other oxidising gases — mostly from gas cooking and traffic " +
        "outside. Shown as a Dyson index.",
    "hcho" to "Formaldehyde — slowly released by furniture boards, glues and varnish, more when it's " +
        "warm and humid. Measured by the purifier's dedicated sensor.",
)

private val SOURCE = mapOf(
    "pm25" to "The purifier's raw particle reading — the same number the MyDyson app shows (not the smoothed internal value).",
    "pm10" to "The purifier's raw particle reading — the same number the MyDyson app shows.",
    "voc" to "Raw sensor value ÷ 10 — the MyDyson index.",
    "nox" to "Raw sensor value ÷ 10 — the MyDyson index.",
    "hcho" to "Raw sensor value ÷ 1000 → mg/m³, as in MyDyson.",
)

/** WHO guideline where one exists (same values as the dashboard's "Strict" band). */
private val WHO = mapOf(
    "pm25" to "WHO 24 h guideline: 15 µg/m³",
    "pm10" to "WHO 24 h guideline: 45 µg/m³",
    "hcho" to "WHO 30-min guideline: 0.100 mg/m³",
)

private fun fmt(key: String, v: Double): String = when (key) {
    "hcho" -> "%.3f".format(v)
    "voc", "nox" -> "%.1f".format(v)
    else -> "%.0f".format(v)
}

/** One explanation row: small icon + text. */
@Composable
internal fun DetailRow(icon: ImageVector, text: String, tint: Color = MaterialTheme.colorScheme.primary) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 8.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
    }
}

/**
 * Dyson's tiers for one sensor as coloured segments (equal widths), the cutoff under each boundary
 * and a marker at the current value (position from severityScore: tier index + progress).
 */
@Composable
internal fun TierScaleBar(key: String, value: Double?) {
    val cutoffs = dysonCutoffs(key)
    val n = cutoffs.size
    val marker = MaterialTheme.colorScheme.onSurface
    Column(Modifier.padding(top = 8.dp)) {
        Text("Dyson scale (as in MyDyson)", style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                (0 until n).forEach { i ->
                    Box(Modifier.weight(1f).height(12.dp).background(hexColor(TIERS[i].second), RoundedCornerShape(6.dp)))
                }
            }
            val pos = value?.let { severityScore(it, key) }?.let { (it / n).coerceIn(0.0, 1.0) }
            if (pos != null) {
                // A small dot with a ring, centred on the value.
                Box(
                    Modifier
                        .offset(x = maxWidth * pos.toFloat() - 8.dp, y = (-2).dp)
                        .size(16.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                        .padding(3.dp)
                        .background(marker, CircleShape),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            (0 until n).forEach { i ->
                val low = if (i == 0) 0.0 else cutoffs[i - 1]
                Column(Modifier.weight(1f)) {
                    Text(fmt(key, low), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text(TIERS[i].first, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        color = hexColor(TIERS[i].second))
                }
            }
        }
    }
}

/** Expanded part of a sensor card. */
@Composable
internal fun PollutantDetails(p: Pollutant, values: List<Double?>) {
    val known = values.filterNotNull()
    Column {
        DetailRow(Icons.Rounded.Info, ABOUT[p.key].orEmpty())
        TierScaleBar(p.key, p.value)
        DetailRow(Icons.AutoMirrored.Rounded.ShowChart,
            "Chart: the last 6 h in 5-minute averages from the collector." +
                (if (known.isNotEmpty()) " Average %s %s.".format(fmt(p.key, known.average()), p.unit) else ""))
        p.goodBelow?.let {
            DetailRow(Icons.Rounded.Straighten,
                "Dashed line: end of Dyson's \"Good\" tier (${fmt(p.key, it)} ${p.unit}) — drawn when the line gets near it.")
        }
        if (known.isNotEmpty()) {
            DetailRow(Icons.Rounded.UnfoldMore,
                "\"${fmt(p.key, known.min())}–${fmt(p.key, known.max())}\" under the chart = lowest and highest of those 6 h.")
        }
        AppSettings.thresholds[p.key]?.let { limit ->
            DetailRow(Icons.Rounded.NotificationsActive,
                "Your alert limit: ${fmt(p.key, limit)} ${p.unit} (Settings) — used for the limit lines in Charts and Reports.")
        }
        WHO[p.key]?.let { DetailRow(Icons.Rounded.LocalHospital, it) }
        DetailRow(Icons.Rounded.Build, SOURCE[p.key].orEmpty())
    }
}

/** Expanded part of the temperature card. */
@Composable
internal fun TemperatureDetails(value: Double?) {
    val c = AppSettings.tempComfort
    Column {
        DetailRow(Icons.Rounded.Info, "Room temperature measured by the purifier's own sensor.")
        DetailRow(Icons.Rounded.Tune,
            "Green zone = your comfort range %.1f–%.1f °C (Settings → Comfort ranges).".format(c.start, c.endInclusive))
        value?.let { v ->
            val text = when {
                v < c.start -> "Now %.1f °C — %.1f °C below the range.".format(v, c.start - v)
                v > c.endInclusive -> "Now %.1f °C — %.1f °C above the range.".format(v, v - c.endInclusive)
                else -> "Now %.1f °C — inside the range.".format(v)
            }
            DetailRow(Icons.Rounded.Thermostat, text)
        }
        DetailRow(Icons.Rounded.Straighten, "The bar runs from 14 to 30 °C; the dot is the current value.")
    }
}

/** Expanded part of the humidity card: why "optimal" moves with the temperature. */
@Composable
internal fun HumidityDetails(data: NowData?, optimal: ClosedFloatingPointRange<Double>) {
    val band = AppSettings.humBand
    Column {
        DetailRow(Icons.Rounded.Info, "Relative humidity measured by the purifier.")
        DetailRow(Icons.Rounded.Tune,
            "Healthy humidity depends on temperature: the aim is a dew point of 7–12 °C — not dry, " +
                "no condensation or mould. " +
                (data?.temperatureC?.let { "At %.1f °C that is %.0f–%.0f %%, ".format(it, optimal.start, optimal.endInclusive) } ?: "") +
                "kept inside your band %.0f–%.0f %% (Settings).".format(band.start, band.endInclusive))
        data?.targetHumidityPct?.let { t ->
            DetailRow(Icons.Rounded.WaterDrop,
                "Purifier target: %.0f %% · ".format(t) +
                    if (data.device.autoHumidity) "auto (the purifier picks it)" else "set by hand")
        }
        DetailRow(Icons.Rounded.Straighten, "The bar runs from 20 to 80 %; the dot is the current value.")
    }
}

/** Expanded part of the air-quality hero card (text in the card's dark content colour). */
@Composable
internal fun AirQualityDetails(data: NowData) {
    val tint = LocalContentColor.current
    Column {
        DetailRow(Icons.Rounded.Flag, "Overall = the worst of the 5 sensors on Dyson's scale (same tiers as MyDyson).", tint)
        DetailRow(Icons.Rounded.Speed, "Dominant = the sensor furthest into its tier right now.", tint)
        DetailRow(Icons.AutoMirrored.Rounded.ShowChart,
            "Severity chart: the worst sensor's score every 2 min over 6 h — below 1.0 is Good, 1–2 Moderate, 2–3 Bad.", tint)
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            data.pollutants.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(pollutantIcon(p.key), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Text(p.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp).width(92.dp))
                    Text(p.value?.let { "${fmt(p.key, it)} ${p.unit}" } ?: "—", style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Box(Modifier.size(11.dp).background(hexColor(p.color), CircleShape).border(1.5.dp, tint.copy(alpha = 0.5f), CircleShape))
                    Text(p.tier, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}
