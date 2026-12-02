package pl.mzych.dysonextended.data

import java.time.Instant
import java.time.YearMonth
import kotlin.math.min

/*
 * Monthly report (Reports → Month), the app's version of the dashboard's Monthly Report:
 * calendar of daily PM2.5, routine heatmap (weekday × hour), Polish air quality index (IJP 0–6)
 * and the top pollution episodes with recovery time. The running month is compared with the same
 * stretch of the previous month.
 */

/** IJP classes 0–6: label, colour, meaning (IJP_LEVELS / IJP_DESCRIPTIONS in app.py). */
data class IjpLevel(val label: String, val color: String, val meaning: String)

val IJP_LEVELS = listOf(
    IjpLevel("0 · Very good", "#16A34A", "Ideal air — no restrictions for anyone."),
    IjpLevel("1 · Good", "#22C55E", "Satisfactory — fine for everyone."),
    IjpLevel("2 · Moderate", "#EAB308", "Acceptable; very sensitive people may notice it."),
    IjpLevel("3 · Sufficient", "#F59E0B", "Sensitive groups should limit exposure."),
    IjpLevel("4 · Bad", "#F97316", "Health effects likely — raise purification."),
    IjpLevel("5 · Very bad", "#EF4444", "Serious risk — run the purifier at high speed."),
    IjpLevel("6 · Hazardous", "#7E22CE", "Emergency — find the source and ventilate."),
)

/** IJP_CUTOFFS in app.py: class = first edge the value is ≤ to. */
private val IJP_CUTOFFS = mapOf(
    "pm25" to listOf(13.0, 35.0, 55.0, 75.0, 110.0, 250.0),
    "pm10" to listOf(20.0, 50.0, 80.0, 110.0, 150.0, 350.0),
    "voc" to listOf(2.0, 4.0, 5.5, 7.0, 8.5, 9.5),
    "nox" to listOf(2.0, 4.0, 5.5, 7.0, 8.5, 9.5),
    "hcho" to listOf(0.050, 0.098, 0.170, 0.246, 0.370, 0.491),
)

/** IJP class 0–6 of a PM2.5 value (used on the Tips tab for inside and outside). */
fun ijpClassPm25(v: Double): Int = IJP_CUTOFFS.getValue("pm25").indexOfFirst { v <= it }.let { if (it < 0) 6 else it }

private fun ijpClass(r: Reading): Int? = POLLUTANT_KEYS.mapNotNull { k ->
    r.value(k)?.let { v -> IJP_CUTOFFS.getValue(k).indexOfFirst { v <= it }.let { if (it < 0) 6 else it } }
}.maxOrNull()

/** Metrics offered in the routine heatmap. */
val ROUTINE_METRICS = listOf("pm25", "pm10", "voc", "nox", "hcho", "humidity_pct", "mist")

/** A stretch above the user's limit (port of detect_spikes in app.py). */
data class Episode(
    val key: String,
    val start: Long,
    val peakT: Long,
    val peak: Double,
    val end: Long,
    val ongoing: Boolean,
) {
    val durationMin get() = ((end - start) / 60 + 1).toInt()
    val recoveryMin get() = maxOf(1, ((end - peakT) / 60).toInt())
}

/** Litres of water per hour of misting — same estimate as compute_period_strip in app.py. */
const val MIST_LITRES_PER_HOUR = 0.21

/**
 * What the purifier used up in a period: runtime, misting and the water it took, tank refills
 * (tank alert clearing, like the dashboard) and filter life (hflr) lost — a jump up of more than
 * 5 % is a filter replacement.
 */
data class Usage(
    val activeHours: Double,
    val mistHours: Double,
    val waterLitres: Double,
    val refills: Int?,               // null = water alerts not logged
    val filterStart: Double?,        // hflr % at the start / end of the period
    val filterEnd: Double?,
    val filterUsedPct: Double?,      // total % lost (summed across a replacement)
    val filterReplaced: Boolean,
)

/** Port of _runtime_stats: time since the previous reading, capped at 15 min. */
fun usage(rows: List<Reading>, start: Long, end: Long): Usage {
    val sub = rows.filter { it.t in start until end }
    var active = 0.0
    var mist = 0.0
    for (i in 1 until sub.size) {
        val dt = minOf((sub[i].t - sub[i - 1].t) / 3600.0, 0.25)
        if (sub[i].powerOn) active += dt
        if (sub[i].misting) mist += dt
    }
    val codes = sub.map { it.wacd.trim().uppercase() }.filter { it.isNotEmpty() }
    val refills = if (codes.isEmpty()) null
    else codes.indices.count { i -> i > 0 && codes[i] == "NONE" && codes[i - 1] != "NONE" }

    val hflr = sub.mapNotNull { it.hflr }
    var used = 0.0
    var replaced = false
    for (i in 1 until hflr.size) {
        val d = hflr[i - 1] - hflr[i]
        if (d > 0) used += d else if (-d > 5) replaced = true
    }
    return Usage(
        activeHours = active,
        mistHours = mist,
        waterLitres = mist * MIST_LITRES_PER_HOUR,
        refills = refills,
        filterStart = hflr.firstOrNull(),
        filterEnd = hflr.lastOrNull(),
        filterUsedPct = if (hflr.isEmpty()) null else used,
        filterReplaced = replaced,
    )
}

data class MonthlyReport(
    val month: YearMonth,
    val isCurrent: Boolean,
    val current: DayStats,
    val previous: DayStats,
    val days: List<DayStats>,                       // 1..lengthOfMonth (future days: hasData = false)
    val routine: Map<String, List<List<Double?>>>,  // metric → [weekday 0..6][hour 0..23] mean
    val ijpShares: List<Double>,                    // % of time per IJP class 0..6
    val meanIjp: Double?,
    val episodes: List<Episode>,                    // all of them, worst first (peak ÷ limit)
    val usage: Usage,
    val prevUsage: Usage?,                          // previous month, same stretch; null = no data
)

fun buildMonthlyReport(allRows: List<Reading>, month: YearMonth, thresholds: Map<String, Double>): MonthlyReport {
    val rows = allRows.filterIndexed { i, r -> i == allRows.lastIndex || allRows[i + 1].t != r.t }
    val isCurrent = month == YearMonth.now(REPORT_ZONE)
    val startZ = month.atDay(1).atStartOfDay(REPORT_ZONE)
    val start = startZ.toEpochSecond()
    val fullEnd = month.plusMonths(1).atDay(1).atStartOfDay(REPORT_ZONE).toEpochSecond()
    val end = if (isCurrent) min(fullEnd, (rows.lastOrNull()?.t ?: start) + 60) else fullEnd
    val prevStartZ = startZ.minusMonths(1)
    val prevEnd = if (isCurrent) prevStartZ.plusSeconds(end - start).toEpochSecond() else start

    val days = (1..month.lengthOfMonth()).map { d ->
        val s = month.atDay(d).atStartOfDay(REPORT_ZONE).toEpochSecond()
        val e = month.atDay(d).plusDays(1).atStartOfDay(REPORT_ZONE).toEpochSecond()
        dayStats(rows, s, min(e, maxOf(end, s)), thresholds)
    }

    val inMonth = rows.filter { it.t in start until end }
    val weights = inMonth.indices.map { i ->
        val next = if (i + 1 < inMonth.size) inMonth[i + 1].t else inMonth[i].t + 60
        (next - inMonth[i].t).coerceIn(0, 300).toDouble()
    }

    // Routine: plain mean per weekday × hour, like the dashboard's pivot table.
    val routine = ROUTINE_METRICS.associateWith { metric ->
        val sum = Array(7) { DoubleArray(24) }
        val n = Array(7) { IntArray(24) }
        for (r in inMonth) {
            val v = if (metric == "mist") (if (r.misting) 100.0 else 0.0) else r.value(metric) ?: continue
            val z = Instant.ofEpochSecond(r.t).atZone(REPORT_ZONE)
            val d = z.dayOfWeek.value - 1
            sum[d][z.hour] += v
            n[d][z.hour]++
        }
        (0 until 7).map { d -> (0 until 24).map { h -> if (n[d][h] > 0) sum[d][h] / n[d][h] else null } }
    }

    val ijpW = DoubleArray(7)
    var ijpSum = 0.0
    var ijpTotal = 0.0
    inMonth.forEachIndexed { i, r ->
        val c = ijpClass(r) ?: return@forEachIndexed
        ijpW[c] += weights[i]
        ijpSum += c * weights[i]
        ijpTotal += weights[i]
    }

    return MonthlyReport(
        month = month,
        isCurrent = isCurrent,
        current = dayStats(rows, start, end, thresholds),
        previous = dayStats(rows, prevStartZ.toEpochSecond(), prevEnd, thresholds),
        days = days,
        routine = routine,
        ijpShares = ijpW.map { if (ijpTotal > 0) it / ijpTotal * 100 else 0.0 },
        meanIjp = if (ijpTotal > 0) ijpSum / ijpTotal else null,
        episodes = allEpisodes(inMonth, thresholds),
        usage = usage(rows, start, end),
        prevUsage = usage(rows, prevStartZ.toEpochSecond(), prevEnd).takeIf { it.activeHours > 0 || it.mistHours > 0 },
    )
}

/**
 * Stretches where a sensor stayed above its limit for at least 2 readings. Readings more than
 * 3 minutes apart split a stretch (the dashboard interpolates at most 3 missing minutes).
 */
private fun allEpisodes(rows: List<Reading>, thresholds: Map<String, Double>): List<Episode> {
    val out = mutableListOf<Pair<Episode, Double>>()
    for (k in listOf("pm25", "pm10", "voc")) {
        val limit = thresholds[k] ?: continue
        var seg = mutableListOf<Pair<Long, Double>>()
        fun close(isLast: Boolean) {
            if (seg.size >= 2) {
                val peak = seg.maxBy { it.second }
                out += Episode(k, seg.first().first, peak.first, peak.second, seg.last().first, ongoing = isLast) to
                    peak.second / limit
            }
            seg = mutableListOf()
        }
        var prevT: Long? = null
        for (r in rows) {
            val v = r.value(k) ?: continue
            if (prevT != null && r.t - prevT > 180) close(false)
            if (v > limit) seg += r.t to v else close(false)
            prevT = r.t
        }
        close(isLast = true)
    }
    return out.sortedByDescending { it.second }.map { it.first }
}

/** Summary of a month's episodes: how many per sensor, and how long the air took to recover. */
data class EpisodeStats(
    val total: Int,
    val countByKey: Map<String, Int>,
    /** Peak → back under the limit, finished episodes only; null when none has finished. */
    val avgRecoveryMin: Double?,
    val minRecoveryMin: Int?,
    val maxRecoveryMin: Int?,
    val finished: Int,
)

fun episodeStats(episodes: List<Episode>): EpisodeStats {
    val rec = episodes.filter { !it.ongoing }.map { it.recoveryMin }
    return EpisodeStats(
        total = episodes.size,
        countByKey = episodes.groupingBy { it.key }.eachCount(),
        avgRecoveryMin = rec.takeIf { it.isNotEmpty() }?.average(),
        minRecoveryMin = rec.minOrNull(),
        maxRecoveryMin = rec.maxOrNull(),
        finished = rec.size,
    )
}
