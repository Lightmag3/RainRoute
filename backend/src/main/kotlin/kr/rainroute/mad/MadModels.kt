package kr.rainroute.mad

import kr.rainroute.route.domain.Point
import java.time.Instant
import java.time.LocalDateTime
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

// How strongly the user wants to avoid rain: the stops of the slider on the profile page,
// from left to right. Routes are ranked by travel time in minutes plus weight × the
// route's rain score, so each stop to the right counts the rain about 2.5 to 3 times as
// much as the one before. LOW, MEDIUM and HIGH keep the weights of the old three choices.
enum class RainAvoidance(val weight: Double) {
    VERY_LOW(0.2),
    LOW(0.5),
    MEDIUM(1.5),
    HIGH(4.0),
    VERY_HIGH(10.0)
}

fun rankRoutes(routes: List<Route>, avoidance: RainAvoidance): List<Route> {
    val known = routes.filter { it.rainScore != null }
        .sortedBy { it.totalMinutes + avoidance.weight * it.rainScore!! }
    val unknown = routes.filter { it.rainScore == null }.sortedBy { it.totalMinutes }
    return known + unknown
}

enum class SegmentType { WALK, BUS, SUBWAY, INDOOR_WALK, WAIT }

enum class RainEstimateBasis(internal val source: String, internal val note: String? = null) {
    FORECAST(RAIN_SOURCE),
    OBSERVATION(
        "$RAIN_SOURCE · latest observation only",
        "This estimate uses the latest radar observation with the rain areas held in place.",
    ),
}

data class RouteSegment(
    val type: SegmentType,
    val description: String,
    val minutes: Int,
    // Null when the rain could not be estimated. That is not the same as dry.
    val rainMinutes: Int?,
    // Where this segment runs, for drawing it on the map. Empty when unknown.
    val path: List<Point> = emptyList(),
    // A walk under a roof or underground: no rain is counted on it.
    val covered: Boolean = false,
    // The heaviest rain on this step in mm/h. Null when unknown, 0 when dry.
    val peakRainRate: Double? = null,
    val exposed: Boolean? = null,
    val durationSeconds: Double? = null,
)

data class Route(
    val id: String,
    val name: String,
    val totalMinutes: Int,
    // Null when the rain could not be estimated. That is not the same as dry.
    val rainMinutes: Int?,
    val fare: Int,
    val transfers: Int,
    val segments: List<RouteSegment>,
    // Explains missing rain data or an observation-based estimate.
    val note: String? = null,
    // The heaviest rain on the whole route in mm/h. Null when unknown, 0 when dry.
    val peakRainRate: Double? = null,
    // The rain on this route as one number for rankRoutes: more and heavier rain counts
    // more. Null when there is no estimate or it is based only on the latest observation.
    val rainScore: Double? = null,
    val radarReplayAt: Instant? = null,
    val rainSource: String? = null,
    val rainTimeline: List<RainMoment> = emptyList(),
    val radarDepartureAt: Instant? = null,
    // Calibrated chance of encountering rain outdoors at least once during the trip.
    val rainProbability: Double? = null,
    val rainEstimateBasis: RainEstimateBasis? = null,
)

data class RainMoment(val minute: Double, val rate: Double, val radarX: Double?, val radarY: Double?)

data class SearchRequest(
    @field:NotBlank @field:Size(max = 100) val origin: String,
    @field:NotBlank @field:Size(max = 100) val destination: String,
    // Seoul time. Null means leaving now.
    val departure: LocalDateTime?,
    val rainAvoidance: RainAvoidance,
    // The exact places, when the user picked them from the suggestions.
    // Null means the name still has to be looked up.
    @field:Valid val originPoint: Point? = null,
    @field:Valid val destinationPoint: Point? = null,
    val radarReplay: Boolean = false,
)

// A place offered while the user is typing a start or a destination.
data class PlaceSuggestion(
    val name: String,
    val address: String,
    val point: Point
)
