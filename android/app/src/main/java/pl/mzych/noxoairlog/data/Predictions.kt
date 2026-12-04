package pl.mzych.noxoairlog.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/*
 * Maintenance predictions: filter life, water tank, deep clean.
 *
 * A line-by-line port of predict_filter_life / predict_water_tank / predict_deep_clean in app.py,
 * run on the app's local history (HistoryStore), so the State tab shows the same numbers as the
 * dashboard. If you change the rules on one side, change the other too.
 *
 * The "Refilled water tank" / "Water tank ran empty" notes typed in the dashboard reach the app
 * through the collector's /api/events (the dashboard pushes them over SSH when they change).
 */

/** Desktop notes that matter here, as epoch seconds. */
data class TankNotes(val refills: List<Long> = emptyList(), val empties: List<Long> = emptyList())

/** What one maintenance card shows. Same fields as the dashboard's card. */
data class MaintenanceInfo(
    val title: String,
    val progress: Float,      // ring fill, 0..1
    val ringMain: String,     // big text in the ring
    val ringSub: String?,     // small text under it
    val colorHex: String,
    val headline: String,
    val detail: String,
    /** "How is this worked out?" lines shown when the card is opened, with the real numbers. */
    val how: List<HowLine> = emptyList(),
)

/** Kind of explanation line — picks its icon: where the data comes from, the method, the numbers, a note. */
enum class HowKind { SOURCE, METHOD, NUMBERS, NOTE }

data class HowLine(val kind: HowKind, val text: String)

data class Maintenance(
    val filter: MaintenanceInfo?,   // null → no filter data logged
    val water: MaintenanceInfo,
    val deepClean: MaintenanceInfo,
)

private const val RATED_FILTER_HOURS = 4380.0              // DYSON_RATED_FILTER_HOURS
private val IDLE_CLSC_CODES = setOf("", "NONE", "OFF", "CLNO", "CLCM", "INV", "NAN")
private val ZONE: ZoneId = ZoneId.of("Europe/Warsaw")
private val DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val DAY_TIME = DateTimeFormatter.ofPattern("dd MMM, HH:mm", Locale.ENGLISH)

fun predictMaintenance(allRows: List<Reading>, notes: TankNotes = TankNotes()): Maintenance? {
    // env.csv has some repeated timestamps; like load_data, keep only the last row of each.
    val rows = allRows.filterIndexed { i, r -> i == allRows.lastIndex || allRows[i + 1].t != r.t }
    if (rows.isEmpty()) return null
    return Maintenance(
        filter = predictFilterLife(rows),
        water = predictWaterTank(rows, notes),
        deepClean = predictDeepClean(rows),
    )
}

// --- shared helpers ----------------------------------------------------------------------------

/**
 * Hours during which [pred] was true between rows [from] and [to] (inclusive), the way the
 * dashboard counts them: each row adds the time since the previous row, capped at 15 min
 * (so gaps in logging don't count), and the first row of the range adds nothing.
 */
private fun List<Reading>.hoursWhere(from: Int, to: Int, pred: (Reading) -> Boolean): Double {
    var sum = 0.0
    for (i in (from + 1)..to) {
        if (pred(this[i])) sum += min((this[i].t - this[i - 1].t) / 3600.0, 0.25)
    }
    return sum
}

/**
 * A part of the day instead of an exact time ("this evening", "tomorrow morning", "Sat afternoon"):
 * a prediction hours ahead is not minute-accurate. Before 05:00 counts as the previous day's night.
 * Mirrors rough_when in app.py.
 */
internal fun roughWhen(today: LocalDate, est: ZonedDateTime): String {
    val h = est.hour
    val day = if (h < 5) est.toLocalDate().minusDays(1) else est.toLocalDate()
    val part = when {
        h < 5 -> "night"
        h < 11 -> "morning"
        h < 14 -> "around noon"
        h < 18 -> "afternoon"
        else -> "evening"
    }
    return when (day) {
        today -> if (part == "night") "tonight" else if (part == "around noon") "around noon today" else "this $part"
        today.plusDays(1) -> "tomorrow $part"
        else -> "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} $part"
    }
}

private fun fmtDate(epochSec: Long): String = DATE.format(Instant.ofEpochSecond(epochSec).atZone(ZONE))
private fun f0(v: Double) = "%.0f".format(v)
private fun f1(v: Double) = "%.1f".format(v)
private fun f2(v: Double) = "%.2f".format(v)

/** Positions (row indexes) where [value] is not null, after the last reset (a jump up > [resetJump]). */
private fun List<Reading>.seriesSinceReset(resetJump: Double, value: (Reading) -> Double?): List<Int> {
    val idx = indices.filter { value(this[it]) != null }
    var start = 0
    for (k in 1 until idx.size) {
        if (value(this[idx[k]])!! - value(this[idx[k - 1]])!! > resetJump) start = k
    }
    return idx.subList(start, idx.size)
}

// --- filter ------------------------------------------------------------------------------------

private fun predictFilterLife(rows: List<Reading>): MaintenanceInfo? {
    val s = rows.seriesSinceReset(5.0) { it.hflr }
    if (s.isEmpty()) return null
    val last = rows.lastIndex
    val currentPct = rows[s.last()].hflr!!

    val activeHours = rows.hoursWhere(s.first(), last) { it.powerOn }
    val spanDays = max((rows[last].t - rows[s.first()].t) / 86400.0, 1.0 / 24.0)
    val dailyOnHours = activeHours / spanDays
    val effectiveDaily = if (dailyOnHours >= 0.5) dailyOnHours else 12.0
    val runtimeNote = if (dailyOnHours >= 0.5) "${f1(dailyOnHours)} h/day active" else "12.0 h/day assumed (low runtime)"

    val baselineHoursPerPct = RATED_FILTER_HOURS / 100.0
    val levels = s.map { rows[it].hflr!! }.distinct().sortedDescending()
    fun firstSeen(level: Double) = s.first { rows[it].hflr == level }

    val hoursPerPct: Double
    val mode: String
    val methodText: String
    when {
        levels.size >= 3 -> {
            val onH = rows.hoursWhere(firstSeen(levels[1]), firstSeen(levels.last())) { it.powerOn }
            val dropped = levels[1] - levels.last()
            hoursPerPct = max(onH / dropped, 1.0)
            mode = "Calibrated"
            methodText = "Measured on your purifier: it lost ${f0(dropped)} % of filter life over ${f0(onH)} h of running " +
                "→ ${f1(hoursPerPct)} running hours per 1 %."
        }
        levels.size == 2 -> {
            val onH = rows.hoursWhere(s.first(), firstSeen(levels.last())) { it.powerOn }
            hoursPerPct = max(onH, baselineHoursPerPct)
            mode = "Calibrating"
            methodText = "Only one 1 % step seen so far (${f0(onH)} h of running for it) → ${f1(hoursPerPct)} h per 1 % " +
                "(never less than the rated ${f1(baselineHoursPerPct)} h). Gets more exact after the next step."
        }
        else -> {
            hoursPerPct = baselineHoursPerPct
            mode = "Baseline model"
            methodText = "No 1 % step seen yet, so Dyson's rated life is used: 4,380 running hours → " +
                "${f1(baselineHoursPerPct)} h per 1 %."
        }
    }

    val remHours = currentPct * hoursPerPct
    val remDays = remHours / effectiveDaily
    val estDate = fmtDate(rows[last].t + (remDays * 86400).toLong())
    return MaintenanceInfo(
        title = "HEPA + Carbon + De-NOx filter",
        progress = (currentPct / 100.0).toFloat(),
        ringMain = "${f0(currentPct)}%",
        ringSub = "left",
        colorHex = when {
            currentPct <= 15 -> "#EF4444"
            currentPct <= 30 -> "#F59E0B"
            else -> "#22C55E"
        },
        headline = "Replace ~$estDate (${f0(remDays)}d / ${f0(remHours)}h)",
        detail = "$runtimeNote · $mode",
        how = listOf(
            HowLine(HowKind.SOURCE, "Filter life % is reported by the purifier itself; the collector logs it every minute. " +
                "It counts down in whole 1 % steps."),
            HowLine(HowKind.METHOD, methodText),
            HowLine(HowKind.NUMBERS, "${f0(currentPct)} % left × ${f1(hoursPerPct)} h = ${f0(remHours)} running hours."),
            HowLine(HowKind.NUMBERS, if (dailyOnHours >= 0.5)
                "It runs ${f1(dailyOnHours)} h a day on average (since the last filter change) → ${f0(remDays)} days → ~$estDate."
            else "It ran very little so far, so 12 h a day is assumed → ${f0(remDays)} days → ~$estDate."),
        ),
    )
}

// --- deep clean --------------------------------------------------------------------------------

private fun predictDeepClean(rows: List<Reading>): MaintenanceInfo {
    val lastRow = rows.last()
    val clscRaw = lastRow.clsc.trim()
    val clscUp = clscRaw.uppercase()
    val cdrrMin = lastRow.cdrr?.toInt()
    val isActive = clscUp !in IDLE_CLSC_CODES || (cdrrMin != null && cdrrMin in 1..59)

    val allCltr = rows.indices.filter { rows[it].cltr != null }
    if (allCltr.isEmpty() && !isActive) {
        return MaintenanceInfo("Deep clean cycle", 0f, "—", null, "#94A3B8", "Not logged", "")
    }
    val wathVal = rows.lastOrNull { (it.wath ?: 0.0) > 0 }?.wath

    if (isActive) {
        val remMin = if (cdrrMin != null && cdrrMin in 0..60) cdrrMin else 60
        val finish = TIME.format(Instant.ofEpochSecond(lastRow.t + remMin * 60L).atZone(ZONE))
        val stage = if (clscUp !in IDLE_CLSC_CODES) clscRaw else "Descaling"
        val cycleNote = if (allCltr.isNotEmpty()) " · ${rows[allCltr.last()].cltr!!.toInt()}h cycle" else ""
        return MaintenanceInfo(
            title = "Deep clean active",
            progress = (remMin / 60f).coerceIn(0f, 1f),
            ringMain = "${remMin}m",
            ringSub = "left",
            colorHex = "#38BDF8",
            headline = "Cleaning (~$finish) · $remMin min left",
            detail = "Stage: $stage$cycleNote",
            how = listOf(
                HowLine(HowKind.SOURCE, "A deep clean is running: the purifier counts down its own minutes left " +
                    "and reports the stage ($stage)."),
                HowLine(HowKind.NUMBERS, "$remMin min left → done around $finish."),
            ),
        )
    }

    val s = rows.seriesSinceReset(50.0) { it.cltr }
    val last = rows.lastIndex
    val currentH = rows[s.last()].cltr!!
    var cycleTotal = wathVal ?: max(1350.0, s.maxOf { rows[it].cltr!! })
    cycleTotal = maxOf(cycleTotal, currentH, 1.0)

    val spanDays = max((rows[last].t - rows[s.first()].t) / 86400.0, 1.0 / 24.0)
    val mistHours = rows.hoursWhere(s.first(), last) { it.misting }
    val dailyMist = if (spanDays > 0) mistHours / spanDays else 0.0

    val levels = s.map { rows[it].cltr!! }.distinct().sortedDescending()
    fun firstT(level: Double) = rows[s.first { rows[it].cltr == level }].t
    var methodText = ""
    fun calibrated(firstVal: Double, lastVal: Double): Pair<Double, String> {
        val wallHours = (firstT(lastVal) - firstT(firstVal)) / 3600.0
        val dropped = firstVal - lastVal
        return if (dropped > 0 && wallHours > 0) {
            methodText = "Measured: the counter went down ${f0(dropped)} h while ${f0(wallHours)} h of real time passed " +
                "→ ${f1(wallHours / dropped)} real hours per counter hour."
            wallHours / dropped to "Calibrated (${f0(dropped)}h drop)"
        } else {
            methodText = "Misting ${f1(dailyMist)} h a day → ${f1(1.0 / max(dailyMist / 24.0, 0.01))} real hours per counter hour."
            1.0 / max(dailyMist / 24.0, 0.01) to "Duty-cycle estimate"
        }
    }
    val (wallPerCltrHour, mode) = when {
        levels.size >= 3 -> calibrated(levels[1], levels.last())
        levels.size == 2 -> calibrated(levels[0], levels.last())
        dailyMist >= 0.5 -> {
            methodText = "The counter hasn't moved yet: misting ${f1(dailyMist)} h a day → " +
                "${f1(1.0 / (dailyMist / 24.0))} real hours per counter hour."
            1.0 / (dailyMist / 24.0) to "Duty-cycle (${f1(dailyMist)}h/d)"
        }
        else -> {
            methodText = "Little misting logged yet, so 12 h of misting a day is assumed (2 real hours per counter hour)."
            2.0 to "Baseline (12h/d assumed)"
        }
    }

    val remWallHours = min(currentH * wallPerCltrHour, 24.0 * 3650.0)
    val remDays = remWallHours / 24.0
    val estDate = fmtDate(rows[last].t + (remWallHours * 3600).toLong())
    val pct = min(currentH / cycleTotal * 100.0, 100.0)
    return MaintenanceInfo(
        title = "Deep clean cycle",
        progress = (pct / 100.0).toFloat(),
        ringMain = "${f0(currentH)}h",
        ringSub = "${f0(pct)}%",
        colorHex = when {
            remDays <= 3 -> "#EF4444"
            remDays <= 14 -> "#F59E0B"
            else -> "#2DD4BF"
        },
        headline = "Clean ~$estDate (${f0(remDays)}d / ${f0(currentH)}h mist)",
        detail = "$mode · ${f1(dailyMist)}h mist/day",
        how = listOf(
            HowLine(HowKind.SOURCE, "The purifier counts down misting hours to its next deep clean: ${f0(currentH)} of a " +
                "${f0(cycleTotal)} h cycle left. It only moves while the humidifier mists."),
            HowLine(HowKind.METHOD, methodText),
            HowLine(HowKind.NUMBERS, "${f0(currentH)} h × ${f1(wallPerCltrHour)} = ${f0(remWallHours)} h ≈ ${f0(remDays)} days → ~$estDate."),
        ),
    )
}

// --- water tank --------------------------------------------------------------------------------

private fun predictWaterTank(rows: List<Reading>, notes: TankNotes): MaintenanceInfo {
    val last = rows.lastIndex
    val lastWacd = rows[last].wacd.trim().uppercase()
    val hasWacd = lastWacd.isNotEmpty()
    val isEmpty = hasWacd && lastWacd != "NONE"

    // Refill = an alert clearing (TNKE empty or TNKP tank out → NONE).
    // Empty  = start of a real "tank empty" (taking the tank out to top it up doesn't count).
    val valid = rows.indices.filter { rows[it].wacd.isNotBlank() }
    val autoRefills = mutableListOf<Long>()   // timestamps (epoch s)
    val autoEmpties = mutableListOf<Long>()
    for (k in valid.indices) {
        val code = rows[valid[k]].wacd
        val prev = if (k > 0) rows[valid[k - 1]].wacd else null
        val alert = code != "NONE"
        val prevAlert = prev != null && prev != "NONE"
        if (!alert && prevAlert) autoRefills += rows[valid[k]].t
        val emptyCode = alert && code != "TNKP"
        val prevEmptyCode = prevAlert && prev != "TNKP"
        if (emptyCode && !prevEmptyCode) autoEmpties += rows[valid[k]].t
    }

    // Notes fill in what the sensor missed; a note within 30 min of a known event is the same event.
    fun merge(auto: List<Long>, manual: List<Long>): List<Long> {
        val out = auto.toMutableList()
        for (m in manual) {
            if (m in rows.first().t..rows[last].t && out.all { kotlin.math.abs(m - it) > 30 * 60 }) out += m
        }
        return out.sorted()
    }
    val refills = merge(autoRefills, notes.refills)
    val empties = merge(autoEmpties, notes.empties)
    // Like df.loc[a:b]: first row at/after a, last row at/before b.
    fun firstAtOrAfter(t: Long) = rows.indexOfFirst { it.t >= t }
    fun lastAtOrBefore(t: Long) = rows.indexOfLast { it.t <= t }

    // Average misting hours of one full tank, from complete refill → empty cycles.
    val calibrated = mutableListOf<Double>()
    for ((i, r) in refills.withIndex()) {
        val nextRefill = refills.getOrNull(i + 1)
        val e = empties.firstOrNull { it > r } ?: continue
        if (nextRefill == null || e < nextRefill) {
            val mistH = rows.hoursWhere(firstAtOrAfter(r), lastAtOrBefore(e)) { it.misting }
            if (mistH >= 4.0) calibrated += mistH
        }
    }
    val tankTotal = if (calibrated.isNotEmpty()) calibrated.average() else 24.0
    val calLabel = if (calibrated.isNotEmpty()) "Calibrated" else "Baseline"

    val cycleStart = refills.lastOrNull()?.let(::firstAtOrAfter) ?: 0
    val usedMist = rows.hoursWhere(cycleStart, last) { it.misting }

    val source = HowLine(HowKind.SOURCE, "This model reports \"tank empty\" and \"tank removed\" as warnings; " +
        "misting time comes from the purifier's \"mist active\" state. Both are logged every minute.")
    val method = HowLine(HowKind.METHOD, if (calibrated.isNotEmpty())
        "One tank lasts ${f1(tankTotal)} h of misting on your purifier — the average of ${calibrated.size} full refill → empty " +
            (if (calibrated.size == 1) "cycle." else "cycles.")
    else "No full refill → empty cycle seen yet, so ~24 h of misting per 5 L tank is assumed.")
    val lastRefill = refills.lastOrNull()
    val refillText = when {
        lastRefill == null -> "No refill seen yet, so misting is counted from the start of the history"
        lastRefill in autoRefills -> "Last refill ${DAY_TIME.format(Instant.ofEpochSecond(lastRefill).atZone(ZONE))} (detected)"
        else -> "Last refill ${DAY_TIME.format(Instant.ofEpochSecond(lastRefill).atZone(ZONE))} (your note)"
    }

    if (!hasWacd) {
        return MaintenanceInfo("Water tank", 0f, "—", "n/a", "#94A3B8", "Update logger.py", "Missing wacd column")
    }
    if (isEmpty) {
        val removed = lastWacd == "TNKP"
        return MaintenanceInfo(
            title = "Water tank",
            progress = 0f,
            ringMain = "0%",
            ringSub = if (removed) "out" else "empty",
            colorHex = "#EF4444",
            headline = if (removed) "Put the tank back" else "Refill tank now",
            detail = "${f1(usedMist)}h mist logged this cycle",
            how = listOf(
                source,
                HowLine(HowKind.NUMBERS, if (removed) "The purifier says the tank is out right now."
                else "The purifier says the tank is empty right now. $refillText; ${f1(usedMist)} h of misting since."),
                method,
            ),
        )
    }

    val remMist = max(tankTotal - usedMist, 0.5)
    val remPct = (remMist / tankTotal * 100.0).coerceIn(3.0, 100.0)
    val recent = rows.filter { it.t > rows[last].t - 24 * 3600 }
    val duty = if (recent.isNotEmpty()) recent.count { it.misting }.toDouble() / recent.size else 0.0

    val headline: String
    val detail: String
    val timeText: String
    if (duty >= 0.05) {
        val remRealH = remMist / duty
        val est = Instant.ofEpochSecond(rows[last].t + (remRealH * 3600).toLong()).atZone(ZONE)
        val whenStr = roughWhen(Instant.ofEpochSecond(rows[last].t).atZone(ZONE).toLocalDate(), est)
        headline = "Refill $whenStr"
        detail = "~${f0(remRealH)}h left · ${f1(usedMist)}h mist used ($calLabel)"
        timeText = "It misted ${f0(duty * 100)} % of the last 24 h → ${f1(remMist)} h ÷ ${f2(duty)} ≈ ${f0(remRealH)} h → $whenStr. " +
            "It is a prediction, so only the part of the day is shown."
    } else {
        headline = "~${f0(remMist)}h mist left"
        detail = "Humidifier idle · ${f1(usedMist)}h used ($calLabel)"
        timeText = "The humidifier hardly misted in the last 24 h, so there is no time estimate."
    }
    return MaintenanceInfo(
        title = "Water tank",
        progress = (remPct / 100.0).toFloat(),
        ringMain = "OK",
        ringSub = "~${f0(remPct)}%",
        colorHex = if (remPct <= 20.0) "#F59E0B" else "#22C55E",
        headline = headline,
        detail = detail,
        how = listOf(
            source,
            method,
            HowLine(HowKind.NUMBERS, "$refillText; misted ${f1(usedMist)} h since → ${f1(remMist)} h (~${f0(remPct)} %) left."),
            HowLine(HowKind.NUMBERS, timeText),
            HowLine(HowKind.NOTE, "Refill notes saved on the collector count too."),
        ),
    )
}
