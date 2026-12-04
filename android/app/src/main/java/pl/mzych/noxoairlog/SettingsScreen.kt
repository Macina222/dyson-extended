package pl.mzych.noxoairlog

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Info
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import pl.mzych.noxoairlog.data.CheckResult
import pl.mzych.noxoairlog.data.CheckStatus
import pl.mzych.noxoairlog.data.runDiagnose
import pl.mzych.noxoairlog.data.LatestRelease
import pl.mzych.noxoairlog.data.fetchLatestRelease
import pl.mzych.noxoairlog.data.isNewerVersion
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlinx.coroutines.delay
import pl.mzych.noxoairlog.data.AppSettings
import pl.mzych.noxoairlog.data.normalizeCollectorUrl
import pl.mzych.noxoairlog.data.HistoryStore
import pl.mzych.noxoairlog.data.ThemeMode
import pl.mzych.noxoairlog.data.StepId
import pl.mzych.noxoairlog.data.testCollector
import kotlin.math.roundToInt

private val OK = Color(0xFF22C55E)
private val BAD = Color(0xFFEF4444)
private val WARN = Color(0xFFF59E0B)

/** Labels + units of the alert thresholds, in display order. */
private val THRESHOLD_FIELDS = listOf(
    Triple("pm25", "PM2.5", "µg/m³"),
    Triple("pm10", "PM10", "µg/m³"),
    Triple("voc", "VOC", "index"),
    Triple("nox", "NO₂", "index"),
    Triple("hcho", "HCHO", "mg/m³"),
)

/** The two pages behind the gear button. */
private enum class SettingsPage(val label: String) { SETTINGS("Settings"), ABOUT("About") }

/** Full-page Settings, opened from the gear button in the top-right corner. Changes save at once. */
@Composable
fun SettingsScreen(
    nowModel: NowModel,
    onBack: () -> Unit,
    onEditQuickTiles: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenGuideStep: (StepId) -> Unit,
    onOpenWhatsInside: () -> Unit,
    onOpenDataGuide: () -> Unit,
    onExitDemo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableStateOf(SettingsPage.SETTINGS) }
    Surface(modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            if (AppSettings.demoMode) DemoBanner(onExitDemo)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                ScreenTitle(page.label, Modifier.padding(start = 4.dp))
            }
            SegmentedChoice(
                options = SettingsPage.entries,
                selected = page,
                label = { it.label },
                onSelect = { page = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            // Each page keeps its own scroll position.
            val settingsScroll = rememberScrollState()
            // Advanced is folded by default; "Enter address" unfolds it and scrolls to the collector address.
            var advancedOpen by rememberSaveable { mutableStateOf(false) }
            val collectorCard = remember { BringIntoViewRequester() }
            val scope = rememberCoroutineScope()
            val aboutScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()   // keep the focused field above the keyboard
                    .verticalScroll(if (page == SettingsPage.SETTINGS) settingsScroll else aboutScroll)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (page == SettingsPage.ABOUT) {
                    AboutSection(onOpenWhatsInside, onOpenDataGuide)
                    CreditsSection()
                    Spacer(Modifier.height(16.dp))
                    return@Column
                }
                if (!AppSettings.collectorSet) {
                    ReminderCard(Icons.Rounded.Router, "Collector not set up",
                        "Enter your collector's address to see your purifier's data.",
                        "Set up collector", onOpenGuide,
                        "Enter address", {
                            advancedOpen = true
                            scope.launch {
                                delay(400)   // let Advanced unfold first
                                collectorCard.bringIntoView()
                            }
                        })
                }
                // Optional guide steps skipped during setup.
                if (StepId.NOTIFY.name in AppSettings.pendingSteps) {
                    ReminderCard(Icons.Rounded.Notifications, "Notifications not set up",
                        "Get notified about an empty water tank, pollution episodes and good times to air the flat.",
                        "Do it now", { onOpenGuideStep(StepId.NOTIFY) },
                        "Dismiss", { AppSettings.setStepPending(StepId.NOTIFY.name, false) })
                }
                if (StepId.HOME_LOCATION.name in AppSettings.pendingSteps) {
                    ReminderCard(Icons.Rounded.Home, "Home location not set",
                        "The Outside tab uses Warsaw until you set your own place.",
                        "Do it now", { onOpenGuideStep(StepId.HOME_LOCATION) },
                        "Dismiss", { AppSettings.setStepPending(StepId.HOME_LOCATION.name, false) })
                }
                GeneralSection(onEditQuickTiles)
                RoomSection()
                ComfortSection()
                ThresholdSection()
                OutlinedButton(
                    onClick = { AppSettings.resetToDefaults() },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Reset to defaults", modifier = Modifier.padding(start = 8.dp))
                }
                HomeLocationSection()
                AdvancedSection(nowModel, advancedOpen, { advancedOpen = it }, collectorCard, onOpenGuide)
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Rounded card with an icon + title on top. */
@Composable
private fun SettingsCard(icon: ImageVector, title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
            }
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

// --- Setup needed ------------------------------------------------------------------------------

/** Top of Settings: something not set up yet (collector, or a skipped guide step) + two actions. */
@Composable
private fun ReminderCard(
    icon: ImageVector, title: String, text: String,
    primary: String, onPrimary: () -> Unit,
    secondary: String, onSecondary: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp))
            }
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPrimary) { Text(primary) }
                OutlinedButton(onClick = onSecondary) { Text(secondary) }
            }
        }
    }
}

// --- General -----------------------------------------------------------------------------------

@Composable
private fun GeneralSection(onEditQuickTiles: () -> Unit) {
    SettingsCard(Icons.Rounded.Tune, "General") {
        Text("Theme", style = MaterialTheme.typography.titleSmall)
        SegmentedChoice(
            options = ThemeMode.entries,
            selected = AppSettings.themeMode,
            label = { it.label },
            onSelect = AppSettings::updateThemeMode,
        )
        Text("Default chart range", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        SegmentedChoice(
            options = ChartRange.entries,
            selected = ChartRange.fromKey(AppSettings.defaultChartRange),
            label = { it.label },
            onSelect = { AppSettings.updateDefaultChartRange(it.name) },
        )
        Text("Charts opens with this range.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Quick tiles", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Show Quick Tiles on Now", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = AppSettings.quickTilesVisible, onCheckedChange = AppSettings::updateQuickTilesVisible)
        }
        OutlinedButton(onClick = onEditQuickTiles) {
            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Edit Quick Tiles", modifier = Modifier.padding(start = 8.dp))
        }
    }
}

// --- Home location (for the Tips tab) ----------------------------------------------------------

@Composable
private fun HomeLocationSection() {
    SettingsCard(Icons.Rounded.Home, "Home location", "Outdoor air and weather on the Outside tab are for this place.") {
        HomeLocationPicker()
        OutlinedButton(enabled = !AppSettings.homeIsDefault, onClick = AppSettings::resetHomeLocation) {
            Text("Reset to default (Warsaw)")
        }
    }
}

// --- About -------------------------------------------------------------------------------------

private const val GITHUB_URL = "https://github.com/Macina222/noxo-airlog"
const val FEEDBACK_URL = "$GITHUB_URL/issues/new/choose" // GitHub's form picker (.github/ISSUE_TEMPLATE)

@Composable
private fun AboutSection(onOpenWhatsInside: () -> Unit, onOpenDataGuide: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    // Version from the app's build settings (versionName in app/build.gradle.kts).
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Air, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(36.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Noxo AirLog", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Made with ♥ from Poland", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Version $version", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            // The same 5 cards as on the Welcome screen.
            AboutButton(Icons.Rounded.AutoAwesome, "What's inside", onClick = onOpenWhatsInside)
            AboutButton(Icons.Rounded.Sensors, "About the data", onClick = onOpenDataGuide)
            AboutButton(Icons.Rounded.Code, "Source code on GitHub", external = true) { uriHandler.openUri(GITHUB_URL) }
            AboutButton(Icons.Rounded.Feedback, "Send feedback", external = true) { uriHandler.openUri(FEEDBACK_URL) }
            UpdateCheck(version)
            Text("Feedback opens a short form on GitHub (needs a free GitHub account).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center)
            Text(
                "Live air quality, history and reports for Dyson purifiers (now: Purifier Humidify+Cool " +
                    "Formaldehyde PH04). Hobby project, not affiliated with Dyson.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** "Check for updates": asks GitHub for the newest release, offers its page when it is newer. */
@Composable
private fun UpdateCheck(version: String) {
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var newer by remember { mutableStateOf<LatestRelease?>(null) }
    val current = newer
    if (current != null) {
        AboutButton(Icons.Rounded.CloudDownload, "Get version ${current.version}", external = true) {
            uriHandler.openUri(current.url)
        }
    } else {
        AboutButton(Icons.Rounded.Refresh, if (checking) "Checking…" else "Check for updates") {
            if (checking) return@AboutButton
            checking = true
            scope.launch {
                runCatching { fetchLatestRelease() }
                    .onSuccess { r ->
                        if (isNewerVersion(r.version, version)) newer = r
                        status = if (isNewerVersion(r.version, version)) "Version ${r.version} is available."
                        else "You're up to date."
                    }
                    .onFailure { e ->
                        // 404 = no release published yet
                        status = if (e is java.io.FileNotFoundException) "You're up to date."
                        else "Couldn't reach GitHub. Check your internet connection."
                    }
                checking = false
            }
        }
    }
    status?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun AboutButton(icon: ImageVector, label: String, external: Boolean = false, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(label, modifier = Modifier.padding(start = 8.dp, end = 6.dp))
        if (external) Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Opens in browser", modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun CreditsSection() {
    SettingsCard(Icons.Rounded.Code, "Built with") {
        Text(
            "Kotlin, Jetpack Compose and Material 3 Expressive · Material Symbols icons (Apache 2.0) · " +
                "Google Sans Flex font (SIL Open Font License).",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

// --- Advanced (collapsed by default) -----------------------------------------------------------

@Composable
private fun AdvancedSection(
    nowModel: NowModel,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    collectorCard: BringIntoViewRequester,
    onOpenGuide: () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val arrowTurn by animateFloatAsState(if (expanded) 180f else 0f, motion.defaultSpatialSpec(), label = "arrow")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .clickable { onExpandedChange(!expanded) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(Icons.Rounded.Build, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp))
            Text("Advanced", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp).weight(1f))
            Icon(Icons.Rounded.ExpandMore, contentDescription = if (expanded) "Collapse" else "Expand",
                modifier = Modifier.rotate(arrowTurn))
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.bringIntoViewRequester(collectorCard)) { CollectorSection(nowModel, onOpenGuide) }
                DiagnoseSection()
            }
        }
    }
}

// --- Diagnose setup ----------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiagnoseSection() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<CheckResult>?>(null) }

    SettingsCard(Icons.Rounded.HealthAndSafety, "Diagnose setup",
        "Checks every link from this phone to the purifier.") {
        FilledTonalButton(
            enabled = !running,
            onClick = {
                scope.launch {
                    running = true
                    results = runDiagnose(context)
                    running = false
                }
            },
        ) {
            if (running) LoadingIndicator(Modifier.size(20.dp))
            Text(if (running) "Checking…" else if (results == null) "Run diagnose" else "Run again",
                modifier = Modifier.padding(start = if (running) 8.dp else 0.dp))
        }
        results?.forEach { CheckRow(it) }
    }
}

@Composable
private fun CheckRow(r: CheckResult) {
    val (icon, color) = when (r.status) {
        CheckStatus.OK -> Icons.Rounded.CheckCircle to OK
        CheckStatus.WARN -> Icons.Rounded.Warning to WARN
        CheckStatus.FAIL -> Icons.Rounded.Error to BAD
        CheckStatus.SKIP -> Icons.Rounded.RemoveCircleOutline to MaterialTheme.colorScheme.outline
    }
    Row(Modifier.padding(top = 6.dp)) {
        Icon(icon, contentDescription = r.status.name, tint = color, modifier = Modifier.size(20.dp).padding(top = 2.dp))
        Column(Modifier.padding(start = 10.dp)) {
            Text(r.name, style = MaterialTheme.typography.titleSmall)
            Text(r.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            r.fix?.let {
                Text("→ $it", style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

// --- Collector ---------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CollectorSection(nowModel: NowModel, onOpenGuide: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    // Follows the saved address, so a change made in the setup guide (opened from here) shows up at once.
    var url by remember(AppSettings.collectorUrl) { mutableStateOf(AppSettings.collectorUrl) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var redownloading by remember { mutableStateOf(false) }
    var historyCount by remember { mutableStateOf<Int?>(null) }

    androidx.compose.runtime.LaunchedEffect(Unit) { historyCount = HistoryStore.readings(context).size }

    SettingsCard(Icons.Rounded.Router, "Collector", "The always-on device that logs the purifier (phone, Raspberry Pi or computer).") {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it; testResult = null },
            label = { Text("Address") },
            placeholder = { Text("100.x.y.z") },
            supportingText = { Text("Tailscale IP or name (…ts.net), or a home-network address. http:// and the collector's port 8000 are added for you.") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                enabled = !testing,
                onClick = {
                    scope.launch {
                        testing = true
                        testResult = runCatching { testCollector(normalizeCollectorUrl(url)) }.fold(
                            onSuccess = { true to "Connected · last reading ${it.ageSeconds} s ago" },
                            onFailure = { false to (it.message ?: it.javaClass.simpleName) },
                        )
                        testing = false
                    }
                },
            ) { Text("Test connection") }
            Button(
                enabled = normalizeCollectorUrl(url) != AppSettings.collectorUrl,
                onClick = {
                    AppSettings.updateCollectorUrl(url)
                    url = AppSettings.collectorUrl   // show it as saved (with http://)
                    nowModel.retry()   // fetch from the new address right away
                },
            ) { Text("Save") }
            if (testing) LoadingIndicator(Modifier.size(32.dp))
        }
        testResult?.let { (ok, msg) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error, contentDescription = null,
                    tint = if (ok) OK else BAD, modifier = Modifier.size(18.dp))
                Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp))
            }
        }

        TextButton(onClick = onOpenGuide) { Text("Setup guide") }

        // Collector phone battery, from the last /api/now.
        val d = nowModel.data
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Text(
                when {
                    d == null -> "Collector battery: —"
                    d.collectorBatteryPct == null -> "Collector battery: unknown"
                    else -> "Collector battery: ${d.collectorBatteryPct}%" +
                        if (d.collectorPlugged == true) " · charging" else " · on battery"
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 6.dp),
            )
        }

        // Local copy of the history (Charts + maintenance predictions).
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CloudDownload, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Text(
                "Stored on this phone: " + (historyCount?.let { "%,d readings".format(it) } ?: "…"),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 6.dp).weight(1f),
            )
        }
        OutlinedButton(
            enabled = !redownloading,
            onClick = {
                scope.launch {
                    redownloading = true
                    runCatching {
                        HistoryStore.clear(context)
                        HistoryStore.sync(context) { historyCount = it }
                    }
                    historyCount = HistoryStore.readings(context).size
                    redownloading = false
                    nowModel.refresh()   // recompute predictions from the fresh copy
                }
            },
        ) {
            if (redownloading) LoadingIndicator(Modifier.size(20.dp))
            Text(if (redownloading) "Downloading…" else "Re-download history",
                modifier = Modifier.padding(start = if (redownloading) 8.dp else 0.dp))
        }
    }
}

// --- Room --------------------------------------------------------------------------------------

@Composable
private fun RoomSection() {
    val vol = AppSettings.roomVolumeM3
    val unknown = !AppSettings.roomVolumeKnown
    val motion = MaterialTheme.motionScheme
    SettingsCard(Icons.Rounded.MeetingRoom, "Room volume", "Used for the air-changes estimate in State.") {
        AnimatedVisibility(
            visible = !unknown,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("%.0f m³".format(vol), style = MaterialTheme.typography.headlineSmall)
                Slider(
                    value = vol.toFloat(),
                    onValueChange = { AppSettings.updateRoomVolume(it.roundToInt().toDouble()) },
                    valueRange = 10f..150f,
                )
                Text("Floor area × ceiling height, e.g. 18 m² × 2.5 m = 45 m³",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { AppSettings.updateRoomVolumeKnown(unknown) },
        ) {
            Text("I don't know my room's volume", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Switch(checked = unknown, onCheckedChange = { AppSettings.updateRoomVolumeKnown(!it) })
        }
        Text(
            if (unknown) "The \"Air changes\" card on State is hidden — it needs the room size to estimate " +
                "how many times an hour the purifier passes all the room's air through its filter."
            else "Turn this on if you're not sure: the air-changes estimate on State will be hidden " +
                "instead of showing a number based on a guessed size.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// --- Comfort -----------------------------------------------------------------------------------

@Composable
private fun ComfortSection() {
    val temp = AppSettings.tempComfort
    val hum = AppSettings.humBand
    SettingsCard(Icons.Rounded.Thermostat, "Comfort ranges", "Green zones on Now and the bands in Charts.") {
        Text("Temperature  %.1f – %.1f °C".format(temp.start, temp.endInclusive), style = MaterialTheme.typography.titleSmall)
        RangeSlider(
            value = temp.start.toFloat()..temp.endInclusive.toFloat(),
            onValueChange = { r ->
                // 0.5 °C steps
                fun half(v: Float) = (v * 2).roundToInt() / 2.0
                AppSettings.updateTempComfort(half(r.start)..half(r.endInclusive))
            },
            valueRange = 14f..30f,
        )
        Text("Healthy humidity band  %.0f – %.0f %%".format(hum.start, hum.endInclusive), style = MaterialTheme.typography.titleSmall)
        RangeSlider(
            value = hum.start.toFloat()..hum.endInclusive.toFloat(),
            onValueChange = { r -> AppSettings.updateHumBand(r.start.roundToInt().toDouble()..r.endInclusive.roundToInt().toDouble()) },
            valueRange = 20f..80f,
        )
        Text("The optimal humidity on Now follows the temperature (dew point 7–12 °C) and stays inside this band.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --- Alert thresholds --------------------------------------------------------------------------

@Composable
private fun ThresholdSection() {
    SettingsCard(Icons.Rounded.NotificationsActive, "Alert thresholds",
        "Dashed limit lines and \"Above limit\" time in Charts.") {
        THRESHOLD_FIELDS.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (key, label, unit) -> ThresholdField(key, label, unit, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        RecommendedLimitsTable()
    }
}

/** Where each default limit comes from (WHO for PM and formaldehyde, Dyson's scale for the two indexes). */
private val LIMIT_SOURCES = mapOf(
    "pm25" to "WHO 24 h guideline",
    "pm10" to "WHO 24 h guideline",
    "voc" to "Dyson: Moderate starts",
    "nox" to "Dyson: Moderate starts",
    "hcho" to "WHO indoor, 30 min",
)

/** Table of the recommended limits — the same numbers the fields start with (and "Reset to defaults" restores). */
@Composable
private fun RecommendedLimitsTable() {
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Recommended limits (WHO / Dyson)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        THRESHOLD_FIELDS.forEachIndexed { i, (key, label, unit) ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            val def = AppSettings.DEFAULT_THRESHOLDS.getValue(key)
            val changed = AppSettings.thresholds[key] != def
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(pollutantIcon(key), contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp).width(52.dp))
                Text("${formatThreshold(def)} $unit", style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.width(96.dp))
                Text(LIMIT_SOURCES.getValue(key), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                // Marks the limits you've changed from the recommendation.
                if (changed) Icon(Icons.Rounded.Edit, contentDescription = "Changed", tint = WARN, modifier = Modifier.size(14.dp))
            }
        }
        Text(
            "These are the default alert limits — new installs start with them and \"Reset to defaults\" brings them back. " +
                "✎ marks the ones you've changed. WHO's levels are set to protect everyone, including people with " +
                "asthma or other breathing problems. VOC and NO₂ are Dyson's own index (no µg/m³), so there's no WHO value for them.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Number field; saved as soon as it holds a valid positive number. */
@Composable
private fun ThresholdField(key: String, label: String, unit: String, modifier: Modifier = Modifier) {
    // The field keeps its own text while typing ("12." is fine); only a reset refills it.
    var text by remember(AppSettings.resetCount) { mutableStateOf(formatThreshold(AppSettings.thresholds.getValue(key))) }
    val value = text.replace(',', '.').toDoubleOrNull()
    val valid = value != null && value > 0
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            it.replace(',', '.').toDoubleOrNull()?.takeIf { v -> v > 0 }?.let { v -> AppSettings.updateThreshold(key, v) }
        },
        label = { Text(label) },
        suffix = { Text(unit, style = MaterialTheme.typography.bodySmall) },
        isError = !valid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

private fun formatThreshold(v: Double): String =
    if (v == v.roundToInt().toDouble()) v.roundToInt().toString() else v.toString()
