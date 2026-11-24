package kr.rainroute.route.service

import java.time.Duration
import java.time.Instant
import kr.rainroute.radar.domain.RadarForecast
import kr.rainroute.route.domain.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import org.springframework.stereotype.Service

@Service
class ExposureService(private val paths: PathSampler) {
    fun score(route: Route, forecast: RadarForecast, departure: Instant): Exposure {
        var elapsed = 0.0; var total = 0.0; var covered = 0.0
        var score = 0.0; var wet = 0.0; var peak = 0.0; var severe = 0.0
        var boundaries = true
        val segments = mutableListOf<SegmentExposure>()
        for ((index, leg) in route.segments.withIndex()) {
            val duration = leg.durationMinutes; val weight = leg.weight()
            val entry = plus(departure, elapsed); val exit = plus(entry, duration)
            var segmentScore = 0.0; var segmentPeak = 0.0; var segmentSevere = 0.0
            if (weight > 0) {
                for (vertex in leg.geometry) for (point in paths.corridor(vertex, route.corridorRadiusM)) {
                    if (!forecast.sample(point, entry).isFinite() || !forecast.sample(point, exit).isFinite()) boundaries = false
                }
                val lengths = paths.lengths(leg.geometry)
                var offset = 0.0
                while (offset < duration) {
                    val dt = min(1.0, duration - offset); val midpoint = offset + dt / 2
                    total += dt * weight
                    val center = paths.along(leg.geometry, lengths, midpoint / duration)
                    val at = plus(entry, midpoint)
                    val rates = paths.corridor(center, route.corridorRadiusM).map { forecast.sample(it, at) }.toDoubleArray()
                    offset += 1
                    if (rates.any { !it.isFinite() }) continue
                    covered += dt * weight
                    val lead = Duration.between(forecast.grid.time, at).toMillis() / 60000.0
                    val uncertainty = min(1.0, 0.4 + lead / 180)
                    val costs = rates.map { it * (1 + it / 10) + 0.5 * uncertainty }.toDoubleArray()
                    segmentScore += dt * weight * (costs.average() + 0.25 * q90(costs))
                    val intensity = q90(rates)
                    segmentPeak = max(segmentPeak, intensity)
                    if ((rates.maxOrNull() ?: 0.0) > 0) wet += dt * weight
                    if (intensity >= 10) segmentSevere += dt * weight
                }
            }
            score += segmentScore; peak = max(peak, segmentPeak); severe += segmentSevere; elapsed += duration
            segments += SegmentExposure(index, leg.name, entry, exit, segmentScore, segmentPeak, segmentSevere)
        }
        val coverage = if (total == 0.0) 1.0 else covered / total
        val valid = coverage >= 0.999999 && boundaries
        return Exposure(if (valid) score else null, coverage, if (valid) wet else null, peak, severe, segments.toList())
    }

    fun plus(at: Instant, minutes: Double): Instant = at.plusMillis((minutes * 60000).roundToLong())

    private fun q90(values: DoubleArray): Double {
        val ordered = values.sortedArray(); val index = (ordered.size - 1) * 0.9
        val lower = index.toInt(); val upper = min(lower + 1, ordered.lastIndex)
        return ordered[lower] + (ordered[upper] - ordered[lower]) * (index - lower)
    }
}
