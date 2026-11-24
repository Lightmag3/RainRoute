package kr.rainroute.radar.service

import java.io.IOException
import kr.rainroute.radar.domain.Pixel
import kr.rainroute.route.domain.Point
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Component

@Component
class CoordinateLookup {
    private val latitudes: DoubleArray
    private val longitudes: DoubleArray
    private val points: Array<Array<Pixel?>>

    init {
        val rows = ClassPathResource("seoul_grid.csv").inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            reader.lineSequence().drop(1).filter(String::isNotBlank)
                .map { line -> line.split(',').map(String::toDouble).toDoubleArray() }.toList()
        }
        latitudes = rows.map { it[0] }.distinct().sorted().toDoubleArray()
        longitudes = rows.map { it[1] }.distinct().sorted().toDoubleArray()
        if (latitudes.size < 2 || longitudes.size < 2 || rows.size != latitudes.size * longitudes.size) {
            throw IOException("Invalid official coordinate asset")
        }
        points = Array(latitudes.size) { arrayOfNulls<Pixel>(longitudes.size) }
        for (row in rows) points[latitudes.binarySearch(row[0])][longitudes.binarySearch(row[1])] = Pixel(row[2], row[3])
        if (points.any { row -> row.any { it == null } }) throw IOException("Incomplete official coordinate asset")
    }

    fun locate(point: Point): Pixel? {
        val y = lower(latitudes, point.lat); val x = lower(longitudes, point.lon)
        if (x < 0 || y < 0 || point.lat > latitudes.last() || point.lon > longitudes.last()) return null
        val fy = (point.lat - latitudes[y]) / (latitudes[y + 1] - latitudes[y])
        val fx = (point.lon - longitudes[x]) / (longitudes[x + 1] - longitudes[x])
        val a = checkNotNull(points[y][x]); val b = checkNotNull(points[y][x + 1])
        val c = checkNotNull(points[y + 1][x]); val d = checkNotNull(points[y + 1][x + 1])
        return Pixel(mix(a.x, b.x, c.x, d.x, fx, fy), mix(a.y, b.y, c.y, d.y, fx, fy))
    }

    private fun lower(array: DoubleArray, value: Double): Int {
        val index = array.binarySearch(value)
        return (if (index >= 0) index else -index - 2).coerceAtMost(array.size - 2)
    }

    private fun mix(a: Double, b: Double, c: Double, d: Double, fx: Double, fy: Double): Double =
        (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy
}
