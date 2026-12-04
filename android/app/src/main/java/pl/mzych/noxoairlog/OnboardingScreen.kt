package pl.mzych.noxoairlog

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.mzych.noxoairlog.data.AppSettings
import pl.mzych.noxoairlog.data.CollectorDevice
import pl.mzych.noxoairlog.data.GuideStep
import pl.mzych.noxoairlog.data.StepId
import pl.mzych.noxoairlog.data.githubLink
import pl.mzych.noxoairlog.data.guideSteps
import pl.mzych.noxoairlog.data.normalizeCollectorUrl
import pl.mzych.noxoairlog.data.testCollector
import pl.mzych.noxoairlog.data.SUPPORTED_PURIFIERS
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.MoreHoriz

private val OK_GREEN = Color(0xFF22C55E)

// =================================================================================================
// Welcome
// =================================================================================================

/** First-run screen (fresh install only): what the app does, then What's inside / Try the demo / Get started / Skip. */
@Composable
fun WelcomeScreen(
    onLearnMore: () -> Unit,
    onSetUp: () -> Unit,
    onTryDemo: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            Box(
                Modifier.size(112.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Air, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(64.dp))
            }
            Text("Noxo AirLog", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(
                "Your purifier's air, history and maintenance — on your phone.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Feature(Icons.Rounded.Insights, "Live air quality, charts and reports")
                Feature(Icons.Rounded.Build, "Filter, water tank and deep-clean predictions")
                Feature(Icons.Rounded.Shield, "Your data stays home — no Noxo AirLog server")
            }
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = onLearnMore, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                ButtonIcon(Icons.Rounded.Search, "What's inside")
            }
            FilledTonalButton(onClick = onTryDemo, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                ButtonIcon(Icons.Rounded.Science, "Try the demo")
            }
            Button(onClick = onSetUp, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                ButtonIcon(Icons.Rounded.AutoAwesome, "Get started")
            }
            TextButton(onClick = onSkip) { Text("Skip for now") }
        }
    }
}

@Composable
private fun ButtonIcon(icon: ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    Text(text, modifier = Modifier.padding(start = 8.dp))
}

@Composable
private fun Feature(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 14.dp))
    }
}

// =================================================================================================
// Guide
// =================================================================================================

/**
 * The collector setup guide (10 steps). [step] is owned by the caller (so the back gesture can step back);
 * [onBack] = previous step or close; [onClose] = the ✕ button; [onFinished] = address saved.
 */
@Composable
fun GuideScreen(
    step: Int,
    onStep: (Int) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onFinished: () -> Unit,
    onHaveCollector: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val device = AppSettings.onboardingDevice
    val steps = guideSteps(device)
    val s = steps[step]
    Surface(modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
                Text(
                    "Step ${step + 1} of ${steps.size}" + (device?.let { " · " + (if (it.isComputer) "Computer · " else "") + it.label } ?: ""),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            LinearProgressIndicator(
                progress = { (step + 1f) / steps.size },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally { it / 4 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * dir } + fadeOut())
                },
                label = "step",
                modifier = Modifier.weight(1f),
            ) { i ->
                StepContent(steps[i], onFinished = onFinished, onHaveCollector = onHaveCollector)
            }
            if (s.optional) {
                TextButton(onClick = {
                    AppSettings.setStepPending(s.id.name, true)   // reminded at the top of Settings
                    onStep(step + 1)
                }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Skip — maybe later")
                }
            }
            if (s.id != StepId.CONNECT_APP) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f).height(48.dp)) { Text("Back") }
                    Button(
                        onClick = {
                            if (s.optional) AppSettings.setStepPending(s.id.name, false)
                            onStep(step + 1)
                        },
                        enabled = s.id != StepId.DEVICE || device != null,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text(if (s.commands.isEmpty() || s.id == StepId.DEVICE) "Next" else "Done, next") }
                }
            } else {
                OutlinedButton(onClick = onBack, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { Text("Back") }
            }
        }
    }
}

@Composable
private fun StepContent(s: GuideStep, onFinished: () -> Unit, onHaveCollector: () -> Unit) {
    val uri = LocalUriHandler.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(stepIcon(s.id), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(34.dp))
        }
        if (s.optional) {
            Text("Optional", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp))
        }
        Text(s.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(s.body, style = MaterialTheme.typography.bodyLarge)

        if (s.id == StepId.SUPPORTED) SupportedList()
        if (s.id == StepId.DEVICE) {
            DeviceChoice()
            // Already running one: straight to entering its address (the last step).
            OutlinedButton(onClick = onHaveCollector, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("I already have a collector", modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (s.id == StepId.HOME_LOCATION) HomeLocationPicker()
        if (s.commands.isNotEmpty()) {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.commands.forEach { CommandLine(it) }
                }
            }
        }
        s.note?.let { NoteBox(it, privacy = s.id == StepId.CONNECT_PURIFIER || s.id == StepId.HOME_LOCATION) }
        if (s.id == StepId.CONNECT_APP) ConnectApp(onFinished)

        TextButton(onClick = { uri.openUri(githubLink(s.anchor)) }) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("See instructions on GitHub", modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private fun stepIcon(id: StepId): ImageVector = when (id) {
    StepId.SUPPORTED -> Icons.Rounded.Air
    StepId.DEVICE -> Icons.Rounded.Router
    StepId.NEEDS -> Icons.Rounded.Checklist
    StepId.INSTALL -> Icons.Rounded.Download
    StepId.CONNECT_PURIFIER -> Icons.Rounded.Key
    StepId.RESERVE_IP -> Icons.Rounded.Lan
    StepId.START -> Icons.Rounded.PlayCircle
    StepId.NOTIFY -> Icons.Rounded.Notifications
    StepId.HOME_LOCATION -> Icons.Rounded.Home
    StepId.CONNECT_APP -> Icons.Rounded.Link
}

/** The supported models, then a "More coming soon" row. */
@Composable
private fun SupportedList() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SUPPORTED_PURIFIERS.forEach { (name, type) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer).padding(14.dp),
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("Dyson $name", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text("Product type $type", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(14.dp),
        ) {
            Icon(Icons.Rounded.MoreHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("More coming soon", style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
        }
    }
}

/** Android phone / Raspberry Pi / Computer; a computer then asks for its system (Windows / macOS / Linux). */
@Composable
private fun DeviceChoice() {
    val device = AppSettings.onboardingDevice
    // "Computer" tapped but no system picked yet: the card is selected, Next waits for the system.
    var computerPicked by rememberSaveable { mutableStateOf(device?.isComputer == true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceCard(Icons.Rounded.PhoneAndroid, CollectorDevice.PHONE.label, CollectorDevice.PHONE.hint,
            selected = device == CollectorDevice.PHONE) {
            computerPicked = false
            AppSettings.updateOnboardingDevice(CollectorDevice.PHONE)
        }
        ChoiceCard(Icons.Rounded.DeveloperBoard, CollectorDevice.PI.label, CollectorDevice.PI.hint,
            selected = device == CollectorDevice.PI) {
            computerPicked = false
            AppSettings.updateOnboardingDevice(CollectorDevice.PI)
        }
        ChoiceCard(Icons.Rounded.Computer, "Computer", "A Windows, macOS or Linux computer that stays on",
            selected = computerPicked || device?.isComputer == true) {
            if (device?.isComputer != true) {
                computerPicked = true
                AppSettings.updateOnboardingDevice(null)
            }
        }
        if (computerPicked || device?.isComputer == true) {
            Text("Which system?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(CollectorDevice.WINDOWS, CollectorDevice.MAC, CollectorDevice.LINUX).forEach { os ->
                    val on = device == os
                    if (on) {
                        Button(onClick = {}, modifier = Modifier.weight(1f)) { Text(os.label) }
                    } else {
                        OutlinedButton(onClick = { AppSettings.updateOnboardingDevice(os) }, modifier = Modifier.weight(1f)) {
                            Text(os.label)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceCard(icon: ImageVector, title: String, hint: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) scheme.primaryContainer else scheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.border(2.dp, scheme.primary, RoundedCornerShape(24.dp)) else Modifier)
            .clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(32.dp))
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = scheme.primary)
        }
    }
}

/** One command, big and monospace so it is easy to read off the phone while typing on the collector. */
@Composable
private fun CommandLine(cmd: String) {
    Text(
        cmd,
        style = MaterialTheme.typography.bodyLarge,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

@Composable
private fun NoteBox(text: String, privacy: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (privacy) scheme.tertiaryContainer else scheme.secondaryContainer, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Icon(if (privacy) Icons.Rounded.Shield else Icons.Rounded.Info, contentDescription = null,
            tint = if (privacy) scheme.onTertiaryContainer else scheme.onSecondaryContainer, modifier = Modifier.size(22.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (privacy) scheme.onTertiaryContainer else scheme.onSecondaryContainer,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

/** Last step: address, test, finish. Finish is enabled after a successful test; "Finish without testing" saves anyway. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectApp(onFinished: () -> Unit) {
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf(AppSettings.collectorUrl) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    // The address the result belongs to: a test still running for an older address must not unlock Finish.
    var testedUrl by remember { mutableStateOf<String?>(null) }
    val testedOk = result?.first == true && testedUrl == url
    fun finish() {
        AppSettings.updateCollectorUrl(url)
        AppSettings.markOnboardingSeen()
        onFinished()
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it; result = null },
            label = { Text("Collector address") },
            placeholder = { Text("100.x.y.z") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                enabled = url.isNotBlank() && !testing,
                onClick = {
                    scope.launch {
                        testing = true
                        val tested = url
                        val r = runCatching { testCollector(normalizeCollectorUrl(tested)) }.fold(
                            onSuccess = { true to "Connected · last reading ${it.ageSeconds} s ago" },
                            onFailure = { false to ((it.message ?: it.javaClass.simpleName) +
                                "\nIs Tailscale on, on this phone and on the collector?") },
                        )
                        if (tested == url) { result = r; testedUrl = tested }
                        testing = false
                    }
                },
            ) { Text("Test connection") }
            if (testing) LoadingIndicator(Modifier.size(32.dp))
        }
        result?.let { (ok, msg) ->
            Row {
                Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error, contentDescription = null,
                    tint = if (ok) OK_GREEN else MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                Text(msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
            }
        }
        Button(onClick = ::finish, enabled = testedOk, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Finish")
        }
        if (url.isNotBlank() && !testedOk) {
            TextButton(onClick = ::finish) { Text("Finish without testing") }
        }
        Spacer(Modifier.width(1.dp))
    }
}
