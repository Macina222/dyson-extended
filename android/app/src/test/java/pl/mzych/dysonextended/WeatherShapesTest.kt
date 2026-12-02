package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherShapesTest {
    @Test
    fun mapsWeatherCodes() {
        val expected = mapOf(
            0 to SkyShape.SUN, 1 to SkyShape.SUN,
            2 to SkyShape.CLOUD, 3 to SkyShape.CLOUD, 45 to SkyShape.CLOUD,
            51 to SkyShape.RAIN, 63 to SkyShape.RAIN, 81 to SkyShape.RAIN,
            71 to SkyShape.SNOW, 86 to SkyShape.SNOW,
            95 to SkyShape.STORM, 99 to SkyShape.STORM,
        )
        expected.forEach { (code, shape) -> assertEquals("code $code", shape, skyShapeFor(code)) }
        assertEquals(SkyShape.CLOUD, skyShapeFor(null))
    }
}
