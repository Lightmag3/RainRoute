package kr.rainroute.mad

import java.time.Instant
import kr.rainroute.common.exception.ApiException
import kr.rainroute.radar.domain.HsrGrid
import kr.rainroute.radar.domain.RadarForecast
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.route.domain.Point
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RouteTimingAndExposureTest {
    private val start = Point(37.55, 126.975)
    private val finish = Point(37.55, 126.987)
    private val lookup = CoordinateLookup()

    @Test
    fun timeShiftCanKeepAWaitInShelterAndAvoidMovingRain() {
        val forecast = movingRain()
        val station = RouteLeg("역 안", LegMode.INDOOR, 60.0, listOf(start))
        val walk = RouteLeg("도보", LegMode.WALK, 120.0, listOf(start))
        val journey = Journey("test", "test", listOf(station, walk), null, 0)
        val plans = RouteTiming.evaluate(journey, forecast, Instant.EPOCH.plusSeconds(600))

        val immediate = plans.single { it.departureSlot == 0 && it.waits.isEmpty() }
        val fiveMinuteWait = plans.single { it.departureSlot == 0 && it.waits.singleOrNull()?.minutes == 5 }
        val delayedDeparture = plans.single { it.departureSlot == 1 && it.waits.isEmpty() }
        assertTrue(immediate.wetMinutes > 0)
        assertEquals(0.0, fiveMinuteWait.wetMinutes, 1e-9)
        assertEquals(0.0, delayedDeparture.wetMinutes, 1e-9)
        assertEquals(480.0, fiveMinuteWait.elapsedSeconds, 1e-9)
        assertEquals(WaitAdvice("역 안", 5), fiveMinuteWait.waits.single())
        assertTrue(fiveMinuteWait.journey.legs[1].covered)
        val outdoor = journey.copy(legs = listOf(station.copy(mode = LegMode.WALK), walk))
        assertTrue(RouteTiming.evaluate(outdoor, forecast, Instant.EPOCH.plusSeconds(600)).all { it.waits.isEmpty() })
    }

    @Test
    fun progressDropsPastLegsAndClipsTheFirstRemainingPath() {
        val route = SavedExposureRequest(
            listOf(
                ExposureStep(SegmentType.SUBWAY, 4, path = listOf(start), durationSeconds = 210.0),
                ExposureStep(SegmentType.WALK, 4, path = listOf(start, finish), durationSeconds = 240.0),
                ExposureStep(SegmentType.WAIT, 2, exposed = false, path = listOf(finish)),
            ),
            elapsedMinutes = 5.5,
        )
        val legs = remainingExposureLegs(route)
        assertEquals(listOf(1, 2), legs.map(RemainingExposureLeg::index))
        assertEquals(120.0, legs.first().leg.seconds, 1e-9)
        assertEquals((start.lon + finish.lon) / 2.0, legs.first().leg.geometry.first().lon, 1e-9)
        assertEquals(finish, legs.first().leg.geometry.last())
        assertTrue(!legs.last().leg.exposed)
        val shelteredWalk = route.segments[1].copy(exposed = false)
        assertTrue(!remainingExposureLegs(route.copy(segments = listOf(shelteredWalk), elapsedMinutes = 0.0)).single().leg.exposed)
        assertTrue(remainingExposureLegs(route.copy(elapsedMinutes = 10.0)).isEmpty())
        assertThrows(ApiException::class.java) { remainingExposureLegs(route.copy(elapsedMinutes = -1.0)) }
    }

    @Test
    fun projectedTimelineUsesRouteTimeAndIncludesShelteredMinutes() {
        val forecast = movingRain()
        val journey = Journey(
            "test", "test", listOf(
                RouteLeg("shelter", LegMode.INDOOR, 60.0, listOf(start)),
                RouteLeg("walk", LegMode.WALK, 120.0, listOf(start)),
            ), null, 0,
        )
        val rain = checkNotNull(forecastExposure(journey, forecast, Instant.EPOCH.plusSeconds(600), includeTimeline = true))
        assertEquals(listOf(0.5, 1.5, 2.5), rain.timeline.map(RainMoment::minute))
        assertEquals(0.0, rain.timeline.first().rate)
        assertTrue(rain.timeline.drop(1).any { it.rate > 0 })
        assertTrue(rain.timeline.all { it.radarX != null && it.radarY != null })
    }

    @Test
    fun latestObservationGivesDifferentRouteEstimatesWithoutAssumingMovement() {
        val forecast = latestObservation()
        val dryPoint = Point(37.55, 127.035)
        val wetRoute = walkingJourney(start)
        val dryRoute = walkingJourney(dryPoint)

        val wet = checkNotNull(forecastExposure(wetRoute, forecast, Instant.EPOCH.plusSeconds(600)))
        val later = checkNotNull(forecastExposure(wetRoute, forecast, Instant.EPOCH.plusSeconds(1800)))
        val dry = checkNotNull(forecastExposure(dryRoute, forecast, Instant.EPOCH.plusSeconds(600)))

        assertEquals(2.0, wet.wetMinutes)
        assertEquals(wet.wetMinutes, later.wetMinutes)
        assertEquals(0.0, dry.wetMinutes)
        assertTrue(wet.peakRainRate > 0)
        assertNull(wet.rawRainProbability)
        val route = journeyToRoute(wetRoute, wet, note = null, rainScore = null, estimateBasis = RainEstimateBasis.OBSERVATION)
        assertEquals(2, route.rainMinutes)
        assertEquals(RainEstimateBasis.OBSERVATION, route.rainEstimateBasis)
        assertTrue(route.note.orEmpty().contains("latest radar observation"))
        assertNull(route.rainScore)
    }

    @Test
    fun latestObservationKeepsMissingCoverageAndUnsupportedTimesUnknown() {
        val forecast = latestObservation()
        val missing = forecast.grid.copy(values = ShortArray(forecast.grid.values.size) { -30000 })
        val walk = walkingJourney(start)

        assertNull(forecastExposure(walk, forecast.copy(grid = missing), Instant.EPOCH.plusSeconds(600)))
        assertNull(forecastExposure(walk, forecast, Instant.EPOCH.plusSeconds(7200)))
    }

    private fun walkingJourney(point: Point) =
        Journey("walk", "walk", listOf(RouteLeg("walk", LegMode.WALK, 120.0, listOf(point))), null, 0)

    private fun latestObservation(): RadarForecast {
        val center = checkNotNull(lookup.locate(start))
        val side = 96
        val values = ShortArray(side * side) { index ->
            if (index % side in 44..52 && index / side in 44..52) 3400 else -25000
        }
        val grid = HsrGrid(Instant.EPOCH, side, side, values, center.x.toInt() - 48, center.y.toInt() - 48)
        return RadarForecast(grid, lookup, 1.0, 0.0, measured = false, clearlyDry = false)
    }

    private fun movingRain(): RadarForecast {
        val center = checkNotNull(lookup.locate(start))
        val side = 96
        val values = ShortArray(side * side) { index ->
            if (index % side in 35..38 && index / side in 44..52) 3400 else -25000
        }
        val grid = HsrGrid(Instant.EPOCH, side, side, values, center.x.toInt() - 48, center.y.toInt() - 48)
        return RadarForecast(grid, lookup, 1.0, 0.0, measured = true, clearlyDry = false)
    }
}
