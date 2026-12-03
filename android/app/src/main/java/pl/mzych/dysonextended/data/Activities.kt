package pl.mzych.dysonextended.data

/**
 * Home activities inferred from the sensors — port of detect_timeline_events §2a–2d in app.py
 * (window opened, cleaning / dust, cooking / vapors, VOC-only burst). Keep the constants in sync.
 */
enum class ActivityKind { COOKING, CLEANING, WINDOW, VOC_ONLY }

/** [start] / [end]: epoch seconds of the first / last flagged minute (inclusive). */
data class Activity(val kind: ActivityKind, val start: Long, val end: Long)

private const val MAX_INTERP_MIN = 3        // interpolate(limit=3)
private const val BASE_WINDOW_MIN = 30      // rolling("30min")
private const val BASE_MIN_VALUES = 5       // min_periods=5
private const val BASE_SHIFT_MIN = 3        // .shift(3)
private const val DELTA_MIN = 15            // shift(15) for the window rule

fun detectActivities(rows: List<Reading>): List<Activity> {
    if (rows.isEmpty()) return emptyList()
    // min/max, not first/last: rows may be out of order (phone clock set back).
    val m0 = Math.floorDiv(rows.minOf { it.t }, 60L)
    val n = (Math.floorDiv(rows.maxOf { it.t }, 60L) - m0 + 1).toInt()
    if (n < 2) return emptyList()

    val temp = grid(rows, m0, n) { it.tempC }
    val rh = grid(rows, m0, n) { it.humidityPct }
    val pm25 = grid(rows, m0, n) { it.pm25 }
    val pm10 = grid(rows, m0, n) { it.pm10 }
    val voc = grid(rows, m0, n) { it.voc }

    val out = mutableListOf<Activity>()
    fun add(kind: ActivityKind, flags: BooleanArray, gapMin: Int) =
        mergeIntervals(flags, minLen = 2, gapMin = gapMin).forEach { (a, b) -> out += Activity(kind, (m0 + a) * 60, (m0 + b) * 60) }

    // 2a. Window opened / airing.
    val dT = delta(temp, DELTA_MIN)
    val dRh = delta(rh, DELTA_MIN)
    val dVoc = delta(voc, DELTA_MIN)
    add(ActivityKind.WINDOW, BooleanArray(n) { i ->
        (dT[i] <= -0.7 && (dRh[i] <= -3.5 || dVoc[i] <= -0.5)) || dT[i] <= -1.2
    }, gapMin = 8)

    // 2b. Cleaning / vacuuming / dust resuspension.
    val pm10Rise = rise(pm10)
    add(ActivityKind.CLEANING, BooleanArray(n) { i ->
        pm10Rise[i] >= 15.0 && (pm10[i] - pm25[i] >= 10.0 || pm10[i] >= 1.6 * maxOf(pm25[i], 1.0))
    }, gapMin = 8)

    // 2c. Cooking / vapors and 2d. VOC-only (aerosol / chemical) burst.
    val vocRise = rise(voc)
    val pm25Rise = rise(pm25)
    add(ActivityKind.COOKING, BooleanArray(n) { i -> vocRise[i] >= 1.2 && pm25Rise[i] >= 10.0 }, gapMin = 10)
    add(ActivityKind.VOC_ONLY, BooleanArray(n) { i -> vocRise[i] >= 1.5 && pm25Rise[i] < 5.0 }, gapMin = 6)

    return out.sortedBy { it.start }
}

/** Per-minute means (NaN = no reading); gaps of up to 3 minutes are filled linearly, longer ones stay NaN. */
private fun grid(rows: List<Reading>, m0: Long, n: Int, value: (Reading) -> Double?): DoubleArray {
    val sum = DoubleArray(n)
    val count = IntArray(n)
    for (r in rows) {
        val v = value(r) ?: continue
        val i = (Math.floorDiv(r.t, 60L) - m0).toInt()
        sum[i] += v
        count[i]++
    }
    val g = DoubleArray(n) { if (count[it] > 0) sum[it] / count[it] else Double.NaN }
    var i = 0
    while (i < n) {
        if (!g[i].isNaN()) { i++; continue }
        val from = i
        while (i < n && g[i].isNaN()) i++
        val len = i - from
        if (from > 0 && i < n && len <= MAX_INTERP_MIN) {
            val a = g[from - 1]
            val b = g[i]
            for (k in 0 until len) g[from + k] = a + (b - a) * (k + 1) / (len + 1)
        }
    }
    return g
}

/** x[i] − x[i − lag]; NaN where either side is missing. */
private fun delta(x: DoubleArray, lag: Int) = DoubleArray(x.size) { i -> if (i >= lag) x[i] - x[i - lag] else Double.NaN }

/** x − baseline, baseline = median of the 30 minutes ending 3 minutes earlier (needs ≥ 5 values). */
private fun rise(x: DoubleArray): DoubleArray {
    val base = DoubleArray(x.size) { i ->
        val end = i - BASE_SHIFT_MIN
        if (end < 0) return@DoubleArray Double.NaN
        val window = (maxOf(0, end - BASE_WINDOW_MIN + 1)..end).map { x[it] }.filter { !it.isNaN() }
        if (window.size < BASE_MIN_VALUES) Double.NaN else median(window)
    }
    return DoubleArray(x.size) { x[it] - base[it] }
}

private fun median(v: List<Double>): Double {
    val s = v.sorted()
    val mid = s.size / 2
    return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2
}

/**
 * Runs of true minutes as (first, last) indices; runs at most [gapMin] minutes apart (start − previous
 * end) are merged; merged runs shorter than [minLen] minutes are dropped. Same as _merge_flag_intervals.
 */
private fun mergeIntervals(flags: BooleanArray, minLen: Int, gapMin: Int): List<Pair<Int, Int>> {
    val runs = mutableListOf<IntArray>()
    var i = 0
    while (i < flags.size) {
        if (!flags[i]) { i++; continue }
        val from = i
        while (i < flags.size && flags[i]) i++
        runs += intArrayOf(from, i - 1)
    }
    val merged = mutableListOf<IntArray>()
    for (r in runs) {
        val last = merged.lastOrNull()
        if (last != null && r[0] - last[1] <= gapMin) last[1] = r[1] else merged += r
    }
    return merged.filter { it[1] - it[0] + 1 >= minLen }.map { it[0] to it[1] }
}
