package pl.mzych.dysonextended

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import pl.mzych.dysonextended.data.ForecastHour
import pl.mzych.dysonextended.data.OutdoorNow
import pl.mzych.dysonextended.data.buildOutlook
import java.time.LocalDateTime

/**
 * The Kotlin outlook must say exactly what the dashboard's build_outdoor_outlook says.
 * Fixtures come from src/test/resources/outlook/make_fixtures.py (runs the real app.py code).
 */
class OutlookParityTest {

    private fun check(name: String) {
        val root = JSONObject(javaClass.getResource("/outlook/$name.json")!!.readText())
        val input = root.getJSONObject("input")
        val hoursJson = input.getJSONArray("hours")
        fun JSONObject.d(k: String): Double? = if (isNull(k)) null else getDouble(k)
        val hours = List(hoursJson.length()) { i ->
            val h = hoursJson.getJSONObject(i)
            ForecastHour(
                time = LocalDateTime.parse(h.getString("time")),
                tempC = h.d("tempC"), humidityPct = h.d("humidityPct"), dewPointC = h.d("dewPointC"),
                precipProbPct = h.d("precipProbPct"), precipMm = h.d("precipMm"),
                weatherCode = if (h.isNull("weatherCode")) null else h.getInt("weatherCode"),
                windKmh = h.d("windKmh"), gustKmh = h.d("gustKmh"),
                pm25Model = h.d("pm25Model"), pm10Model = h.d("pm10Model"),
            )
        }
        val o = input.getJSONObject("outdoor")
        val outdoor = OutdoorNow(
            pm25 = o.optDouble("pm25").takeIf { !it.isNaN() }, pm10 = null, tempC = null, humidityPct = null,
            dewPointC = null, stationName = null, stationKm = null, source = o.optString("source"),
        )
        val out = buildOutlook(hours, outdoor, input.getDouble("indoorPm25"), 7.0..12.0, input.getDouble("pmLimit"))
        assertNotNull(out)
        out!!

        val exp = root.getJSONObject("expected")
        if (exp.isNull("factor")) assertNull(out.factor) else assertEquals(exp.getDouble("factor"), out.factor!!, 1e-6)

        if (exp.isNull("best")) {
            assertNull(out.best)
        } else {
            val b = exp.getJSONObject("best")
            val best = out.best!!
            assertEquals(b.getString("level"), best.level.name.lowercase())
            assertEquals(b.getString("verdict"), best.verdict)
            assertEquals(b.getString("when"), best.whenText)
            assertEquals(b.getDouble("pm25"), best.pm25, 1e-6)
            assertEquals(b.getString("note"), best.note)
        }

        val ins = exp.getJSONArray("insights")
        val expected = List(ins.length()) { i -> ins.getJSONArray(i).let { it.getString(0) to it.getString(1) } }
        assertEquals(expected, out.insights.map { it.level.name.lowercase() to it.text })
    }

    @Test fun stormAndGusts() = check("storm_and_gusts")
    @Test fun rainThenDry() = check("rain_then_dry")
    @Test fun smogRising() = check("smog_rising")
    @Test fun clearing() = check("clearing")
    @Test fun staysHigh() = check("stays_high")
    @Test fun cleanColdDry() = check("clean_cold_dry")
    @Test fun calmColdEvening() = check("calm_cold_evening")
    @Test fun allBlockedGivesNoWindow() = check("all_blocked")
    @Test fun calibrationClamped() = check("calibration_clamped")
    @Test fun nullHoursAreIgnored() = check("null_hours")
}
