package pl.mzych.dysonextended

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Remove
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.mzych.dysonextended.data.ForecastHour
import pl.mzych.dysonextended.data.Outlook
import pl.mzych.dysonextended.data.OutdoorNow
import pl.mzych.dysonextended.data.REPORT_ZONE
import pl.mzych.dysonextended.data.isUsableStationList
import pl.mzych.dysonextended.data.parseSensorIds
import pl.mzych.dysonextended.data.upcomingHours
import java.time.Instant
import java.time.LocalDateTime

/** The "polish" fixes on the Tips tab. */
class TipsPolishTest {
    private fun res(name: String) = javaClass.getResource("/outdoor/$name")!!.readText()
    private fun hour(t: String) = ForecastHour(LocalDateTime.parse(t), 3.0, 80.0, 0.0, 0.0, 0.0, 3, 10.0, 20.0, 12.0, 20.0)
    private val outdoor = OutdoorNow(36.0, 50.0, -4.0, 70.0, -8.0, "Warszawa, ul. Wokalna", 3.9, "gios")

    @Test
    fun firstFetchFailedSaysNoConnection() {
        val (text, warn) = statusText(lastUpdated = null, error = "timeout", hasData = false)
        assertEquals("No connection — couldn't load outdoor data", text)
        assertTrue(warn)
        assertEquals("Loading outdoor data…" to false, statusText(null, null, false))
        val t = Instant.parse("2026-12-02T17:05:00Z")   // 18:05 in Warsaw
        assertEquals("Updated 18:05 · No connection · showing last data" to true, statusText(t, "x", true))
        assertEquals("Updated 18:05" to false, statusText(t, null, true))
    }

    @Test
    fun pastForecastHoursAreDropped() {
        val fc = listOf(hour("2026-12-02T10:00"), hour("2026-12-02T11:00"), hour("2026-12-02T12:00"))
        assertEquals(listOf("2026-12-02T11:00", "2026-12-02T12:00"),
            upcomingHours(fc, LocalDateTime.parse("2026-12-02T11:40")).map { it.time.toString() })
        assertTrue(upcomingHours(fc, LocalDateTime.parse("2026-12-02T15:00")).isEmpty())
    }

    @Test
    fun failedForecastKeepsGiosReading() = runBlocking {
        val (o, f) = loadOutdoor(52.0, 21.0, now = { _, _ -> outdoor }, forecast = { _, _ -> error("open-meteo down") })
        assertEquals(outdoor, o)
        assertTrue(f.isEmpty())
    }

    @Test
    fun readsSensorIds() {
        val ids = parseSensorIds(res("sensors.json"))
        assertEquals(listOf(3731, 3732), ids["PM2.5"])
        assertEquals(listOf(3730), ids["PM10"])
    }

    @Test
    fun errorBodyIsNotAUsableStationList() {
        assertTrue(isUsableStationList(res("stations.json")))
        assertFalse(isUsableStationList("""{"error_code":"API-ERR-100003","error_reason":"Too many requests"}"""))
    }

    @Test
    fun hourLabelsSitUnderTheirOwnCells() {
        assertEquals(listOf("now", null, null, "+3 h", null, null, "+6 h", null, null, "+9 h", null, null, "+12 h"),
            (0 until 13).map { hourLabel(it) })
    }

    @Test
    fun missingHourHasNeutralIcon() {
        assertEquals(Icons.Rounded.Remove, weatherIcon(null, null))
    }

    @Test
    fun quietForecastSaysSo() {
        assertEquals("Nothing notable in the forecast.", quietForecastNote(Outlook(emptyList(), null, emptyList(), null)))
        assertNull(quietForecastNote(Outlook(emptyList(), null,
            listOf(pl.mzych.dysonextended.data.Insight(pl.mzych.dysonextended.data.InsightLevel.INFO,
                pl.mzych.dysonextended.data.InsightKind.RAIN, "Rain")), null)))
    }
}
