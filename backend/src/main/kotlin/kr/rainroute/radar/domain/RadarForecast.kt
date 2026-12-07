package kr.rainroute.radar.domain

import java.time.Duration
import java.time.Instant
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.route.domain.Point

data class RadarForecast(
    val grid: HsrGrid, val coordinates: CoordinateLookup, val vx: Double, val vy: Double,
    val measured: Boolean, val clearlyDry: Boolean,
    val routeMotions: List<MotionScenario> = emptyList(),
) {
    internal val canForecastRain get() = measured || clearlyDry || routeMotions.isNotEmpty()

    @JvmOverloads
    fun sample(point: Point, at: Instant, fillMasked: Boolean = false): Double =
        sample(point, at, fillMasked, motion = null)

    internal fun sample(point: Point, at: Instant, fillMasked: Boolean, motion: MotionScenario?): Double {
        val lead = Duration.between(grid.time, at).toMillis() / 60000.0
        if (lead !in 0.0..120.0) return Double.NaN
        val p = coordinates.locate(point) ?: return Double.NaN
        return samplePixel(p, lead, fillMasked, motion)
    }

    internal fun samplePixel(point: Pixel, lead: Double, fillMasked: Boolean, motion: MotionScenario? = null): Double {
        if (motion != null) return motion.sample(grid, point, lead, fillMasked)
        val samplePoint = if (canForecastRain) Pixel(point.x - vx * lead, point.y - vy * lead) else point
        return grid.sample(samplePoint, fillMasked)
    }

    fun fresh(now: Instant): Boolean = !grid.time.isAfter(now) && !grid.time.plusSeconds(1800).isBefore(now)
}
