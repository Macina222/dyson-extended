package pl.mzych.dysonextended

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import pl.mzych.dysonextended.data.episodeStats
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.ViewTimeline
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.mzych.dysonextended.data.AppSettings
import pl.mzych.dysonextended.data.DailyReport
import pl.mzych.dysonextended.data.DayStats
import pl.mzych.dysonextended.data.HistoryStore
import pl.mzych.dysonextended.data.POLLUTANT_KEYS
import pl.mzych.dysonextended.data.POLLUTANT_LABELS
import pl.mzych.dysonextended.data.POLLUTANT_UNITS
import pl.mzych.dysonextended.data.REPORT_ZONE
import pl.mzych.dysonextended.data.TIERS
import pl.mzych.dysonextended.data.Episode
import pl.mzych.dysonextended.data.IJP_LEVELS
import pl.mzych.dysonextended.data.MonthlyReport
import pl.mzych.dysonextended.data.ROUTINE_METRICS
import pl.mzych.dysonextended.data.WeeklyReport
import pl.mzych.dysonextended.data.buildMonthlyReport
import pl.mzych.dysonextended.data.buildDailyReport
import pl.mzych.dysonextended.data.buildWeeklyReport
import pl.mzych.dysonextended.data.mondayOf
import pl.mzych.dysonextended.data.firstDay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

enum class ReportPeriod(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month") }

private val GOOD_GREEN = Color(0xFF22C55E)
private val WORSE_RED = Color(0xFFEF4444)
private val AMBER = Color(0xFFF59E0B)
private val SKY = Color(0xFF38BDF8)

/** Colours for "which pollutant dominated" — distinct from the tier colours. */
private val POLLUTANT_COLORS = mapOf(
    "pm25" to Color(0xFF3B82F6),
    "pm10" to Color(0xFF8B5CF6),
    "voc" to Color(0xFFF59E0B),
    "nox" to Color(0xFFEF4444),
    "hcho" to Color(0xFF14B8A6),
)

private val DAY_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val WEEKDAY_FMT = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val MONTH_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val MONTH_SHORT_FMT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

@Composable
fun ReportsScreen(nowModel: NowModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    var period by rememberSaveable { mutableStateOf(ReportPeriod.DAY) }
    val today = LocalDate.now(REPORT_ZONE)
    var dayEpoch by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val day = LocalDate.ofEpochDay(dayEpoch)
    var weekEpoch by rememberSaveable { mutableLongStateOf(mondayOf(today).toEpochDay()) }
    val weekStart = LocalDate.ofEpochDay(weekEpoch)
    var monthIndex by rememberSaveable { mutableIntStateOf(YearMonth.now(REPORT_ZONE).let { it.year * 12 + it.monthValue - 1 }) }
    val month = YearMonth.of(monthIndex / 12, monthIndex % 12 + 1)
    var monthly by remember { mutableStateOf<MonthlyReport?>(null) }
    var report by remember { mutableStateOf<DailyReport?>(null) }
    var weekly by remember { mutableStateOf<WeeklyReport?>(null) }
    var first by remember { mutableStateOf<LocalDate?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    // Dyson | IJP on the "Time in air quality class" card; shared by Day, Week and Month.
    var classScale by rememberSaveable { mutableStateOf(ClassScale.DYSON) }

    // Recompute when the period changes, after every history sync, or when the alert limits change.
    LaunchedEffect(period, dayEpoch, weekEpoch, monthIndex, nowModel.historyVersion, AppSettings.thresholds) {
        val rows = HistoryStore.readings(context)
        first = firstDay(rows)
        withContext(Dispatchers.Default) {
            when (period) {
                ReportPeriod.DAY -> report = buildDailyReport(rows, day, AppSettings.thresholds)
                ReportPeriod.WEEK -> weekly = buildWeeklyReport(rows, weekStart, AppSettings.thresholds)
                ReportPeriod.MONTH -> monthly = buildMonthlyReport(rows, month, AppSettings.thresholds)
            }
        }
    }

    RefreshBox(isRefreshing = nowModel.refreshing, onRefresh = nowModel::refresh, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle("Reports")
            SegmentedChoice(ReportPeriod.entries, selected = period, label = { it.label }, onSelect = { period = it })

            when (period) {
                ReportPeriod.DAY -> {
                    PeriodNavigator(
                        label = when (day) {
                            today -> "Today · ${DAY_FMT.format(day)} (so far)"
                            today.minusDays(1) -> "Yesterday · ${DAY_FMT.format(day)}"
                            else -> WEEKDAY_FMT.format(day)
                        },
                        canGoBack = first?.let { day > it } ?: false,
                        canGoForward = day < today,
                        onPrev = { dayEpoch-- },
                        onNext = { dayEpoch++ },
                        onPick = { pickerOpen = true },
                    )
                    val r = report
                    when {
                        r == null || r.day != day -> LoadingCards()
                        !r.current.hasData -> EmptyCard("No readings for this day.")
                        else -> DailyContent(r, classScale) { classScale = it }
                    }
                }
                ReportPeriod.WEEK -> {
                    val thisWeek = mondayOf(today)
                    val range = "${DAY_FMT.format(weekStart)} – ${DAY_FMT.format(weekStart.plusDays(6))}"
                    PeriodNavigator(
                        label = when (weekStart) {
                            thisWeek -> "This week · $range (so far)"
                            thisWeek.minusWeeks(1) -> "Last week · $range"
                            else -> range
                        },
                        canGoBack = first?.let { weekStart > mondayOf(it) } ?: false,
                        canGoForward = weekStart < thisWeek,
                        onPrev = { weekEpoch -= 7 },
                        onNext = { weekEpoch += 7 },
                        onPick = { pickerOpen = true },
                    )
                    val w = weekly
                    when {
                        w == null || w.weekStart != weekStart -> LoadingCards()
                        !w.current.hasData -> EmptyCard("No readings for this week.")
                        else -> WeeklyContent(w, classScale) { classScale = it }
                    }
                }
                ReportPeriod.MONTH -> {
                    val thisMonth = YearMonth.now(REPORT_ZONE)
                    val name = MONTH_FMT.format(month)
                    PeriodNavigator(
                        label = when (month) {
                            thisMonth -> "This month · ${MONTH_SHORT_FMT.format(month)} (so far)"
                            thisMonth.minusMonths(1) -> "Last month · ${MONTH_SHORT_FMT.format(month)}"
                            else -> name
                        },
                        canGoBack = first?.let { month > YearMonth.from(it) } ?: false,
                        canGoForward = month < thisMonth,
                        onPrev = { monthIndex-- },
                        onNext = { monthIndex++ },
                        onPick = { pickerOpen = true },
                    )
                    val m = monthly
                    when {
                        m == null || m.month != month -> LoadingCards()
                        !m.current.hasData -> EmptyCard("No readings for this month.")
                        // Tapping a calendar day opens that day's report.
                        else -> MonthlyContent(m, classScale, { classScale = it }, onOpenDay = { d -> dayEpoch = d.toEpochDay(); period = ReportPeriod.DAY })
                    }
                }
            }
            BottomBarSpacer()
        }
    }

    if (pickerOpen) {
        // Picking a day jumps the Day report there; in Week / Month it opens the week / month containing it.
        ReportDatePicker(
            initial = when (period) {
                ReportPeriod.DAY -> day
                ReportPeriod.WEEK -> weekStart
                ReportPeriod.MONTH -> month.atDay(1)
            },
            first = first ?: today,
            today = today,
            onDismiss = { pickerOpen = false },
            onPicked = { d ->
                pickerOpen = false
                when (period) {
                    ReportPeriod.DAY -> dayEpoch = d.toEpochDay()
                    ReportPeriod.WEEK -> weekEpoch = mondayOf(d).toEpochDay()
                    ReportPeriod.MONTH -> monthIndex = d.year * 12 + d.monthValue - 1
                }
            },
        )
    }
}

/** ‹  label ▾  › — arrows step to the previous / next period; tapping the label opens a calendar. */
@Composable
private fun PeriodNavigator(
    label: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPick: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = onPrev, enabled = canGoBack) { Icon(Icons.Rounded.ChevronLeft, "Previous") }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onPick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = "Pick a date", tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                modifier = Modifier.padding(start = 6.dp))
        }
        IconButton(onClick = onNext, enabled = canGoForward) { Icon(Icons.Rounded.ChevronRight, "Next") }
    }
}

/** Material calendar dialog; only days from the first reading up to today can be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportDatePicker(initial: LocalDate, first: LocalDate, today: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    // The date picker counts days as milliseconds at UTC midnight.
    fun LocalDate.utcMillis() = atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    fun Long.toDate() = Instant.ofEpochMilli(this).atZone(java.time.ZoneOffset.UTC).toLocalDate()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.coerceIn(first, today).utcMillis(),
        yearRange = first.year..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.toDate() in first..today
            override fun isSelectableYear(year: Int) = year in first.year..today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { onPicked(it.toDate()) } ?: onDismiss() }) { Text("Open") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = state)
    }
}

@Composable
private fun DailyContent(r: DailyReport, scale: ClassScale, onScale: (ClassScale) -> Unit) {
    val cur = r.current
    val prev = r.previous.takeIf { it.hasData }
    val vsText = if (r.isToday) "vs yesterday, same hours" else "vs ${DAY_FMT.format(r.day.minusDays(1))}"

    ScoreCard(cur, prev, vsText, noun = "day")
    TakeawaysCard(cur)
    KpiGrid(cur, prev)
    DonutPair(cur, prev, scale, onScale)
    SensorRingsCard(cur)
    HourStripCard(cur, prev, r.isToday)
}

// --- building blocks ---------------------------------------------------------------------------

@Composable
private fun ReportCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/**
 * "▲ 3.2" in green when the change is good, red when bad, grey when there's no better/worse
 * ([higherIsBetter] == null, e.g. temperature).
 */
@Composable
private fun DeltaPill(delta: Double?, unit: String, decimals: Int, higherIsBetter: Boolean?, suffix: String? = null) {
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    if (delta == null) {
        Text("No data to compare", style = MaterialTheme.typography.labelSmall, color = neutral)
        return
    }
    val shown = "%.${decimals}f".format(abs(delta))
    // Compare numbers, not the formatted text: the phone's locale may write "11,3".
    val isZero = abs(delta) < 0.5 * Math.pow(10.0, -decimals.toDouble())
    val color = when {
        isZero || higherIsBetter == null -> neutral
        (delta > 0) == higherIsBetter -> GOOD_GREEN
        else -> WORSE_RED
    }
    val arrow = when {
        isZero -> "="
        delta > 0 -> "▲"
        else -> "▼"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$arrow $shown$unit",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier
                .background(color.copy(alpha = 0.14f), RoundedCornerShape(50))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
        if (suffix != null) {
            Text(suffix, style = MaterialTheme.typography.labelSmall, color = neutral, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

private fun diff(a: Double?, b: Double?) = if (a != null && b != null) a - b else null

// --- 1. Day score ------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScoreCard(cur: DayStats, prev: DayStats?, vsText: String, noun: String) {
    val good = cur.goodPct
    val (title, faceTier) = when {
        good >= 98 -> "Excellent air" to "Good"
        good >= 90 -> "Good $noun" to "Moderate"
        good >= 75 -> "Mixed $noun" to "Bad"
        else -> "Rough $noun" to "Very bad"
    }
    ReportCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(
                    progress = { (good / 100.0).toFloat() },
                    color = GOOD_GREEN,
                    modifier = Modifier.size(92.dp),
                )
                Text("%.0f%%".format(good), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text("of the time in Dyson's Good tier", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                DeltaPill(diff(good, prev?.goodPct), " pp", 1, higherIsBetter = true, suffix = vsText)
            }
            Icon(tierFace(faceTier), contentDescription = null, modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary)
        }
    }
}

// --- 2. Instant takeaways ----------------------------------------------------------------------

@Composable
private fun TakeawaysCard(s: DayStats) {
    ReportCard {
        CardHeader(Icons.Rounded.AutoAwesome, "Instant takeaways")
        if (s.goodPct >= 98) {
            Takeaway(Icons.Rounded.CheckCircle, GOOD_GREEN, "Good air for %.1f%% of the day.".format(s.goodPct))
        } else {
            Takeaway(Icons.Rounded.Info, AMBER,
                "Good for %.1f%% of the day, Moderate or worse during spikes.".format(s.goodPct))
        }
        s.peak?.let { p ->
            val (tierName, tierHex) = TIERS[p.tier]
            Takeaway(Icons.AutoMirrored.Rounded.TrendingUp, hexColor(tierHex),
                "Peak: ${POLLUTANT_LABELS[p.key]} ${fmtValue(p.key, p.value)} ${POLLUTANT_UNITS[p.key]} ($tierName) at ${hm(p.t)}.")
        }
        s.cleanestHour?.let { (v, t) ->
            Takeaway(Icons.Rounded.Bedtime, SKY, "Cleanest hour: PM2.5 %.1f µg/m³ around %s.".format(v, hm(t)))
        }
        s.mistPct?.let { m ->
            val hum = s.avg["humidity_pct"]?.let { ", humidity averaged %.0f%%".format(it) } ?: ""
            Takeaway(Icons.Rounded.WaterDrop, SKY, "Humidifier misted %.0f%% of the time (~%.1f h)%s.".format(m, s.mistHours, hum))
        }
        val above = s.minutesAbove.filterValues { it >= 1 }
        if (above.isEmpty()) {
            Takeaway(Icons.Rounded.Verified, GOOD_GREEN, "Stayed under all your alert limits.")
        } else {
            Takeaway(Icons.Rounded.Timer, AMBER, "Above your limits: " +
                above.entries.joinToString(" · ") { "${POLLUTANT_LABELS[it.key]} ${fmtMinutes(it.value)}" })
        }
    }
}

@Composable
private fun Takeaway(icon: ImageVector, color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).background(color.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
    }
}

// --- 3. KPI grid -------------------------------------------------------------------------------

@Composable
private fun KpiGrid(cur: DayStats, prev: DayStats?) {
    val pm = cur.avg["pm25"]
    val voc = cur.avg["voc"]
    val t = cur.avg["temp_c"]
    val h = cur.avg["humidity_pct"]
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KpiCard(Icons.Rounded.Grain, "Avg PM2.5", pm?.let { "%.1f µg/m³".format(it) } ?: "—", Modifier.weight(1f)) {
            DeltaPill(diff(pm, prev?.avg?.get("pm25")), "", 1, higherIsBetter = false)
        }
        KpiCard(Icons.Rounded.Science, "Avg VOC", voc?.let { "%.1f index".format(it) } ?: "—", Modifier.weight(1f)) {
            DeltaPill(diff(voc, prev?.avg?.get("voc")), "", 1, higherIsBetter = false)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KpiCard(Icons.Rounded.Thermostat, "Climate",
            if (t != null && h != null) "%.1f °C · %.0f%%".format(t, h) else "—", Modifier.weight(1f)) {
            // Both halves of "Climate" get their own comparison; wraps to two lines if narrow.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DeltaPill(diff(t, prev?.avg?.get("temp_c")), " °C", 1, higherIsBetter = null)
                if (prev != null) DeltaPill(diff(h, prev.avg["humidity_pct"]), "%", 0, higherIsBetter = null)
            }
        }
        KpiCard(Icons.Rounded.Opacity, "Mist duty", cur.mistPct?.let { "%.0f%%".format(it) } ?: "—", Modifier.weight(1f)) {
            DeltaPill(diff(cur.mistPct, prev?.mistPct), " pp", 0, higherIsBetter = null)
        }
    }
}

@Composable
private fun KpiCard(icon: ImageVector, title: String, value: String, modifier: Modifier, delta: @Composable () -> Unit) {
    ReportCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp))
        }
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        delta()
    }
}

// --- 4. Donuts ---------------------------------------------------------------------------------

/** Which scale the "Time in air quality class" card uses. */
enum class ClassScale(val label: String) { DYSON("Dyson"), IJP("Polish index (IJP)") }

/** "Time in air quality class" (with the Dyson | IJP switch) and "Main pollutant" below it, both full width. */
@Composable
private fun DonutPair(cur: DayStats, prev: DayStats?, scale: ClassScale, onScale: (ClassScale) -> Unit) {
    ClassCard(cur, prev, scale, onScale)
    DominantDonutCard(cur, prev)
}

@Composable
private fun ClassCard(cur: DayStats, prev: DayStats?, scale: ClassScale, onScale: (ClassScale) -> Unit) {
    ReportCard {
        CardHeader(Icons.Rounded.DonutLarge, "Time in air quality class")
        SegmentedChoice(ClassScale.entries, selected = scale, label = { it.label }, onSelect = onScale)
        // Both scales: share of time per class, judged by the worst sensor of each reading.
        val classes: List<Pair<String, Color>>
        val shares: List<Double>
        val prevShares: List<Double>?
        if (scale == ClassScale.DYSON) {
            classes = TIERS.map { (name, hex) -> name to hexColor(hex) }
            shares = cur.tierShares
            prevShares = prev?.tierShares
        } else {
            classes = IJP_LEVELS.map { it.label to hexColor(it.color) }
            shares = cur.ijpShares
            prevShares = prev?.ijpShares
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Donut(
                slices = classes.mapIndexed { i, (_, c) -> DonutSlice(shares[i], c) },
                modifier = Modifier.size(120.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (scale == ClassScale.DYSON) {
                        Text("%.0f%%".format(cur.goodPct), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Good", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(cur.meanIjp?.let { "%.2f".format(it) } ?: "—", style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold)
                        Text("mean", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                classes.forEachIndexed { i, (name, color) ->
                    if (shares[i] >= 0.05 || (prevShares?.get(i) ?: 0.0) >= 0.5) {
                        LegendRow(color, name, shares[i], prevShares?.get(i), higherIsBetter = i == 0)
                    }
                }
            }
        }
        if (scale == ClassScale.IJP) {
            // What the most common class means.
            val top = shares.withIndex().maxBy { it.value }.index
            Takeaway(Icons.Rounded.Info, hexColor(IJP_LEVELS[top].color), "Mostly ${IJP_LEVELS[top].label}: ${IJP_LEVELS[top].meaning}")
        }
    }
}

@Composable
private fun DominantDonutCard(cur: DayStats, prev: DayStats?) {
    val top = cur.dominantShares.maxByOrNull { it.value }
    ReportCard {
        CardHeader(Icons.Rounded.PieChart, "Main pollutant")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Donut(
                slices = POLLUTANT_KEYS.map { DonutSlice(cur.dominantShares[it] ?: 0.0, POLLUTANT_COLORS.getValue(it)) },
                modifier = Modifier.size(120.dp),
            ) {
                if (top != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(pollutantIcon(top.key), contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(POLLUTANT_LABELS.getValue(top.key), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                POLLUTANT_KEYS.sortedByDescending { cur.dominantShares[it] ?: 0.0 }.forEach { k ->
                    val share = cur.dominantShares[k] ?: 0.0
                    if (share >= 0.05) LegendRow(POLLUTANT_COLORS.getValue(k), POLLUTANT_LABELS.getValue(k), share,
                        prev?.dominantShares?.get(k), higherIsBetter = null)
                }
            }
        }
        Text("Share of time each sensor was the worst one.", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Legend line: ● Name  42%  (+3) */
@Composable
private fun LegendRow(color: Color, name: String, pct: Double, prevPct: Double?, higherIsBetter: Boolean?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            modifier = Modifier.padding(start = 6.dp).weight(1f))
        Text(if (pct > 0 && pct < 1) "<1%" else "%.0f%%".format(pct), style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold)
        val d = prevPct?.let { (pct - it).roundToInt() }
        if (d != null && d != 0) {
            val c = when {
                higherIsBetter == null -> MaterialTheme.colorScheme.onSurfaceVariant
                (d > 0) == higherIsBetter -> GOOD_GREEN
                else -> WORSE_RED
            }
            Text(" %+d".format(d), style = MaterialTheme.typography.labelSmall, color = c)
        }
    }
}

// --- 5. Per-sensor rings -----------------------------------------------------------------------

@Composable
private fun SensorRingsCard(cur: DayStats) {
    val track = Color.Transparent
    ReportCard {
        CardHeader(Icons.Rounded.Sensors, "Good time per sensor")
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            POLLUTANT_KEYS.forEach { k ->
                val pct = cur.pollutantGoodPct[k]
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Donut(
                        slices = if (pct == null) emptyList() else listOf(DonutSlice(pct, GOOD_GREEN), DonutSlice(100 - pct, track)),
                        thickness = 6.dp,
                        modifier = Modifier.size(60.dp),
                    ) {
                        // Sensor icon (same as on Now) above the % inside the ring.
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(pollutantIcon(k), contentDescription = null, tint = POLLUTANT_COLORS.getValue(k),
                                modifier = Modifier.size(16.dp))
                            Text(pct?.let { "%.0f%%".format(it) } ?: "—", style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(POLLUTANT_LABELS.getValue(k), style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

// --- 6. Hour strip -----------------------------------------------------------------------------

@Composable
private fun HourStripCard(cur: DayStats, prev: DayStats?, isToday: Boolean) {
    val nowHour = Instant.now().atZone(REPORT_ZONE).hour
    ReportCard {
        CardHeader(Icons.Rounded.ViewTimeline, "Through the day")
        HourRow(cur.hourlySeverity, height = 30, future = if (isToday) nowHour else 24)
        Row(Modifier.fillMaxWidth()) {
            listOf("00", "06", "12", "18", "24").forEachIndexed { i, s ->
                Text(s, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (i == 0) TextAlign.Start else if (i == 4) TextAlign.End else TextAlign.Center,
                    modifier = Modifier.weight(1f))
            }
        }
        if (prev != null) {
            Text(if (isToday) "Yesterday" else "Day before", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            HourRow(prev.hourlySeverity, height = 10, future = 24)
        }
    }
}

/** 24 tiles coloured by each hour's average tier; hours still to come (today) are left empty. */
@Composable
private fun HourRow(values: List<Double?>, height: Int, future: Int) {
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        values.forEachIndexed { h, v ->
            val color = when {
                v == null || h > future -> empty
                else -> hexColor(TIERS[floor(v).toInt().coerceIn(0, TIERS.lastIndex)].second)
            }
            Box(Modifier.weight(1f).height(height.dp).background(color, RoundedCornerShape(4.dp)))
        }
    }
}

// --- states & helpers --------------------------------------------------------------------------

@Composable
private fun LoadingCards() {
    repeat(3) { ShimmerBox(Modifier.fillMaxWidth().height(if (it == 0) 124.dp else 96.dp), RoundedCornerShape(28.dp)) }
}

@Composable
private fun EmptyCard(text: String) {
    ReportCard {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 12.dp).width(320.dp))
    }
}

private fun hm(t: Long): String = HM.format(Instant.ofEpochSecond(t).atZone(REPORT_ZONE))

private fun fmtValue(key: String, v: Double): String = when (key) {
    "hcho" -> "%.3f".format(v)
    "voc", "nox" -> "%.1f".format(v)
    else -> "%.0f".format(v)
}

private fun fmtMinutes(m: Double): String {
    val total = m.roundToInt()
    return if (total >= 60) "${total / 60} h ${total % 60} min" else "$total min"
}

// =================================================================================================
// Weekly report
// =================================================================================================

private val LIME = Color(0xFF84CC16)
private val ORANGE = Color(0xFFF97316)

/** Bar colour for a day's % Good: green → lime → amber → orange. */
private fun goodColor(pct: Double): Color = when {
    pct >= 98 -> GOOD_GREEN
    pct >= 90 -> LIME
    pct >= 75 -> AMBER
    else -> ORANGE
}

private fun weekday(d: LocalDate): String = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH)

@Composable
private fun WeeklyContent(w: WeeklyReport, scale: ClassScale, onScale: (ClassScale) -> Unit) {
    val cur = w.current
    val prev = w.previous.takeIf { it.hasData }
    ScoreCard(cur, prev, if (w.isCurrent) "vs last week, same time" else "vs the week before", noun = "week")
    WeeklyTakeawaysCard(w)
    KpiGrid(cur, prev)
    GoodByDayCard(w)
    LevelsCard(w)
    HoursAboveCard(w)
    DonutPair(cur, prev, scale, onScale)
}

@Composable
private fun WeeklyTakeawaysCard(w: WeeklyReport) {
    val s = w.current
    val withData = w.days.withIndex().filter { it.value.hasData }
    ReportCard {
        CardHeader(Icons.Rounded.AutoAwesome, "Instant takeaways")
        Takeaway(if (s.goodPct >= 95) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
            if (s.goodPct >= 95) GOOD_GREEN else AMBER,
            "Good air for %.1f%% of the week.".format(s.goodPct))
        if (withData.size >= 2) {
            val best = withData.maxBy { it.value.goodPct }
            val worst = withData.minBy { it.value.goodPct }
            Takeaway(Icons.Rounded.EmojiEvents, GOOD_GREEN,
                "Best day: ${weekday(w.weekStart.plusDays(best.index.toLong()))} — %.0f%% Good.".format(best.value.goodPct))
            if (worst.index != best.index) {
                val peak = worst.value.peak?.let { p ->
                    " Peak ${POLLUTANT_LABELS[p.key]} ${fmtValue(p.key, p.value)} at ${hm(p.t)}."
                } ?: ""
                Takeaway(Icons.AutoMirrored.Rounded.TrendingDown, goodColor(worst.value.goodPct),
                    "Toughest day: ${weekday(w.weekStart.plusDays(worst.index.toLong()))} — %.0f%% Good.$peak".format(worst.value.goodPct))
            }
        }
        s.peak?.let { p ->
            val (tierName, tierHex) = TIERS[p.tier]
            val whenText = Instant.ofEpochSecond(p.t).atZone(REPORT_ZONE).let { "${weekday(it.toLocalDate())} ${hm(p.t)}" }
            Takeaway(Icons.AutoMirrored.Rounded.TrendingUp, hexColor(tierHex),
                "Peak of the week: ${POLLUTANT_LABELS[p.key]} ${fmtValue(p.key, p.value)} ${POLLUTANT_UNITS[p.key]} ($tierName), $whenText.")
        }
        s.mistPct?.let { m ->
            Takeaway(Icons.Rounded.WaterDrop, SKY, "Humidifier misted ~%.0f h in total (%.0f%% of the time).".format(s.mistHours, m))
        }
        val above = s.minutesAbove.filterValues { it >= 1 }
        if (above.isEmpty()) {
            Takeaway(Icons.Rounded.Verified, GOOD_GREEN, "Stayed under all your alert limits all week.")
        } else {
            Takeaway(Icons.Rounded.Timer, AMBER, "Above your limits: " +
                above.entries.joinToString(" · ") { "${POLLUTANT_LABELS[it.key]} ${fmtMinutes(it.value)}" })
        }
    }
}

// --- % Good day by day (this week vs last week) ------------------------------------------------

@Composable
private fun GoodByDayCard(w: WeeklyReport) {
    val today = LocalDate.now(REPORT_ZONE)
    val ghost = MaterialTheme.colorScheme.surfaceContainerHighest
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()

    ReportCard {
        CardHeader(Icons.Rounded.BarChart, "Good air, day by day")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            w.days.forEachIndexed { i, d ->
                val date = w.weekStart.plusDays(i.toLong())
                val prevPct = w.prevDays[i].takeIf { it.hasData }?.goodPct
                val pct = d.takeIf { it.hasData }?.goodPct
                val h by animateFloatAsState(if (shown) ((pct ?: 0.0) / 100).toFloat() else 0f, spec, label = "bar")
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(pct?.let { "%.0f".format(it) } ?: "—", style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold)
                    Box(Modifier.fillMaxWidth().height(96.dp).padding(top = 4.dp), contentAlignment = Alignment.BottomCenter) {
                        // Last week's same weekday: wide, faint bar behind.
                        if (prevPct != null) {
                            Box(Modifier.fillMaxWidth().fillMaxHeight((prevPct / 100).toFloat())
                                .background(ghost, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)))
                        }
                        if (pct != null) {
                            Box(Modifier.fillMaxWidth(0.55f).fillMaxHeight(h)
                                .background(goodColor(pct), RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)))
                        }
                    }
                    Text(weekday(date), style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                        color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(GOOD_GREEN, RoundedCornerShape(3.dp)))
            Text("this week", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 4.dp, end = 12.dp))
            Box(Modifier.size(10.dp).background(ghost, RoundedCornerShape(3.dp)))
            Text("last week", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

// --- Typical levels vs limits ------------------------------------------------------------------

@Composable
private fun LevelsCard(w: WeeklyReport) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val dotColor = MaterialTheme.colorScheme.onSurface
    val limitColor = MaterialTheme.colorScheme.onSurfaceVariant
    ReportCard {
        CardHeader(Icons.Rounded.Straighten, "Typical levels vs your limits")
        POLLUTANT_KEYS.forEach { k ->
            val lv = w.levels[k] ?: return@forEach
            val limit = AppSettings.thresholds[k]
            // Green: even the P95 stays under the limit; amber: only peaks cross it; red: half the time above.
            val barColor = when {
                limit == null || lv.p95 <= limit -> GOOD_GREEN
                lv.median <= limit -> AMBER
                else -> WORSE_RED
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(pollutantIcon(k), contentDescription = null, tint = POLLUTANT_COLORS.getValue(k), modifier = Modifier.size(18.dp))
                Text(POLLUTANT_LABELS.getValue(k), style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 6.dp).width(48.dp))
                Canvas(Modifier.weight(1f).height(22.dp)) {
                    val scaleMax = maxOf(lv.p95, limit ?: 0.0, 1e-9) * 1.3
                    fun x(v: Double) = (v / scaleMax).toFloat().coerceIn(0f, 1f) * size.width
                    val cy = size.height / 2
                    drawLine(track, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(barColor, Offset(x(lv.median), cy), Offset(maxOf(x(lv.p95), x(lv.median) + 1f), cy),
                        strokeWidth = 10.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(dotColor, radius = 5.dp.toPx(), center = Offset(x(lv.median), cy))
                    if (limit != null) {
                        drawLine(limitColor, Offset(x(limit), 0f), Offset(x(limit), size.height), strokeWidth = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                    }
                }
                Text("${fmtValue(k, lv.median)} · ${fmtValue(k, lv.p95)}", style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.End, modifier = Modifier.width(84.dp))
            }
        }
        Text("● median → bar end P95 · dashed line = your limit (Settings)",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --- Hours above the limits, per day -----------------------------------------------------------

@Composable
private fun HoursAboveCard(w: WeeklyReport) {
    val today = LocalDate.now(REPORT_ZONE)
    val perDay = w.days.map { d -> POLLUTANT_KEYS.associateWith { d.minutesAbove[it] ?: 0.0 } }
    val maxTotal = perDay.maxOf { it.values.sum() }
    val used = POLLUTANT_KEYS.filter { k -> perDay.any { (it[k] ?: 0.0) >= 1 } }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val grow by animateFloatAsState(if (shown) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "grow")

    ReportCard {
        CardHeader(Icons.Rounded.Timer, "Time above your limits")
        if (used.isEmpty()) {
            Takeaway(Icons.Rounded.Verified, GOOD_GREEN, "Nothing above your limits this week.")
            return@ReportCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            perDay.forEachIndexed { i, mins ->
                val date = w.weekStart.plusDays(i.toLong())
                val total = mins.values.sum()
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(if (total >= 1) fmtHoursShort(total) else "", style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Column(
                        Modifier.fillMaxWidth(0.7f).height(90.dp).padding(top = 4.dp),
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        // One stacked segment per pollutant, in the "Dominant pollutant" colours.
                        used.reversed().forEach { k ->
                            val m = mins[k] ?: 0.0
                            if (m >= 1) {
                                Box(Modifier.fillMaxWidth().height((86 * m / maxTotal * grow).dp)
                                    .padding(top = 1.dp)
                                    .background(POLLUTANT_COLORS.getValue(k), RoundedCornerShape(4.dp)))
                            }
                        }
                    }
                    Text(weekday(date), style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                        color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            used.forEach { k ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(pollutantIcon(k), contentDescription = null, tint = POLLUTANT_COLORS.getValue(k), modifier = Modifier.size(14.dp))
                    Text("${POLLUTANT_LABELS[k]} ${fmtMinutes(w.current.minutesAbove[k] ?: 0.0)}",
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    }
}

private fun fmtHoursShort(minutes: Double): String =
    if (minutes >= 60) "%.1fh".format(minutes / 60) else "${minutes.roundToInt()}m"

// =================================================================================================
// Monthly report
// =================================================================================================

/** Linear colour scale through evenly spaced stops; [f] in 0..1. */
private fun colorScale(stops: List<Color>, f: Double): Color {
    val x = f.coerceIn(0.0, 1.0) * (stops.size - 1)
    val i = x.toInt().coerceAtMost(stops.size - 2)
    return lerp(stops[i], stops[i + 1], (x - i).toFloat())
}

/** PM_COLORSCALE in app.py: dark green → green → yellow → orange → red. */
private val PM_STOPS = listOf(Color(0xFF166534), Color(0xFF22C55E), Color(0xFFEAB308), Color(0xFFF97316), Color(0xFFEF4444))
private val VOC_STOPS = listOf(Color(0xFFFFF3B0), Color(0xFFFECC5C), Color(0xFFFD8D3C), Color(0xFFE31A1C))
private val HUM_STOPS = listOf(Color(0xFFDBEAFE), Color(0xFF60A5FA), Color(0xFF1D4ED8))
private val MIST_STOPS = listOf(Color(0xFFCCFBF1), Color(0xFF2DD4BF), Color(0xFF0F766E))
/** Plotly "Viridis" (dashboard's formaldehyde scale). */
private val VIRIDIS_STOPS = listOf(Color(0xFF440154), Color(0xFF3B528B), Color(0xFF21918C), Color(0xFF5EC962), Color(0xFFFDE725))

@Composable
private fun MonthlyContent(m: MonthlyReport, scale: ClassScale, onScale: (ClassScale) -> Unit, onOpenDay: (LocalDate) -> Unit) {
    val cur = m.current
    val prev = m.previous.takeIf { it.hasData }
    ScoreCard(cur, prev, if (m.isCurrent) "vs last month, same days" else "vs the month before", noun = "month")
    MonthlyTakeawaysCard(m)
    KpiGrid(cur, prev)
    UsageCards(m)
    CalendarCard(m, onOpenDay)
    RoutineCard(m)
    EpisodesCard(m.episodes)
    DonutPair(cur, prev, scale, onScale)
}

@Composable
private fun MonthlyTakeawaysCard(m: MonthlyReport) {
    val s = m.current
    val withData = m.days.withIndex().filter { it.value.hasData }
    ReportCard {
        CardHeader(Icons.Rounded.AutoAwesome, "Instant takeaways")
        Takeaway(if (s.goodPct >= 95) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
            if (s.goodPct >= 95) GOOD_GREEN else AMBER,
            "Good air for %.1f%% of the month (%d days logged).".format(s.goodPct, withData.size))
        if (withData.size >= 2) {
            val best = withData.maxBy { it.value.goodPct }
            val worst = withData.minBy { it.value.goodPct }
            Takeaway(Icons.Rounded.EmojiEvents, GOOD_GREEN,
                "Best day: ${WEEKDAY_FMT.format(m.month.atDay(best.index + 1))} — %.0f%% Good.".format(best.value.goodPct))
            if (worst.index != best.index) {
                Takeaway(Icons.AutoMirrored.Rounded.TrendingDown, goodColor(worst.value.goodPct),
                    "Toughest day: ${WEEKDAY_FMT.format(m.month.atDay(worst.index + 1))} — %.0f%% Good.".format(worst.value.goodPct))
            }
        }
        s.meanIjp?.let { ijp ->
            val lvl = IJP_LEVELS[ijp.roundToInt().coerceIn(0, 6)]
            Takeaway(Icons.Rounded.Flag, hexColor(lvl.color), "Average Polish index (IJP): %.2f — ${lvl.label.substringAfter("· ")}.".format(ijp))
        }
        s.mistPct?.let { mp ->
            Takeaway(Icons.Rounded.WaterDrop, SKY, "Humidifier misted ~%.0f h in total (%.0f%% of the time).".format(s.mistHours, mp))
        }
        val above = s.minutesAbove.filterValues { it >= 1 }
        if (above.isEmpty()) {
            Takeaway(Icons.Rounded.Verified, GOOD_GREEN, "Stayed under all your alert limits all month.")
        } else {
            Takeaway(Icons.Rounded.Timer, AMBER, "Above your limits: " +
                above.entries.joinToString(" · ") { "${POLLUTANT_LABELS[it.key]} ${fmtMinutes(it.value)}" })
        }
    }
}

// --- Water & filter used ----------------------------------------------------------------------

@Composable
private fun UsageCards(m: MonthlyReport) {
    val u = m.usage
    val p = m.prevUsage
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ReportCard(Modifier.weight(1f)) {
            CardHeader(Icons.Rounded.WaterDrop, "Water used")
            Text("~%.1f L".format(u.waterLitres), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            DeltaPill(p?.let { u.waterLitres - it.waterLitres }, " L", 1, higherIsBetter = null)
            UsageLine(Icons.Rounded.Opacity, "%.0f h misting".format(u.mistHours))
            UsageLine(Icons.Rounded.LocalDrink, when (u.refills) {
                null -> "Refills not logged"
                1 -> "1 tank refill"
                else -> "${u.refills} tank refills"
            })
        }
        ReportCard(Modifier.weight(1f)) {
            CardHeader(Icons.Rounded.FilterAlt, "Filter used")
            Text(u.filterUsedPct?.let { "−%.0f%%".format(it) } ?: "—", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold)
            // Less filter wear than last month is good.
            DeltaPill(diff(u.filterUsedPct, p?.filterUsedPct), " pp", 0, higherIsBetter = false)
            if (u.filterReplaced) {
                UsageLine(Icons.Rounded.Autorenew, "Replaced this month", GOOD_GREEN)
            } else if (u.filterStart != null && u.filterEnd != null) {
                UsageLine(Icons.Rounded.FilterAlt, "%.0f%% → %.0f%% left".format(u.filterStart, u.filterEnd))
            }
            UsageLine(Icons.Rounded.PowerSettingsNew, "%.0f h purifying".format(u.activeHours))
        }
    }
}

@Composable
private fun UsageLine(icon: ImageVector, text: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, modifier = Modifier.padding(start = 4.dp))
    }
}

// --- Calendar of daily PM2.5 -------------------------------------------------------------------

@Composable
private fun CalendarCard(m: MonthlyReport, onOpenDay: (LocalDate) -> Unit) {
    val today = LocalDate.now(REPORT_ZONE)
    val means = m.days.map { it.takeIf { d -> d.hasData }?.avg?.get("pm25") }
    val top = maxOf(35.0, means.filterNotNull().maxOrNull() ?: 0.0)   // PM_SCALE_MAX: scale reaches at least 35
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val lead = m.month.atDay(1).dayOfWeek.value - 1                 // blank cells before day 1 (Mon = 0)
    val cells = List(lead) { null } + (1..m.month.lengthOfMonth()).toList()

    ReportCard {
        CardHeader(Icons.Rounded.CalendarMonth, "Daily PM2.5 · tap a day")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { i ->
                    val dayNum = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (dayNum != null) {
                            val date = m.month.atDay(dayNum)
                            val mean = means[dayNum - 1]
                            val bg = mean?.let { colorScale(PM_STOPS, it / top) } ?: empty
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .then(if (date == today) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)) else Modifier)
                                    .clickable(enabled = mean != null) { onOpenDay(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$dayNum", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                                        color = if (mean != null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (mean != null) {
                                        Text("%.0f".format(mean), style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.85f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        ScaleLegend(PM_STOPS, "0", "%.0f µg/m³ (daily mean)".format(top))
    }
}

/** Gradient bar with its low / high labels. */
@Composable
private fun ScaleLegend(stops: List<Color>, low: String, high: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(low, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.padding(horizontal = 6.dp).weight(1f).height(8.dp)
            .background(Brush.horizontalGradient(stops), RoundedCornerShape(50)))
        Text(high, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --- Routine heatmap (weekday × hour) ----------------------------------------------------------

@Composable
private fun RoutineCard(m: MonthlyReport) {
    var metric by rememberSaveable { mutableStateOf("pm25") }
    val grid = m.routine.getValue(metric)
    val values = grid.flatten().filterNotNull()
    val vMin = values.minOrNull()
    val vMax = values.maxOrNull() ?: 0.0
    // Same colour scales as the dashboard's ROUTINE_METRIC_OPTIONS; PM scales reach at least PM_SCALE_MAX.
    val (stops, lo, hi, unit) = when (metric) {
        "pm25" -> RoutineScale(PM_STOPS, 0.0, maxOf(35.0, vMax), "µg/m³")
        "pm10" -> RoutineScale(PM_STOPS, 0.0, maxOf(50.0, vMax), "µg/m³")
        "voc", "nox" -> RoutineScale(VOC_STOPS, 0.0, maxOf(2.0, vMax), "index")
        "hcho" -> RoutineScale(VIRIDIS_STOPS, 0.0, maxOf(0.02, vMax), "mg/m³")
        "humidity_pct" -> RoutineScale(HUM_STOPS, vMin ?: 30.0, maxOf((vMin ?: 30.0) + 1, values.maxOrNull() ?: 60.0), "%")
        else -> RoutineScale(MIST_STOPS, 0.0, 100.0, "%")
    }
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest

    ReportCard {
        CardHeader(Icons.Rounded.Schedule, "Daily rhythm · weekday × hour")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            ROUTINE_METRICS.forEach { k ->
                FilterChip(
                    selected = metric == k,
                    onClick = { metric = k },
                    label = { Text(routineLabel(k)) },
                    leadingIcon = { Icon(routineIcon(k), contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
            }
        }
        val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        grid.forEachIndexed { d, hours ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(days[d], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(30.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(1.dp), modifier = Modifier.weight(1f)) {
                    hours.forEach { v ->
                        Box(Modifier.weight(1f).height(16.dp).background(
                            v?.let { colorScale(stops, (it - lo) / (hi - lo)) } ?: empty, RoundedCornerShape(3.dp)))
                    }
                }
            }
        }
        Row(Modifier.padding(start = 30.dp)) {
            listOf("00", "06", "12", "18", "24").forEachIndexed { i, s ->
                Text(s, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (i == 0) TextAlign.Start else if (i == 4) TextAlign.End else TextAlign.Center,
                    modifier = Modifier.weight(1f))
            }
        }
        val fmt = when (metric) { "voc", "nox" -> "%.1f"; "hcho" -> "%.3f"; else -> "%.0f" }
        ScaleLegend(stops, fmt.format(lo), "${fmt.format(hi)} $unit · ${routineLabel(metric)}")
    }
}

private fun routineLabel(k: String): String = when (k) {
    "humidity_pct" -> "Humidity"
    "mist" -> "Mist"
    else -> POLLUTANT_LABELS.getValue(k)
}

private fun routineIcon(k: String): ImageVector = when (k) {
    "humidity_pct" -> Icons.Rounded.WaterDrop
    "mist" -> Icons.Rounded.Opacity
    else -> pollutantIcon(k)
}

private data class RoutineScale(val stops: List<Color>, val lo: Double, val hi: Double, val unit: String)

// --- Pollution episodes ------------------------------------------------------------------------

/** How many episodes per sensor (donut) + how fast the air recovered; the worst ones in a fold-out list. */
@Composable
private fun EpisodesCard(episodes: List<Episode>) {
    var listOpen by rememberSaveable { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme
    ReportCard {
        CardHeader(Icons.Rounded.Bolt, "Pollution episodes & recovery")
        if (episodes.isEmpty()) {
            Takeaway(Icons.Rounded.Verified, GOOD_GREEN, "No spikes above your limits this month.")
            return@ReportCard
        }
        val st = episodeStats(episodes)
        val keys = POLLUTANT_KEYS.filter { (st.countByKey[it] ?: 0) > 0 }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Left: which sensor the spikes were on.
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Donut(
                    slices = keys.map { DonutSlice(100.0 * st.countByKey.getValue(it) / st.total, POLLUTANT_COLORS.getValue(it)) },
                    modifier = Modifier.size(116.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${st.total}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(if (st.total == 1) "episode" else "episodes", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    keys.forEach { k ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(pollutantIcon(k), contentDescription = null, tint = POLLUTANT_COLORS.getValue(k),
                                modifier = Modifier.size(14.dp))
                            Text("${POLLUTANT_LABELS[k]}  ${st.countByKey[k]}", style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
            // Right: how long the purifier needed to bring the air back under the limit.
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Back under the limit after the peak", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (st.avgRecoveryMin == null) {
                    Text("Still above the limit", style = MaterialTheme.typography.titleMedium, color = AMBER)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, tint = GOOD_GREEN, modifier = Modifier.size(22.dp))
                        Text(fmtMinutes(st.avgRecoveryMin), style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
                    }
                    Text("on average", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RecoveryLine(Icons.Rounded.Speed, "Fastest", st.minRecoveryMin!!)
                    RecoveryLine(Icons.Rounded.HourglassBottom, "Slowest", st.maxRecoveryMin!!)
                    val open = st.total - st.finished
                    if (open > 0) {
                        Text("+ $open still above the limit", style = MaterialTheme.typography.labelSmall, color = AMBER)
                    }
                }
            }
        }

        // Fold-out list of the worst episodes (closed by default).
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .clickable { listOpen = !listOpen }
                .padding(vertical = 6.dp),
        ) {
            Text(if (episodes.size > 3) "Worst 3 episodes" else "All episodes", style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            ExpandArrow(listOpen)
        }
        AnimatedVisibility(
            visible = listOpen,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                episodes.take(3).forEach { EpisodeRow(it) }
            }
        }
    }
}

@Composable
private fun RecoveryLine(icon: ImageVector, label: String, minutes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp).weight(1f))
        Text(fmtMinutes(minutes.toDouble()), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EpisodeRow(e: Episode) {
    val color = POLLUTANT_COLORS.getValue(e.key)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(color.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(pollutantIcon(e.key), contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("${POLLUTANT_LABELS[e.key]} peak ${fmtValue(e.key, e.peak)} ${POLLUTANT_UNITS[e.key]}",
                style = MaterialTheme.typography.titleSmall)
            Text("${WEEKDAY_FMT.format(Instant.ofEpochSecond(e.peakT).atZone(REPORT_ZONE))} ${hm(e.peakT)} · above limit ${fmtMinutes(e.durationMin.toDouble())}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (e.ongoing) Icons.Rounded.HourglassTop else Icons.Rounded.Restore, contentDescription = null,
                    tint = if (e.ongoing) AMBER else GOOD_GREEN, modifier = Modifier.size(14.dp))
                Text(if (e.ongoing) "Still above the limit" else "Back under the limit ${fmtMinutes(e.recoveryMin.toDouble())} after the peak",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}
