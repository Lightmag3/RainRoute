package kr.rainroute.mad

import java.time.Instant
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.kma.KmaGateway
import kr.rainroute.radar.domain.Pixel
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
    val leadMinutes: Int = 0,
    val validAt: Instant = observedAt,
    val rainSource: String = RAIN_SOURCE,
)

internal object RadarPreviewArea {
    const val west = 1236
    const val south = 1536
    const val width = 104
    const val height = 96
}

@RestController
class MadRadarController(private val kma: KmaGateway) {
    @GetMapping("/api/mad/radar")
    fun radar(
        @RequestParam(defaultValue = "false") replay: Boolean,
        @RequestParam(name = "lead_minutes", defaultValue = "0") leadMinutes: Int = 0,
    ): ResponseEntity<RadarPreview> {
        if (leadMinutes !in 0..120) throw ApiException(422, "invalid_radar_lead", "Forecast lead must be between 0 and 120 minutes.")
        val forecast = if (leadMinutes > 0) kma.load(replay) else null
        if (forecast != null && !forecast.canScoreRoutes) {
            throw ApiException(503, "radar_motion_unavailable", "The movement of the rain clouds could not be estimated.")
        }
        val grid = forecast?.grid ?: kma.observation(replay)
        val area = RadarPreviewArea
        val representative = forecast?.routeMotions?.maxByOrNull { it.weight }
        // One digit per 500 m cell, north-to-south rows over the supported Seoul area.
        val cells = buildString(area.width * area.height) {
            for (y in (area.south + area.height - 1) downTo area.south) {
                for (x in area.west until area.west + area.width) {
                    val rate = if (forecast == null) grid.rate(x, y) else {
                        val point = Pixel(x.toDouble(), y.toDouble())
                        val predicted = forecast.samplePixel(point, leadMinutes.toDouble(), fillMasked = true, motion = representative)
                        if (predicted.isFinite() || representative == null || !forecast.measured) predicted
                        else forecast.samplePixel(point, leadMinutes.toDouble(), fillMasked = true)
                    }
                    append(level(rate))
                }
            }
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(RadarPreview(grid.time, replay, kma.replayAvailable, area.width, area.height,
                cells, leadMinutes, grid.time.plusSeconds(60L * leadMinutes)))
    }

    private fun level(rate: Double): Char = when {
        !rate.isFinite() -> '4'
        rate >= 15.0 -> '3'
        rate >= 3.0 -> '2'
        rate > 0.0 -> '1'
        else -> '0'
    }
}
