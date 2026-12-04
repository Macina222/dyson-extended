package pl.mzych.noxoairlog.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One stored reading. Values use the same "app" scaling as the dashboard. */
data class Reading(
    val t: Long,               // epoch seconds (UTC)
    val pm25: Double?,
    val pm10: Double?,
    val voc: Double?,
    val nox: Double?,
    val hcho: Double?,
    val tempC: Double?,
    val humidityPct: Double?,
    val misting: Boolean,      // humidifier actively misting (msta == HUMD)
    // Device state used by the maintenance predictions (Predictions.kt):
    val powerOn: Boolean = false,  // fpwr == ON
    val wacd: String = "",         // water alert: "NONE", "TNKE" (empty), "TNKP" (removed), "" = not logged
    val hflr: Double? = null,      // filter life %
    val cltr: Double? = null,      // misting hours left until deep clean
    val wath: Double? = null,      // deep-clean cycle length, h
    val cdrr: Double? = null,      // deep-clean countdown, min
    val clsc: String = "",         // deep-clean stage
) {
    /** Value by metric key, so charts can be generic. */
    fun value(key: String): Double? = when (key) {
        "pm25" -> pm25
        "pm10" -> pm10
        "voc" -> voc
        "nox" -> nox
        "hcho" -> hcho
        "temp_c" -> tempC
        "humidity_pct" -> humidityPct
        else -> null
    }
}

data class SyncResult(val added: Int, val total: Int)

/**
 * Local copy of the collector's history ("approach C").
 *
 * Readings live in a small CSV file inside the app's private storage. [sync] asks the collector's
 * /api/rows for everything newer than the last stored reading and appends it, so after the first
 * download only a few new rows travel each time.
 */
object HistoryStore {
    // v2 added the device-state columns. An old v1 file is deleted and history re-downloaded once.
    private const val FILE_NAME = "readings_v2.csv"
    private const val OLD_FILE_NAME = "readings.csv"
    private const val PAGE = 5000

    private val mutex = Mutex()
    private var cache: MutableList<Reading>? = null

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    /** All stored readings, oldest first (loaded from disk once, then kept in memory). */
    suspend fun readings(context: Context): List<Reading> =
        if (AppSettings.demoMode) withContext(Dispatchers.IO) { Demo.readings() }
        else mutex.withLock { loadLocked(context).toList() }

    /** Download everything newer than what we have. [onProgress] gets the running count of new rows. */
    suspend fun sync(context: Context, onProgress: (Int) -> Unit = {}): SyncResult = if (AppSettings.demoMode) {
        SyncResult(added = 0, total = readings(context).size)   // the demo never downloads
    } else mutex.withLock {
        val list = loadLocked(context)
        var since = list.lastOrNull()?.t ?: 0L
        var added = 0
        withContext(Dispatchers.IO) {
            val out = file(context)
            while (true) {
                val page = getJson("${AppSettings.collectorUrl}/api/rows?since=$since&limit=$PAGE")
                val columns = page.getJSONArray("columns").toStringList()
                val rows = page.getJSONArray("rows")
                if (rows.length() == 0) break
                val fresh = ArrayList<Reading>(rows.length())
                for (i in 0 until rows.length()) fresh += rowToReading(columns, rows.getJSONArray(i))
                out.appendText(fresh.joinToString(separator = "") { it.toCsvLine() })
                list += fresh
                added += fresh.size
                since = page.optLong("next_since", fresh.last().t)
                withContext(Dispatchers.Main) { onProgress(added) }
                if (!page.optBoolean("more")) break
            }
        }
        SyncResult(added = added, total = list.size)
    }

    /** Settings → "Re-download history": forget the local copy; the next sync fetches everything. */
    suspend fun clear(context: Context) {
        if (AppSettings.demoMode) return   // never touch the real copy from the demo
        mutex.withLock {
            withContext(Dispatchers.IO) { file(context).delete() }
            cache = mutableListOf()
        }
    }

    private suspend fun loadLocked(context: Context): MutableList<Reading> {
        cache?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            File(context.filesDir, OLD_FILE_NAME).delete()
            val f = file(context)
            if (!f.exists()) mutableListOf()
            else f.useLines { lines -> lines.mapNotNull { parseCsvLine(it) }.toMutableList() }
        }
        cache = loaded
        return loaded
    }

    // --- tiny CSV format: t,pm25,pm10,voc,nox,hcho,temp,humidity,misting,
    //     power,wacd,hflr,cltr,wath,cdrr,clsc ------------------------------------------------------

    private fun Reading.toCsvLine(): String =
        listOf(t, pm25, pm10, voc, nox, hcho, tempC, humidityPct, if (misting) 1 else 0,
            if (powerOn) 1 else 0, wacd, hflr, cltr, wath, cdrr, clsc)
            .joinToString(",") { it?.toString() ?: "" } + "\n"

    internal fun parseCsvLine(line: String): Reading? {
        val p = line.split(',')
        if (p.size < 16) return null
        fun d(i: Int) = p[i].toDoubleOrNull()
        return Reading(
            t = p[0].toLongOrNull() ?: return null,
            pm25 = d(1), pm10 = d(2), voc = d(3), nox = d(4), hcho = d(5),
            tempC = d(6), humidityPct = d(7), misting = p[8] == "1",
            powerOn = p[9] == "1", wacd = p[10].intern(), hflr = d(11), cltr = d(12), wath = d(13), cdrr = d(14),
            clsc = p[15].intern(),  // a handful of distinct codes: share one copy across ~500k rows
        )
    }

    private fun rowToReading(columns: List<String>, row: JSONArray): Reading {
        fun d(name: String): Double? {
            val i = columns.indexOf(name)
            return if (i < 0 || row.isNull(i)) null else row.getDouble(i)
        }
        fun s(name: String): String {
            val i = columns.indexOf(name)
            return if (i < 0 || row.isNull(i)) "" else row.getString(i).trim().replace(",", ";")
        }
        return Reading(
            t = row.getLong(columns.indexOf("t")),
            pm25 = d("pm25"), pm10 = d("pm10"), voc = d("voc"), nox = d("nox"), hcho = d("hcho"),
            tempC = d("temp_c"), humidityPct = d("humidity_pct"),
            misting = s("msta").equals("HUMD", true),
            powerOn = s("fpwr").equals("ON", true),
            wacd = s("wacd").uppercase().intern(),
            hflr = d("hflr"), cltr = d("cltr"), wath = d("wath"), cdrr = d("cdrr"),
            clsc = s("clsc").intern(),
        )
    }

    private fun JSONArray.toStringList() = List(length()) { getString(it) }

    private fun getJson(url: String): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 20_000
        try {
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
