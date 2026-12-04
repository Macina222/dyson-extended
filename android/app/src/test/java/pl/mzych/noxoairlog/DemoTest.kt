package pl.mzych.noxoairlog

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.mzych.noxoairlog.data.Demo
import java.io.File
import java.time.ZoneId

/** The demo assets (made by tools/make_demo_data.py) parse, and their times end at "now". */
class DemoTest {
    private fun asset(name: String) = File("src/main/assets/demo/$name").readText()
    private val newest = 1_800_000_000L

    @Test
    fun readingsEndAtNewestAndCoverTwoWeeks() {
        val rows = Demo.parseReadings(asset("readings.csv"), newest)
        assertEquals(14 * 1440, rows.size)
        assertEquals(newest, rows.last().t)
        assertEquals(newest - (14 * 1440 - 1) * 60L, rows.first().t)
        assertEquals(2, rows.zipWithNext().count { (a, b) -> a.wacd == "NONE" && b.wacd == "TNKE" })
    }

    @Test
    fun nowIsFreshAtNewest() {
        val now = Demo.shiftNow(JSONObject(asset("now.json")), newest, ZoneId.of("Europe/Warsaw"))
        assertEquals(0, now.getInt("age_seconds"))
        assertEquals("2027-01-15T09:00+01:00", now.getString("timestamp"))
        assertEquals("15 Jan 2027, 09:00", now.getString("timestamp_display"))
        assertTrue(now.getJSONObject("pollutants").has("pm25"))
    }

    @Test
    fun eventsAreShifted() {
        val events = Demo.shiftEvents(JSONObject(asset("events.json")), newest).getJSONArray("events")
        assertTrue(events.length() >= 3)
        for (i in 0 until events.length()) assertTrue(events.getJSONObject(i).getLong("t") in (newest - 14 * 86400)..newest)
    }

    @Test
    fun timesMoveOnOnlyWhenStale() {
        assertEquals(newest, Demo.anchor(prev = 0L, now = newest))
        assertEquals(newest, Demo.anchor(prev = newest, now = newest + 4 * 60))
        // Left open (e.g. past midnight): the newest reading follows the clock again, so "today" has data.
        assertEquals(newest + 6 * 60, Demo.anchor(prev = newest, now = newest + 6 * 60))
    }
}
