package pl.mzych.dysonextended

import org.junit.Assert.assertEquals
import org.junit.Test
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
}
