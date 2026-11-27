package com.example.rainroute.data

import com.example.rainroute.data.rain.Point
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime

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

// The order in which the routes are listed: travel time in minutes plus weight × rain
// score, lowest first. Routes whose rain is unknown come after the others, quickest first,
// because unknown is not the same as dry. The search uses it, and so does the list on the
// screen whenever the slider is moved, so the routes already found follow the slider too.
fun rankRoutes(routes: List<Route>, avoidance: RainAvoidance): List<Route> {
    val known = routes.filter { it.rainScore != null }
        .sortedBy { it.totalMinutes + avoidance.weight * it.rainScore!! }
    val unknown = routes.filter { it.rainScore == null }.sortedBy { it.totalMinutes }
    return known + unknown
}

enum class SegmentType { WALK, BUS, SUBWAY, INDOOR_WALK, WAIT }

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
    // A shortcut through a building, which can only be used while the building is open.
    val indoorShortcut: Boolean = false,
    // When that building is open. Null means not known, and then the route is not offered.
    val openingHours: OpeningHours? = null,
    val exposed: Boolean? = null,
    val durationSeconds: Double? = null,
)

// When a building is open, the same every day. closes may be after midnight (then it is
// earlier than opens), and opens == closes means open all day.
data class OpeningHours(val opens: LocalTime, val closes: LocalTime) {
    val allDay get() = opens == closes

    fun isOpenAt(time: LocalTime): Boolean = when {
        allDay -> true
        opens < closes -> time >= opens && time < closes
        else -> time >= opens || time < closes
    }
}

data class Route(
    val id: String,
    val name: String,
    val totalMinutes: Int,
    // Null when the rain could not be estimated. That is not the same as dry.
    val rainMinutes: Int?,
    val fare: Int,
    val transfers: Int,
    val segments: List<RouteSegment>,
    // Why the rain numbers are missing, when they are.
    val note: String? = null,
    // The heaviest rain on the whole route in mm/h. Null when unknown, 0 when dry.
    val peakRainRate: Double? = null,
    // The rain on this route as one number for rankRoutes: more and heavier rain counts
    // more. Null when the rain could not be estimated.
    val rainScore: Double? = null,
    // Where the rain numbers come from, credited under them on the screen ("비 정보: …").
    // Since 18 September 2026 the 기상법 requires KMA's data, and what is made from it, to
    // be credited on the screen that shows it. Null when the rain could not be estimated.
    val rainSource: String? = null,
    val radarReplayAt: Instant? = null,
    val rainProbability: Double? = null,
    val rainTimeline: List<RainMoment> = emptyList(),
    val radarDepartureAt: Instant? = null,
)

data class RainMoment(val minute: Double, val rate: Double, val radarX: Double?, val radarY: Double?)
data class WaitAdvice(val place: String, val minutes: Int)
data class TimingOption(val departure: LocalDateTime, val arrival: LocalDateTime, val route: Route, val waits: List<WaitAdvice>)
data class TimingResult(val routes: List<Route>, val options: List<TimingOption>, val note: String?)
data class ExposureSection(val segmentIndex: Int, val startsInMinutes: Double, val durationMinutes: Double,
    val rainMinutes: Double?, val peakRainRate: Double?)
data class Exposure(val rainMinutes: Int?, val peakRainRate: Double?, val observedAt: Instant?,
    val rainSource: String?, val note: String?, val sections: List<ExposureSection>)

data class SearchRequest(
    val origin: String,
    val destination: String,
    // Seoul time. Null means leaving now.
    val departure: LocalDateTime?,
    val rainAvoidance: RainAvoidance,
    // The exact places, when the user picked them from the suggestions.
    // Null means the name still has to be looked up.
    val originPoint: Point? = null,
    val destinationPoint: Point? = null,
    val radarReplay: Boolean = false,
)

data class Preferences(
    val rainAvoidance: RainAvoidance = RainAvoidance.MEDIUM
)

// A place offered while the user is typing a start or a destination.
data class PlaceSuggestion(
    val name: String,
    val address: String,
    val point: Point
)

data class SavedRoute(
    val id: Int,
    val name: String,
    val request: SearchRequest,
    val route: Route,
    val savedOn: java.time.LocalDate? = null
)
