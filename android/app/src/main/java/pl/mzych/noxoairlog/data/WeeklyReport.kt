package pl.mzych.noxoairlog.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil
import kotlin.math.min

/*
 * Weekly report (Reports → Week): Monday–Sunday in the phone's time zone, built from the same DayStats as
 * the daily report. The running week is compared with the same stretch of the previous week
 * (Mon 00:00 → same weekday and time), like "today so far" vs "yesterday, same hours".
 */

/** Typical level of one sensor over the week: median and 95th percentile (the dashboard's P95). */
data class Levels(val median: Double, val p95: Double, val max: Double)

data class WeeklyReport(
    val weekStart: LocalDate,              // Monday
    val isCurrent: Boolean,
    val current: DayStats,                 // the whole week (so far) as one block
    val previous: DayStats,                // previous week, cut to the same length if running
    val days: List<DayStats>,              // Mon..Sun of this week (future days: hasData = false)
    val prevDays: List<DayStats>,          // Mon..Sun of the previous week (full days)
    val levels: Map<String, Levels?>,      // per pollutant
)

fun mondayOf(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

fun buildWeeklyReport(allRows: List<Reading>, weekStart: LocalDate, thresholds: Map<String, Double>): WeeklyReport {
    val rows = allRows.filterIndexed { i, r -> i == allRows.lastIndex || allRows[i + 1].t != r.t }
    val isCurrent = weekStart == mondayOf(LocalDate.now(REPORT_ZONE))
    val startZ = weekStart.atStartOfDay(REPORT_ZONE)
    val start = startZ.toEpochSecond()
    val fullEnd = weekStart.plusDays(7).atStartOfDay(REPORT_ZONE).toEpochSecond()
    val end = if (isCurrent) min(fullEnd, (rows.lastOrNull()?.t ?: start) + 60) else fullEnd
    val prevStartZ = startZ.minusWeeks(1)
    val prevEnd = if (isCurrent) prevStartZ.plusSeconds(end - start).toEpochSecond() else start

    fun dayRange(d: LocalDate) =
        d.atStartOfDay(REPORT_ZONE).toEpochSecond() to d.plusDays(1).atStartOfDay(REPORT_ZONE).toEpochSecond()

    val days = (0L until 7L).map { i ->
        val (s, e) = dayRange(weekStart.plusDays(i))
        dayStats(rows, s, min(e, maxOf(end, s)), thresholds)
    }
    val prevDays = (0L until 7L).map { i ->
        val (s, e) = dayRange(weekStart.minusWeeks(1).plusDays(i))
        dayStats(rows, s, e, thresholds)
    }

    val inWeek = rows.filter { it.t in start until end }
    val levels = POLLUTANT_KEYS.associateWith { k ->
        val vals = inWeek.mapNotNull { it.value(k) }.sorted()
        if (vals.isEmpty()) null else Levels(percentile(vals, 50.0), percentile(vals, 95.0), vals.last())
    }

    return WeeklyReport(
        weekStart = weekStart,
        isCurrent = isCurrent,
        current = dayStats(rows, start, end, thresholds),
        previous = dayStats(rows, prevStartZ.toEpochSecond(), prevEnd, thresholds),
        days = days,
        prevDays = prevDays,
        levels = levels,
    )
}

/** Linear-interpolated percentile of sorted values (same method as pandas' default). */
private fun percentile(sorted: List<Double>, p: Double): Double {
    if (sorted.size == 1) return sorted[0]
    val pos = p / 100.0 * (sorted.size - 1)
    val lo = pos.toInt()
    val hi = ceil(pos).toInt()
    return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo)
}
