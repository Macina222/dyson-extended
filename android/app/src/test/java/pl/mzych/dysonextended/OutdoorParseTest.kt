package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.mzych.dysonextended.data.latestGiosValue
import pl.mzych.dysonextended.data.nearestStations
import pl.mzych.dysonextended.data.outdoorFrom
import pl.mzych.dysonextended.data.parseForecast
import java.time.LocalDateTime
import java.time.ZonedDateTime

/** Parsing saved GIOŚ / Open-Meteo responses (src/test/resources/outdoor). */
class OutdoorParseTest {
    private fun res(name: String) = javaClass.getResource("/outdoor/$name")!!.readText()

    @Test
    fun parsesThirteenHours() {
        val hours = parseForecast(res("forecast.json"), res("air.json"))
        assertEquals(13, hours.size)
        assertEquals(LocalDateTime.parse("2026-12-02T18:00"), hours[0].time)
        assertEquals(3, hours[0].weatherCode)
        assertEquals(10.1, hours[0].gustKmh!!, 1e-9)
        assertEquals(62.9, hours[0].pm25Model!!, 1e-9)
    }

    @Test
    fun ranksStationsByDistance() {
        // The GIOŚ file has "@context" twice — the parser must cope with that.
        val st = nearestStations(res("stations.json"), 52.1653, 21.0903)
        assertEquals(550, st[0].id)
        assertEquals("Warszawa, ul. Wokalna", st[0].name)
        assertEquals(3.9, st[0].km, 1e-9)
        assertEquals(listOf(550, 10956, 530, 20487, 989, 961), st.map { it.id })
    }

    @Test
    fun readsFreshGiosValue() {
        val hit = latestGiosValue(res("data_pm25.json"), ZonedDateTime.parse("2026-12-02T18:30+01:00[Europe/Warsaw]"))
        assertEquals(36.0, hit!!.first, 1e-9)
    }

    @Test
    fun ignoresStaleGiosValues() {
        assertNull(latestGiosValue(res("data_pm25.json"), ZonedDateTime.parse("2026-12-03T02:00+01:00[Europe/Warsaw]")))
    }

    @Test
    fun fallsBackToModelWhenNoFreshGios() {
        val o = outdoorFrom(gios = null, modelPm25 = 20.0, modelPm10 = 30.0, tempC = 3.0, humidityPct = 80.0, dewPointC = 0.0)
        assertEquals("model", o.source)
        assertEquals("Open-Meteo model", o.stationName)
        assertEquals(20.0, o.pm25!!, 1e-9)
    }
}
