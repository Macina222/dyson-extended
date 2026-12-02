package pl.mzych.dysonextended.data

/*
 * Overall air "severity" over time — the small chart in the dashboard's Overall AQI card.
 * Port of severity_score() + the aqi_series in app.py's "Right now" section; cutoffs mirror
 * CUTOFFS in collector/api.py / DYSON_CUTOFFS in app.py (keep them in sync).
 *
 * Score = tier index + progress inside the tier, so 0–1 is "Good", 1–2 "Moderate", and so on.
 */

/** Dyson tiers: name + colour (mirrors TIERS in collector/api.py and app.py). */
val TIERS = listOf(
    "Good" to "#22C55E",
    "Moderate" to "#EAB308",
    "Bad" to "#F97316",
    "Very bad" to "#DC2626",
    "Extremely poor" to "#991B1B",
    "Hazardous" to "#7E22CE",
)

private val DYSON_CUTOFFS = mapOf(
    "pm25" to listOf(36.0, 54.0, 71.0, 151.0, 251.0, Double.POSITIVE_INFINITY),
    "pm10" to listOf(51.0, 76.0, 101.0, 351.0, 421.0, Double.POSITIVE_INFINITY),
    "hcho" to listOf(0.098, 0.246, 0.491, Double.POSITIVE_INFINITY),
    "voc" to listOf(4.0, 7.0, 9.0, Double.POSITIVE_INFINITY),
    "nox" to listOf(4.0, 7.0, 9.0, Double.POSITIVE_INFINITY),
)

/** Upper edges of each Dyson tier for a sensor (last one is infinity). */
fun dysonCutoffs(key: String): List<Double> = DYSON_CUTOFFS.getValue(key)

/** severity_score(): tier index + progress (0..0.999) inside that tier; null when no value. */
fun severityScore(value: Double?, key: String): Double? {
    if (value == null) return null
    val cutoffs = DYSON_CUTOFFS.getValue(key)
    var low = 0.0
    for ((idx, high) in cutoffs.withIndex()) {
        if (value < high) {
            val span = if (high.isFinite()) high - low else maxOf(low, 1.0)
            return idx + ((value - low) / span).coerceIn(0.0, 0.999)
        }
        low = high
    }
    return cutoffs.size.toDouble()
}

/**
 * Worst pollutant's score per reading over the last [hours], averaged into [stepMin]-minute
 * buckets (the dashboard uses 2 min for its 6 h window). Oldest first; empty buckets are null gaps.
 */
fun severitySeries(rows: List<Reading>, hours: Int = 6, stepMin: Int = 2): List<Double?> {
    if (rows.isEmpty()) return emptyList()
    val step = stepMin * 60L
    val end = rows.last().t
    val firstBucket = (end - hours * 3600L) / step + 1
    val lastBucket = end / step
    val sums = DoubleArray((lastBucket - firstBucket + 1).toInt())
    val counts = IntArray(sums.size)
    var prevT = Long.MIN_VALUE
    for (i in rows.indices.reversed()) {
        val r = rows[i]
        if (r.t <= end - hours * 3600L) break
        if (r.t == prevT) continue            // duplicate timestamp: keep the last row, like load_data
        prevT = r.t
        val score = listOf("pm25", "pm10", "voc", "nox", "hcho").mapNotNull { severityScore(r.value(it), it) }.maxOrNull()
            ?: continue
        val b = (r.t / step - firstBucket).toInt()
        if (b in sums.indices) { sums[b] += score; counts[b]++ }
    }
    return sums.indices.map { if (counts[it] > 0) sums[it] / counts[it] else null }
}
