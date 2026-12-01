package kr.rainroute.radar

import kr.rainroute.mad.RadarPreviewArea
import kr.rainroute.radar.domain.Pixel
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.route.domain.Point
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.cos

class RadarBoundsTest {
    private val lookup = CoordinateLookup()

    private fun meters(a: Point, b: Point): Double {
        val north = (a.lat - b.lat) * 111_320
        val east = (a.lon - b.lon) * 111_320 * cos(Math.toRadians((a.lat + b.lat) / 2))
        return kotlin.math.hypot(north, east)
    }

    @Test
    fun aPixelIsPlacedBackWhereItsPointCameFrom() {
        for (point in listOf(Point(37.5547, 126.9707), Point(37.4979, 127.0276), Point(37.36, 126.71), Point(37.74, 127.24))) {
            val back = lookup.position(checkNotNull(lookup.locate(point)))
            assertTrue(meters(point, back) < 1.0, "$point came back as $back")
        }
    }

    @Test
    fun thePreviewIsAnUprightPictureOfHalfKilometreCells() {
        val area = RadarPreviewArea
        val bounds = area.bounds(lookup)
        assertTrue(bounds.northWest.lat > bounds.southWest.lat && bounds.northEast.lat > bounds.southEast.lat)
        assertTrue(bounds.northEast.lon > bounds.northWest.lon && bounds.southEast.lon > bounds.southWest.lon)
        // The grid is 500 m on KMA's map projection, which is true to scale at 30 and 60 degrees
        // north. In between the ground is larger than the map: about 512 m per cell at Seoul.
        // That also holds in the few columns and rows that lie beyond the coordinate table.
        assertEquals(512.5, meters(bounds.northWest, bounds.northEast) / area.width, 3.0)
        assertEquals(512.5, meters(bounds.southWest, bounds.southEast) / area.width, 3.0)
        assertEquals(512.5, meters(bounds.northWest, bounds.southWest) / area.height, 3.0)
        // Seoul City Hall is inside it, at the pixel the route scoring uses for it.
        val cityHall = checkNotNull(lookup.locate(Point(37.5663, 126.9779)))
        assertTrue(cityHall.x > area.west && cityHall.x < area.west + area.width - 1)
        assertTrue(cityHall.y > area.south && cityHall.y < area.south + area.height - 1)
        assertTrue(abs(lookup.position(Pixel(area.west - .5, area.south - .5)).lat - bounds.southWest.lat) < 1e-9)
    }
}
