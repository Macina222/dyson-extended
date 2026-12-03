package pl.mzych.dysonextended.data

/**
 * Quick Tiles: up to [MAX_QUICK_TILES] small tiles under the Air quality card on Now, chosen by the
 * user. Order of the entries = order in the editor's "Available" list. Icons live in QuickTilesUi.kt.
 */
enum class QuickTile(val id: String, val label: String) {
    WATER("water", "Water tank"),
    FILTER("filter", "Filter"),
    DEEP_CLEAN("deep_clean", "Deep clean"),
    OUTSIDE("outside", "Outside"),
    AIRING("airing", "Airing window"),
    TODAY("today", "Good today"),
    ABOVE("above", "Above limits today"),
    FAN("fan", "Fan"),
    HUMIDIFIER("humidifier", "Humidifier"),
    BATTERY("battery", "Collector battery"),
}

const val MAX_QUICK_TILES = 3

/** Saved ids ("water,outside") → tiles. Unknown ids (from an older/newer app) and duplicates are skipped. */
fun parseQuickTiles(s: String?): List<QuickTile> =
    s.orEmpty().split(',')
        .mapNotNull { id -> QuickTile.entries.firstOrNull { it.id == id.trim() } }
        .distinct()
        .take(MAX_QUICK_TILES)

fun List<QuickTile>.serialize(): String = joinToString(",") { it.id }

/** On → off, off → on (added at the end); a 4th tile is refused. */
fun List<QuickTile>.toggle(tile: QuickTile): List<QuickTile> = when {
    tile in this -> this - tile
    size < MAX_QUICK_TILES -> this + tile
    else -> this
}

/** Swaps [tile] with its neighbour: [delta] −1 = up, +1 = down. At an edge nothing changes. */
fun List<QuickTile>.move(tile: QuickTile, delta: Int): List<QuickTile> {
    val i = indexOf(tile)
    val j = i + delta
    if (i < 0 || j !in indices) return this
    return toMutableList().apply { this[i] = this[j]; this[j] = tile }
}

// --- What each tile shows -----------------------------------------------------------------------

/** Where tapping a tile goes. */
enum class TileTarget { STATE, OUTSIDE, REPORTS, SETTINGS }

/** Everything the tiles read; each part may still be loading (null). */
data class TileInputs(
    val now: NowData?,
    val maintenance: Maintenance?,
    val outdoor: OutdoorNow?,
    val outlook: Outlook?,
    val today: DayStats?,
)

/** One tile's text. [colorHex] is only set for Outside (IJP colour of outdoor PM2.5). */
data class TileContent(
    val value: String,
    val caption: String,
    val alert: Boolean,
    val colorHex: String?,
    val target: TileTarget,
)

private const val NO_DATA = "—"

fun tileContent(tile: QuickTile, inp: TileInputs): TileContent {
    val now = inp.now
    val dev = now?.device
    fun tc(value: String?, caption: String, target: TileTarget, alert: Boolean = false, color: String? = null) =
        TileContent(value ?: NO_DATA, caption, value != null && alert, if (value != null) color else null, target)

    return when (tile) {
        QuickTile.WATER -> {
            // The device's own warning wins over the prediction: tank out (TNKP) or empty (TNKE / any other alert).
            val removed = dev?.waterAlertCode == "TNKP"
            val empty = !removed && (dev?.waterAlertCode == "TNKE" || now?.waterTankOk == false)
            val value = when {
                removed -> "Removed"
                empty -> "Empty"
                else -> inp.maintenance?.water?.ringMain
            }
            tc(value, "Water tank", TileTarget.STATE, alert = empty)
        }
        QuickTile.FILTER -> {
            val pct = now?.filterPct
            tc(pct?.let { "%.0f %%".format(it) }, "Filter", TileTarget.STATE, alert = pct != null && pct < 10)
        }
        QuickTile.DEEP_CLEAN -> {
            val left = dev?.deepCleanHoursLeft
            val due = dev != null && !dev.deepCleanActive && left != null && left <= 0
            val value = when {
                dev?.deepCleanActive == true -> "Cleaning"
                due -> "Due"
                else -> inp.maintenance?.deepClean?.ringMain
            }
            tc(value, "Deep clean", TileTarget.STATE, alert = due)
        }
        QuickTile.OUTSIDE -> {
            val o = inp.outdoor
            val pm = o?.pm25
            val caption = "PM2.5 outside" + (o?.tempC?.let { t -> " · %.0f °C".format(t) } ?: "")
            tc(pm?.let { "%.0f".format(it) }, caption, TileTarget.OUTSIDE, color = pm?.let { IJP_LEVELS[ijpClassPm25(it)].color })
        }
        QuickTile.AIRING ->
            // A DANGER "window" is only the least-bad hours on a smog day — Outside says "No good airing window".
            tc(inp.outlook?.let { o -> o.best?.takeIf { it.level != InsightLevel.DANGER }?.whenText ?: "Not today" },
                "Airing window", TileTarget.OUTSIDE)
        QuickTile.TODAY ->
            tc(inp.today?.takeIf { it.hasData }?.let { "%.0f %%".format(it.goodPct) }, "Good today", TileTarget.REPORTS)
        QuickTile.ABOVE -> {
            // Worst single pollutant, not a sum: pollutants overlap in time.
            val today = inp.today?.takeIf { it.hasData }
            val worst = today?.minutesAbove?.maxByOrNull { it.value }?.takeIf { it.value >= 1 }
            when {
                today == null -> tc(null, "Above limits today", TileTarget.REPORTS)
                worst == null -> tc("0 min", "Under limits today", TileTarget.REPORTS)
                else -> tc(fmtMinutes(worst.value), "Above limit · ${POLLUTANT_LABELS[worst.key] ?: worst.key}", TileTarget.REPORTS)
            }
        }
        QuickTile.FAN -> {
            val value = now?.let {
                when {
                    it.power == "OFF" -> "Off"
                    // fanSpeed is the raw MQTT value ("0004"), shown as "4" like on State.
                    else -> (if (dev?.autoMode == "ON") "AUTO" else it.fanSpeed.trimStart('0').ifEmpty { it.fanSpeed }) +
                        if (dev?.nightMode == true) " · Night" else ""
                }
            }
            tc(value, "Fan", TileTarget.STATE)
        }
        QuickTile.HUMIDIFIER -> {
            val value = dev?.let {
                when {
                    !it.humidifierOn -> "Off"
                    it.mistActive -> "Misting"
                    else -> now.targetHumidityPct?.let { t -> "On · %.0f %%".format(t) } ?: "On"
                }
            }
            tc(value, "Humidifier", TileTarget.STATE)
        }
        QuickTile.BATTERY -> {
            val pct = now?.collectorBatteryPct
            tc(pct?.let { "$it %" + if (now.collectorPlugged == true) " ⚡" else "" }, "Collector battery", TileTarget.SETTINGS,
                alert = pct != null && pct < 20)
        }
    }
}
