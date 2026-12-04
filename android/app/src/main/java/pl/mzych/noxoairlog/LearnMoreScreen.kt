package pl.mzych.noxoairlog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.mzych.noxoairlog.data.AppSettings
import pl.mzych.noxoairlog.data.CauseKind
import pl.mzych.noxoairlog.data.ThemeMode
import pl.mzych.noxoairlog.data.CausedSpike
import pl.mzych.noxoairlog.data.Episode
import pl.mzych.noxoairlog.data.QuickTile
import pl.mzych.noxoairlog.data.SpikeCause
import pl.mzych.noxoairlog.data.SpikeEvent
import pl.mzych.noxoairlog.data.TileContent
import pl.mzych.noxoairlog.data.TileTarget
import kotlin.math.sin

private const val CARDS = 5
private val GOOD = Color(0xFF22C55E)

/**
 * "What's inside": 5 cards, swiped right, showing what Noxo AirLog adds. Visuals are the app's own
 * components with sample data. [onSetUp] = "Set up" on the last card or "Skip" in the corner.
 * Reopened from Settings → About with [collectorSet] = true, they read "Done" / "Close" and call [onClose]
 * instead, so a configured user is not sent into the setup guide.
 */
@Composable
fun LearnMoreScreen(
    onSetUp: () -> Unit,
    modifier: Modifier = Modifier,
    collectorSet: Boolean = false,
    onClose: () -> Unit = onSetUp,
    onTryDemo: (() -> Unit)? = null,   // null = no demo button (a collector or the demo is already on)
) {
    val finish = if (collectorSet) onClose else onSetUp
    val pager = rememberPagerState { CARDS }
    val scope = rememberCoroutineScope()
    Surface(modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Text("What's inside", style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp).weight(1f))
                TextButton(onClick = finish) { Text(if (collectorSet) "Close" else "Skip") }
            }
            HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
                when (page) {
                    0 -> FeatureCard(Icons.Rounded.ShowChart, "Your whole history, made clear",
                        "A reading every minute, kept for as long as your collector runs — weeks, months, years. " +
                            "Charts, and daily, weekly and monthly reports that compare each period with the one " +
                            "before and pick out what mattered.") { HistoryVisual() }
                    1 -> FeatureCard(Icons.Rounded.Bolt, "Know why the air changed",
                        "Every spike gets a suspected cause — cooking, cleaning, an open window, sprays. Indoor air " +
                            "is compared with the nearest outdoor station, with the best time to air the flat.") { SpikesVisual() }
                    2 -> FeatureCard(Icons.Rounded.Build, "Ahead of every refill",
                        "When to replace the filter, when the water tank runs out, when the deep clean is due — worked " +
                            "out from how you really use the purifier. The collector sends notifications even when " +
                            "the app is closed.") { TilesVisual() }
                    3 -> FeatureCard(Icons.Rounded.Shield, "Privacy first, open source",
                        "Your Dyson password is sent only to Dyson, once, during setup — it is never saved. After " +
                            "that everything stays on your home network: no Noxo AirLog server, no analytics. " +
                            "Optional notifications go through ntfy.sh under a private topic. All the code is on " +
                            "GitHub (MIT licence).") { PrivacyVisual() }
                    else -> FeatureCard(Icons.Rounded.AutoAwesome, "Made for your phone, your way",
                        "Material 3 Expressive with colours from your wallpaper and a dark theme. Your own alert " +
                            "limits (with WHO guidance), your own Quick tiles. The collector runs on an old phone, " +
                            "a Raspberry Pi or a computer.") { YourWayVisual(finish, if (collectorSet) "Done" else "Set up", onTryDemo) }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    repeat(CARDS) { i ->
                        val on = i == pager.currentPage
                        Box(Modifier.size(if (on) 10.dp else 8.dp).background(
                            if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    }
                }
                if (pager.currentPage < CARDS - 1) {
                    Button(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) {
                        Text("Next")
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null,
                            modifier = Modifier.padding(start = 6.dp).size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureCard(icon: ImageVector, title: String, text: String, visual: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(56.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(30.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(text, style = MaterialTheme.typography.bodyLarge)
        visual()
    }
}

/** A light frame around a sample, so it reads as "this is a piece of the app". */
@Composable
private fun SampleFrame(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

// --- Card visuals (sample data) ------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryVisual() {
    val series = remember {
        List(72) { i -> 7.0 + 3 * sin(i / 6.0) + if (i in 40..46) 14.0 - 2 * (i - 40) else 0.0 }
    }
    SampleFrame {
        Text("PM2.5 · last 3 days", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Sparkline(series, MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth().height(90.dp), guide = 15.0)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(progress = { 0.97f }, color = GOOD, modifier = Modifier.size(72.dp))
                Text("97%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text("Good day", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("of the time in Dyson's Good tier", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SpikesVisual() {
    val now = System.currentTimeMillis() / 1000
    val items = remember(now / 600) {
        fun ev(members: List<Episode>, ongoing: Boolean) =
            SpikeEvent(members, members.first(), members.minOf { it.start }, members.maxOf { it.end }, ongoing)
        listOf(
            CausedSpike(ev(listOf(Episode("pm25", now - 1500, now - 300, 38.0, now, ongoing = true)), ongoing = true),
                SpikeCause(CauseKind.WINDOW)),
            CausedSpike(ev(listOf(
                Episode("pm25", now - 6 * 3600, now - 5 * 3600 - 1800, 41.0, now - 5 * 3600, ongoing = false),
                Episode("voc", now - 6 * 3600 + 300, now - 5 * 3600 - 1500, 4.3, now - 5 * 3600 + 120, ongoing = false),
            ), ongoing = false), SpikeCause(CauseKind.COOKING)),
        )
    }
    SpikesCard(items = items, rangeLabel = "24 h", selected = null, newestT = now, onSelect = {})
}

@Composable
private fun TilesVisual() {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            QuickTile.WATER to TileContent("~6 h", "Water tank", false, null, TileTarget.STATE),
            QuickTile.FILTER to TileContent("8 %", "Filter", true, null, TileTarget.STATE),
            QuickTile.DEEP_CLEAN to TileContent("20 d", "Deep clean", false, null, TileTarget.STATE),
        ).forEach { (tile, content) ->
            QuickTileCard(tile, content, onClick = null, modifier = Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun PrivacyVisual() {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .border(1.5.dp, scheme.outlineVariant, RoundedCornerShape(20.dp)).padding(12.dp),
        ) {
            Icon(Icons.Rounded.Cloud, contentDescription = null, tint = scheme.outline, modifier = Modifier.size(28.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text("Dyson account", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("only once, during setup", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        Column(
            Modifier.fillMaxWidth().background(scheme.secondaryContainer, RoundedCornerShape(28.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Home, contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
                Text("Your home", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = scheme.onSecondaryContainer, modifier = Modifier.padding(start = 8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                Node(Icons.Rounded.Air, "Purifier")
                Arrow()
                Node(Icons.Rounded.Router, "Collector")
                Arrow()
                Node(Icons.Rounded.PhoneAndroid, "Your phone")
            }
        }
    }
}

@Composable
private fun Node(icon: ImageVector, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.surface, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Arrow() {
    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null,
        tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
}

@Composable
private fun YourWayVisual(onFinish: () -> Unit, finishLabel: String, onTryDemo: (() -> Unit)?) {
    SampleFrame {
        Text("Theme", style = MaterialTheme.typography.titleSmall)
        // The real setting: tap to see the whole app switch (also kept, like in Settings → General).
        SegmentedChoice(
            options = ThemeMode.entries,
            selected = AppSettings.themeMode,
            label = { it.label },
            onSelect = AppSettings::updateThemeMode,
        )
        Text("Tap to try it — you can change it later in Settings.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Your limits", style = MaterialTheme.typography.titleSmall)
        listOf("PM2.5" to "15 µg/m³ · WHO 24 h", "PM10" to "45 µg/m³ · WHO 24 h", "HCHO" to "0.1 mg/m³ · WHO indoor").forEach { (k, v) ->
            Row(Modifier.fillMaxWidth()) {
                Text(k, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.35f))
                Text(v, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.65f))
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    Button(onClick = onFinish, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(finishLabel) }
    if (onTryDemo != null) {
        Text(
            "Not convinced yet? Look around with two weeks of sample data from a real purifier.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
        OutlinedButton(onClick = onTryDemo, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Try the demo") }
    }
}
