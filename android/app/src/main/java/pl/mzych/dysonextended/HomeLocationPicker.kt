package pl.mzych.dysonextended

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.mzych.dysonextended.data.AppSettings
import pl.mzych.dysonextended.data.GiosStation
import pl.mzych.dysonextended.data.Place
import pl.mzych.dysonextended.data.nearestStation
import pl.mzych.dysonextended.data.searchPlaces
import java.util.Locale

/**
 * Home location for the Outside tab: the saved place with its nearest GIOŚ station, "Use my current
 * location", and a town search (Open-Meteo geocoding). Used by Settings → Home location and the setup guide.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeLocationPicker(modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    /** The place a "Saved — …" [message] is about; another place (e.g. Reset in Settings) hides it. */
    var messageFor by remember { mutableStateOf<String?>(null) }
    var station by remember { mutableStateOf<GiosStation?>(null) }
    var stationFailed by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchNote by remember { mutableStateOf<String?>(null) }
    val resultsView = remember { BringIntoViewRequester() }
    val lat = AppSettings.homeLat
    val lon = AppSettings.homeLon

    // Nearest GIOŚ station for the saved location (refreshes when the location changes).
    LaunchedEffect(lat, lon) {
        stationFailed = false
        station = runCatching { nearestStation(lat, lon) }.getOrNull()
        stationFailed = station == null
    }
    // Search while typing; a new letter cancels the previous search, so only the latest results show.
    LaunchedEffect(query) {
        results = emptyList()
        searchNote = null
        searching = false
        if (query.trim().length < 2) return@LaunchedEffect
        delay(400)
        searching = true
        try {
            results = searchPlaces(query)
            if (results.isEmpty()) searchNote = "No places found — try another spelling."
        } catch (e: CancellationException) {
            throw e   // a newer letter took over: leave the screen to the newer search
        } catch (e: Exception) {
            // A cancelled request still runs to its end (blocking I/O) and may fail late: only the
            // current search may write.
            if (currentCoroutineContext().isActive) searchNote = "Search unavailable (no connection?)."
        } finally {
            if (currentCoroutineContext().isActive) searching = false
        }
    }

    // A new place (search, GPS or Settings → Reset) makes the last message stale.
    LaunchedEffect(AppSettings.homeLabel) {
        if (messageFor != null && messageFor != AppSettings.homeLabel) { message = null; messageFor = null }
    }

    // The keyboard covers the lower half of the screen: scroll the results up into view.
    LaunchedEffect(results, searchNote) { if (results.isNotEmpty() || searchNote != null) resultsView.bringIntoView() }

    fun readLocation() {
        scope.launch {
            if (!isLocationOn(context)) {
                message = "Location is off on this phone — turn it on in quick settings, then try again."
                return@launch
            }
            busy = true
            val loc = runCatching { currentLocationOnce(context) }.getOrNull()
            if (loc != null) {
                AppSettings.updateHomeLocation(loc.latitude, loc.longitude, AppSettings.HOME_FROM_PHONE)
                message = "Saved — the Outside tab now uses this place."
                messageFor = AppSettings.HOME_FROM_PHONE
            } else {
                message = "Couldn't get the location — kept the previous one."
            }
            busy = false
        }
    }
    // Asks for approximate location only when the button is tapped.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) readLocation() else message = "Location permission denied — kept the previous one."
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The saved place.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp))
            Column(Modifier.padding(start = 8.dp)) {
                Text(AppSettings.homeLabel.ifEmpty { "Warsaw (default)" }, style = MaterialTheme.typography.titleMedium)
                Text("%.3f, %.3f".format(Locale.ENGLISH, lat, lon), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Sensors, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp))
            Text(
                when {
                    station != null -> "Nearest GIOŚ station: ${station!!.name} · ${"%.1f".format(station!!.km)} km"
                    stationFailed -> "Nearest GIOŚ station: unavailable (no connection?)"
                    else -> "Nearest GIOŚ station: …"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(enabled = !busy, onClick = { permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Use my current location", modifier = Modifier.padding(start = 8.dp))
            }
            if (busy) LoadingIndicator(Modifier.size(28.dp))
        }
        Text("Tap this while you're at home.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text("…or search for your town", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Town or city") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                when {
                    searching -> LoadingIndicator(Modifier.size(24.dp))
                    query.isNotEmpty() -> IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            // Results already come while typing: the Search key just hides the keyboard to show them.
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
        )
        // Results and the search note, kept together so they can be scrolled above the keyboard.
        Column(Modifier.bringIntoViewRequester(resultsView), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (results.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column {
                        results.forEachIndexed { i, p ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                p.listLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        AppSettings.updateHomeLocation(p.lat, p.lon, p.savedLabel)
                                        message = "Saved — the Outside tab now uses ${p.savedLabel}."
                                        messageFor = p.savedLabel
                                        query = ""
                                        focus.clearFocus()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
            }
            searchNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
