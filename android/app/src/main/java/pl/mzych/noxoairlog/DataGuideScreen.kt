package pl.mzych.noxoairlog

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pl.mzych.noxoairlog.data.IJP_LEVELS
import pl.mzych.noxoairlog.data.ijpClassPm25
import kotlin.math.roundToInt

/**
 * "About the data" (Settings → About): how readings are collected, the other sources, how to read the
 * harder charts (with drawings from fixed sample data) and how predictions work. Static content.
 */
@Composable
fun DataGuideScreen(onClose: () -> Unit, modifier: Modifier = Modifier) {
    // One card open at a time; the first one starts open so the page doesn't look empty.
    var open by rememberSaveable { mutableStateOf<String?>("collect") }
    fun toggle(id: String) { open = if (open == id) null else id }
    Surface(modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                ScreenTitle("About the data", Modifier.padding(start = 4.dp))
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GuideCard(Icons.Rounded.Sensors, "How it's collected", "From the purifier to this phone", open == "collect", { toggle("collect") }) {
                    PipelineDrawing()
                    Para(buildAnnotatedString {
                        append("Your purifier talks MQTT, a small messaging protocol for smart devices, on your home Wi-Fi. " +
                            "This needs no internet: the collector connects straight to the purifier with a local password " +
                            "that setup.py fetched once from your Dyson account (your Dyson password is ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("never") }
                        append(" stored).")
                    })
                    Para("Every minute the collector asks the purifier for its sensor readings and warnings, and appends one row " +
                        "to env.csv: PM2.5, PM10, VOC, NO₂, formaldehyde, temperature, humidity and the latest settings " +
                        "(fan speed, mode, humidifier, filter life, warnings such as an empty tank). Settings the purifier " +
                        "changes arrive as soon as they happen.")
                    Para("The collector serves the file over Tailscale, a private network between your own devices. The app " +
                        "downloads only the new rows and keeps a copy on this phone, so Charts and Reports work offline. " +
                        "There is no Noxo AirLog server: nobody else sees your readings.")
                    Para("Numbers are the same as in the MyDyson app: PM2.5 and PM10 in µg/m³, formaldehyde in mg/m³, " +
                        "VOC and NO₂ as Dyson's 0–10 index.")
                }
                GuideCard(Icons.Rounded.Public, "Other sources", "Outdoor air, weather and the scales", open == "sources", { toggle("sources") }) {
                    Bullet("GIOŚ", "The Polish Chief Inspectorate of Environmental Protection: outdoor PM2.5 and PM10 now, from the " +
                        "nearest station with a fresh reading. GIOŚ covers Poland only; elsewhere, or when no station nearby " +
                        "has a fresh reading, the app shows the CAMS model value instead.")
                    Bullet("Open-Meteo", "Weather and the 12 h forecast (temperature, rain, wind gusts, storms), free and without an account.")
                    Bullet("Copernicus CAMS", "The European air-quality forecast. It is a model and often misses local smog, so the app " +
                        "scales it by how far it is from the live GIOŚ reading (at most ×0.5 – ×2).")
                    Bullet("Scales", "Dyson tiers as in the MyDyson app (Good → Hazardous), the WHO 2021 guidelines, and the " +
                        "Polish air quality index IJP (0 Very good – 6 Hazardous) on the Outside tab and in reports.")
                }
                GuideCard(Icons.Rounded.AutoGraph, "Reading the charts", "P95, spikes, weekly bars, inside vs outside", open == "charts", { toggle("charts") }) {
                    SubTitle("Min · avg · P95 · max")
                    P95Drawing()
                    Para("P95 is the 95th percentile: 95 % of readings were at or below it. One short burst (a candle, " +
                        "opening the oven) sets the max but can't move P95, so P95 shows how bad the air usually got at its worst.")
                    SubTitle("Spikes and their suspected cause")
                    SpikeDrawing()
                    Para("A spike is a stretch where a sensor stayed above your limit (Settings → Alert thresholds) for at least " +
                        "2 readings. The app then guesses a cause from what else changed: your own note first; cooking when " +
                        "VOC and PM2.5 rise together; cleaning when PM10 rises much more than PM2.5 (coarse dust); an open " +
                        "window when the temperature drops fast with humidity or VOC; sprays when only VOC jumps. " +
                        "It is a guess, so it says \"suspected\".")
                    SubTitle("Weekly report: typical levels")
                    WeeklyBarDrawing()
                    Para("The dot is the median: half the week was below it, so it is a typical moment. The bar ends at P95, " +
                        "the bad moments. The dashed line is your limit. Green: even P95 stays under it; amber: only the " +
                        "peaks cross it; red: the air was above it more than half the time.")
                    SubTitle("Outside: house vs weather")
                    HouseVsSkyDrawing()
                    Para("The house is your indoor air, the other shape is outside. Its form is the weather (sun, cloud, drop, " +
                        "flake, burst for a storm). Both are coloured by the IJP class of their PM2.5, so you see at a glance " +
                        "which side is cleaner — and whether airing would help.")
                    SubTitle("The rest, in short")
                    Bullet("Severity · 6 h (Now)", "The worst sensor at each moment on the Dyson scale: 0–1 Good, 1–2 Moderate, " +
                        "2–3 Bad and so on. The higher the line, the worse the air.")
                    Bullet("Time in air quality class (Reports)", "The share of the day each Dyson tier (or IJP class) lasted.")
                    Bullet("Main pollutant (Reports)", "Which sensor was the worst one most often.")
                    Bullet("Daily PM2.5 (Month)", "One square per day, coloured by that day's average PM2.5. Tap a day to open it.")
                    Bullet("Daily rhythm (Month)", "Weekday × hour: the average of the chosen sensor at each hour of each " +
                        "weekday, so regular habits (cooking, airing) show up as stripes.")
                }
                GuideCard(Icons.Rounded.MenuBook, "Glossary", null, open == "glossary", { toggle("glossary") }) {
                    Bullet("P95", "95th percentile: 95 % of readings were at or below it.")
                    Bullet("Median", "The middle reading: half were lower, half higher. Unlike the average, a few peaks barely move it.")
                    Bullet("PM2.5 / PM10", "Particles smaller than 2.5 / 10 micrometres (smoke, smog / dust, pollen), in µg/m³.")
                    Bullet("VOC", "Volatile organic compounds (cooking, cleaning products, paint), Dyson's 0–10 index.")
                    Bullet("NO₂", "Nitrogen dioxide (gas stove, traffic), Dyson's 0–10 index.")
                    Bullet("HCHO", "Formaldehyde (furniture, glues), in mg/m³.")
                    Bullet("Tier", "Dyson's air quality class: Good, Moderate, Bad, Very bad, Extremely poor, Hazardous.")
                    Bullet("IJP", "Indeks Jakości Powietrza, the Polish air quality index from 0 (Very good) to 6 (Hazardous).")
                }
                GuideCard(Icons.Rounded.Build, "Predictions", "Filter, water tank, deep clean", open == "predict", { toggle("predict") }) {
                    Bullet("Filter", "The purifier reports filter life in 1 % steps. The app measures how many running hours " +
                        "one step takes on your purifier and extends that; before the first step it uses Dyson's rated " +
                        "4,380 running hours.")
                    Bullet("Water tank", "From full refill → empty cycles the app learns how many hours of misting one tank " +
                        "lasts (24 h until it has seen one), then divides what is left by how much it misted in the last " +
                        "24 h. It shows a part of the day, not an exact time, because it is a prediction.")
                    Bullet("Deep clean", "The purifier counts down misting hours to its next deep clean; the app turns that " +
                        "into a date using how many hours a day it has misted since the last deep clean.")
                    Para("Tap a prediction card on the State tab to see how it is worked out, with your own numbers.")
                }
                GuideCard(Icons.Rounded.Link, "Data sources", "Websites of everything the app uses", open == "links", { toggle("links") }) {
                    SourceLink("GIOŚ — outdoor air & IJP index", "powietrze.gios.gov.pl", "https://powietrze.gios.gov.pl/pjp/home")
                    SourceLink("Open-Meteo — weather forecast", "open-meteo.com", "https://open-meteo.com")
                    SourceLink("Open-Meteo — air-quality forecast", "open-meteo.com/en/docs/air-quality-api", "https://open-meteo.com/en/docs/air-quality-api")
                    SourceLink("Copernicus CAMS — European air-quality model", "atmosphere.copernicus.eu", "https://atmosphere.copernicus.eu")
                    SourceLink("WHO global air quality guidelines (2021)", "who.int", "https://www.who.int/publications/i/item/9789240034228")
                    SourceLink("MQTT — the purifier's protocol", "mqtt.org", "https://mqtt.org")
                    SourceLink("libdyson-rest — Dyson account login in setup.py", "pypi.org/project/libdyson-rest", "https://pypi.org/project/libdyson-rest/")
                    SourceLink("Tailscale — private network", "tailscale.com", "https://tailscale.com")
                    SourceLink("ntfy — push notifications", "ntfy.sh", "https://ntfy.sh")
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// --- Building blocks ---------------------------------------------------------------------------

@Composable
private fun GuideCard(
    icon: ImageVector, title: String, subtitle: String?, expanded: Boolean, onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val arrowTurn by animateFloatAsState(if (expanded) 180f else 0f, motion.defaultSpatialSpec(), label = "arrow")
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).clickable(onClick = onToggle).padding(18.dp),
        ) {
            Box(
                Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ExpandMore, contentDescription = if (expanded) "Collapse" else "Expand", modifier = Modifier.rotate(arrowTurn))
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@Composable
private fun Para(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Para(text: AnnotatedString) = Text(text, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun SourceLink(title: String, host: String, url: String) {
    val uriHandler = LocalUriHandler.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { uriHandler.openUri(url) }
            .padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Opens in browser",
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SubTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun Bullet(title: String, text: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A light frame around a drawing, so it reads as "an example", not as live data. */
@Composable
private fun Example(label: String? = "EXAMPLE", content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (label != null) Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun Legend(color: Color, text: String, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(18.dp).height(10.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 3.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null)
        }
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
    }
}

private fun DrawScope.dashedH(color: Color, y: Float) = drawLine(color, Offset(0f, y), Offset(size.width, y),
    strokeWidth = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))

private fun DrawScope.linePath(values: List<Double>, yMax: Double): Path = Path().apply {
    values.forEachIndexed { i, v ->
        val x = i * size.width / (values.size - 1)
        val y = size.height * (1 - (v / yMax).toFloat())
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

// --- Drawings (fixed sample data) --------------------------------------------------------------

@Composable
private fun PipelineDrawing() {
    Example(label = null) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
            PipeStep(Icons.Rounded.Air, "Purifier", "MQTT", Modifier.weight(1f))
            PipeArrow()
            PipeStep(Icons.Rounded.Router, "Collector", "every min", Modifier.weight(1f))
            PipeArrow()
            PipeStep(Icons.Rounded.VpnLock, "Tailscale", "private", Modifier.weight(1f))
            PipeArrow()
            PipeStep(Icons.Rounded.PhoneAndroid, "This phone", "local copy", Modifier.weight(1f))
        }
    }
}

@Composable
private fun PipeStep(icon: ImageVector, title: String, note: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(24.dp))
        }
        Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp))
        Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PipeArrow() = Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null,
    tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 12.dp).size(18.dp))

// A quiet day around 8 µg/m³ with one single-reading burst to 46.
private val P95_SAMPLE = listOf(7.0, 8.0, 7.5, 9.0, 8.5, 10.0, 9.0, 8.0, 11.0, 12.5, 11.0, 9.5, 8.0, 7.5, 46.0, 9.0, 8.5,
    10.0, 13.0, 15.0, 14.0, 12.0, 10.5, 9.0, 8.0, 7.5, 8.5, 9.0, 10.0, 9.5, 8.0, 7.0, 7.5, 8.0, 9.0, 11.5, 10.0, 9.0, 8.5, 8.0)

@Composable
private fun P95Drawing() {
    val sorted = P95_SAMPLE.sorted()
    val p95 = sorted[((sorted.size - 1) * 0.95).roundToInt()]   // same rule as the Charts stats
    val avg = P95_SAMPLE.average()
    val max = sorted.last()
    val line = MaterialTheme.colorScheme.primary
    val p95Color = MaterialTheme.colorScheme.tertiary
    val avgColor = MaterialTheme.colorScheme.outline
    val maxColor = MaterialTheme.colorScheme.error
    Example {
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val yMax = max * 1.1
            drawPath(linePath(P95_SAMPLE, yMax), line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            dashedH(avgColor, size.height * (1 - (avg / yMax).toFloat()))
            dashedH(p95Color, size.height * (1 - (p95 / yMax).toFloat()))
            val iMax = P95_SAMPLE.indexOf(max)
            drawCircle(maxColor, 5.dp.toPx(), Offset(iMax * size.width / (P95_SAMPLE.size - 1), size.height * (1 - (max / yMax).toFloat())))
        }
        Legend(maxColor, "max %.0f — one short burst".format(max))
        Legend(p95Color, "P95 %.0f — the usual worst".format(p95), dashed = true)
        Legend(avgColor, "avg %.0f".format(avg), dashed = true)
    }
}

// PM2.5 rises above a limit of 15 for a while (cooking), then falls back.
private val SPIKE_SAMPLE = listOf(6.0, 6.5, 7.0, 6.5, 7.0, 9.0, 14.0, 22.0, 31.0, 36.0, 34.0, 29.0, 24.0, 19.0, 15.5, 12.0,
    9.5, 8.0, 7.0, 6.5, 6.0, 6.5, 6.0)
private const val SPIKE_LIMIT = 15.0

@Composable
private fun SpikeDrawing() {
    val line = MaterialTheme.colorScheme.primary
    val limitColor = MaterialTheme.colorScheme.onSurfaceVariant
    val above = MaterialTheme.colorScheme.error
    Example {
        Canvas(Modifier.fillMaxWidth().height(100.dp)) {
            val yMax = SPIKE_SAMPLE.max() * 1.15
            val step = size.width / (SPIKE_SAMPLE.size - 1)
            // Shade the readings above the limit: that stretch is the spike.
            SPIKE_SAMPLE.forEachIndexed { i, v ->
                if (v > SPIKE_LIMIT) drawRect(above.copy(alpha = 0.16f), Offset(i * step - step / 2, 0f),
                    androidx.compose.ui.geometry.Size(step, size.height))
            }
            dashedH(limitColor, size.height * (1 - (SPIKE_LIMIT / yMax).toFloat()))
            drawPath(linePath(SPIKE_SAMPLE, yMax), line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        Legend(limitColor, "your PM2.5 limit (Settings)", dashed = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 18.dp, height = 12.dp).background(above.copy(alpha = 0.3f), RoundedCornerShape(3.dp)))
            Text("above the limit → one spike", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Icon(Icons.Rounded.Restaurant, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(16.dp))
            Text("Cooking (suspected): VOC rose too", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun WeeklyBarDrawing() {
    Example {
        // median, P95 with a limit of 15: green / amber / red, same colour rule as the weekly report.
        WeeklyBar("Clean week", 5.0, 11.0, Color(0xFF22C55E))
        WeeklyBar("Peaks only", 8.0, 24.0, Color(0xFFF59E0B))
        WeeklyBar("Mostly above", 19.0, 32.0, Color(0xFFEF4444))
        Legend(MaterialTheme.colorScheme.onSurfaceVariant, "limit 15 · ● median → bar end P95", dashed = true)
    }
}

@Composable
private fun WeeklyBar(label: String, median: Double, p95: Double, color: Color) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val dot = MaterialTheme.colorScheme.onSurface
    val limitColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(96.dp))
        Canvas(Modifier.weight(1f).height(22.dp)) {
            val scaleMax = 40.0
            fun x(v: Double) = (v / scaleMax).toFloat() * size.width
            val cy = size.height / 2
            drawLine(track, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(color, Offset(x(median), cy), Offset(x(p95), cy), strokeWidth = 10.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(dot, radius = 5.dp.toPx(), center = Offset(x(median), cy))
            drawLine(limitColor, Offset(x(15.0), 0f), Offset(x(15.0), size.height), strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
        }
    }
}

@Composable
private fun HouseVsSkyDrawing() {
    val inside = 6.0
    val outside = 48.0
    Example {
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            HouseTile(ijpTileColor(inside), Modifier.size(104.dp)) { ShapeLabel(Icons.Rounded.Home, inside) }
            SkyTile(SkyShape.CLOUD, ijpTileColor(outside), Modifier.size(104.dp)) { ShapeLabel(Icons.Rounded.Cloud, outside) }
        }
        Text("Inside ${ijpLabel(inside)}, outside ${ijpLabel(outside)}: airing now would make the air worse.",
            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

private fun ijpLabel(pm25: Double): String = IJP_LEVELS[ijpClassPm25(pm25)].label.substringAfter("· ").lowercase()

private fun ijpTileColor(pm25: Double): Color = hexColor(IJP_LEVELS[ijpClassPm25(pm25)].color)

@Composable
private fun ShapeLabel(icon: ImageVector, pm25: Double) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text("%.0f".format(pm25), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = Color.White)
        Text("µg/m³", style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}
