package pl.mzych.noxoairlog.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.exp

/**
 * User settings, saved on the phone (SharedPreferences = a small key/value file in app storage).
 *
 * Every value is Compose state: when it changes in Settings, the screens that read it redraw.
 * Defaults are the dashboard's DEFAULT_SETTINGS in app.py. Call [init] once at app start.
 */
/** App colour theme: follow the phone, or force light / dark. */
enum class ThemeMode(val label: String) { SYSTEM("Device"), LIGHT("Light"), DARK("Dark") }

object AppSettings {
    const val DEFAULT_ROOM_M3 = 45.0
    const val DEFAULT_HOME_LAT = 52.1653
    const val DEFAULT_HOME_LON = 21.0903
    const val HOME_FROM_PHONE = "From this phone"
    val DEFAULT_THRESHOLDS = mapOf("pm25" to 15.0, "pm10" to 45.0, "voc" to 4.0, "nox" to 4.0, "hcho" to 0.100)
    val DEFAULT_TEMP_COMFORT = 19.0..24.0
    val DEFAULT_HUM_BAND = 30.0..60.0           // HUM_FLOOR / HUM_CEIL
    private val DEW_COMFORT = 7.0..12.0          // dashboard's default dew-point comfort

    private lateinit var prefs: SharedPreferences

    var themeMode by mutableStateOf(ThemeMode.SYSTEM)
        private set
    /** Range the Charts tab opens with: "H6", "H24", "D3" or "D7" (ChartRange names). */
    var defaultChartRange by mutableStateOf("H24")
        private set
    /** "" = not set up yet (new install). */
    var collectorUrl by mutableStateOf("")
        private set
    /** The flat's location for the Tips tab (set once in Settings; default = the dashboard's OUTDOOR_LAT/LON). */
    var homeLat by mutableStateOf(DEFAULT_HOME_LAT)
        private set
    var homeLon by mutableStateOf(DEFAULT_HOME_LON)
        private set
    /** Name of the home place: "Krakow, Poland", "From this phone", or "" = the default (Warsaw). */
    var homeLabel by mutableStateOf("")
        private set
    val homeIsDefault: Boolean get() = homeLabel.isEmpty()
    var roomVolumeM3 by mutableStateOf(DEFAULT_ROOM_M3)
        private set
    /** false = "I don't know my room's volume": the air-changes estimate is hidden. */
    var roomVolumeKnown by mutableStateOf(true)
        private set
    var thresholds by mutableStateOf(DEFAULT_THRESHOLDS)
        private set
    var tempComfort by mutableStateOf(DEFAULT_TEMP_COMFORT)
        private set
    var humBand by mutableStateOf(DEFAULT_HUM_BAND)
        private set
    /** true once the Welcome Screen was answered (Get started / Skip, or the guide finished). */
    var onboardingSeen by mutableStateOf(false)
        private set
    /** Collector device chosen in the setup guide; null = not chosen yet. */
    var onboardingDevice by mutableStateOf<CollectorDevice?>(null)
        private set
    /** Optional guide steps that were skipped: shown as reminders at the top of Settings until done or dismissed. */
    var pendingSteps by mutableStateOf<Set<String>>(emptySet())
        private set
    /** "Don't show again" ticked on the beta notice. */
    var betaNoticeHidden by mutableStateOf(false)
        private set
    /** Quick Tiles on Now, in order (max 3); empty by default. */
    var quickTiles by mutableStateOf<List<QuickTile>>(emptyList())
        private set
    /** false = the whole Quick Tiles section is hidden on Now. */
    var quickTilesVisible by mutableStateOf(true)
        private set
    /** Demo mode: sample data instead of a collector (data/Demo.kt). */
    var demoMode by mutableStateOf(false)
        private set
    /** A collector is set up, or the demo stands in for one: the data tabs can show something. */
    val collectorSet: Boolean get() = collectorUrl.isNotBlank() || demoMode
    /** Bumped by [resetToDefaults], so text fields know to show the default values again. */
    var resetCount by mutableStateOf(0)
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        themeMode = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM
        defaultChartRange = prefs.getString("chart_range", null) ?: "H24"
        collectorUrl = initialCollectorUrl(
            saved = prefs.getString("collector_url", null),
            hasHistory = context.filesDir.listFiles { f -> f.name.startsWith("readings") }?.isNotEmpty() == true,
        )
        homeLat = prefs.double("home_lat", DEFAULT_HOME_LAT)
        homeLon = prefs.double("home_lon", DEFAULT_HOME_LON)
        // Before town search only the phone's position could be saved (home_from_phone).
        homeLabel = prefs.getString("home_label", null)
            ?: if (prefs.getBoolean("home_from_phone", false)) HOME_FROM_PHONE else ""
        roomVolumeM3 = prefs.double("room_m3", DEFAULT_ROOM_M3)
        roomVolumeKnown = prefs.getBoolean("room_known", true)
        thresholds = DEFAULT_THRESHOLDS.mapValues { (k, v) -> prefs.double("thr_$k", v) }
        tempComfort = prefs.double("temp_lo", DEFAULT_TEMP_COMFORT.start)..prefs.double("temp_hi", DEFAULT_TEMP_COMFORT.endInclusive)
        humBand = prefs.double("hum_lo", DEFAULT_HUM_BAND.start)..prefs.double("hum_hi", DEFAULT_HUM_BAND.endInclusive)
        // Installs from before the Welcome Screen (they already have an address) never get it later.
        onboardingSeen = prefs.getBoolean("onboarding_seen", false) || collectorUrl.isNotBlank()
        onboardingDevice = CollectorDevice.entries.firstOrNull { it.name == prefs.getString("onboarding_device", null) }
        pendingSteps = prefs.getStringSet("pending_steps", null)?.toSet() ?: emptySet()
        betaNoticeHidden = prefs.getBoolean("beta_notice_hidden", false)
        quickTiles = parseQuickTiles(prefs.getString("quick_tiles", null))
        quickTilesVisible = prefs.getBoolean("quick_tiles_visible", true)
        demoMode = prefs.getBoolean("demo_mode", false)
    }

    /** Use [Demo.start] / [Demo.stop]. */
    fun updateDemoMode(on: Boolean) {
        demoMode = on
        prefs.edit().putBoolean("demo_mode", on).apply()
    }

    fun updateThemeMode(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString("theme", mode.name).apply()
    }

    fun updateDefaultChartRange(key: String) {
        defaultChartRange = key
        prefs.edit().putString("chart_range", key).apply()
    }

    /** [label] = what Settings shows ("" = the default place). */
    fun updateHomeLocation(lat: Double, lon: Double, label: String) {
        homeLat = lat
        homeLon = lon
        homeLabel = label
        prefs.edit().putDouble("home_lat", lat).putDouble("home_lon", lon).putString("home_label", label)
            .remove("home_from_phone").apply()
        if (label.isNotEmpty()) setStepPending("HOME_LOCATION", false)
    }

    fun setStepPending(id: String, pending: Boolean) {
        pendingSteps = if (pending) pendingSteps + id else pendingSteps - id
        prefs.edit().putStringSet("pending_steps", pendingSteps).apply()
    }

    fun hideBetaNotice() {
        betaNoticeHidden = true
        prefs.edit().putBoolean("beta_notice_hidden", true).apply()
    }

    fun resetHomeLocation() = updateHomeLocation(DEFAULT_HOME_LAT, DEFAULT_HOME_LON, label = "")

    fun updateCollectorUrl(url: String) {
        collectorUrl = normalizeCollectorUrl(url)
        prefs.edit().putString("collector_url", collectorUrl).apply()
        if (collectorUrl.isNotBlank() && demoMode) Demo.stop()   // a real collector ends the demo
    }

    fun updateRoomVolume(m3: Double) {
        roomVolumeM3 = m3
        prefs.edit().putDouble("room_m3", m3).apply()
    }

    fun updateRoomVolumeKnown(known: Boolean) {
        roomVolumeKnown = known
        prefs.edit().putBoolean("room_known", known).apply()
    }

    fun updateThreshold(key: String, value: Double) {
        thresholds = thresholds + (key to value)
        prefs.edit().putDouble("thr_$key", value).apply()
    }

    fun updateTempComfort(range: ClosedFloatingPointRange<Double>) {
        tempComfort = range
        prefs.edit().putDouble("temp_lo", range.start).putDouble("temp_hi", range.endInclusive).apply()
    }

    fun updateHumBand(range: ClosedFloatingPointRange<Double>) {
        humBand = range
        prefs.edit().putDouble("hum_lo", range.start).putDouble("hum_hi", range.endInclusive).apply()
    }

    fun markOnboardingSeen() {
        onboardingSeen = true
        prefs.edit().putBoolean("onboarding_seen", true).apply()
    }

    /** null = "Computer" tapped but its system not picked yet. */
    fun updateOnboardingDevice(device: CollectorDevice?) {
        onboardingDevice = device
        prefs.edit().putString("onboarding_device", device?.name).apply()
    }

    fun updateQuickTiles(list: List<QuickTile>) {
        quickTiles = list
        prefs.edit().putString("quick_tiles", list.serialize()).apply()
    }

    fun updateQuickTilesVisible(visible: Boolean) {
        quickTilesVisible = visible
        prefs.edit().putBoolean("quick_tiles_visible", visible).apply()
    }

    /** Back to the defaults (theme, chart range and the collector address are kept; Quick Tiles go back to none). */
    fun resetToDefaults() {
        prefs.edit()
            .remove("room_m3").remove("room_known").remove("temp_lo").remove("temp_hi").remove("hum_lo").remove("hum_hi")
            .remove("quick_tiles").remove("quick_tiles_visible")
            .apply { DEFAULT_THRESHOLDS.keys.forEach { remove("thr_$it") } }
            .apply()
        roomVolumeM3 = DEFAULT_ROOM_M3
        roomVolumeKnown = true
        thresholds = DEFAULT_THRESHOLDS
        tempComfort = DEFAULT_TEMP_COMFORT
        humBand = DEFAULT_HUM_BAND
        quickTiles = emptyList()
        quickTilesVisible = true
        resetCount++
    }

    /**
     * Healthy humidity at [tempC]: the relative humidity that gives a 7–12 °C dew point, kept inside
     * [humBand]. Same formula as optimal_humidity() in app.py.
     */
    fun optimalHumidity(tempC: Double): ClosedFloatingPointRange<Double> {
        val a = 17.62
        val b = 243.12
        fun rh(dew: Double) = (100.0 * exp(a * dew / (b + dew) - a * tempC / (b + tempC)))
            .coerceIn(humBand.start, humBand.endInclusive)
        return rh(DEW_COMFORT.start)..rh(DEW_COMFORT.endInclusive)
    }

    // SharedPreferences has no Double: store the number as text.
    private fun SharedPreferences.double(key: String, default: Double) =
        getString(key, null)?.toDoubleOrNull() ?: default

    private fun SharedPreferences.Editor.putDouble(key: String, value: Double) = putString(key, value.toString())
}
