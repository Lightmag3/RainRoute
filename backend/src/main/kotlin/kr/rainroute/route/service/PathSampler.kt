package kr.rainroute.route.service

import kr.rainroute.route.domain.Point
import kotlin.math.*
import org.springframework.stereotype.Service

@Service
class PathSampler {
    fun lengths(points: List<Point>): DoubleArray {
        val values = DoubleArray(points.size)
        for (i in 1 until values.size) values[i] = values[i - 1] + distance(points[i - 1], points[i])
        return values
    }

    fun along(points: List<Point>, lengths: DoubleArray, fraction: Double): Point {
        if (points.size == 1 || lengths.last() == 0.0) return points.first()
        val target = lengths.last() * fraction.coerceIn(0.0, 1.0)
        val index = lengths.binarySearch(target)
        val i = (if (index >= 0) index else (-index - 2).coerceAtLeast(0)).coerceAtMost(points.size - 2)
        val f = (target - lengths[i]) / (lengths[i + 1] - lengths[i]).coerceAtLeast(1e-9)
        val a = points[i]; val b = points[i + 1]
        return Point(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
    }

    fun corridor(point: Point, radius: Double): List<Point> {
        if (radius == 0.0) return listOf(point)
        val lat = radius / 111195; val lon = lat / cos(Math.toRadians(point.lat))
        return listOf(point, Point(point.lat + lat, point.lon), Point(point.lat - lat, point.lon),
            Point(point.lat, point.lon + lon), Point(point.lat, point.lon - lon))
    }

    private fun distance(a: Point, b: Point): Double {
        val y = Math.toRadians(b.lat - a.lat); val x = Math.toRadians(b.lon - a.lon)
        val h = sin(y / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(x / 2).pow(2)
        return 6371008.8 * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }
}
