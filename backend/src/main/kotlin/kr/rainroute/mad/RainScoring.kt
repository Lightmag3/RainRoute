package kr.rainroute.mad

import kr.rainroute.radar.domain.MotionScenario
import kr.rainroute.radar.domain.RAIN_EVENT_RATE
import kr.rainroute.radar.domain.RadarForecast
import kr.rainroute.route.domain.Point

import java.time.Instant
import kotlin.math.cos
import kotlin.math.min

// How much rain a journey meets when it leaves at a given time.
// exposureScore is a relative number (lower is better), not millimeters of rain.
// legPeakRates: per leg, the heaviest rain met (mm/h), for showing how heavy it is.
internal data class RainExposure(
    val exposureScore: Double,
    val wetMinutes: Double,
    val legWetMinutes: List<Double>,
    val legPeakRates: List<Double> = legWetMinutes.map { 0.0 },
    val rawRainProbability: Double? = null,
    val peakRainRate: Double = legPeakRates.maxOrNull() ?: 0.0,
    val timeline: List<RainMoment> = emptyList(),
)

internal fun forecastExposure(journey: Journey, forecast: RadarForecast, departure: Instant, includeTimeline: Boolean = false): RainExposure? {
    val motions = forecast.routeMotions
    if (motions.isEmpty()) return scoreJourney(journey, forecast, departure, includeTimeline = includeTimeline)
    val members = motions.map { motion ->
        val exposure = scoreJourney(journey, forecast, departure, motion, includeTimeline)
            ?: return if (forecast.measured) scoreJourney(journey, forecast, departure, includeTimeline = includeTimeline) else null
        motion.weight to exposure
    }
    if (members.size == 1) return members.single().second

    val rainProbability = members.sumOf { (weight, exposure) ->
        if (exposure.legPeakRates.any { it >= RAIN_EVENT_RATE }) weight else 0.0
    }.coerceIn(0.0, 1.0)
    val legWet = journey.legs.indices.map { i -> members.sumOf { (weight, exposure) -> weight * exposure.legWetMinutes[i] } }
    val legPeak = journey.legs.indices.map { i -> members.sumOf { (weight, exposure) -> weight * exposure.legPeakRates[i] } }
    return RainExposure(
        exposureScore = members.sumOf { (weight, exposure) -> weight * exposure.exposureScore },
        wetMinutes = legWet.sum(),
        legWetMinutes = legWet,
        legPeakRates = legPeak,
        rawRainProbability = rainProbability.takeIf { journey.legs.any { it.exposed && it.seconds > 0 } },
        peakRainRate = members.sumOf { (weight, exposure) -> weight * exposure.peakRainRate },
        timeline = members.first().second.timeline.mapIndexed { i, sample ->
            sample.copy(rate = members.sumOf { (weight, exposure) -> weight * exposure.timeline[i].rate })
        },
    )
}

// Walks along the journey minute by minute and adds up the rain met while outdoors.
// Returns null when the radar does not cover the whole journey (place or time), so a
// route with missing data is never reported as dry.
internal fun scoreJourney(
    journey: Journey,
    forecast: RadarForecast,
    departure: Instant,
    motion: MotionScenario? = null,
    includeTimeline: Boolean = false,
): RainExposure? {
    var elapsed = 0.0
    var score = 0.0
    val legWet = mutableListOf<Double>()
    val legPeak = mutableListOf<Double>()
    val timeline = mutableListOf<RainMoment>()

    fun sample(minute: Double, rate: Double, point: Point?) {
        if (!includeTimeline) return
        val p = point?.let(forecast.coordinates::locate)
        timeline += RainMoment(minute, rate, p?.let { it.x - RadarPreviewArea.west },
            p?.let { RadarPreviewArea.south + RadarPreviewArea.height - 1 - it.y })
    }

    for (leg in journey.legs) {
        var wet = 0.0
        var peak = 0.0
        if (leg.exposed) {
            val legStart = departure.plusMillis((elapsed * 1000).toLong())
            val legEnd = departure.plusMillis(((elapsed + leg.seconds) * 1000).toLong())
            for (vertex in leg.geometry) {
                for (point in corridor(vertex)) {
                    if (!forecast.sample(point, legStart, fillMasked = true, motion = motion).isFinite()) return null
                    if (!forecast.sample(point, legEnd, fillMasked = true, motion = motion).isFinite()) return null
                }
            }

            var offset = 0.0
            while (offset < leg.seconds) {
                val seconds = min(60.0, leg.seconds - offset)
                val middle = offset + seconds / 2
                val center = pointAlong(leg.geometry, middle / leg.seconds) ?: return null
                val at = departure.plusMillis(((elapsed + middle) * 1000).toLong())
                val rates = corridor(center).map {
                    forecast.sample(it, at, fillMasked = true, motion = motion).takeIf(Double::isFinite) ?: return null
                }

                // The further ahead of the observation, the less certain the estimate.
                val lead = (at.toEpochMilli() - forecast.grid.time.toEpochMilli()) / 60000.0
                val uncertainty = min(1.0, 0.4 + lead / 180)
                // Heavy rain counts more than proportionally: g(R) = R * (1 + R / 10).
                val costs = rates.map { it * (1 + it / 10) + 0.5 * uncertainty }.sorted()
                score += seconds / 60 * (costs.average() + 0.25 * quantile(costs, 0.9))
                if (rates.max() > 0.0) wet += seconds / 60
                // The same rain that makes this minute count as wet.
                peak = maxOf(peak, rates.max())
                sample((elapsed + middle) / 60, rates.max(), center)
                offset += seconds
            }
        } else if (includeTimeline && leg.seconds > 0) {
            var offset = 0.0
            while (offset < leg.seconds) {
                val span = min(60.0, leg.seconds - offset)
                val middle = offset + span / 2
                sample((elapsed + middle) / 60, 0.0, pointAlong(leg.geometry, middle / leg.seconds))
                offset += span
            }
        }
        legWet.add(wet)
        legPeak.add(peak)
        elapsed += leg.seconds
    }
    return RainExposure(score, legWet.sum(), legWet, legPeak, timeline = timeline)
}

private fun quantile(sorted: List<Double>, q: Double): Double {
    val position = (sorted.size - 1) * q
    val lower = position.toInt()
    val upper = min(lower + 1, sorted.lastIndex)
    return sorted[lower] + (sorted[upper] - sorted[lower]) * (position - lower)
}

// The point itself plus four points 250 m around it, to allow for position error.
private fun corridor(point: Point): List<Point> {
    val lat = 250.0 / 111195.0
    val lon = lat / cos(Math.toRadians(point.lat))
    return listOf(
        point,
        Point(point.lat + lat, point.lon), Point(point.lat - lat, point.lon),
        Point(point.lat, point.lon + lon), Point(point.lat, point.lon - lon)
    )
}
