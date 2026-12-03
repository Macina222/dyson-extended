package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.mzych.dysonextended.data.parsePlaces

class GeocodingTest {
    private val krakow = """{"results":[{"id":3094802,"name":"Krakow","latitude":50.06143,"longitude":19.93658,
        "country_code":"PL","country":"Poland","admin1":"Lesser Poland","admin2":"Kraków"},
        {"id":837599,"name":"Krak","latitude":44.61694,"longitude":21.64333,"country":"Serbia","admin1":"Central Serbia"}],
        "generationtime_ms":0.5}"""

    @Test fun parsesResults() {
        val p = parsePlaces(krakow)
        assertEquals(2, p.size)
        assertEquals("Krakow", p[0].name)
        assertEquals(50.06143, p[0].lat, 1e-9)
        assertEquals(19.93658, p[0].lon, 1e-9)
        assertEquals("Krakow · Lesser Poland, Poland", p[0].listLabel)
        assertEquals("Krakow, Poland", p[0].savedLabel)
    }

    @Test fun noResultsKey() = assertTrue(parsePlaces("""{"generationtime_ms":0.12}""").isEmpty())

    @Test fun missingRegionAndCountry() {
        val p = parsePlaces("""{"results":[{"name":"Somewhere","latitude":1.0,"longitude":2.0}]}""").single()
        assertEquals("Somewhere", p.listLabel)
        assertEquals("Somewhere", p.savedLabel)
        val q = parsePlaces("""{"results":[{"name":"Vaduz","latitude":47.1,"longitude":9.5,"country":"Liechtenstein"}]}""").single()
        assertEquals("Vaduz · Liechtenstein", q.listLabel)
    }
}
