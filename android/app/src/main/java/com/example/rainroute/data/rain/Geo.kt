package com.example.rainroute.data.rain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// The rain analysis runs on the route server (github.com/kyjae/rainroute-backend). What is
// left here: a position, the error the screens show, and the line helpers the mock data uses.

data class Point(val lat: Double, val lon: Double)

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
