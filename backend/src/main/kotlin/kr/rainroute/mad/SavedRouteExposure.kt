package kr.rainroute.mad

import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size
import java.time.Instant
import java.time.LocalDateTime
import kr.rainroute.common.exception.ApiException
import kr.rainroute.route.domain.Point

data class SavedExposureRequest(
    @field:Size(min = 1, max = 200) @field:Valid val segments: List<ExposureStep>,
    val departure: LocalDateTime? = null,
    val elapsedMinutes: Double = 0.0,
)

data class ExposureStep(
    val type: SegmentType,
    @field:Min(1) @field:Max(180) val minutes: Int,
    val covered: Boolean = false,
    val exposed: Boolean? = null,
    @field:Size(max = 20000) @field:Valid val path: List<Point>,
    val durationSeconds: Double? = null,
)

data class ExposureSection(
    val segmentIndex: Int,
    val startsInMinutes: Double,
    val durationMinutes: Double,
    val rainMinutes: Double?,
    val peakRainRate: Double?,
)

data class SavedExposure(
    val rainMinutes: Int?,
    val peakRainRate: Double?,
    val rainSource: String?,
    val note: String? = null,
    val observedAt: Instant? = null,
    val sections: List<ExposureSection> = emptyList(),
    val rainEstimateBasis: RainEstimateBasis? = null,
)

internal const val RAIN_SOURCE = "KMA radar rainfall (HSR), processed by RainRoute"

internal data class RemainingExposureLeg(val index: Int, val leg: RouteLeg)

internal fun remainingExposureLegs(request: SavedExposureRequest): List<RemainingExposureLeg> {
    if (request.segments.size !in 1..200 || request.segments.sumOf { it.path.size } > 20000 ||
        !request.elapsedMinutes.isFinite() || request.elapsedMinutes < 0
    ) throw invalidSnapshot()

    val durations = request.segments.map { step ->
        (step.durationSeconds ?: step.minutes * 60.0).takeIf { it.isFinite() && it > 0 && it <= MAX_TRIP_SECONDS }
            ?: throw invalidSnapshot()
    }
    // The previous app stored display minutes only, so allow one minute of rounding per old segment.
    if (durations.sum() > MAX_TRIP_SECONDS + 60.0 * request.segments.count { it.durationSeconds == null }) {
        throw invalidSnapshot()
    }
    var skipSeconds = request.elapsedMinutes * 60
    return request.segments.mapIndexedNotNull { i, step ->
        val seconds = durations[i]
        if (skipSeconds >= seconds) {
            skipSeconds -= seconds
            return@mapIndexedNotNull null
        }
        val mode = when (step.type) {
            SegmentType.WALK -> LegMode.WALK
            SegmentType.WAIT -> if (step.exposed == false || step.covered) LegMode.STATION_WAIT else LegMode.WAIT
            SegmentType.BUS -> LegMode.BUS
            SegmentType.SUBWAY -> LegMode.SUBWAY
            SegmentType.INDOOR_WALK -> LegMode.INDOOR
        }
        val covered = step.covered || (step.type == SegmentType.WALK && step.exposed == false)
        val remaining = RouteLeg("", mode, seconds - skipSeconds, tailOfPath(step.path, skipSeconds / seconds), covered)
        skipSeconds = 0.0
        RemainingExposureLeg(i, remaining)
    }
}

private const val MAX_TRIP_SECONDS = 180 * 60

private fun invalidSnapshot() = ApiException(422, "invalid_saved_route", "Invalid saved route length or elapsed time.")

private fun tailOfPath(path: List<Point>, fraction: Double): List<Point> {
    if (fraction <= 0 || path.size < 2) return path
    val lengths = path.zipWithNext(::distance)
    var distanceToSkip = lengths.sum() * fraction
    for (i in lengths.indices) {
        val length = lengths[i]
        if (length > 0 && distanceToSkip < length) {
            val ratio = distanceToSkip / length
            val a = path[i]
            val b = path[i + 1]
            return listOf(Point(a.lat + (b.lat - a.lat) * ratio, a.lon + (b.lon - a.lon) * ratio)) + path.drop(i + 1)
        }
        distanceToSkip -= length
    }
    return listOf(path.last())
}
