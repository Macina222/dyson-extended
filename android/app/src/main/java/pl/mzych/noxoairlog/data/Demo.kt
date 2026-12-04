package pl.mzych.noxoairlog.data

import android.content.Context
import android.content.res.AssetManager
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Demo mode: the app runs on two weeks of sample data from a real purifier (assets/demo, made by
 * tools/make_demo_data.py from the collector's own api.py), instead of asking a collector.
 *
 * Asset times are seconds before the newest reading. They are shifted so the newest reading is "now",
 * and move on to the clock again once they are [STALE_S] old, so a demo left open (even past midnight)
 * keeps looking live. Nothing is written to the real history or notes files.
 */
object Demo {
    private lateinit var assets: AssetManager
    private var newest = 0L
    private var rows: List<Reading>? = null

    /** Call once at app start (next to AppSettings.init). */
    fun init(context: Context) {
        assets = context.applicationContext.assets
    }

    @Synchronized
    fun start() {
        newest = 0L
        rows = null
        AppSettings.updateDemoMode(true)
    }

    @Synchronized
    fun stop() {
        AppSettings.updateDemoMode(false)
        rows = null
    }

    private const val STALE_S = 5 * 60L

    /** Newest-reading time: kept while fresh, else [now]. */
    fun anchor(prev: Long, now: Long): Long = if (prev == 0L || now - prev > STALE_S) now else prev

    @Synchronized
    private fun newest(): Long {
        val next = anchor(newest, System.currentTimeMillis() / 1000)
        if (next != newest) rows = null
        newest = next
        return newest
    }

    private fun text(name: String) = assets.open("demo/$name").bufferedReader().use { it.readText() }

    @Synchronized
    fun readings(): List<Reading> {
        val at = newest()
        return rows ?: parseReadings(text("readings.csv"), at).also { rows = it }
    }

    /** Stands in for the collector's GET [path] (only the endpoints the app reads). */
    fun json(path: String): JSONObject = when {
        path.startsWith("/api/now") -> shiftNow(JSONObject(text("now.json")), newest(), ZoneId.systemDefault())
        // fetchHistory reads only the values, so the points' times are left relative.
        path.startsWith("/api/history") -> JSONObject(text("history.json"))
        path.startsWith("/api/events") -> shiftEvents(JSONObject(text("events.json")), newest())
        else -> error("Demo mode has no $path")
    }

    fun parseReadings(text: String, newest: Long): List<Reading> =
        text.lineSequence().mapNotNull { HistoryStore.parseCsvLine(it) }.map { it.copy(t = it.t + newest) }.toList()

    fun shiftNow(json: JSONObject, newest: Long, zone: ZoneId): JSONObject {
        val at = Instant.ofEpochSecond(newest).atZone(zone)
        return json.put("age_seconds", 0)
            .put("timestamp", at.toOffsetDateTime().toString())
            .put("timestamp_display", at.format(DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH)))
    }

    fun shiftEvents(json: JSONObject, newest: Long): JSONObject {
        val events = json.getJSONArray("events")
        for (i in 0 until events.length()) events.getJSONObject(i).let { it.put("t", it.getLong("t") + newest) }
        return json
    }
}
