package kr.rainroute.mad

import kr.rainroute.common.exception.ApiException
import kr.rainroute.radar.domain.HsrGrid
import kr.rainroute.radar.domain.Pixel
import kr.rainroute.radar.domain.RadarForecast
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.radar.service.MotionEstimator
import kr.rainroute.route.domain.Point
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.time.LocalDateTime
import kotlin.math.floor

// The rain engine behind /api/mad/routes: reading the KMA radar, moving the rain forward,
// and adding up the rain a journey meets outdoors. Moved here from the Android app
// (Lightmag3/MAD-RainRoute), whose own copy of the engine was removed.
class RainEngineTest {
    private val dryCode: Short = -25000     // no echo
    private val maskedCode: Short = -20100  // removed by KMA's quality control
    private val outsideCode: Short = -30000 // outside the reach of the radars
    private val rainCode: Short = 3000      // 30 dBZ, about 2.7 mm/h

    // The real Seoul coordinate table, so the journeys below use real places.
    private val lookup = CoordinateLookup()
    private val start = Point(37.54, 127.05)
    private val end = Point(37.55, 127.05)

    private fun small(fill: Short, edit: (ShortArray) -> Unit = {}) =
        HsrGrid(Instant.EPOCH, 40, 40, ShortArray(40 * 40) { fill }.also(edit))

    // A whole radar frame (2305 x 2881 cells), as KMA sends it.
    private fun frame(fill: Short, edit: (ShortArray) -> Unit = {}) =
        HsrGrid(Instant.EPOCH, WIDTH, HEIGHT, ShortArray(WIDTH * HEIGHT) { fill }.also(edit))

    private fun forecast(grid: HsrGrid, vx: Double = 0.0) = RadarForecast(grid, lookup, vx, 0.0, true, false)

    private fun journey(vararg legs: RouteLeg) = Journey("test", "Test", legs.toList(), 1500, 0)

    private fun walk(seconds: Double = 300.0) = journey(RouteLeg("Walk", LegMode.WALK, seconds, listOf(start, end)))

    @Test
    fun freshnessRejectsStaleAndFutureObservations() {
        val observed = forecast(small(dryCode))
        assertTrue(observed.fresh(Instant.EPOCH.plusSeconds(1800)))
        assertFalse(observed.fresh(Instant.EPOCH.plusSeconds(1801)))
        assertFalse(forecast(HsrGrid(Instant.EPOCH.plusSeconds(1), 1, 1, shortArrayOf(dryCode))).fresh(Instant.EPOCH))
    }

    @Test
    fun unknownCodesNeverBecomeDry() {
        val grid = HsrGrid(Instant.EPOCH, 3, 2, shortArrayOf(dryCode, outsideCode, rainCode, dryCode, dryCode, dryCode))
        assertEquals(0.0, grid.rate(0, 0), 0.0)
        assertTrue(grid.rate(1, 0).isNaN())
        assertEquals(2.73, grid.rate(2, 0), 0.01)
        assertTrue(grid.sample(Pixel(0.5, 0.5)).isNaN())
        assertTrue(grid.sample(Pixel(0.5, 0.5), fillMasked = true).isNaN())
        assertTrue(grid.rate(-1, 0).isNaN())
    }

    @Test
    fun aCellRemovedByQualityControlTakesTheAverageOfTheKnownCellsAroundIt() {
        val centre = Pixel(20.0, 20.0)
        // On its own the cell is unknown, and only the app endpoint's scoring fills it in.
        val atTheEdge = small(dryCode) { it[20 * 40 + 20] = maskedCode; it[20 * 40 + 21] = rainCode }
        assertTrue(atTheEdge.rate(20, 20).isNaN())
        assertTrue(atTheEdge.sample(centre).isNaN())
        // In a dry area with rain in one of the 8 cells around it.
        assertEquals(2.73 / 8, atTheEdge.sample(centre, fillMasked = true), 0.01)
        // Inside a rain area it is as wet as the rain around it.
        assertEquals(2.73, small(rainCode) { it[20 * 40 + 20] = maskedCode }.sample(centre, fillMasked = true), 0.01)
        // With nothing known around it, it stays unknown, and other unknown codes are not filled in.
        assertTrue(small(maskedCode).sample(centre, fillMasked = true).isNaN())
        assertTrue(small(dryCode) { it[20 * 40 + 20] = outsideCode }.sample(centre, fillMasked = true).isNaN())

        // Scattered cells like this do not take away a route's rain estimate.
        val speckled = frame(rainCode) { values -> for (i in values.indices) if (i % 7 == 0) values[i] = maskedCode }
        assertEquals(5.0, scoreJourney(walk(), forecast(speckled), Instant.EPOCH)!!.wetMinutes, 1e-9)
    }

    @Test
    fun malformedRadarPayloadIsRejected() {
        assertThrows<ApiException> { HsrGrid.parse(byteArrayOf(1, 2, 3), Instant.EPOCH) }
    }

    @Test
    fun clearlyDryNeedsBothFramesKnownAndRainFree() {
        val estimator = MotionEstimator()
        val centre = Pixel(200.0, 200.0)
        fun box(fill: Short, edit: (ShortArray) -> Unit = {}) = HsrGrid(Instant.EPOCH, 400, 400, ShortArray(400 * 400) { fill }.also(edit))
        assertTrue(estimator.clearlyDry(box(dryCode), box(dryCode), centre))
        assertFalse(estimator.clearlyDry(box(dryCode), box(maskedCode), centre))
        assertFalse(estimator.clearlyDry(box(dryCode), box(dryCode) { it[200 * 400 + 200] = rainCode }, centre))
    }

    @Test
    fun motionIsFoundFromAShiftedRainBand() {
        val estimator = MotionEstimator()
        fun band(left: Int) = HsrGrid(Instant.EPOCH, 400, 400, ShortArray(400 * 400) { i ->
            if (i % 400 in left until left + 40) rainCode else dryCode
        })
        val centre = Pixel(200.0, 200.0)
        val motion = estimator.estimate(band(150), band(158), centre)
        assertTrue(motion.measured)
        assertEquals(8.0, motion.dx, 0.0)
        // No rain at all gives nothing to track.
        val dry = HsrGrid(Instant.EPOCH, 400, 400, ShortArray(400 * 400) { dryCode })
        assertFalse(estimator.estimate(dry, dry, centre).measured)
    }

    @Test
    fun lookupInterpolatesTheOfficialGridAndRejectsPlacesOutsideIt() {
        // A grid point of seoul_grid.csv comes back as it is.
        val corner = lookup.locate(Point(37.35, 126.70))!!
        assertEquals(1241.014757, corner.x, 1e-9)
        assertEquals(1539.869049, corner.y, 1e-9)
        // A quarter of the way north and three quarters east inside the first cell: the four
        // corners are mixed bilinearly. Swapped weights would give (1241.22, 1540.68).
        val inside = lookup.locate(Point(37.35125, 126.70375))!!
        assertEquals(1241.6606989375, inside.x, 1e-6)
        assertEquals(1540.1451781250, inside.y, 1e-6)
        assertNotNull(lookup.locate(Point(37.55, 126.975)))
        assertNull(lookup.locate(Point(37.9, 127.0)))
        assertNull(lookup.locate(Point(37.5, 126.5)))
    }

    @Test
    fun onlyOutdoorLegsCollectRain() {
        val trip = journey(
            RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, end)),
            RouteLeg("Ride", LegMode.BUS, 600.0, listOf(end)),
            RouteLeg("Underground", LegMode.INDOOR, 120.0, listOf(end))
        )
        val wet = scoreJourney(trip, forecast(frame(rainCode)), Instant.EPOCH)!!
        assertEquals(5.0, wet.wetMinutes, 1e-9)
        assertEquals(listOf(5.0, 0.0, 0.0), wet.legWetMinutes)

        val dry = scoreJourney(trip, forecast(frame(dryCode)), Instant.EPOCH)!!
        assertEquals(0.0, dry.wetMinutes, 0.0)
        assertTrue(wet.exposureScore > dry.exposureScore)
    }

    @Test
    fun theHeaviestRainOnEachLegIsRecorded() {
        val trip = journey(
            RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, end)),
            RouteLeg("Ride", LegMode.BUS, 600.0, listOf(end))
        )
        val wet = scoreJourney(trip, forecast(frame(rainCode)), Instant.EPOCH)!!
        // 30 dBZ is about 2.7 mm/h; the bus is not counted.
        assertEquals(2.73, wet.legPeakRates[0], 0.01)
        assertEquals(0.0, wet.legPeakRates[1], 0.0)
        // Dry is 0, not unknown.
        assertEquals(listOf(0.0, 0.0), scoreJourney(trip, forecast(frame(dryCode)), Instant.EPOCH)!!.legPeakRates)
        // Heavier rain gives a worse score for the same minutes.
        val heavy = scoreJourney(trip, forecast(frame(5000)), Instant.EPOCH)!! // 50 dBZ, about 49 mm/h
        assertTrue(heavy.exposureScore > wet.exposureScore * 5)
        assertEquals(wet.wetMinutes, heavy.wetMinutes, 1e-9)
    }

    @Test
    fun coveredWalksCollectNoRain() {
        val rain = forecast(frame(rainCode))
        // The same walk in the open gets wet, so the covered one below is dry because of the roof.
        assertEquals(5.0, scoreJourney(walk(), rain, Instant.EPOCH)!!.wetMinutes, 1e-9)
        val covered = journey(RouteLeg("Arcade", LegMode.WALK, 300.0, listOf(start, end), covered = true))
        val dry = scoreJourney(covered, rain, Instant.EPOCH)!!
        assertEquals(0.0, dry.wetMinutes, 0.0)
        assertEquals(0.0, dry.exposureScore, 0.0)
    }

    @Test
    fun missingRadarDataGivesNoScoreInsteadOfDry() {
        // Unknown cells on the path, with nothing known around them.
        assertNull(scoreJourney(walk(), forecast(frame(maskedCode)), Instant.EPOCH))
        // The trip ends more than 120 minutes after the observation.
        assertNull(scoreJourney(walk(), forecast(frame(dryCode)), Instant.EPOCH.plusSeconds(118 * 60)))
        // The path leaves the supported area.
        val outside = journey(RouteLeg("Walk", LegMode.WALK, 300.0, listOf(start, Point(37.8, 127.05))))
        assertNull(scoreJourney(outside, forecast(frame(dryCode)), Instant.EPOCH))
    }

    @Test
    fun movingRainArrivesLater() {
        // Rain only in columns to the left of the walk, moving right at 1 cell per minute.
        val x = floor(lookup.locate(start)!!.x).toInt()
        val rainOnTheLeft = frame(dryCode) { values ->
            for (i in values.indices) if (i % WIDTH in (x - 20)..(x - 8)) values[i] = rainCode
        }
        val moving = forecast(rainOnTheLeft, vx = 1.0)
        assertEquals(0.0, scoreJourney(walk(), moving, Instant.EPOCH)!!.wetMinutes, 0.0)
        assertEquals(5.0, scoreJourney(walk(), moving, Instant.EPOCH.plusSeconds(10 * 60))!!.wetMinutes, 1e-9)
    }

    @Test
    fun departureTimeIsSeoulTimeAndNeverInThePast() {
        val now = Instant.parse("2026-11-17T03:00:00Z") // 12:00 in Seoul
        // No time chosen means leaving now.
        assertEquals(now, departureInstant(null, now))
        assertEquals(Instant.parse("2026-11-17T03:30:00Z"), departureInstant(LocalDateTime.of(2026, 11, 17, 12, 30), now))
        assertEquals(Instant.parse("2026-11-18T00:15:00Z"), departureInstant(LocalDateTime.of(2026, 11, 18, 9, 15), now))
        // A time that has already passed means now.
        assertEquals(now, departureInstant(LocalDateTime.of(2026, 11, 17, 9, 15), now))
    }

    private companion object {
        const val WIDTH = 2305
        const val HEIGHT = 2881
    }
}
