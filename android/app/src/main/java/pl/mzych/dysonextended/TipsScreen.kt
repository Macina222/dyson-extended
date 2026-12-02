package pl.mzych.dysonextended

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pl.mzych.dysonextended.data.AiringWindow
import pl.mzych.dysonextended.data.AppSettings
import pl.mzych.dysonextended.data.IJP_LEVELS
import pl.mzych.dysonextended.data.Insight
import pl.mzych.dysonextended.data.InsightKind
import pl.mzych.dysonextended.data.InsightLevel
import pl.mzych.dysonextended.data.Outlook
import pl.mzych.dysonextended.data.REPORT_ZONE
import pl.mzych.dysonextended.data.WMO_LABELS
import pl.mzych.dysonextended.data.ForecastHour
import pl.mzych.dysonextended.data.buildOutlook
import pl.mzych.dysonextended.data.upcomingHours
import java.time.Instant
import java.time.LocalDateTime
import pl.mzych.dysonextended.data.ijpClassPm25
import java.time.format.DateTimeFormatter

private val TILE = 148.dp
private val HM = DateTimeFormatter.ofPattern("HH:mm")

/** Insight colours: OUTLOOK_COLORS in app.py. */
private fun levelColor(level: InsightLevel) = when (level) {
    InsightLevel.DANGER -> Color(0xFFEF4444)
    InsightLevel.WARN -> Color(0xFFF59E0B)
    InsightLevel.GOOD -> Color(0xFF22C55E)
    InsightLevel.INFO -> Color(0xFF38BDF8)
}

private fun insightIcon(kind: InsightKind): ImageVector = when (kind) {
    InsightKind.STORM -> Icons.Rounded.Thunderstorm
    InsightKind.GUSTS -> Icons.Rounded.Air
    InsightKind.RAIN -> Icons.Rounded.Umbrella
    InsightKind.SMOG_RISING -> Icons.AutoMirrored.Rounded.TrendingUp
    InsightKind.CLEARING -> Icons.AutoMirrored.Rounded.TrendingDown
    InsightKind.STAYS_HIGH -> Icons.Rounded.Warning
    InsightKind.CLEAN -> Icons.Rounded.Verified
    InsightKind.COLD_EVENING -> Icons.Rounded.Bedtime
    InsightKind.SHORT_BURSTS -> Icons.Rounded.AcUnit
    InsightKind.DRY_AIR -> Icons.Rounded.WaterDrop
}

/** Small weather icon per forecast hour; very windy hours show wind instead. */
internal fun weatherIcon(code: Int?, gust: Double?): ImageVector = when {
    code == null && gust == null -> Icons.Rounded.Remove   // hour missing from the forecast
    (gust ?: 0.0) >= 50 && (code ?: 0) < 95 -> Icons.Rounded.Air
    else -> when (skyShapeFor(code)) {
        SkyShape.SUN -> Icons.Rounded.WbSunny
        SkyShape.CLOUD -> Icons.Rounded.Cloud
        SkyShape.RAIN -> Icons.Rounded.Umbrella
        SkyShape.SNOW -> Icons.Rounded.AcUnit
        SkyShape.STORM -> Icons.Rounded.Thunderstorm
    }
}

private fun ijpColor(pm25: Double?): Color? = pm25?.let { hexColor(IJP_LEVELS[ijpClassPm25(it)].color) }
private fun ijpName(pm25: Double): String = IJP_LEVELS[ijpClassPm25(pm25)].label.substringAfter("· ")
/** Dark text on the light IJP classes, white on the two darkest (5–6), the theme's text colour on a grey (no data) tile. */
internal fun textOn(pm25: Double?, noData: Color): Color = when {
    pm25 == null -> noData
    ijpClassPm25(pm25) >= 5 -> Color.White
    else -> Color(0xFF0B1220)
}

/** "No good airing window" has no time: the dashboard shows "—" there instead of a window. */
internal fun showsWindow(w: AiringWindow): Boolean = w.level != InsightLevel.DANGER

internal fun verdictTitle(w: AiringWindow): String = if (showsWindow(w)) "${w.verdict}: ${w.whenText}" else w.verdict

/** Tips tab ("Recommendations"): inside vs outside, the next 12 h and what to do about it. */
@Composable
fun TipsScreen(tips: TipsModel, now: NowModel, modifier: Modifier = Modifier) {
    val indoor = now.data
    val indoorPm = indoor?.pollutants?.firstOrNull { it.key == "pm25" }?.value
    val outdoor = tips.outdoor
    val limit = AppSettings.thresholds["pm25"] ?: 15.0
    // Only hours from now on: after a long time offline the kept forecast must not say "Now" about the past.
    val thisHour = LocalDateTime.now(REPORT_ZONE).withMinute(0).withSecond(0).withNano(0)
    val fc = remember(tips.forecast, thisHour) { upcomingHours(tips.forecast, thisHour) }
    val outlook = remember(fc, outdoor, indoorPm, limit) {
        buildOutlook(fc, outdoor, indoorPm, 7.0..12.0, limit)
    }
    val loading = outdoor == null && tips.error == null

    RefreshBox(isRefreshing = tips.refreshing, onRefresh = tips::refresh, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Recommendations", style = MaterialTheme.typography.headlineMedium)
            StatusLine(tips)

            // --- inside vs outside -----------------------------------------------------------
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                val houseColor = ijpColor(indoorPm) ?: MaterialTheme.colorScheme.surfaceContainerHighest
                HouseTile(houseColor, Modifier.size(TILE)) {
                    TileText(
                        icon = Icons.Rounded.Home, title = "Inside", pm25 = indoorPm,
                        last = indoor?.let { d ->
                            listOfNotNull(d.temperatureC?.let { "%.1f °C".format(it) }, d.humidityPct?.let { "%.0f %%".format(it) })
                                .joinToString(" · ")
                        } ?: "",
                        topPad = 26.dp,
                    )
                }
                val code = fc.firstOrNull()?.weatherCode
                val skyColor = ijpColor(outdoor?.pm25) ?: MaterialTheme.colorScheme.surfaceContainerHighest
                SkyTile(skyShapeFor(code), skyColor, Modifier.size(TILE)) {
                    when {
                        loading -> ShimmerBox(Modifier.size(64.dp), CircleShape)
                        outdoor == null -> TileText(Icons.Rounded.CloudOff, "Outside", null, "Data unavailable")
                        else -> TileText(
                            icon = weatherIcon(code, fc.firstOrNull()?.gustKmh), title = "Outside", pm25 = outdoor.pm25,
                            last = listOfNotNull(outdoor.tempC?.let { "%.0f °C".format(it) }, code?.let { WMO_LABELS[it] })
                                .joinToString(" · "),
                        )
                    }
                }
            }
            outdoor?.let { o ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.End)) {
                    Icon(Icons.Rounded.Sensors, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp))
                    Text(
                        if (o.source == "model" || o.stationKm == null) "Open-Meteo model"
                        else "GIOŚ · ${o.stationName} · ${"%.1f".format(o.stationKm)} km away",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }

            // --- next 12 h + advice ----------------------------------------------------------
            when {
                loading -> ShimmerBox(Modifier.fillMaxWidth().height(150.dp), RoundedCornerShape(28.dp))
                outlook == null -> AdvicePill(Icons.Rounded.CloudOff, MaterialTheme.colorScheme.outline,
                    "Forecast unavailable", "Pull down to try again.")
                else -> {
                    HoursCard(outlook, fc)
                    outlook.best?.let { VerdictPill(it) }
                    outlook.insights.forEach { InsightPill(it) }
                    quietForecastNote(outlook)?.let { AdvicePill(Icons.Rounded.Verified, levelColor(InsightLevel.GOOD), it, null) }
                }
            }
            BottomBarSpacer()
        }
    }
}

/** Line under the title: when the data is from, or why there is none. Second = show as a warning. */
internal fun statusText(lastUpdated: Instant?, error: String?, hasData: Boolean): Pair<String, Boolean> {
    val updated = lastUpdated?.atZone(REPORT_ZONE)?.let { "Updated ${HM.format(it)}" }
    return when {
        !hasData && error != null -> "No connection — couldn't load outdoor data" to true
        !hasData -> "Loading outdoor data…" to false
        error != null -> "${updated ?: "Earlier data"} · No connection · showing last data" to true
        else -> (updated ?: "") to false
    }
}

/** Label under forecast cell [index] (every 3 h), null for the cells in between. */
internal fun hourLabel(index: Int): String? = when {
    index == 0 -> "now"
    index % 3 == 0 -> "+$index h"
    else -> null
}

/** When nothing stands out, say so (as the dashboard does) instead of leaving a gap. */
internal fun quietForecastNote(outlook: Outlook): String? =
    if (outlook.insights.isEmpty()) "Nothing notable in the forecast." else null

@Composable
private fun StatusLine(tips: TipsModel) {
    val (text, warn) = statusText(tips.lastUpdated, tips.error, tips.outdoor != null)
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (warn) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Four centred lines inside a shape: title, big PM2.5, IJP class, last line. */
@Composable
private fun TileText(icon: ImageVector, title: String, pm25: Double?, last: String, topPad: androidx.compose.ui.unit.Dp = 0.dp) {
    val c = textOn(pm25, MaterialTheme.colorScheme.onSurfaceVariant)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = topPad, start = 14.dp, end = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size(14.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c,
                modifier = Modifier.padding(start = 4.dp))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(pm25?.let { "%.0f".format(it) } ?: "—", style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold, color = c)
            Text(" µg/m³", style = MaterialTheme.typography.labelSmall, color = c, modifier = Modifier.padding(bottom = 5.dp))
        }
        if (pm25 != null) {
            Text("${ijpName(pm25)} · IJP", style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1)
        }
        if (last.isNotEmpty()) {
            Text(last, style = MaterialTheme.typography.labelSmall, color = c.copy(alpha = 0.8f), maxLines = 1,
                textAlign = TextAlign.Center)
        }
    }
}

/** "Next 12 h outside": weather icons, IJP-coloured PM2.5 tiles, best airing window outlined. */
@Composable
private fun HoursCard(outlook: Outlook, fc: List<ForecastHour>) {
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val outline = MaterialTheme.colorScheme.primary
    val best = outlook.best?.takeIf { showsWindow(it) }   // no outline for "No good airing window"
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp))
                Text("Next 12 h outside · PM2.5 (IJP)", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                outlook.hours.forEachIndexed { i, h ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Icon(weatherIcon(h.weatherCode, fc.getOrNull(i)?.gustKmh), contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                outlook.hours.forEach { h ->
                    val inWindow = best != null && !h.time.isBefore(best.start) && h.time.isBefore(best.end)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(20.dp)
                            .background(ijpColor(h.pm25) ?: empty, RoundedCornerShape(5.dp))
                            .then(if (inWindow) Modifier.border(2.dp, outline, RoundedCornerShape(5.dp)) else Modifier),
                    )
                }
            }
            // Labels sit under their own cells, so they stay right when the forecast is shorter.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                outlook.hours.indices.forEach { i ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        hourLabel(i)?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true))
                        }
                    }
                }
            }
            if (best != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).border(2.dp, outline, RoundedCornerShape(3.dp)))
                    Text("best time to air", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun VerdictPill(w: AiringWindow) =
    AdvicePill(Icons.Rounded.Window, levelColor(w.level), verdictTitle(w), w.note)

@Composable
private fun InsightPill(i: Insight) = AdvicePill(insightIcon(i.kind), levelColor(i.level), i.text, null)

/** Rounded tinted pill with an icon bubble, like the dashboard's outlook insights. */
@Composable
private fun AdvicePill(icon: ImageVector, color: Color, title: String, detail: String?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(28.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(Modifier.size(36.dp).background(color.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (detail != null) FontWeight.SemiBold else FontWeight.Normal)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
