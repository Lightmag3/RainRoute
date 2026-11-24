package kr.rainroute.radar.domain

internal const val MAX_FRAME_SHIFT = 20.0
internal const val RAIN_EVENT_RATE = 0.1

internal data class LocalMotion(val center: Pixel, val shift: Pixel)

/** Displacements are in grid cells per five-minute observation interval. */
class MotionScenario internal constructor(
    private val global: Pixel,
    val weight: Double,
    private val local: List<LocalMotion> = emptyList(),
) {
    internal fun shiftAt(point: Pixel): Pixel {
        if (local.isEmpty()) return global
        var dx = 0.0
        var dy = 0.0
        var support = 0.0
        for ((center, shift) in local) {
            val x = point.x - center.x
            val y = point.y - center.y
            val taper = (1 - (x * x + y * y) / LOCAL_INFLUENCE_RADIUS_SQUARED).coerceAtLeast(0.0)
            val influence = taper * taper
            dx += influence * shift.x
            dy += influence * shift.y
            support += influence
        }
        // Fade to the global estimate as local observations get sparse.
        val globalWeight = (1 - support).coerceAtLeast(0.0)
        return Pixel(
            ((dx + globalWeight * global.x) / (support + globalWeight)).coerceIn(-MAX_FRAME_SHIFT, MAX_FRAME_SHIFT),
            ((dy + globalWeight * global.y) / (support + globalWeight)).coerceIn(-MAX_FRAME_SHIFT, MAX_FRAME_SHIFT),
        )
    }

    internal fun sample(grid: HsrGrid, point: Pixel, leadMinutes: Double, fillMasked: Boolean = false): Double {
        if (leadMinutes == 0.0) return grid.sample(point, fillMasked)
        val shift = shiftAt(point)
        val intervals = leadMinutes / 5
        return grid.sample(Pixel(point.x - shift.x * intervals, point.y - shift.y * intervals), fillMasked)
    }

    private companion object {
        const val LOCAL_INFLUENCE_RADIUS_SQUARED = 64.0 * 64.0
    }
}
