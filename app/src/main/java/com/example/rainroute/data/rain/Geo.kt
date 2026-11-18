package com.example.rainroute.data.rain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// Internal models of the rain analysis engine.
// Ported from https://github.com/froglike6/rainroute (android/app/.../core).

data class Point(val lat: Double, val lon: Double)

data class Place(val id: String, val name: String, val address: String, val point: Point)

// outdoor = the traveller can get rained on during this leg.
enum class LegMode(val outdoor: Boolean) {
    WALK(true),
    BUS(false),
    SUBWAY(false),
    INDOOR(false),
    WAIT(true),          // waiting at a bus stop
    STATION_WAIT(false)  // waiting inside a subway station
}

data class RouteLeg(
    val label: String,
    val mode: LegMode,
    val seconds: Double,
    val geometry: List<Point>,
    // A walk under a roof or underground (see Cover.kt). No rain is counted on it.
    val covered: Boolean = false
) {
    // The traveller can get rained on during this leg.
    val exposed get() = mode.outdoor && !covered
}

data class Journey(
    val id: String,
    val title: String,
    val legs: List<RouteLeg>,
    val distanceMeters: Double,
    val fareWon: Int?,
    val transfers: Int
) {
    val minutes get() = legs.sumOf { it.seconds } / 60.0
    val outdoorMinutes get() = legs.filter { it.exposed }.sumOf { it.seconds } / 60.0
}

class RainRouteException(message: String) : Exception(message)

// Great-circle distance in meters.
fun distance(a: Point, b: Point): Double {
    val p = Math.toRadians(b.lat - a.lat)
    val l = Math.toRadians(b.lon - a.lon)
    val h = sin(p / 2).pow(2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(l / 2).pow(2)
    return 6371008.8 * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

// The point at the given fraction (0..1) of the polyline's length.
internal fun pointAlong(points: List<Point>, fraction: Double): Point? {
    if (points.isEmpty()) return null
    val distances = points.zipWithNext { a, b -> distance(a, b) }
    var remaining = distances.sum() * fraction.coerceIn(0.0, 1.0)
    for (i in distances.indices) {
        if (remaining <= distances[i] && distances[i] > 0) {
            val f = remaining / distances[i]
            return Point(
                points[i].lat + (points[i + 1].lat - points[i].lat) * f,
                points[i].lon + (points[i + 1].lon - points[i].lon) * f
            )
        }
        remaining -= distances[i]
    }
    return points.last()
}
