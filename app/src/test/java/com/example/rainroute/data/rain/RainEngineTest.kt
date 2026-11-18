package com.example.rainroute.data.rain

import com.example.rainroute.data.departureInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime

class RainEngineTest {
    private val dryCode = RadarGrid.NO_ECHO.toShort()
    // Removed by KMA's quality control.
    private val unknownCode = RadarGrid.MASKED.toShort()
    // Outside the reach of the radars.
    private val outsideCode: Short = -30000
    private val rainCode: Short = 3000 // 30 dBZ, about 2.7 mm/h

    // A 0.1 x 0.1 degree area mapped onto pixels 10..30 of a 40 x 40 grid.
    private val lookup = CoordinateLookup(
        sequenceOf(
            "lat,lon,x,y",
            "37.5,127.0,10,10", "37.5,127.1,30,10",
            "37.6,127.0,10,30", "37.6,127.1,30,30"
        )
    )
    private val start = Point(37.54, 127.05)
    private val end = Point(37.55, 127.05)

    private fun grid(fill: Short, edit: (ShortArray) -> Unit = {}): RadarGrid {
        val values = ShortArray(40 * 40) { fill }
        edit(values)
        return RadarGrid(Instant.EPOCH, 40, 40, values)
    }

    private fun forecast(grid: RadarGrid, vx: Double = 0.0) = RadarForecast(grid, lookup, vx, 0.0, true)

    private fun journey(vararg legs: RouteLeg) = Journey("test", "Test", legs.toList(), 1112.0, 1500, 0)

    @Test
    fun freshnessRejectsStaleAndFutureObservations() {
        assertTrue(isRadarFresh(Instant.EPOCH, Instant.EPOCH.plusSeconds(1800)))
        assertFalse(isRadarFresh(Instant.EPOCH, Instant.EPOCH.plusSeconds(1801)))
        assertFalse(isRadarFresh(Instant.EPOCH.plusSeconds(1), Instant.EPOCH))
    }

    @Test
    fun unknownCodesNeverBecomeDry() {
        val grid = RadarGrid(Instant.EPOCH, 3, 2, shortArrayOf(dryCode, outsideCode, rainCode, dryCode, dryCode, dryCode))
        assertEquals(0.0, grid.rate(0, 0)!!, 0.0)
        assertNull(grid.rate(1, 0))
        assertEquals(2.73, grid.rate(2, 0)!!, 0.01)
        assertNull(grid.sample(Pixel(0.5, 0.5)))
        assertNull(grid.rate(-1, 0))
    }

    @Test
    fun aCellRemovedByQualityControlTakesTheAverageOfTheKnownCellsAroundIt() {
        val centre = Pixel(20.0, 20.0)
        // On its own the cell is unknown.
        assertNull(grid(dryCode) { it[20 * 40 + 20] = unknownCode }.rate(20, 20))
        // In a dry area with rain in one of the 8 cells around it.
        val atTheEdge = grid(dryCode) { it[20 * 40 + 20] = unknownCode; it[20 * 40 + 21] = rainCode }
        assertEquals(2.73 / 8, atTheEdge.sample(centre)!!, 0.01)
        // Inside a rain area it is as wet as the rain around it.
        assertEquals(2.73, grid(rainCode) { it[20 * 40 + 20] = unknownCode }.sample(centre)!!, 0.01)
        // With nothing known around it, it stays unknown, and other unknown codes are not filled in.
        assertNull(grid(unknownCode).sample(centre))
        assertNull(grid(dryCode) { it[20 * 40 + 20] = outsideCode }.sample(centre))

        // Scattered cells like this no longer take away a route's rain estimate.
        val speckled = grid(rainCode) { values -> for (i in values.indices) if (i % 7 == 0) values[i] = unknownCode }
        val walk = journey(RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, end)))
        assertEquals(5.0, scoreJourney(walk, forecast(speckled), Instant.EPOCH)!!.wetMinutes, 1e-9)
    }

    @Test
    fun malformedRadarPayloadIsRejected() {
        try {
            RadarGrid.parse(byteArrayOf(1, 2, 3), Instant.EPOCH)
            fail("Invalid payload accepted")
        } catch (e: RainRouteException) {
        }
    }

    @Test
    fun clearlyDryNeedsBothFramesKnownAndRainFree() {
        val center = Pixel(20.0, 20.0)
        val dry = grid(dryCode)
        assertTrue(isClearlyDry(dry, dry, center, 5))
        assertFalse(isClearlyDry(dry, grid(unknownCode), center, 5))
        assertFalse(isClearlyDry(dry, grid(dryCode) { it[20 * 40 + 20] = rainCode }, center, 5))
    }

    @Test
    fun motionIsFoundFromAShiftedRainBand() {
        fun band(left: Int) = RadarGrid(Instant.EPOCH, 400, 400, ShortArray(400 * 400) { i ->
            if (i % 400 in left until left + 40) rainCode else dryCode
        })
        val center = Pixel(200.0, 200.0)
        val motion = estimateMotion(band(150), band(158), center)
        assertNotNull(motion)
        assertEquals(8, motion!!.first)
        // No rain at all gives nothing to track.
        val dry = RadarGrid(Instant.EPOCH, 400, 400, ShortArray(400 * 400) { dryCode })
        assertNull(estimateMotion(dry, dry, center))
    }

    @Test
    fun lookupInterpolatesAndRejectsOutsidePoints() {
        val pixel = lookup.locate(Point(37.55, 127.05))!!
        assertEquals(20.0, pixel.x, 1e-6)
        assertEquals(20.0, pixel.y, 1e-6)
        assertNull(lookup.locate(Point(37.7, 127.05)))
        assertNull(lookup.locate(Point(37.55, 126.9)))
    }

    @Test
    fun onlyOutdoorLegsCollectRain() {
        val trip = journey(
            RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, end)),
            RouteLeg("Ride", LegMode.BUS, 600.0, listOf(end)),
            RouteLeg("Underground", LegMode.INDOOR, 120.0, listOf(end))
        )
        val wet = scoreJourney(trip, forecast(grid(rainCode)), Instant.EPOCH)!!
        assertEquals(5.0, wet.wetMinutes, 1e-9)
        assertEquals(listOf(5.0, 0.0, 0.0), wet.legWetMinutes)

        val dry = scoreJourney(trip, forecast(grid(dryCode)), Instant.EPOCH)!!
        assertEquals(0.0, dry.wetMinutes, 0.0)
        assertTrue(wet.exposureScore > dry.exposureScore)
    }

    @Test
    fun theHeaviestRainOnEachLegIsRecorded() {
        val trip = journey(
            RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, end)),
            RouteLeg("Ride", LegMode.BUS, 600.0, listOf(end))
        )
        val wet = scoreJourney(trip, forecast(grid(rainCode)), Instant.EPOCH)!!
        // 30 dBZ is about 2.7 mm/h; the bus is not counted.
        assertEquals(2.73, wet.legPeakRates[0], 0.01)
        assertEquals(0.0, wet.legPeakRates[1], 0.0)
        assertEquals(listOf(0.0, 0.0), scoreJourney(trip, forecast(grid(dryCode)), Instant.EPOCH)!!.legPeakRates)
        // Heavier rain gives a worse score for the same minutes.
        val heavy = forecast(grid(5000)) // 50 dBZ, about 49 mm/h
        assertTrue(scoreJourney(trip, heavy, Instant.EPOCH)!!.exposureScore > wet.exposureScore * 5)
        assertEquals(wet.wetMinutes, scoreJourney(trip, heavy, Instant.EPOCH)!!.wetMinutes, 1e-9)
    }

    @Test
    fun coveredWalksCollectNoRain() {
        val open = journey(RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, end)))
        val covered = journey(RouteLeg("Arcade", LegMode.WALK, 300.0, listOf(start, end), covered = true))
        val rain = forecast(grid(rainCode))

        assertEquals(5.0, scoreJourney(open, rain, Instant.EPOCH)!!.wetMinutes, 1e-9)
        val dry = scoreJourney(covered, rain, Instant.EPOCH)!!
        assertEquals(0.0, dry.wetMinutes, 0.0)
        assertEquals(0.0, dry.exposureScore, 0.0)
        assertEquals(0.0, covered.outdoorMinutes, 0.0)
    }

    @Test
    fun missingRadarDataGivesNoScoreInsteadOfDry() {
        val walk = journey(RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, end)))
        // Unknown cells on the path.
        assertNull(scoreJourney(walk, forecast(grid(unknownCode)), Instant.EPOCH))
        // The trip ends more than 120 minutes after the observation.
        assertNull(scoreJourney(walk, forecast(grid(dryCode)), Instant.EPOCH.plusSeconds(118 * 60)))
        // The path leaves the supported area.
        val outside = journey(RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, Point(37.7, 127.05))))
        assertNull(scoreJourney(outside, forecast(grid(dryCode)), Instant.EPOCH))
    }

    @Test
    fun movingRainArrivesLater() {
        // Rain only in the columns left of the walk, moving right at 1 pixel per minute.
        val rainOnTheLeft = grid(dryCode) { values ->
            for (i in values.indices) if (i % 40 in 5..12) values[i] = rainCode
        }
        val walk = journey(RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, end)))
        val moving = forecast(rainOnTheLeft, vx = 1.0)
        assertEquals(0.0, scoreJourney(walk, moving, Instant.EPOCH)!!.wetMinutes, 0.0)
        assertEquals(5.0, scoreJourney(walk, moving, Instant.EPOCH.plusSeconds(10 * 60))!!.wetMinutes, 1e-9)
    }

    @Test
    fun departureTimeIsSeoulTimeAndNeverInThePast() {
        val now = Instant.parse("2026-11-17T03:00:00Z") // 12:00 in Seoul
        // No time chosen means leaving now.
        assertEquals(now, departureInstant(null, now))
        assertEquals(
            Instant.parse("2026-11-17T03:30:00Z"),
            departureInstant(LocalDateTime.of(2026, 11, 17, 12, 30), now)
        )
        assertEquals(
            Instant.parse("2026-11-18T00:15:00Z"),
            departureInstant(LocalDateTime.of(2026, 11, 18, 9, 15), now)
        )
        // A time that has already passed means now.
        assertEquals(now, departureInstant(LocalDateTime.of(2026, 11, 17, 9, 15), now))
    }
}
