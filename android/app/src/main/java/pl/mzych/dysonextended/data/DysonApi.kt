package pl.mzych.dysonextended.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// Collector phone on Tailscale (same address diagnose.py uses). Change here if it ever moves.
const val COLLECTOR_URL = "http://100.109.88.89:8000"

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
)

/** Recent history per metric key ("pm25", "temp_c", …), oldest first. Nulls are gaps. */
typealias History = Map<String, List<Double?>>

private fun getJson(path: String): JSONObject {
    val connection = URL("$COLLECTOR_URL$path").openConnection() as HttpURLConnection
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
    )
}

/** JSON numbers can be missing or null; return null instead of crashing. */
private fun JSONObject.doubleOrNull(name: String): Double? =
    if (!has(name) || isNull(name)) null else getDouble(name)

/** [low, high] JSON array → range; falls back when an older API doesn't send it. */
private fun JSONObject.rangeOrDefault(name: String, fallback: ClosedFloatingPointRange<Double>) =
    optJSONArray(name)?.takeIf { it.length() == 2 }?.let { it.getDouble(0)..it.getDouble(1) } ?: fallback
