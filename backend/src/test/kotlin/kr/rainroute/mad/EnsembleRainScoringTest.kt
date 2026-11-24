package kr.rainroute.mad

import java.time.Instant
import kr.rainroute.radar.domain.HsrGrid
import kr.rainroute.radar.domain.MotionScenario
import kr.rainroute.radar.domain.Pixel
import kr.rainroute.radar.domain.RadarForecast
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.route.domain.Point
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class EnsembleRainScoringTest {
    private val point = Point(37.55, 126.975)
    private val coordinates = CoordinateLookup()
    private val at = Instant.EPOCH.plusSeconds(600)
    private val journey = Journey("walk", "walk", listOf(RouteLeg("walk", LegMode.WALK, 120.0, listOf(point))), null, 0)
    private val wet = MotionScenario(Pixel(0.0, 0.0), 0.25)
    private val dry = MotionScenario(Pixel(10.0, 0.0), 0.75)

    @Test
    fun forecastWeightsTripScoresAndOutdoorRainEvents() {
        val forecast = forecast(listOf(wet, dry))
        val wetScore = checkNotNull(scoreJourney(journey, forecast, at, wet))
        val dryScore = checkNotNull(scoreJourney(journey, forecast, at, dry))
        val expected = checkNotNull(forecastExposure(journey, forecast, at))

        assertEquals(2.0, wetScore.wetMinutes, 1e-9)
        assertEquals(0.0, dryScore.wetMinutes, 1e-9)
        assertEquals(0.5, expected.wetMinutes, 1e-9)
        assertEquals(0.25 * wetScore.peakRainRate, expected.peakRainRate, 1e-9)
        assertEquals(0.25 * wetScore.exposureScore + 0.75 * dryScore.exposureScore, expected.exposureScore, 1e-9)
        assertEquals(0.25, checkNotNull(expected.rawRainProbability), 1e-9)
        val sheltered = journey.copy(legs = journey.legs.map { it.copy(covered = true) })
        assertNull(forecastExposure(sheltered, forecast, at)?.rawRainProbability)
        assertNull(forecastExposure(journey, forecast(listOf(wet)), at)?.rawRainProbability)
    }

    @Test
    fun missingMemberCoverageUsesMeasuredBaselineWithoutAPercentage() {
        val outOfRange = MotionScenario(Pixel(20.0, 0.0), 0.75)
        val forecast = forecast(listOf(wet, outOfRange))

        assertEquals(scoreJourney(journey, forecast, at), forecastExposure(journey, forecast, at))
        assertNull(forecastExposure(journey, forecast.copy(measured = false), at))
    }

    @Test
    fun calibrationChecksTheTripHorizonAndUsesAMonotoneMapping() {
        val rows = listOf("rainroute-ensemble-v1", "45", "0,0.05", "0.5,0.6", "1,0.95")
        val mapping = RouteRainCalibration.parse(rows)

        assertEquals(0.325, checkNotNull(mapping.calibrate(0.25, 45.0)), 1e-9)
        assertEquals(0.95, checkNotNull(mapping.calibrate(1.0, 30.0)), 1e-9)
        assertNull(mapping.calibrate(0.25, 45.1))
        assertNull(mapping.calibrate(Double.NaN, 30.0))
        assertThrows(IllegalArgumentException::class.java) { RouteRainCalibration.parse(rows.dropLast(1) + "1,0.2") }
        assertThrows(IllegalArgumentException::class.java) { RouteRainCalibration.parse(rows.dropLast(3)) }
    }

    private fun forecast(motions: List<MotionScenario>): RadarForecast {
        val center = checkNotNull(coordinates.locate(point))
        val cx = center.x.toInt()
        val cy = center.y.toInt()
        val side = 64
        val values = ShortArray(side * side) { index ->
            if (index % side in 29..35 && index / side in 29..35) 3000 else -25000
        }
        val grid = HsrGrid(Instant.EPOCH, side, side, values, cx - side / 2, cy - side / 2)
        return RadarForecast(grid, coordinates, 0.0, 0.0, measured = true, clearlyDry = false, routeMotions = motions)
    }
}
