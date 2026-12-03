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
