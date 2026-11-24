package kr.rainroute.radar.domain

import java.time.Duration
import java.time.Instant
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.route.domain.Point

data class RadarForecast(
    val grid: HsrGrid, val coordinates: CoordinateLookup, val vx: Double, val vy: Double,
    val measured: Boolean, val clearlyDry: Boolean,
) {
    @JvmOverloads
    fun sample(point: Point, at: Instant, fillMasked: Boolean = false): Double {
        val lead = Duration.between(grid.time, at).toMillis() / 60000.0
        if (lead !in 0.0..120.0) return Double.NaN
        val p = coordinates.locate(point) ?: return Double.NaN
        return grid.sample(Pixel(p.x - vx * lead, p.y - vy * lead), fillMasked)
    }

    fun fresh(now: Instant): Boolean = !grid.time.isAfter(now) && !grid.time.plusSeconds(1800).isBefore(now)
}
