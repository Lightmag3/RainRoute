package com.example.rainroute.data.rain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.floor
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

// A position on the KMA radar composite, in grid cells (500 m each).
internal data class Pixel(val x: Double, val y: Double)

// Converts latitude/longitude to radar pixels using the official grid around Seoul
// (lat 37.35-37.75, lon 126.70-127.25). Lines are "lat,lon,x,y" with a header row.
internal class CoordinateLookup(lines: Sequence<String>) {
    private val rows = lines.drop(1).filter { it.isNotBlank() }
        .map { it.split(',').map(String::toDouble) }.toList()
    private val latitudes = rows.map { it[0] }.distinct().sorted()
    private val longitudes = rows.map { it[1] }.distinct().sorted()
    private val points = rows.associate { (it[0] to it[1]) to Pixel(it[2], it[3]) }

    // Null when the point is outside the supported area.
    fun locate(point: Point): Pixel? {
        val y = latitudes.indexOfLast { it <= point.lat }.coerceAtMost(latitudes.size - 2)
        val x = longitudes.indexOfLast { it <= point.lon }.coerceAtMost(longitudes.size - 2)
        if (x < 0 || y < 0 || point.lat > latitudes.last() || point.lon > longitudes.last()) return null
        val fy = (point.lat - latitudes[y]) / (latitudes[y + 1] - latitudes[y])
        val fx = (point.lon - longitudes[x]) / (longitudes[x + 1] - longitudes[x])
        val a = points.getValue(latitudes[y] to longitudes[x])
        val b = points.getValue(latitudes[y] to longitudes[x + 1])
        val c = points.getValue(latitudes[y + 1] to longitudes[x])
        val d = points.getValue(latitudes[y + 1] to longitudes[x + 1])
        fun mix(a: Double, b: Double, c: Double, d: Double) =
            (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy
        return Pixel(mix(a.x, b.x, c.x, d.x), mix(a.y, b.y, c.y, d.y))
    }
}

// One radar observation. Values are reflectivity in 1/100 dBZ, with special codes.
internal class RadarGrid(val time: Instant, val width: Int, val height: Int, private val values: ShortArray) {

    // Rain rate in mm/h. Null means "unknown", which is never treated as dry.
    fun rate(x: Int, y: Int): Double? {
        if (x !in 0 until width || y !in 0 until height) return null
        val raw = values[y * width + x].toInt()
        if (raw == NO_ECHO) return 0.0
        if (raw <= MISSING_BELOW) return null
        // Marshall-Palmer: Z = 200 * R^1.6
        val rate = (10.0.pow(raw / 1000.0) / 200).pow(1.0 / 1.6)
        return rate.takeIf { it.isFinite() && it <= 1000 }
    }

    // The rain rate used for sampling. A cell that KMA's quality control removed (MASKED)
    // takes the average of the known cells around it: such cells are scattered over the
    // composite, a different few percent in every frame, and if they counted as unknown,
    // most routes in rainy weather would get no rain estimate at all. With no known cell
    // around it, the cell stays unknown.
    private fun filledRate(x: Int, y: Int): Double? {
        val known = rate(x, y)
        if (known != null || x !in 0 until width || y !in 0 until height) return known
        if (values[y * width + x].toInt() != MASKED) return null
        val around = mutableListOf<Double>()
        for (dy in -1..1) {
            for (dx in -1..1) {
                if (dx != 0 || dy != 0) rate(x + dx, y + dy)?.let { around.add(it) }
            }
        }
        return if (around.isEmpty()) null else around.average()
    }

    // Bilinear sample. Null if any of the four surrounding cells is unknown.
    fun sample(p: Pixel): Double? {
        val x = floor(p.x).toInt()
        val y = floor(p.y).toInt()
        val a = filledRate(x, y) ?: return null
        val b = filledRate(x + 1, y) ?: return null
        val c = filledRate(x, y + 1) ?: return null
        val d = filledRate(x + 1, y + 1) ?: return null
        val fx = p.x - x
        val fy = p.y - y
        return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy
    }

    companion object {
        const val NO_ECHO = -25000
        // Not in KMA's format sheet, which only lists -20000, -25000 and -30000. In the
        // quality-controlled composite (qcd=MSK) it marks cells whose echo was removed.
        const val MASKED = -20100
        const val MISSING_BELOW = -20000
        private const val WIDTH = 2305
        private const val HEIGHT = 2881

        // Binary HSR composite: two little-endian shorts (nx, ny), then nx * ny shorts.
        fun parse(payload: ByteArray, time: Instant): RadarGrid {
            if (payload.size < 4 || payload.size % 2 != 0) {
                throw RainRouteException("기상청 레이더 자료를 읽을 수 없습니다.")
            }
            val bytes = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
            val nx = bytes.short.toInt()
            val ny = bytes.short.toInt()
            if (nx != WIDTH || ny != HEIGHT || payload.size != 4 + nx * ny * 2) {
                throw RainRouteException("기상청 레이더 격자의 크기가 예상과 다릅니다.")
            }
            val values = ShortArray(nx * ny)
            bytes.asShortBuffer().get(values)
            return RadarGrid(time, nx, ny, values)
        }
    }
}

// The latest observation plus the estimated motion of the rain (pixels per minute).
// measured = the motion estimate is trustworthy. clearlyDry = no rain anywhere near Seoul.
internal data class RadarForecast(
    val grid: RadarGrid,
    val coordinates: CoordinateLookup,
    val vx: Double,
    val vy: Double,
    val measured: Boolean,
    val clearlyDry: Boolean = false
) {
    // Rain rate at a place and time, by moving the observed rain along its motion.
    // Only up to 120 minutes after the observation. Null when it cannot be estimated.
    fun sample(point: Point, at: Instant): Double? {
        val lead = (at.toEpochMilli() - grid.time.toEpochMilli()) / 60000.0
        if (lead !in 0.0..120.0) return null
        val p = coordinates.locate(point) ?: return null
        return grid.sample(Pixel(p.x - vx * lead, p.y - vy * lead))
    }
}

internal class RadarClient(private val lookup: CoordinateLookup, private val key: String) {
    private var cached: RadarForecast? = null
    private var cachedAtNanos = 0L

    // Downloads two frames (26 MB), so the result is shared for 5 minutes.
    @Synchronized
    fun load(): RadarForecast {
        val current = cached
        val age = System.nanoTime() - cachedAtNanos
        if (current != null && age in 0..CACHE_NANOS && isRadarFresh(current.grid.time, Instant.now())) {
            return current
        }
        val loaded = loadFresh()
        cached = loaded
        cachedAtNanos = System.nanoTime()
        return loaded
    }

    private fun loadFresh(): RadarForecast {
        if (key.isBlank()) {
            throw RainRouteException("기상청 API 키가 설정되지 않았습니다. secrets.example.properties를 참고하세요.")
        }
        // Frames come every 5 minutes and are published with some delay.
        val latest = Instant.ofEpochSecond((Instant.now().epochSecond - 600) / 300 * 300)
        val before = fetch(latest.minusSeconds(300))
        val after = fetch(latest)
        val center = lookup.locate(SEOUL_CENTER)
            ?: throw RainRouteException("서울 좌표 격자가 없습니다.")
        val motion = estimateMotion(before, after, center)
        return RadarForecast(
            grid = after,
            coordinates = lookup,
            vx = (motion?.first ?: 0) / 5.0,
            vy = (motion?.second ?: 0) / 5.0,
            measured = motion != null,
            clearlyDry = isClearlyDry(before, after, center)
        )
    }

    private fun fetch(time: Instant): RadarGrid {
        val tm = DateTimeFormatter.ofPattern("yyyyMMddHHmm").withZone(ZoneId.of("Asia/Seoul")).format(time)
        val payload = Network.get(
            "https://apihub.kma.go.kr/api/typ01/cgi-bin/url/nph-rdr_cmp1_api",
            mapOf(
                "tm" to tm, "cmp" to "HSR", "qcd" to "MSK", "obs" to "ECHO",
                "map" to "HB", "disp" to "B", "authKey" to key
            )
        )
        return RadarGrid.parse(payload, time)
    }

    companion object {
        private const val CACHE_NANOS = 300_000_000_000L
        private val SEOUL_CENTER = Point(37.55, 126.975)
    }
}

internal fun isRadarFresh(observed: Instant, now: Instant): Boolean {
    return !observed.isAfter(now) && !observed.plusSeconds(1800).isBefore(now)
}

// Finds the shift (in pixels per 5 minutes) that best lines up the earlier frame with
// the later one, by correlating log rain rates in a 140 km box around the center.
// Null when there is too little rain or the match is too weak to trust.
internal fun estimateMotion(before: RadarGrid, after: RadarGrid, center: Pixel, radius: Int = 140): Pair<Int, Int>? {
    val cx = center.x.toInt()
    val cy = center.y.toInt()
    var best = -1.0
    var bestShift: Pair<Int, Int>? = null
    for (dy in -20..20 step 2) {
        for (dx in -20..20 step 2) {
            var n = 0
            var wet = 0
            var sa = 0.0
            var sb = 0.0
            var saa = 0.0
            var sbb = 0.0
            var sab = 0.0
            for (y in cy - radius..cy + radius step 6) {
                for (x in cx - radius..cx + radius step 6) {
                    val a = before.rate(x - dx, y - dy) ?: continue
                    val b = after.rate(x, y) ?: continue
                    if (a >= 0.1 && b >= 0.1) wet++
                    val la = ln1p(a)
                    val lb = ln1p(b)
                    n++
                    sa += la
                    sb += lb
                    saa += la * la
                    sbb += lb * lb
                    sab += la * lb
                }
            }
            // Needs 80% of the sampled cells to be known and at least 16 rainy ones.
            if (n < 1760 || wet < 16) continue
            val denominator = sqrt(max(0.0, (saa - sa * sa / n) * (sbb - sb * sb / n)))
            val score = if (denominator > 1e-9) (sab - sa * sb / n) / denominator else -1.0
            if (score > best) {
                best = score
                bestShift = dx to dy
            }
        }
    }
    return if (best >= 0.55) bestShift else null
}

// True only if both frames are known for at least 80% of the box and show no rain at all.
internal fun isClearlyDry(before: RadarGrid, after: RadarGrid, center: Pixel, radius: Int = 140): Boolean {
    var valid = 0
    var total = 0
    for (y in center.y.toInt() - radius..center.y.toInt() + radius) {
        for (x in center.x.toInt() - radius..center.x.toInt() + radius) {
            total++
            val a = before.rate(x, y) ?: continue
            val b = after.rate(x, y) ?: continue
            valid++
            if (a > 0.0 || b > 0.0) return false
        }
    }
    return total > 0 && valid.toDouble() / total >= 0.8
}
