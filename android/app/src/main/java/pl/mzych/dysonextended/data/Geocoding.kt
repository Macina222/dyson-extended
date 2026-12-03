package pl.mzych.dysonextended.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/** A town found by the Open-Meteo geocoding search (Settings → Home location, setup guide). */
data class Place(val name: String, val region: String?, val country: String?, val lat: Double, val lon: Double) {
    /** One search result row: "Krakow · Lesser Poland, Poland". */
    val listLabel: String
        get() = listOfNotNull(region, country).joinToString(", ").let { if (it.isEmpty()) name else "$name · $it" }

    /** What Settings shows once saved: "Krakow, Poland". */
    val savedLabel: String get() = listOfNotNull(name, country).joinToString(", ")
}

/** Open-Meteo geocoding JSON → places. A search with no match has no "results" key at all. */
fun parsePlaces(json: String): List<Place> {
    val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
    fun JSONObject.text(k: String) = optString(k).takeIf { has(k) && !isNull(k) && it.isNotBlank() }
    return (0 until results.length()).map { i ->
        val r = results.getJSONObject(i)
        Place(r.getString("name"), r.text("admin1"), r.text("country"), r.getDouble("latitude"), r.getDouble("longitude"))
    }
}

/** Up to 5 towns matching [query] (only the typed text is sent). Throws on network errors. */
suspend fun searchPlaces(query: String): List<Place> = withContext(Dispatchers.IO) {
    val q = URLEncoder.encode(query.trim(), "UTF-8")
    parsePlaces(httpGet("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=5&language=en&format=json"))
}
