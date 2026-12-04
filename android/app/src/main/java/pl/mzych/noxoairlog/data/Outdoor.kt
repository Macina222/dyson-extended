package pl.mzych.noxoairlog.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Outdoor data for the Tips tab, fetched by the phone itself (no collector):
 *  - GIOŚ: nearest station with a fresh PM2.5 / PM10 reading (port of _fetch_gios_nearest_pm in app.py),
 *  - Open-Meteo: current weather, the hourly forecast and the CAMS PM model (fetch_outdoor_warsaw /
 *    fetch_outdoor_forecast). The pure parse functions below are tested on saved responses.
 */

private const val GIOS_API = "https://api.gios.gov.pl/pjp-api/v1/rest"
private const val GIOS_MAX_AGE_H = 6.0
private val GIOS_OFFSET = ZoneOffset.ofHours(1)   // GIOŚ times are CET all year (no DST)
private val GIOS_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

data class GiosStation(val id: Int, val name: String, val km: Double)

/** What GIOŚ gave for the home location (null fields = nothing fresh). */
data class GiosPm(val pm25: Double?, val pm10: Double?, val stationName: String?, val stationKm: Double?)

// --- pure parsing ------------------------------------------------------------------------------

/** Open-Meteo hourly weather + air-quality responses → one ForecastHour per hour. */
fun parseForecast(weatherJson: String, airJson: String): List<ForecastHour> {
    val w = JSONObject(weatherJson).getJSONObject("hourly")
    val a = JSONObject(airJson).optJSONObject("hourly")
    val times = w.getJSONArray("time")
    val airTimes = a?.optJSONArray("time")
    val airIndex = (0 until (airTimes?.length() ?: 0)).associateBy { airTimes!!.getString(it) }
    fun JSONObject.num(key: String, i: Int): Double? =
        optJSONArray(key)?.let { if (i < it.length() && !it.isNull(i)) it.getDouble(i) else null }
    return (0 until times.length()).map { i ->
        val t = times.getString(i)
        val ai = airIndex[t]
        ForecastHour(
            time = LocalDateTime.parse(t),
            tempC = w.num("temperature_2m", i),
            humidityPct = w.num("relative_humidity_2m", i),
            dewPointC = w.num("dew_point_2m", i),
            precipProbPct = w.num("precipitation_probability", i),
            precipMm = w.num("precipitation", i),
            weatherCode = w.num("weather_code", i)?.toInt(),
            windKmh = w.num("wind_speed_10m", i),
            gustKmh = w.num("wind_gusts_10m", i),
            pm25Model = ai?.let { a.num("pm2_5", it) },
            pm10Model = ai?.let { a.num("pm10", it) },
            isDay = w.num("is_day", i)?.let { it > 0.5 },
        )
    }
}

/**
 * GIOŚ v1 responses repeat the "@context" key (strict JSON parsers reject that) and put the data
 * list under a Polish title next to @context / meta / links. Returns that list.
 */
fun giosRows(json: String): JSONArray {
    var n = 0
    val unique = Regex("\"(@[A-Za-z]+)\"\\s*:").replace(json) { "\"${it.groupValues[1]}_${n++}\":" }
    val obj = JSONObject(unique)
    if (obj.keys().asSequence().any { it.startsWith("error") }) return JSONArray()
    for (k in obj.keys()) {
        if (!k.startsWith("@")) obj.optJSONArray(k)?.let { return it }
    }
    return JSONArray()
}

/** True when a station/findAll response really lists stations (not an error body). */
fun isUsableStationList(json: String): Boolean = runCatching { giosRows(json).length() > 0 }.getOrDefault(false)

/** station/sensors response → sensor ids for "PM2.5" and "PM10". */
fun parseSensorIds(json: String): Map<String, List<Int>> {
    val ids = mapOf("PM2.5" to mutableListOf<Int>(), "PM10" to mutableListOf())
    val sensors = giosRows(json)
    for (i in 0 until sensors.length()) {
        val s = sensors.getJSONObject(i)
        val code = s.optString("Wskaźnik - kod").uppercase()
        if (code in ids && !s.isNull("Identyfikator stanowiska")) ids.getValue(code) += s.getInt("Identyfikator stanowiska")
    }
    return ids
}

/** Stations from station/findAll, closest first (great-circle distance, km rounded to 0.1). */
fun nearestStations(stationsJson: String, lat: Double, lon: Double, max: Int = 6): List<GiosStation> {
    val rows = giosRows(stationsJson)
    return (0 until rows.length()).mapNotNull { i ->
        val s = rows.getJSONObject(i)
        val sLat = s.optString("WGS84 φ N").toDoubleOrNull() ?: return@mapNotNull null
        val sLon = s.optString("WGS84 λ E").toDoubleOrNull() ?: return@mapNotNull null
        GiosStation(s.getInt("Identyfikator stacji"), s.optString("Nazwa stacji", "GIOŚ"), haversineKm(lat, lon, sLat, sLon))
    }.sortedBy { it.km }.take(max).map { it.copy(km = round(it.km * 10) / 10) }
}

/** Newest non-null value of a sensor if it is at most 6 h old (port of _gios_latest for one sensor). */
fun latestGiosValue(dataJson: String, now: ZonedDateTime): Pair<Double, ZonedDateTime>? {
    val rows = giosRows(dataJson)
    for (i in 0 until rows.length()) {   // newest first
        val r = rows.getJSONObject(i)
        if (r.isNull("Wartość")) continue
        val ts = LocalDateTime.parse(r.getString("Data"), GIOS_TIME).atOffset(GIOS_OFFSET).atZoneSameInstant(REPORT_ZONE)
        val ageH = (now.toEpochSecond() - ts.toEpochSecond()) / 3600.0
        return if (ageH <= GIOS_MAX_AGE_H) r.getDouble("Wartość") to ts else null
    }
    return null
}

/** GIOŚ result + Open-Meteo values → OutdoorNow; the model PM is used only when GIOŚ has neither PM. */
fun outdoorFrom(
    gios: GiosPm?,
    modelPm25: Double?,
    modelPm10: Double?,
    tempC: Double?,
    humidityPct: Double?,
    dewPointC: Double?,
): OutdoorNow {
    val hasGios = gios != null && (gios.pm25 != null || gios.pm10 != null)
    return OutdoorNow(
        pm25 = if (hasGios) gios!!.pm25 else modelPm25,
        pm10 = if (hasGios) gios!!.pm10 else modelPm10,
        tempC = tempC,
        humidityPct = humidityPct,
        dewPointC = dewPointC,
        stationName = if (hasGios) gios!!.stationName else "Open-Meteo model",
        stationKm = if (hasGios) gios!!.stationKm else null,
        source = when {
            hasGios && gios!!.pm25 != null -> "gios"
            hasGios -> null
            else -> "model"
        },
    )
}

fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val p1 = Math.toRadians(lat1)
    val p2 = Math.toRadians(lat2)
    val dp = Math.toRadians(lat2 - lat1)
    val dl = Math.toRadians(lon2 - lon1)
    val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
    return 2 * 6371.0 * asin(sqrt(a))
}

// --- network -----------------------------------------------------------------------------------

internal fun httpGet(url: String, gios: Boolean = false, timeoutMs: Int = 8_000): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = timeoutMs
    c.readTimeout = timeoutMs
    if (gios) {
        c.setRequestProperty("User-Agent", "NoxoAirLog/1.0")
        c.setRequestProperty("Accept", "application/ld+json")
    }
    try {
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

/** The station list barely changes: download it once per app run (only a real list is kept). */
private var stationsCache: String? = null

private fun stationsJson(): String = stationsCache
    ?: httpGet("$GIOS_API/station/findAll?size=1000", gios = true, timeoutMs = 15_000)
        .also { if (isUsableStationList(it)) stationsCache = it }

/** Sensor ids per station, also fixed: fetched once per app run (the dashboard caches them for 24 h). */
private val sensorCache = mutableMapOf<Int, Map<String, List<Int>>>()

private fun sensorIds(stationId: Int): Map<String, List<Int>>? = sensorCache[stationId]
    ?: runCatching { parseSensorIds(httpGet("$GIOS_API/station/sensors/$stationId", gios = true)) }.getOrNull()
        ?.also { sensorCache[stationId] = it }

/** Nearest GIOŚ station to a point (Settings → Home location). */
suspend fun nearestStation(lat: Double, lon: Double): GiosStation? = withContext(Dispatchers.IO) {
    nearestStations(stationsJson(), lat, lon, max = 1).firstOrNull()
}

/** Open-Meteo `timezone=`: local times come back in the same zone the app compares them with. */
private fun tzParam() = java.net.URLEncoder.encode(REPORT_ZONE.id, "UTF-8")

/** Open-Meteo hourly forecast from the current hour, 13 points (now + 12 h), in REPORT_ZONE. */
suspend fun fetchForecast(lat: Double, lon: Double): List<ForecastHour> = withContext(Dispatchers.IO) {
    val base = "latitude=$lat&longitude=$lon&forecast_hours=13&timezone=${tzParam()}"
    val vars = "temperature_2m,relative_humidity_2m,dew_point_2m,precipitation_probability," +
        "precipitation,weather_code,wind_speed_10m,wind_gusts_10m,is_day"
    val weather = httpGet("https://api.open-meteo.com/v1/forecast?$base&hourly=$vars")
    val air = runCatching { httpGet("https://air-quality-api.open-meteo.com/v1/air-quality?$base&hourly=pm2_5,pm10") }
        .getOrDefault("{}")
    parseForecast(weather, air)
}

/** Outdoor air now at the home location: fresh GIOŚ values (nearest stations first), else the model. */
suspend fun fetchOutdoorNow(lat: Double, lon: Double): OutdoorNow = withContext(Dispatchers.IO) {
    val cur = runCatching {
        JSONObject(httpGet("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,dew_point_2m&timezone=${tzParam()}", timeoutMs = 5_000))
            .getJSONObject("current")
    }.getOrNull()
    fun JSONObject?.num(k: String) = this?.let { if (it.has(k) && !it.isNull(k)) it.getDouble(k) else null }

    val gios = runCatching { giosNearestPm(lat, lon) }.getOrNull()
    var modelPm25: Double? = null
    var modelPm10: Double? = null
    if (gios?.pm25 == null && gios?.pm10 == null) {
        runCatching {
            val aq = JSONObject(httpGet("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon" +
                "&current=pm2_5,pm10&timezone=${tzParam()}", timeoutMs = 5_000)).getJSONObject("current")
            modelPm25 = aq.num("pm2_5")
            modelPm10 = aq.num("pm10")
        }
    }
    outdoorFrom(gios, modelPm25, modelPm10, cur.num("temperature_2m"), cur.num("relative_humidity_2m"), cur.num("dew_point_2m"))
}

/** Port of _fetch_gios_nearest_pm: PM2.5 from the nearest station that has it fresh, PM10 likewise. */
private fun giosNearestPm(lat: Double, lon: Double): GiosPm {
    val now = ZonedDateTime.now(REPORT_ZONE)
    var pm25: Double? = null
    var pm10: Double? = null
    var station: String? = null
    var km: Double? = null
    fun latest(ids: List<Int>): Double? = ids.firstNotNullOfOrNull { id ->
        runCatching { latestGiosValue(httpGet("$GIOS_API/data/getData/$id?size=12", gios = true, timeoutMs = 5_000), now) }
            .getOrNull()?.first
    }
    for (st in nearestStations(stationsJson(), lat, lon)) {
        val ids = sensorIds(st.id) ?: continue
        if (pm25 == null && ids.getValue("PM2.5").isNotEmpty()) {
            latest(ids.getValue("PM2.5"))?.let { v ->
                pm25 = v
                station = st.name
                km = st.km
                if (pm10 == null) pm10 = latest(ids.getValue("PM10"))
            }
        }
        if (pm10 == null && pm25 != null && ids.getValue("PM10").isNotEmpty()) pm10 = latest(ids.getValue("PM10"))
        if (pm25 != null && pm10 != null) break
    }
    return GiosPm(pm25, pm10, station, km)
}
