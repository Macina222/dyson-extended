package pl.mzych.noxoairlog.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// The collector's address comes from Settings (AppSettings.collectorUrl).

/** One pollutant reading, e.g. PM2.5 = 16 µg/m³ (Good). */
data class Pollutant(
    val key: String,          // "pm25", "pm10", "voc", "nox", "hcho" — same keys as /api/history
    val label: String,
    val value: Double?,
    val unit: String,
    val tier: String,
    val color: String,
    val goodBelow: Double?,   // upper edge of the "Good" tier
)

/** Everything the "Now" screen shows — a subset of /api/now. */
data class NowData(
    val updatedAt: String,
    val ageSeconds: Int,
    val aqiTier: String,
    val aqiColor: String,
    val dominantKey: String,      // "pm25", "voc", … — same keys as [Pollutant.key]
    val dominantLabel: String,
    val pollutants: List<Pollutant>,
    val temperatureC: Double?,
    val tempComfort: ClosedFloatingPointRange<Double>,
    val humidityPct: Double?,
    val humidityComfort: ClosedFloatingPointRange<Double>,
    val targetHumidityPct: Double?,
    val power: String,
    val fanSpeed: String,
    val filterPct: Double?,
    val waterTankOk: Boolean?,
    val device: DeviceState,
    val collectorBatteryPct: Int?,     // the collector phone's battery (Termux:API), null if unknown
    val collectorPlugged: Boolean?,
)

/** Purifier settings and maintenance counters for the State tab (the "state" block of /api/now). */
data class DeviceState(
    val autoMode: String,             // "ON" / "OFF": auto purify
    val nightMode: Boolean,
    val nightModeKnown: Boolean,      // false when the collector never logged nmod
    val humidifierOn: Boolean,
    val mistActive: Boolean,
    val autoHumidity: Boolean,        // true → target set by the device (rect), false → manual (humt)
    val waterAlertCode: String,       // "NONE", "TNKE" (tank empty), "TNKP"…
    val deepCleanHoursLeft: Double?,  // misting hours until the next deep clean (cltr)
    val deepCleanCycleHours: Double,  // full cycle length (wath), usually 1350 h
    val deepCleanActive: Boolean,
    val deepCleanMinutesLeft: Int?,   // countdown while a deep clean runs
    val deepCleanStage: String,
    val mistDuty24hPct: Double?,      // % of the last 24 h the humidifier was misting
    val airflow: String?,             // "front" / "back" / null
    val oscillation: String?,         // "off", "breeze", "45°", "custom 120°"… / null
)

/** Recent history per metric key ("pm25", "temp_c", …), oldest first. Nulls are gaps. */
typealias History = Map<String, List<Double?>>

/** [baseUrl] null = the saved collector, or the demo's sample data in demo mode. */
private fun getJson(path: String, baseUrl: String? = null): JSONObject {
    if (baseUrl == null && AppSettings.demoMode) return Demo.json(path)
    val connection = URL("${baseUrl ?: AppSettings.collectorUrl}$path").openConnection() as HttpURLConnection
    connection.connectTimeout = 5_000
    connection.readTimeout = 8_000
    try {
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        return JSONObject(body)
    } finally {
        connection.disconnect()
    }
}

/** Downloads /api/now on a background thread (Dispatchers.IO) so the screen never freezes. */
suspend fun fetchNow(): NowData = withContext(Dispatchers.IO) { parseNow(getJson("/api/now")) }

/** Downloads the last [hours] of history, averaged into [stepMin]-minute points. */
suspend fun fetchHistory(hours: Int = 6, stepMin: Int = 5): History = withContext(Dispatchers.IO) {
    val points = getJson("/api/history?hours=$hours&step=$stepMin").getJSONArray("points")
    val keys = listOf("pm25", "pm10", "voc", "nox", "hcho", "temp_c", "humidity_pct")
    keys.associateWith { key ->
        List(points.length()) { i -> points.getJSONObject(i).doubleOrNull(key) }
    }
}

/** Settings → "Test connection": loads /api/now from [baseUrl] (maybe not saved yet). */
suspend fun testCollector(baseUrl: String): NowData = withContext(Dispatchers.IO) {
    parseNow(getJson("/api/now", baseUrl.trim().trimEnd('/')))
}

/** Water-tank notes typed in the dashboard (pushed to the collector), from /api/events. */
suspend fun fetchTankNotes(): TankNotes = withContext(Dispatchers.IO) {
    val events = getJson("/api/events").getJSONArray("events")
    val all = List(events.length()) { events.getJSONObject(it) }
    fun times(type: String) = all.filter { it.optString("type") == type }.map { it.getLong("t") }.sorted()
    TankNotes(refills = times("refill"), empties = times("tank_empty"))
}

/** All dashboard notes (time + type), oldest first — for the Charts spike causes. */
suspend fun fetchUserNotes(): List<UserNote> = withContext(Dispatchers.IO) {
    val events = getJson("/api/events").getJSONArray("events")
    List(events.length()) { events.getJSONObject(it) }
        .map { UserNote(it.getLong("t"), it.optString("type")) }
        .sortedBy { it.t }
}

private fun parseNow(json: JSONObject): NowData {
    if (json.has("error")) error(json.getString("error"))

    val aqi = json.getJSONObject("aqi")
    val pollutantsJson = json.getJSONObject("pollutants")
    val pollutants = listOf("pm25", "pm10", "voc", "nox", "hcho").mapNotNull { key ->
        val p = pollutantsJson.optJSONObject(key) ?: return@mapNotNull null
        Pollutant(
            key = key,
            label = p.getString("label"),
            value = p.doubleOrNull("value"),
            unit = p.getString("unit"),
            tier = p.getString("tier"),
            color = p.getString("color"),
            goodBelow = p.doubleOrNull("good_below"),
        )
    }
    val climate = json.getJSONObject("climate")
    val state = json.getJSONObject("state")

    return NowData(
        updatedAt = json.getString("timestamp_display"),
        ageSeconds = json.optInt("age_seconds"),
        aqiTier = aqi.getString("tier"),
        aqiColor = aqi.getString("color"),
        dominantKey = aqi.optString("dominant_key"),
        dominantLabel = aqi.getString("dominant_label"),
        pollutants = pollutants,
        temperatureC = climate.doubleOrNull("temp_c"),
        tempComfort = climate.rangeOrDefault("temp_comfort_range", 19.0..24.0),
        humidityPct = climate.doubleOrNull("humidity_pct"),
        humidityComfort = climate.rangeOrDefault("optimal_humidity_range", 40.0..60.0),
        targetHumidityPct = climate.doubleOrNull("target_humidity_pct"),
        power = state.optString("power", "—"),
        fanSpeed = state.optString("fan_speed", "—"),
        filterPct = state.doubleOrNull("filter_life_pct"),
        waterTankOk = if (state.isNull("water_tank_ok")) null else state.getBoolean("water_tank_ok"),
        device = DeviceState(
            autoMode = state.optString("auto_mode", "—"),
            nightMode = state.optBoolean("night_mode"),
            nightModeKnown = state.optString("night_mode_raw").isNotBlank(),
            humidifierOn = state.optBoolean("humidifier_enabled"),
            mistActive = state.optBoolean("mist_active"),
            autoHumidity = state.optBoolean("auto_humidity"),
            waterAlertCode = state.optString("water_alert_code", "NONE"),
            deepCleanHoursLeft = state.doubleOrNull("deep_clean_hours_left"),
            deepCleanCycleHours = state.doubleOrNull("deep_clean_cycle_hours") ?: 1350.0,
            deepCleanActive = state.optBoolean("deep_clean_active"),
            deepCleanMinutesLeft = state.doubleOrNull("deep_clean_minutes_left")?.toInt(),
            deepCleanStage = state.optString("deep_clean_stage"),
            mistDuty24hPct = state.doubleOrNull("mist_duty_24h_pct"),
            airflow = state.stringOrNull("airflow"),
            oscillation = state.stringOrNull("oscillation"),
        ),
        collectorBatteryPct = json.optJSONObject("collector")?.let { if (it.has("battery_pct") && !it.isNull("battery_pct")) it.getInt("battery_pct") else null },
        collectorPlugged = json.optJSONObject("collector")?.let { if (it.has("plugged")) it.getBoolean("plugged") else null },
    )
}

/** JSON numbers can be missing or null; return null instead of crashing. */
private fun JSONObject.doubleOrNull(name: String): Double? =
    if (!has(name) || isNull(name)) null else getDouble(name)

private fun JSONObject.stringOrNull(name: String): String? =
    if (!has(name) || isNull(name)) null else getString(name)

/** [low, high] JSON array → range; falls back when an older API doesn't send it. */
private fun JSONObject.rangeOrDefault(name: String, fallback: ClosedFloatingPointRange<Double>) =
    optJSONArray(name)?.takeIf { it.length() == 2 }?.let { it.getDouble(0)..it.getDouble(1) } ?: fallback
