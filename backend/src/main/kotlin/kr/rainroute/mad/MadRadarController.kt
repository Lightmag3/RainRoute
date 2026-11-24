package kr.rainroute.mad

import java.time.Instant
import kr.rainroute.infrastructure.kma.KmaGateway
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

data class RadarPreview(
    val observedAt: Instant,
    val replay: Boolean,
    val replayAvailable: Boolean,
    val width: Int,
    val height: Int,
    val cells: String,
)

@RestController
class MadRadarController(private val kma: KmaGateway) {
    @GetMapping("/api/mad/radar")
    fun radar(@RequestParam(defaultValue = "false") replay: Boolean): ResponseEntity<RadarPreview> {
        val grid = kma.observation(replay)
        // One digit per 500 m cell, north-to-south rows over the supported Seoul area.
        val cells = buildString(WIDTH * HEIGHT) {
            for (y in (SOUTH + HEIGHT - 1) downTo SOUTH) {
                for (x in WEST until WEST + WIDTH) append(level(grid.rate(x, y)))
            }
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(RadarPreview(grid.time, replay, kma.replayAvailable, WIDTH, HEIGHT, cells))
    }

    private fun level(rate: Double): Char = when {
        !rate.isFinite() -> '4'
        rate >= 15.0 -> '3'
        rate >= 3.0 -> '2'
        rate > 0.0 -> '1'
        else -> '0'
    }

    companion object {
        private const val WEST = 1236
        private const val SOUTH = 1536
        private const val WIDTH = 104
        private const val HEIGHT = 96
    }
}
