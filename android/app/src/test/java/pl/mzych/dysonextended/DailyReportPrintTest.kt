package pl.mzych.dysonextended

import org.junit.Assume.assumeTrue
import org.junit.Test
import pl.mzych.dysonextended.data.AppSettings
import pl.mzych.dysonextended.data.Reading
import pl.mzych.dysonextended.data.REPORT_ZONE
import pl.mzych.dysonextended.data.buildDailyReport
import pl.mzych.dysonextended.data.buildWeeklyReport
import pl.mzych.dysonextended.data.buildMonthlyReport
import pl.mzych.dysonextended.data.mondayOf
import java.io.File
import java.time.LocalDate

/** Prints today's and yesterday's daily report for an exported rows file (ROWS_FILE). */
class DailyReportPrintTest {
    @Test
    fun printDailyReport() {
        val path = System.getenv("ROWS_FILE")
        assumeTrue(path != null)
        val rows = File(path!!).readLines().mapNotNull { line ->
            val p = line.split(',')
            if (p.size < 16) return@mapNotNull null
            fun d(i: Int) = p[i].toDoubleOrNull()
            Reading(p[0].toLong(), d(1), d(2), d(3), d(4), d(5), d(6), d(7), misting = p[8] == "1",
                powerOn = p[9] == "1", wacd = p[10], hflr = d(11), cltr = d(12), wath = d(13), cdrr = d(14), clsc = p[15])
        }
        val today = LocalDate.now(REPORT_ZONE)
        for (day in listOf(today, today.minusDays(1))) {
            val r = buildDailyReport(rows, day, AppSettings.DEFAULT_THRESHOLDS)
            println("REPORT $day today=${r.isToday}")
            println("REPORT  cur=${r.current}")
            println("REPORT  prev good=${r.previous.goodPct} avg=${r.previous.avg} span=${r.previous.start}..${r.previous.end}")
        }
        val w = buildWeeklyReport(rows, mondayOf(today), AppSettings.DEFAULT_THRESHOLDS)
        println("WEEK ${w.weekStart} current=${w.isCurrent} good=${w.current.goodPct} prevGood=${w.previous.goodPct} prevHas=${w.previous.hasData}")
        w.days.forEachIndexed { i, d -> println("WEEK  day$i has=${d.hasData} good=${d.goodPct} above=${d.minutesAbove}") }
        w.prevDays.forEachIndexed { i, d -> println("WEEK  prev$i has=${d.hasData} good=${d.goodPct}") }
        println("WEEK levels=${w.levels}")
        for (ym in listOf(java.time.YearMonth.now(REPORT_ZONE), java.time.YearMonth.now(REPORT_ZONE).minusMonths(1))) {
            val m = buildMonthlyReport(rows, ym, AppSettings.DEFAULT_THRESHOLDS)
            println("MONTH ${m.month} current=${m.isCurrent} good=${m.current.goodPct} prevHas=${m.previous.hasData} days=${m.days.count { it.hasData }}")
            println("MONTH  usage=${m.usage} prev=${m.prevUsage}")
            println("MONTH  ijp=${m.current.ijpShares.map { "%.1f".format(it) }} mean=${m.current.meanIjp}")
            println("MONTH  dailyPm=${m.days.mapIndexedNotNull { i, d -> d.avg["pm25"]?.let { "${i + 1}:%.1f".format(it) } }}")
            m.episodes.forEach { println("MONTH  ep $it dur=${it.durationMin} rec=${it.recoveryMin}") }
            println("MONTH  routinePm Mon=${m.routine["pm25"]!![0].map { it?.let { v -> "%.0f".format(v) } }}")
        }
    }
}
