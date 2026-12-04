package pl.mzych.noxoairlog

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.mzych.noxoairlog.data.roughWhen
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class RoughWhenTest {
    private val today = LocalDate.of(2026, 12, 4) // a Friday
    private fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 30, 0, 0, ZoneId.of("Europe/Warsaw"))

    @Test fun partsOfTheDay() {
        assertEquals("this evening", roughWhen(today, at(4, 19)))
        assertEquals("around noon today", roughWhen(today, at(4, 12)))
        assertEquals("tonight", roughWhen(today, at(5, 2)))           // after midnight still counts as tonight
        assertEquals("tomorrow morning", roughWhen(today, at(5, 8)))
        assertEquals("tomorrow afternoon", roughWhen(today, at(5, 15)))
        assertEquals("Sun morning", roughWhen(today, at(6, 9)))
    }
}
