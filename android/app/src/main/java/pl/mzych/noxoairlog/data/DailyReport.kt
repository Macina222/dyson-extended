package pl.mzych.noxoairlog.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Daily report: everything the Reports → Day screen shows, computed from the local history.
 *
 * A day is midnight–midnight in the phone's time zone (REPORT_ZONE). For today (still running) the comparison day is cut
 * to the same hours: today 00:00–14:05 is compared with yesterday 00:00–14:05.
 *
 * Shares are time-weighted: each reading counts for the time until the next one (at most 5 min,
 * so gaps in logging don't count).
 */

/** The phone's time zone, read on every use so a zone change applies without a restart. */
val REPORT_ZONE: ZoneId get() = ZoneId.systemDefault()
val POLLUTANT_KEYS = listOf("pm25", "pm10", "voc", "nox", "hcho")
val POLLUTANT_LABELS = mapOf("pm25" to "PM2.5", "pm10" to "PM10", "voc" to "VOC", "nox" to "NO₂", "hcho" to "HCHO")
val POLLUTANT_UNITS = mapOf("pm25" to "µg/m³", "pm10" to "µg/m³", "voc" to "index", "nox" to "index", "hcho" to "mg/m³")

private const val MAX_WEIGHT_S = 300L

/** The highest reading of the day: the pollutant with the worst tier score. */
data class Peak(val key: String, val value: Double, val tier: Int, val t: Long)

data class DayStats(
    val start: Long,                     // epoch s, inclusive
    val end: Long,                       // epoch s, exclusive
    val hasData: Boolean,
    val goodPct: Double,                 // % of time all pollutants were in Dyson's Good tier
    val tierShares: List<Double>,        // % of time per overall tier (index = TIERS index)
    val ijpShares: List<Double>,         // % of time per Polish index class 0..6 (index = IJP_LEVELS index)
    val meanIjp: Double?,                // time-weighted mean IJP class
    val dominantShares: Map<String, Double>, // % of time each pollutant was the worst one
    val pollutantGoodPct: Map<String, Double?>, // per sensor: % of its readings in Good
    val avg: Map<String, Double?>,       // pm25, voc, temp_c, humidity_pct averages
    val mistPct: Double?,
    val mistHours: Double,
    val peak: Peak?,
    val cleanestHour: Pair<Double, Long>?,   // lowest 1 h PM2.5 mean + when
    val minutesAbove: Map<String, Double>,   // per pollutant: minutes above the user's alert limit
    val hourlySeverity: List<Double?>,       // 24 values: mean overall severity per hour (null = no data)
)

data class DailyReport(
    val day: LocalDate,
    val isToday: Boolean,
    val current: DayStats,
    val previous: DayStats,
)

/** Days that have any data, oldest → newest (for the ‹ › arrows). */
fun firstDay(rows: List<Reading>): LocalDate? =
    rows.firstOrNull()?.let { Instant.ofEpochSecond(it.t).atZone(REPORT_ZONE).toLocalDate() }

fun buildDailyReport(allRows: List<Reading>, day: LocalDate, thresholds: Map<String, Double>): DailyReport {
    // Duplicate timestamps (old double-logger rows): keep the last, like the dashboard.
    val rows = allRows.filterIndexed { i, r -> i == allRows.lastIndex || allRows[i + 1].t != r.t }
    val today = LocalDate.now(REPORT_ZONE)
    val isToday = day == today
    val dayStart = day.atStartOfDay(REPORT_ZONE)
    val start = dayStart.toEpochSecond()
    val fullEnd = day.plusDays(1).atStartOfDay(REPORT_ZONE).toEpochSecond()
    // Today ends at the newest reading; the previous day is cut to the same clock time.
    val end = if (isToday) min(fullEnd, (rows.lastOrNull()?.t ?: start) + 60) else fullEnd
    val elapsed = end - start
    val prevStartZ = dayStart.minusDays(1)
    val prevStart = prevStartZ.toEpochSecond()
    val prevEnd = if (isToday) prevStartZ.plusSeconds(elapsed).toEpochSecond() else start
    return DailyReport(
        day = day,
        isToday = isToday,
        current = dayStats(rows, start, end, thresholds),
        previous = dayStats(rows, prevStart, prevEnd, thresholds),
    )
}

private fun overallScore(r: Reading): Pair<String, Double>? =
    POLLUTANT_KEYS.mapNotNull { k -> severityScore(r.value(k), k)?.let { k to it } }.maxByOrNull { it.second }

fun dayStats(rows: List<Reading>, start: Long, end: Long, thresholds: Map<String, Double>): DayStats {
    val from = rows.indexOfFirst { it.t >= start }.let { if (it < 0) rows.size else it }
    val to = rows.indexOfLast { it.t < end }
    val day = if (from <= to) rows.subList(from, to + 1) else emptyList()

    val weights = LongArray(day.size) { i ->
        val next = if (i + 1 < day.size) day[i + 1].t else minOf(end, day[i].t + 60)
        (next - day[i].t).coerceIn(0, MAX_WEIGHT_S)
    }

    val tierW = DoubleArray(TIERS.size)
    val domW = mutableMapOf<String, Double>()
    var scoredW = 0.0
    val goodW = mutableMapOf<String, Double>()
    val knownW = mutableMapOf<String, Double>()
    val aboveS = mutableMapOf<String, Double>()
    val hourSum = DoubleArray(24)
    val hourN = IntArray(24)
    var peak: Peak? = null
    var peakScore = -1.0
    var mistW = 0.0
    var allW = 0.0
    val ijpW = DoubleArray(IJP_LEVELS.size)
    var ijpSum = 0.0
    var ijpTotal = 0.0

    for ((i, r) in day.withIndex()) {
        val w = weights[i].toDouble()
        allW += w
        if (r.misting) mistW += w
        for (k in POLLUTANT_KEYS) {
            val v = r.value(k) ?: continue
            knownW[k] = (knownW[k] ?: 0.0) + w
            if (floor(severityScore(v, k)!!) == 0.0) goodW[k] = (goodW[k] ?: 0.0) + w
            val limit = thresholds[k]
            if (limit != null && v > limit) aboveS[k] = (aboveS[k] ?: 0.0) + w
        }
        ijpClass(r)?.let { c ->
            ijpW[c] += w
            ijpSum += c * w
            ijpTotal += w
        }
        val (domKey, score) = overallScore(r) ?: continue
        scoredW += w
        tierW[floor(score).toInt().coerceIn(0, TIERS.lastIndex)] += w
        domW[domKey] = (domW[domKey] ?: 0.0) + w
        val hour = Instant.ofEpochSecond(r.t).atZone(REPORT_ZONE).hour
        hourSum[hour] += score
        hourN[hour]++
        if (score > peakScore) {
            peakScore = score
            peak = Peak(domKey, r.value(domKey)!!, floor(score).toInt().coerceIn(0, TIERS.lastIndex), r.t)
        }
    }

    fun pct(part: Double, whole: Double) = if (whole > 0) part / whole * 100.0 else 0.0
    fun avgOf(key: String): Double? {
        val vals = day.mapNotNull { it.value(key) }
        return if (vals.isEmpty()) null else vals.average()
    }

    return DayStats(
        start = start,
        end = end,
        hasData = scoredW > 0,
        goodPct = pct(tierW[0], scoredW),
        tierShares = tierW.map { pct(it, scoredW) },
        ijpShares = ijpW.map { pct(it, ijpTotal) },
        meanIjp = if (ijpTotal > 0) ijpSum / ijpTotal else null,
        dominantShares = POLLUTANT_KEYS.associateWith { pct(domW[it] ?: 0.0, scoredW) },
        pollutantGoodPct = POLLUTANT_KEYS.associateWith { k -> knownW[k]?.let { pct(goodW[k] ?: 0.0, it) } },
        avg = listOf("pm25", "voc", "temp_c", "humidity_pct").associateWith(::avgOf),
        mistPct = if (allW > 0) pct(mistW, allW) else null,
        mistHours = mistW / 3600.0,
        peak = peak,
        cleanestHour = cleanestHour(day),
        minutesAbove = aboveS.mapValues { it.value / 60.0 },
        hourlySeverity = (0 until 24).map { if (hourN[it] > 0) hourSum[it] / hourN[it] else null },
    )
}

/** Lowest 60-minute rolling mean of PM2.5 (at least 10 readings in the window), like the dashboard. */
private fun cleanestHour(day: List<Reading>): Pair<Double, Long>? {
    val pts = day.mapNotNull { r -> r.pm25?.let { r.t to it } }
    var best: Pair<Double, Long>? = null
    var lo = 0
    var sum = 0.0
    for (hi in pts.indices) {
        sum += pts[hi].second
        while (pts[lo].first <= pts[hi].first - 3600) { sum -= pts[lo].second; lo++ }
        val n = hi - lo + 1
        if (n >= 10) {
            val mean = sum / n
            if (best == null || mean < best.first) best = mean to pts[hi].first
        }
    }
    return best
}

/** Minutes as "1 h 46 min" / "12 min" (Reports takeaways, Quick Tiles). */
internal fun fmtMinutes(m: Double): String {
    val total = m.roundToInt()
    return if (total >= 60) "${total / 60} h ${total % 60} min" else "$total min"
}
