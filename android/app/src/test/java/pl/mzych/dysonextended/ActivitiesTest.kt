package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.mzych.dysonextended.data.ActivityKind
import pl.mzych.dysonextended.data.Reading
import pl.mzych.dysonextended.data.detectActivities

class ActivitiesTest {
    /** Calm room: temp 22, RH 45, PM2.5 5, PM10 8, VOC 1.0; [m] = minute index, t = m * 60. */
    private data class V(val temp: Double = 22.0, val rh: Double = 45.0, val pm25: Double = 5.0, val pm10: Double = 8.0, val voc: Double = 1.0)

    private fun series(minutes: IntRange, f: (Int) -> V = { V() }) = minutes.map { m ->
        val v = f(m)
        Reading(m * 60L, v.pm25, v.pm10, v.voc, 1.0, 0.01, v.temp, v.rh, false)
    }

    private fun kinds(rows: List<Reading>) = detectActivities(rows).map { it.kind }

    @Test fun cooking() {
        val a = detectActivities(series(0..150) { m -> if (m in 90..101) V(voc = 3.0, pm25 = 25.0) else V() })
        val c = a.filter { it.kind == ActivityKind.COOKING }
        assertEquals(1, c.size)
        assertTrue(c[0].start in 89 * 60L..91 * 60L)
        assertTrue(c[0].end in 100 * 60L..102 * 60L)
        assertTrue(a.none { it.kind == ActivityKind.VOC_ONLY })
    }

    @Test fun vocOnly() {
        val k = kinds(series(0..150) { m -> if (m in 90..99) V(voc = 3.0) else V() })
        assertEquals(listOf(ActivityKind.VOC_ONLY), k)
    }

    @Test fun cleaning() {
        val k = kinds(series(0..150) { m -> if (m in 90..99) V(pm10 = 40.0, pm25 = 6.0) else V() })
        assertEquals(listOf(ActivityKind.CLEANING), k)
    }

    @Test fun window() {
        val k = kinds(series(0..150) { m ->
            when {
                m < 90 -> V()
                m < 100 -> V(temp = 22.0 - 0.15 * (m - 89), rh = 45.0 - 0.5 * (m - 89))
                else -> V(temp = 20.5, rh = 40.0)
            }
        })
        assertEquals(listOf(ActivityKind.WINDOW), k)
    }

    @Test fun calmGivesNothing() = assertEquals(emptyList<ActivityKind>(), kinds(series(0..180)))

    @Test fun longGapInventsNothing() {
        val rows = series(0..89) + series(150..240) { V(temp = 20.5, rh = 40.0) }
        assertEquals(emptyList<ActivityKind>(), kinds(rows))
    }

    @Test fun shortRunsMergeWithinGap() {
        val k = kinds(series(0..150) { m -> if (m in 90..92 || m in 97..99) V(voc = 3.0) else V() })
        assertEquals(listOf(ActivityKind.VOC_ONLY), k)
    }

    @Test fun outOfOrderRowsDoNotCrash() {
        // Phone clock set back: a row newer than the last one must not index outside the grid.
        val rows = series(0..120) + Reading(200 * 60L, 5.0, 8.0, 1.0, 1.0, 0.01, 22.0, 45.0, false) + series(121..130)
        detectActivities(rows)
    }
}
