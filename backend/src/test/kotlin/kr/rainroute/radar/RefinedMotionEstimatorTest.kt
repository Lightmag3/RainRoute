package kr.rainroute.radar

import java.time.Instant
import kr.rainroute.radar.domain.HsrGrid
import kr.rainroute.radar.domain.Pixel
import kr.rainroute.radar.service.MotionEstimator
import kr.rainroute.radar.service.RefinedMotionEstimator
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RefinedMotionEstimatorTest {
    private val center = Pixel(170.0, 170.0)

    @Test
    fun resolvesFractionalDisplacementWithTheExpectedSign() {
        fun rain(x: Double, y: Double) = blob(x - 157, y - 170, 13.0, 5.0) + blob(x - 186, y - 190, 8.0, 10.0)
        val before = frame(::rain)
        val after = frame { x, y -> rain(x - 5.35, y + 3.65) }

        val scenario = RefinedMotionEstimator.estimate(before, after, center, spatialEnsemble = false).single()
        val shift = scenario.shiftAt(center)

        assertEquals(5.35, shift.x, 0.12)
        assertEquals(-3.65, shift.y, 0.12)
        assertTrue(scenario.sample(after, Pixel(157.0 + 2 * shift.x, 170.0 + 2 * shift.y), 5.0) > 4.5)
    }

    @Test
    fun aFlatCorrelationAxisDoesNotCreateMotion() {
        val before = frame { x, _ -> blob(x - 167, 0.0, 14.0, 5.0) }
        val after = frame { x, _ -> blob(x - 173.4, 0.0, 14.0, 5.0) }

        val shift = RefinedMotionEstimator.estimate(before, after, center, spatialEnsemble = false).single().shiftAt(center)

        assertEquals(6.4, shift.x, 0.15)
        assertEquals(0.0, shift.y, 1e-8)
        assertEquals(-20.0, MotionEstimator().estimate(before, after, center).dy, 0.0)
    }

    @Test
    fun overlappingBlocksRetainDifferentMotionsAndWeightsSumToOne() {
        fun west(x: Double, y: Double) = blob(x - 124, y - 157, 9.0, 5.0) + blob(x - 132, y - 185, 8.0, 4.0)
        fun east(x: Double, y: Double) = blob(x - 204, y - 157, 9.0, 5.0) + blob(x - 215, y - 185, 8.0, 4.0)
        val before = frame { x, y -> west(x, y) + east(x, y) }
        val after = frame { x, y -> west(x - 3.25, y + 2.2) + east(x - 8.25, y + 2.2) }

        val ensemble = RefinedMotionEstimator.estimate(before, after, center, spatialEnsemble = true)

        assertTrue(ensemble.size > 1)
        assertEquals(1.0, ensemble.sumOf { it.weight }, 1e-9)
        assertTrue(ensemble.first().weight > ensemble.last().weight)
        val westShift = ensemble.first().shiftAt(Pixel(130.0, 170.0))
        val eastShift = ensemble.first().shiftAt(Pixel(210.0, 170.0))
        assertTrue(eastShift.x > westShift.x + 2, "$westShift / $eastShift")
    }

    @Test
    fun dryAndUniformFramesCannotMeasureDisplacement() {
        val dry = frame { _, _ -> 0.0 }
        val uniform = frame { _, _ -> 2.0 }

        assertTrue(RefinedMotionEstimator.estimate(dry, dry, center, spatialEnsemble = true).isEmpty())
        assertTrue(RefinedMotionEstimator.estimate(uniform, uniform, center, spatialEnsemble = true).isEmpty())
    }

    private fun blob(x: Double, y: Double, sigma: Double, peak: Double) =
        peak * exp(-(x * x + y * y) / (2 * sigma * sigma))

    private fun frame(rain: (Double, Double) -> Double): HsrGrid {
        val side = 341
        val raw = ShortArray(side * side) { index ->
            val rate = rain((index % side).toDouble(), (index / side).toDouble())
            if (rate < 0.02) (-25000).toShort() else (1000 * log10(200 * rate.pow(1.6))).roundToInt().toShort()
        }
        return HsrGrid(Instant.EPOCH, side, side, raw)
    }
}
