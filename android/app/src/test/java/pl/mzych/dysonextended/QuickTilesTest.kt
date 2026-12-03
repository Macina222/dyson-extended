package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.mzych.dysonextended.data.AiringWindow
import pl.mzych.dysonextended.data.DayStats
import pl.mzych.dysonextended.data.DeviceState
import pl.mzych.dysonextended.data.InsightLevel
import pl.mzych.dysonextended.data.Maintenance
import pl.mzych.dysonextended.data.MaintenanceInfo
import pl.mzych.dysonextended.data.NowData
import pl.mzych.dysonextended.data.Outlook
import pl.mzych.dysonextended.data.TileInputs
import pl.mzych.dysonextended.data.TileTarget
import pl.mzych.dysonextended.data.tileContent
import java.time.LocalDateTime
import pl.mzych.dysonextended.data.QuickTile
import pl.mzych.dysonextended.data.move
import pl.mzych.dysonextended.data.parseQuickTiles
import pl.mzych.dysonextended.data.serialize
import pl.mzych.dysonextended.data.toggle

class QuickTilesTest {
    @Test fun parse_skipsUnknownAndDuplicates() =
        assertEquals(listOf(QuickTile.WATER, QuickTile.FILTER), parseQuickTiles("water,ghost,water,filter"))

    @Test fun parse_blankIsEmpty() {
        assertEquals(emptyList<QuickTile>(), parseQuickTiles(null))
        assertEquals(emptyList<QuickTile>(), parseQuickTiles(""))
    }

    @Test fun parse_capsAtThree() = assertEquals(3, parseQuickTiles("water,filter,fan,battery").size)

    @Test fun roundTrip() {
        val l = listOf(QuickTile.OUTSIDE, QuickTile.WATER)
        assertEquals(l, parseQuickTiles(l.serialize()))
    }

    @Test fun toggle_addsRemovesAndRefusesFourth() {
        val three = listOf(QuickTile.WATER, QuickTile.FILTER, QuickTile.FAN)
        assertEquals(three, three.toggle(QuickTile.BATTERY))
        assertEquals(listOf(QuickTile.WATER, QuickTile.FAN), three.toggle(QuickTile.FILTER))
        assertEquals(listOf(QuickTile.WATER, QuickTile.OUTSIDE), listOf(QuickTile.WATER).toggle(QuickTile.OUTSIDE))
    }

    @Test fun move_swapsAndStopsAtEdges() {
        val l = listOf(QuickTile.WATER, QuickTile.FILTER, QuickTile.FAN)
        assertEquals(listOf(QuickTile.FILTER, QuickTile.WATER, QuickTile.FAN), l.move(QuickTile.FILTER, -1))
        assertEquals(l, l.move(QuickTile.WATER, -1))
        assertEquals(l, l.move(QuickTile.FAN, +1))
        assertEquals(l, l.move(QuickTile.BATTERY, +1))
    }

    // --- What each tile shows ----------------------------------------------------------------

    private val none = TileInputs(null, null, null, null, null)

    private fun info(ring: String) = MaintenanceInfo("x", 0.5f, ring, null, "#000000", "h", "d")

    private fun inputsWith(
        waterCode: String = "NONE",
        waterRing: String = "6 h",
        filterPct: Double? = 50.0,
        battery: Int? = 80,
        minutesAbove: Map<String, Double> = emptyMap(),
        outlookBest: AiringWindow? = null,
        power: String = "ON",
        auto: String = "ON",
        fanSpeed: String = "AUTO",
    ): TileInputs {
        val device = DeviceState(
            autoMode = auto, nightMode = false, nightModeKnown = true, humidifierOn = true, mistActive = false,
            autoHumidity = true, waterAlertCode = waterCode, deepCleanHoursLeft = 100.0, deepCleanCycleHours = 1350.0,
            deepCleanActive = false, deepCleanMinutesLeft = null, deepCleanStage = "NONE", mistDuty24hPct = null,
            airflow = null, oscillation = null,
        )
        val now = NowData(
            "12:00", 5, "Good", "#00ff00", "pm25", "PM2.5", emptyList(), 21.0, 19.0..24.0, 45.0, 30.0..60.0, 50.0,
            power, fanSpeed, filterPct, waterCode == "NONE", device, battery, false,
        )
        val today = DayStats(
            0, 1, true, 90.0, emptyList(), emptyList(), null, emptyMap(), emptyMap(), emptyMap(), null, 0.0,
            null, null, minutesAbove, emptyList(),
        )
        return TileInputs(
            now = now,
            maintenance = Maintenance(info("80 %"), info(waterRing), info("20 d")),
            outdoor = null,
            outlook = Outlook(emptyList(), null, emptyList(), outlookBest),
            today = today,
        )
    }

    @Test fun allTilesWithoutData_showDash() = QuickTile.entries.forEach {
        val c = tileContent(it, none)
        assertEquals("${it.id} value", "—", c.value)
        assertFalse(c.alert)
    }

    @Test fun water_deviceEmptyBeatsPrediction() {
        val c = tileContent(QuickTile.WATER, inputsWith(waterCode = "TNKE", waterRing = "6 h"))
        assertEquals("Empty", c.value)
        assertTrue(c.alert)
        assertEquals("6 h", tileContent(QuickTile.WATER, inputsWith()).value)
    }

    @Test fun filter_alertBelowTen() {
        assertTrue(tileContent(QuickTile.FILTER, inputsWith(filterPct = 9.0)).alert)
        assertFalse(tileContent(QuickTile.FILTER, inputsWith(filterPct = 10.0)).alert)
    }

    @Test fun battery_alertBelowTwenty() {
        assertTrue(tileContent(QuickTile.BATTERY, inputsWith(battery = 19)).alert)
        assertFalse(tileContent(QuickTile.BATTERY, inputsWith(battery = 20)).alert)
    }

    @Test fun above_worstPollutant() {
        val c = tileContent(QuickTile.ABOVE, inputsWith(minutesAbove = mapOf("pm25" to 106.0, "voc" to 12.0)))
        assertEquals("1 h 46 min", c.value)
        assertEquals("Above limit · PM2.5", c.caption)
        val ok = tileContent(QuickTile.ABOVE, inputsWith(minutesAbove = mapOf("pm25" to 0.4)))
        assertEquals("0 min", ok.value)
        assertEquals("Under limits today", ok.caption)
    }

    @Test fun airing_noWindowIsNotToday() {
        assertEquals("Not today", tileContent(QuickTile.AIRING, inputsWith(outlookBest = null)).value)
        val w = AiringWindow(InsightLevel.GOOD, "Best time to air", LocalDateTime.parse("2026-12-03T10:00"),
            LocalDateTime.parse("2026-12-03T13:00"), "10:00–13:00", 12.0, "")
        assertEquals("10:00–13:00", tileContent(QuickTile.AIRING, inputsWith(outlookBest = w)).value)
    }

    @Test fun targets() {
        assertEquals(TileTarget.SETTINGS, tileContent(QuickTile.BATTERY, none).target)
        assertEquals(TileTarget.OUTSIDE, tileContent(QuickTile.AIRING, none).target)
        assertEquals(TileTarget.REPORTS, tileContent(QuickTile.TODAY, none).target)
        assertEquals(TileTarget.STATE, tileContent(QuickTile.WATER, none).target)
    }

    // --- Final review fixes --------------------------------------------------------------------

    private fun window(level: InsightLevel) = AiringWindow(level, "v", LocalDateTime.parse("2026-12-03T18:00"),
        LocalDateTime.parse("2026-12-03T21:00"), "18:00–21:00", 60.0, "")

    @Test fun airing_dangerWindowIsNotToday() {
        assertEquals("Not today", tileContent(QuickTile.AIRING, inputsWith(outlookBest = window(InsightLevel.DANGER))).value)
        assertEquals("18:00–21:00", tileContent(QuickTile.AIRING, inputsWith(outlookBest = window(InsightLevel.WARN))).value)
    }

    @Test fun fan_manualSpeedWithoutLeadingZeros_andOff() {
        assertEquals("4", tileContent(QuickTile.FAN, inputsWith(auto = "OFF", fanSpeed = "0004")).value)
        assertEquals("10", tileContent(QuickTile.FAN, inputsWith(auto = "OFF", fanSpeed = "0010")).value)
        assertEquals("Off", tileContent(QuickTile.FAN, inputsWith(power = "OFF", auto = "OFF", fanSpeed = "0004")).value)
    }

    @Test fun water_tankRemovedIsNotEmpty() {
        val c = tileContent(QuickTile.WATER, inputsWith(waterCode = "TNKP"))
        assertEquals("Removed", c.value)
        assertFalse(c.alert)
    }
}
