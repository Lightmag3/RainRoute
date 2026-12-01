package com.example.rainroute.data

import com.example.rainroute.data.rain.Point
import com.example.rainroute.data.rain.RadarBounds
import com.example.rainroute.data.rain.RainAreas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RainAreasTest {
    // Rows of digits, north first: 0 dry, 1 to 3 rain, 4 no data.
    private fun grid(vararg rows: String) = Triple(rows[0].length, rows.size, rows.joinToString(""))

    private fun rings(vararg rows: String, level: Int = 1): List<RainAreas.Ring> {
        val (width, height, cells) = grid(*rows)
        return RainAreas.trace(width, height) { x, y -> (cells[y * width + x] - '0') in level..3 }
    }

    @Test
    fun oneCellIsADiamondAroundItsCentre() {
        val ring = rings("000", "010", "000").single()
        assertEquals(4, ring.size)
        assertEquals(1.0, abs(ring.doubleArea), 1e-9) // half a cell
        assertTrue(ring.contains(1.0, 1.0))
        assertEquals(setOf(0.5 to 1.0, 1.5 to 1.0, 1.0 to 0.5, 1.0 to 1.5), (0 until 4).map { ring.xs[it] to ring.ys[it] }.toSet())
    }

    @Test
    fun cellsThatTouchOnlyAtACornerStayApartAndCellsAtTheEdgeStillClose() {
        assertEquals(2, rings("10", "01").size)
        assertEquals(2, rings("01", "10").size)
        // Rain over the whole picture: one outline, half a cell beyond the outermost centres.
        val all = rings("11", "11").single()
        assertEquals(-0.5, all.xs.min(), 1e-9)
        assertEquals(1.5, all.ys.max(), 1e-9)
    }

    @Test
    fun aDryPatchInsideTheRainIsAHoleOfTheOutlineAroundIt() {
        val found = RainAreas.nest(rings("11111", "10001", "10101", "10001", "11111"))
        // The outer band with its dry ring as a hole, and the island in the middle on its own.
        assertEquals(2, found.size)
        val band = found.maxBy { abs(it.first.doubleArea) }
        assertEquals(1, band.second.size)
        assertEquals(0, found.minBy { abs(it.first.doubleArea) }.second.size)
        assertTrue(band.second.single().contains(2.0, 2.0))
    }

    @Test
    fun aStraightEdgeKeepsOnlyItsCornersWhenThinned() {
        val bar = rings("0000000000", "0111111110", "0000000000").single()
        assertTrue(bar.size > 12)
        val thin = RainAreas.simplify(bar, 0.3)
        assertEquals(6, thin.size) // the two long sides, and a point at each end
        assertEquals(abs(bar.doubleArea), abs(thin.doubleArea), 1e-9)
        // A diamond is already as simple as it gets.
        assertEquals(4, RainAreas.simplify(rings("000", "010", "000").single(), 0.3).size)
    }

    @Test
    fun areasAreLaidOnTheGroundByLevelWithHeavierRainInsideLighter() {
        val bounds = RadarBounds(Point(38.0, 126.0), Point(38.0, 128.0), Point(37.0, 126.0), Point(37.0, 128.0))
        assertEquals(Point(37.5, 127.0), bounds.at(.5, .5))
        assertEquals(Point(37.0, 128.0), bounds.at(1.0, 1.0))

        val (width, height, cells) = grid("00000", "01110", "01310", "01110", "00004")
        val areas = RainAreas.of(width, height, cells, bounds)
        assertEquals(listOf(4, 1, 2, 3), areas.map { it.level })
        // Light rain covers the block; the heavy cell in its middle is also an area of moderate rain.
        val light = areas.single { it.level == 1 }
        assertTrue(light.holes.isEmpty())
        assertEquals(listOf(37.2, 37.8), listOf(light.outline.minOf { it.lat }, light.outline.maxOf { it.lat }).map { Math.round(it * 1e6) / 1e6 })
        assertEquals(listOf(126.4, 127.6), listOf(light.outline.minOf { it.lon }, light.outline.maxOf { it.lon }).map { Math.round(it * 1e6) / 1e6 })
        val heavy = areas.single { it.level == 3 }
        assertEquals(areas.single { it.level == 2 }.outline, heavy.outline)
        // The centre cell is in the middle of the picture, which is the middle of the ground.
        assertEquals(37.5, heavy.outline.map { it.lat }.average(), 1e-9)
        assertEquals(127.0, heavy.outline.map { it.lon }.average(), 1e-9)
        // No data is its own area, in the south-east corner.
        val unknown = areas.single { it.level == RainAreas.NO_DATA }
        assertTrue(unknown.outline.all { it.lat < 37.25 && it.lon > 127.5 })
    }
}
