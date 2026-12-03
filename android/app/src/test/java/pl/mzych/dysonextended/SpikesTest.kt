package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.mzych.dysonextended.data.Activity
import pl.mzych.dysonextended.data.ActivityKind
import pl.mzych.dysonextended.data.CauseKind
import pl.mzych.dysonextended.data.SpikeStatus
import pl.mzych.dysonextended.data.spikeStatus
import pl.mzych.dysonextended.data.Episode
import pl.mzych.dysonextended.data.Reading
import pl.mzych.dysonextended.data.UserNote
import pl.mzych.dysonextended.data.assignCause
import pl.mzych.dysonextended.data.spikeTimeline
import pl.mzych.dysonextended.data.allEpisodes
import pl.mzych.dysonextended.data.findEpisodes
import pl.mzych.dysonextended.data.groupSpikes
import pl.mzych.dysonextended.data.SPIKE_KEYS

class SpikesTest {
    private val thr = mapOf("pm25" to 15.0, "pm10" to 45.0, "voc" to 4.0, "nox" to 4.0, "hcho" to 0.1)

    private fun row(t: Long, pm25: Double? = 5.0, pm10: Double? = 8.0, voc: Double? = 1.0, nox: Double? = 1.0, hcho: Double? = 0.01) =
        Reading(t, pm25, pm10, voc, nox, hcho, 22.0, 45.0, false)

    /** One reading per minute from [from] to [to] inclusive; [f] may override values per t. */
    private fun rows(from: Long, to: Long, f: (Long) -> Reading = { row(it) }) = (from..to step 60).map(f)

    private fun spikes(rows: List<Reading>) = groupSpikes(findEpisodes(rows, thr, SPIKE_KEYS), thr)

    @Test fun overlappingSpikesBecomeOneEvent() {
        val r = rows(-600, 1500) { t ->
            row(t, pm25 = if (t in 0..600) 25.0 else 5.0, voc = if (t in 420..900) 6.0 else 1.0)
        }
        val e = spikes(r)
        assertEquals(1, e.size)
        assertEquals(0L, e[0].start)
        assertEquals(900L, e[0].end)
        assertEquals(2, e[0].members.size)
    }

    @Test fun leadIsHighestRatio() {
        val r = rows(-600, 1500) { t ->
            row(t, pm25 = if (t in 0..600) 30.0 else 5.0, voc = if (t in 120..600) 10.0 else 1.0)
        }
        val e = spikes(r).single()
        assertEquals("voc", e.lead.key)
        assertEquals("voc", e.members.first().key)
    }

    @Test fun separateWhenGapOverTolerance() {
        val r = rows(-600, 2400) { t ->
            row(t, pm25 = if (t in 0..600) 25.0 else 5.0, pm10 = if (t in 1200..1500) 60.0 else 8.0)
        }
        val e = spikes(r)
        assertEquals(2, e.size)
        assertEquals(1200L, e[0].start)
    }

    @Test fun ongoingAtNewestReading() {
        val r = rows(-600, 600) { t -> row(t, pm25 = if (t >= 480) 25.0 else 5.0) }
        assertTrue(spikes(r).single().ongoing)
    }

    @Test fun longGapSplitsEpisode() {
        val r = listOf(row(0, pm25 = 25.0), row(60, pm25 = 25.0), row(300, pm25 = 25.0), row(360, pm25 = 25.0), row(420))
        assertEquals(2, findEpisodes(r, thr, listOf("pm25")).size)
    }

    @Test fun monthlyEpisodesUnchanged() {
        val r = rows(-600, 1500) { t -> row(t, nox = if (t in 0..600) 9.0 else 1.0, hcho = if (t in 0..600) 0.5 else 0.01) }
        assertEquals(0, allEpisodes(r, thr).size)
        assertEquals(1, spikes(r).size)
    }

    // --- Causes ---------------------------------------------------------------------------------

    /** One event: pm25 spike 1000..2000 s, peak at 1500 (+ optional voc member). */
    private fun event(withVoc: Boolean = false): pl.mzych.dysonextended.data.SpikeEvent {
        val eps = mutableListOf(Episode("pm25", 1000, 1500, 30.0, 2000, ongoing = false))
        if (withVoc) eps += Episode("voc", 1100, 1400, 5.0, 1900, ongoing = false)
        return groupSpikes(eps, thr).single()
    }

    private fun act(kind: ActivityKind, start: Long, end: Long) = Activity(kind, start, end)

    @Test fun noteBeatsActivity() {
        val c = assignCause(event(), listOf(act(ActivityKind.COOKING, 900, 1600)), listOf(UserNote(1000 - 1200, "cooking")))
        assertEquals(CauseKind.NOTE, c.kind)
        assertEquals("You noted: Cooking", c.text)
    }

    @Test fun noteAfterPeakIgnored() {
        val c = assignCause(event(), listOf(act(ActivityKind.COOKING, 900, 1600)), listOf(UserNote(1500 + 300, "cooking")))
        assertEquals(CauseKind.COOKING, c.kind)
        assertEquals("Probably cooking", c.text)
    }

    @Test fun refillNoteIgnored() =
        assertEquals(CauseKind.UNKNOWN, assignCause(event(), emptyList(), listOf(UserNote(1200, "refill"))).kind)

    @Test fun cookingBeforeCleaning() {
        val acts = listOf(act(ActivityKind.CLEANING, 900, 1600), act(ActivityKind.COOKING, 1200, 1300))
        assertEquals(CauseKind.COOKING, assignCause(event(), acts, emptyList()).kind)
    }

    @Test fun activityWithinTolerance() {
        assertEquals(CauseKind.CLEANING, assignCause(event(), listOf(act(ActivityKind.CLEANING, 0, 1000 - 240)), emptyList()).kind)
        assertEquals(CauseKind.UNKNOWN, assignCause(event(), listOf(act(ActivityKind.CLEANING, 0, 1000 - 360)), emptyList()).kind)
    }

    @Test fun chemicalNeedsVocMember() {
        val acts = listOf(act(ActivityKind.VOC_ONLY, 1100, 1300))
        assertEquals(CauseKind.UNKNOWN, assignCause(event(), acts, emptyList()).kind)
        val c = assignCause(event(withVoc = true), acts, emptyList())
        assertEquals(CauseKind.CHEMICAL, c.kind)
        assertEquals("Probably spray / cosmetics / chemicals", c.text)
    }

    @Test fun noNotesFallsBack() =
        assertEquals(CauseKind.COOKING, assignCause(event(), listOf(act(ActivityKind.COOKING, 900, 1600)), emptyList()).kind)

    @Test fun timelineKeepsEventStartingBeforeRange() {
        val r = rows(-7200, 3600) { t -> row(t, pm25 = if (t in -600..600) 25.0 else 5.0) }
        val e = spikeTimeline(r, thr, emptyList(), fromT = 0).single()
        assertEquals(-600L, e.event.start)
        assertEquals(CauseKind.UNKNOWN, e.cause.kind)
    }

    @Test fun timelineDropsEventsEndedBeforeRange() {
        val r = rows(-7200, 3600) { t -> row(t, pm25 = if (t in -3000..-1800) 25.0 else 5.0) }
        assertEquals(0, spikeTimeline(r, thr, emptyList(), fromT = 0).size)
    }

    @Test fun sensorsListEachSensorOnceWithItsHighestPeak() {
        val e = groupSpikes(listOf(
            Episode("pm25", 0, 60, 25.0, 300, false),
            Episode("pm25", 400, 450, 16.0, 600, false),
            Episode("voc", 100, 200, 4.3, 500, false),
        ), thr).single()
        assertEquals(listOf("pm25" to 25.0, "voc" to 4.3), e.sensors.map { it.key to it.peak })
    }

    @Test fun timelineKeepsRealStartOfLongEvent() {
        // Episode from −10 h to +10 min: the caller passes all rows, the start must be the real one.
        val r = rows(-12 * 3600L, 3600) { t -> row(t, voc = if (t in -36000L..600L) 6.0 else 1.0) }
        val e = spikeTimeline(r, thr, emptyList(), fromT = 0).single()
        assertEquals(-36000L, e.event.start)
    }

    @Test fun statusOngoingPastOrNoData() {
        val ongoing = groupSpikes(listOf(Episode("pm25", 0, 60, 25.0, 600, ongoing = true)), thr).single()
        val past = groupSpikes(listOf(Episode("pm25", 0, 60, 25.0, 600, ongoing = false)), thr).single()
        assertEquals(SpikeStatus.ONGOING, spikeStatus(ongoing, newestT = 600, nowT = 600 + 9 * 60))
        assertEquals(SpikeStatus.NO_DATA, spikeStatus(ongoing, newestT = 600, nowT = 600 + 11 * 60))
        assertEquals(SpikeStatus.PAST, spikeStatus(past, newestT = 600, nowT = 600 + 60 * 60))
    }
}
