package pl.mzych.dysonextended.data

/**
 * Pollution spikes for the Charts timeline: per-sensor episodes (above the user's limit) merged into
 * events when they overlap in time, each later given one suspected cause.
 */
val SPIKE_KEYS = listOf("pm25", "pm10", "voc", "nox", "hcho")

/** Overlapping per-sensor spikes. [lead] = member with the highest peak ÷ limit; members start with it. */
data class SpikeEvent(
    val members: List<Episode>,
    val lead: Episode,
    val start: Long,
    val end: Long,
    val ongoing: Boolean,
) {
    /** One episode per sensor (its highest-ratio one), lead first — for display. */
    val sensors: List<Episode> get() = members.distinctBy { it.key }
}

/** Merges episodes that overlap or are at most [toleranceS] apart. Newest first. */
fun groupSpikes(episodes: List<Episode>, thresholds: Map<String, Double>, toleranceS: Long = 300): List<SpikeEvent> {
    fun ratio(e: Episode) = e.peak / (thresholds[e.key] ?: 1.0)
    val groups = mutableListOf<MutableList<Episode>>()
    var groupEnd = Long.MIN_VALUE
    for (ep in episodes.sortedBy { it.start }) {
        if (groups.isNotEmpty() && ep.start <= groupEnd + toleranceS) {
            groups.last() += ep
            groupEnd = maxOf(groupEnd, ep.end)
        } else {
            groups += mutableListOf(ep)
            groupEnd = ep.end
        }
    }
    return groups.map { g ->
        val members = g.sortedByDescending(::ratio)
        SpikeEvent(members, members.first(), g.minOf { it.start }, g.maxOf { it.end }, g.any { it.ongoing })
    }.sortedByDescending { it.start }
}

// --- Suspected cause --------------------------------------------------------------------------

/** A note from the dashboard (/api/events): when and which USER_EVENT_TYPES key. */
data class UserNote(val t: Long, val type: String)

enum class CauseKind { NOTE, COOKING, CLEANING, WINDOW, CHEMICAL, UNKNOWN }

/** USER_EVENT_TYPES labels in app.py, for the note types that can explain a spike. */
private val NOTE_LABELS = mapOf(
    "cooking" to "Cooking",
    "cleaning" to "Cleaning / vacuuming",
    "window" to "Window opened",
    "candles" to "Candles / incense",
    "other" to "Other",
)

data class SpikeCause(val kind: CauseKind, val noteType: String? = null) {
    val text: String
        get() = when (kind) {
            CauseKind.NOTE -> "You noted: ${NOTE_LABELS[noteType] ?: "Other"}"
            CauseKind.COOKING -> "Probably cooking"
            CauseKind.CLEANING -> "Probably cleaning / dust"
            CauseKind.WINDOW -> "Window opened — outdoor air"
            CauseKind.CHEMICAL -> "Probably spray / cosmetics / chemicals"
            CauseKind.UNKNOWN -> "Unknown cause"
        }
}

private const val NOTE_BEFORE_S = 30 * 60L
private const val OVERLAP_TOLERANCE_S = 5 * 60L

/**
 * First match wins: the user's own note (30 min before the start … the lead peak), then an overlapping
 * inferred activity (cooking → cleaning → window), then a VOC-only burst (only with a VOC member).
 */
fun assignCause(e: SpikeEvent, activities: List<Activity>, notes: List<UserNote>): SpikeCause {
    notes.filter { it.type in NOTE_LABELS && it.t in (e.start - NOTE_BEFORE_S)..e.lead.peakT }
        .maxByOrNull { it.t }
        ?.let { return SpikeCause(CauseKind.NOTE, it.type) }

    fun overlaps(kind: ActivityKind) = activities.any {
        it.kind == kind && it.start <= e.end + OVERLAP_TOLERANCE_S && it.end >= e.start - OVERLAP_TOLERANCE_S
    }
    return when {
        overlaps(ActivityKind.COOKING) -> SpikeCause(CauseKind.COOKING)
        overlaps(ActivityKind.CLEANING) -> SpikeCause(CauseKind.CLEANING)
        overlaps(ActivityKind.WINDOW) -> SpikeCause(CauseKind.WINDOW)
        e.members.any { it.key == "voc" } && overlaps(ActivityKind.VOC_ONLY) -> SpikeCause(CauseKind.CHEMICAL)
        else -> SpikeCause(CauseKind.UNKNOWN)
    }
}

data class CausedSpike(val event: SpikeEvent, val cause: SpikeCause)

private const val ACTIVITY_WARMUP_S = 2 * 3600L

/**
 * Events overlapping [fromT] … now, newest first, each with its cause. Pass the whole history: a spike
 * already running at [fromT] is then seen from its real start (spike detection is a cheap single pass);
 * the costlier activity detectors only get the rows from 2 h before the earliest listed event.
 */
fun spikeTimeline(rows: List<Reading>, thresholds: Map<String, Double>, notes: List<UserNote>, fromT: Long): List<CausedSpike> {
    val events = groupSpikes(findEpisodes(rows, thresholds, SPIKE_KEYS), thresholds).filter { it.end >= fromT }
    if (events.isEmpty()) return emptyList()
    val from = events.minOf { it.start } - ACTIVITY_WARMUP_S
    val activities = detectActivities(rows.filter { it.t >= from })
    return events.map { CausedSpike(it, assignCause(it, activities, notes)) }
}

// --- Ongoing or past -------------------------------------------------------------------------

enum class SpikeStatus { ONGOING, PAST, NO_DATA }

/** Older than this, the newest reading can't tell whether a spike is still going. */
private const val FRESH_DATA_S = 10 * 60L

/** Ongoing only while the data is fresh; an "ongoing" spike in stale data is NO_DATA (unknown). */
fun spikeStatus(e: SpikeEvent, newestT: Long, nowT: Long): SpikeStatus = when {
    !e.ongoing -> SpikeStatus.PAST
    nowT - newestT <= FRESH_DATA_S -> SpikeStatus.ONGOING
    else -> SpikeStatus.NO_DATA
}
