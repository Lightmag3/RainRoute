package kr.rainroute.mad

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.roundToInt

// The moment the trip starts. Null means leaving now. The chosen time is Seoul time,
// whatever the phone's own time zone is. A time that has already passed also means now.
internal fun departureInstant(
    departure: LocalDateTime?,
    now: Instant,
    zone: ZoneId = ZoneId.of("Asia/Seoul")
): Instant {
    val chosen = departure?.atZone(zone)?.toInstant() ?: return now
    return if (chosen.isBefore(now)) now else chosen
}

// Turns a journey from the route provider into what the screens show.
// The provider describes a walk turn by turn ("50m 직진", "우회전", ...). Following a
// map app, the steps of one walk are shown as a single step with the total distance.
// note: an explanation of the rain estimate when needed. rainScore: what the rain counts for in the
// ranking, normally the exposure score.
internal fun journeyToRoute(
    journey: Journey,
    rain: RainExposure?,
    note: String?,
    rainScore: Double? = rain?.exposureScore,
    estimateBasis: RainEstimateBasis = RainEstimateBasis.FORECAST,
): Route {
    // Neighbouring legs of the same kind of walking belong to one step. A covered part
    // of a walk stays a step of its own, so the user can see where they stay dry.
    val groups = mutableListOf<MutableList<Int>>()
    journey.legs.forEachIndexed { index, leg ->
        val previous = groups.lastOrNull()
        val walking = leg.mode == LegMode.WALK || leg.mode == LegMode.INDOOR
        val before = previous?.let { journey.legs[it.last()] }
        if (before != null && walking && before.mode == leg.mode && before.covered == leg.covered) {
            previous.add(index)
        } else {
            groups.add(mutableListOf(index))
        }
    }

    val segments = groups.map { indices ->
        val legs = indices.map { journey.legs[it] }
        val mode = legs.first().mode
        val covered = legs.first().covered
        val seconds = legs.sumOf { it.seconds }
        val meters = legs.sumOf { pathLength(it) }
        RouteSegment(
            type = when (mode) {
                LegMode.WALK -> SegmentType.WALK
                LegMode.BUS -> SegmentType.BUS
                LegMode.SUBWAY -> SegmentType.SUBWAY
                LegMode.INDOOR -> SegmentType.INDOOR_WALK
                LegMode.WAIT, LegMode.STATION_WAIT -> SegmentType.WAIT
            },
            description = when {
                mode == LegMode.WALK && covered -> {
                    val name = legs.map { it.label }.firstOrNull { it.isNotBlank() }
                    when {
                        // Kakao's own words for a walk underground, such as "지하보도 이용".
                        name != null && name.contains("지하") -> "Walk underground for ${distanceLabel(meters)}"
                        // Named after the walkway when it has a name ("피마길 120m").
                        name != null -> "$name ${distanceLabel(meters)}"
                        else -> "Covered walkway · ${distanceLabel(meters)}"
                    }
                }
                mode == LegMode.WALK -> "Walk ${distanceLabel(meters)}"
                // A single step inside a station says where it goes ("5번 출구까지 ...").
                mode == LegMode.INDOOR && legs.size > 1 -> "Walk indoors for ${distanceLabel(meters)}"
                else -> legs.first().label
            },
            // A real step is never shown as 0 minutes, and never with more rain than time.
            minutes = shownMinutes(seconds),
            rainMinutes = if (!mode.outdoor || covered) 0 else rain?.let { exposure ->
                ceil(indices.sumOf { exposure.legWetMinutes[it] }).toInt().coerceAtMost(shownMinutes(seconds))
            },
            peakRainRate = if (!mode.outdoor || covered) 0.0 else rain?.let { exposure ->
                indices.maxOf { exposure.legPeakRates[it] }
            },
            // One line on the map; a point shared by two legs is kept once.
            path = legs.flatMap { it.geometry }.fold(mutableListOf()) { points, point ->
                if (points.lastOrNull() != point) points.add(point)
                points
            },
            covered = covered,
            exposed = mode.outdoor && !covered,
            durationSeconds = seconds,
        )
    }
    return Route(
        id = journey.id,
        name = journey.title,
        totalMinutes = journey.minutes.roundToInt(),
        rainMinutes = rain?.let { ceil(it.wetMinutes).toInt().coerceAtMost(journey.minutes.roundToInt()) },
        // The provider does not always give a fare.
        fare = journey.fareWon ?: 0,
        transfers = journey.transfers,
        segments = segments,
        note = note ?: estimateBasis.note.takeIf { rain != null },
        peakRainRate = rain?.peakRainRate,
        rainScore = if (rain == null) null else rainScore,
        rainSource = estimateBasis.source.takeIf { rain != null },
        rainTimeline = rain?.timeline.orEmpty(),
        rainEstimateBasis = estimateBasis.takeIf { rain != null },
    )
}

private fun shownMinutes(seconds: Double) = (seconds / 60).roundToInt().coerceAtLeast(1)

private fun pathLength(leg: RouteLeg): Double = leg.geometry.zipWithNext { a, b -> distance(a, b) }.sum()

// "850m", "1.2km".
internal fun distanceLabel(meters: Double): String {
    if (meters < 1000) return "${((meters / 10).roundToInt() * 10).coerceAtLeast(10)}m"
    return "%.1fkm".format(java.util.Locale.KOREA, meters / 1000)
}
