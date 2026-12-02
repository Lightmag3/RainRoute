package kr.rainroute.mad

import kr.rainroute.route.domain.Point

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// Walkways with a roof over them. The radar cells are 500 m wide, so the radar cannot
// see roofs at all: a covered walk has to be marked on the route itself, and the rain
// engine then skips it, the same way it skips buses, subways and walks inside stations.
//
// A walk counts as covered only where it runs ALONG a covered walkway. A path that
// merely passes a building, or crosses an arcade, still gets wet. Building outlines are
// deliberately not used: a path beside a building is not covered unless it has a roof.

// Kakao's walking steps say when they go underground, in the same way as they say
// "횡단보도 이용" for a crosswalk: "지하보도 이용". Only that use of the word counts, not
// a place name that happens to contain it ("…지하도입구사거리에서 횡단보도 이용").
private val UNDERGROUND_STEP = Regex("지하(보도|도|상가|통로)\\s*[을를]?\\s*(이용|통과)|지하(보도|상가|통로)(으로|로|를 따라)")

internal fun isUndergroundWalk(guidance: String): Boolean = UNDERGROUND_STEP.containsMatchIn(guidance)

// kind is "roof", "passage" or "indoor" (see tools/fetch_covered_paths.py).
data class CoveredWay(val kind: String, val name: String, val points: List<Point>)

// A name that puts the way on the 2nd floor or higher ("2층", "평화시장 2층 3층 연결 통로",
// "4층 통로", "3F"). Such a walkway is out of reach from the street, and a walk on the street
// below it would look covered. OpenStreetMap's layer tag is not a floor number, so the
// name is the only hint for some of these ways. 1층 (the ground floor) is kept.
private val UPPER_FLOOR = Regex("(?<![0-9])([2-9]|[1-9][0-9]+)\\s*(층|[Ff](?![A-Za-z]))")

internal fun isUpperFloorName(name: String): Boolean = UPPER_FLOOR.containsMatchIn(name)

// Reads lines "kind|name|lat,lon;lat,lon;...". Empty lines and lines starting with #
// are skipped, and so is a line that cannot be read.
internal fun parseCoveredWays(lines: Sequence<String>): List<CoveredWay> = lines
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("#") }
    .mapNotNull { line ->
        val parts = line.split('|', limit = 3)
        if (parts.size != 3) return@mapNotNull null
        val points = parts[2].split(';').mapNotNull { pair ->
            val numbers = pair.split(',')
            val lat = numbers.getOrNull(0)?.trim()?.toDoubleOrNull()
            val lon = numbers.getOrNull(1)?.trim()?.toDoubleOrNull()
            if (lat == null || lon == null) null else Point(lat, lon)
        }
        if (points.size < 2) null else CoveredWay(parts[0].trim(), parts[1].trim(), points)
    }
    .toList()

internal class CoverMap(ways: List<CoveredWay>) {

    // One straight piece of a covered way, in metres (see x() and y()). opensWay and
    // closesWay tell whether the piece is at the very start or end of its way.
    private class Piece(
        val ax: Double, val ay: Double, val bx: Double, val by: Double,
        val name: String, val opensWay: Boolean, val closesWay: Boolean
    )

    // A short stretch of a walk, and the covered way it runs along (null: open air).
    private class Stretch(val from: Point, val to: Point, val meters: Double, val cover: Piece?)

    // The pieces by grid cell, so a lookup only checks the few pieces nearby.
    private val cells = HashMap<Long, MutableList<Piece>>()

    init {
        for (way in ways) {
            val last = way.points.size - 2
            way.points.zipWithNext().forEachIndexed { index, (a, b) ->
                val piece = Piece(x(a), y(a), x(b), y(b), way.name, opensWay = index == 0, closesWay = index == last)
                val left = cell(min(piece.ax, piece.bx) - NEAR)
                val right = cell(max(piece.ax, piece.bx) + NEAR)
                val bottom = cell(min(piece.ay, piece.by) - NEAR)
                val top = cell(max(piece.ay, piece.by) + NEAR)
                for (cx in left..right) {
                    for (cy in bottom..top) {
                        cells.getOrPut(key(cx, cy)) { mutableListOf() }.add(piece)
                    }
                }
            }
        }
    }

    // The journey with every walk split into its covered and open parts.
    fun mark(journey: Journey): Journey {
        if (cells.isEmpty()) return journey
        return journey.copy(legs = journey.legs.flatMap { split(it) })
    }

    // A walk split into the parts that run along a covered way and the parts that do not.
    // The time is shared out by length. Other legs, and walks with no covered part,
    // come back unchanged.
    fun split(leg: RouteLeg): List<RouteLeg> {
        if (leg.mode != LegMode.WALK || leg.covered || leg.geometry.size < 2) return listOf(leg)

        val stretches = leg.geometry.zipWithNext { a, b ->
            val meters = hypot(x(b) - x(a), y(b) - y(a))
            val count = max(1, ceil(meters / STRETCH).toInt())
            (0 until count).map { i ->
                val from = between(a, b, i.toDouble() / count)
                val to = between(a, b, (i + 1).toDouble() / count)
                Stretch(from, to, meters / count, coverAlong(from, to))
            }
        }.flatten()

        // Neighbouring stretches with the same answer form one part. A covered part
        // that is too short is just the walk crossing or touching a covered way.
        val parts = mutableListOf<MutableList<Stretch>>()
        for (stretch in stretches) {
            val last = parts.lastOrNull()
            if (last != null && (last.first().cover != null) == (stretch.cover != null)) {
                last.add(stretch)
            } else {
                parts.add(mutableListOf(stretch))
            }
        }
        val covered = parts.map { part -> part.first().cover != null && part.sumOf { it.meters } >= MIN_COVERED }
        if (covered.none { it }) return listOf(leg)

        // Join the parts again where a short covered part was dropped.
        val joined = mutableListOf<Pair<Boolean, MutableList<Stretch>>>()
        parts.forEachIndexed { i, part ->
            val last = joined.lastOrNull()
            if (last != null && last.first == covered[i]) last.second.addAll(part) else joined.add(covered[i] to part)
        }

        val total = stretches.sumOf { it.meters }
        return joined.map { (isCovered, part) ->
            val meters = part.sumOf { it.meters }
            val name = part.mapNotNull { it.cover?.name }.firstOrNull { it.isNotEmpty() }.orEmpty()
            RouteLeg(
                label = if (isCovered) name else leg.label,
                mode = LegMode.WALK,
                seconds = if (total > 0) leg.seconds * meters / total else leg.seconds / joined.size,
                geometry = listOf(part.first().from) + part.map { it.to },
                covered = isCovered
            )
        }
    }

    // The covered way a short stretch of walk runs along, or null. "Along" means the
    // middle of the stretch is close to the way and the two point the same way.
    private fun coverAlong(from: Point, to: Point): Piece? {
        val fx = x(from)
        val fy = y(from)
        val dx = x(to) - fx
        val dy = y(to) - fy
        val length = hypot(dx, dy)
        if (length == 0.0) return null
        val mx = fx + dx / 2
        val my = fy + dy / 2
        val nearby = cells[key(cell(mx), cell(my))] ?: return null
        return nearby.firstOrNull { piece ->
            val wx = piece.bx - piece.ax
            val wy = piece.by - piece.ay
            val wayLength = hypot(wx, wy)
            wayLength > 0 &&
                abs(dx * wx + dy * wy) / (length * wayLength) >= MIN_ALIGNMENT &&
                distanceToPiece(mx, my, piece) <= NEAR
        }
    }

    // The distance from a point to a piece. A point beyond the start or the end of the
    // whole walkway is not alongside it, so a walk does not count as covered for the last
    // few metres before a walkway starts. At a bend inside the walkway, the distance to the
    // corner counts, or a walk on the outside of the bend would lose a stretch there.
    private fun distanceToPiece(px: Double, py: Double, piece: Piece): Double {
        val wx = piece.bx - piece.ax
        val wy = piece.by - piece.ay
        val t = ((px - piece.ax) * wx + (py - piece.ay) * wy) / (wx * wx + wy * wy)
        if ((t < 0.0 && piece.opensWay) || (t > 1.0 && piece.closesWay)) return Double.MAX_VALUE
        val along = t.coerceIn(0.0, 1.0)
        return hypot(px - piece.ax - along * wx, py - piece.ay - along * wy)
    }

    private fun between(a: Point, b: Point, f: Double) =
        Point(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)

    private companion object {
        // Metres on a flat map around Seoul: precise enough over a few kilometres.
        const val METERS_PER_DEGREE = 111195.0
        val LON_SCALE = cos(Math.toRadians(37.55))

        fun x(p: Point) = p.lon * METERS_PER_DEGREE * LON_SCALE
        fun y(p: Point) = p.lat * METERS_PER_DEGREE

        // Walks are looked at in stretches of this length (metres).
        const val STRETCH = 10.0
        // How far the route may be from the mapped walkway: the two maps differ a little.
        // Kept tight on purpose. On real Kakao walks, routes that follow a covered walkway
        // run within 1-4 m of it; at 8-9 m a route may be on the street outside instead.
        const val NEAR = 6.0
        // The route and the walkway may differ in direction by up to about 30 degrees.
        const val MIN_ALIGNMENT = 0.87
        // A covered part shorter than this is the route crossing a covered way.
        const val MIN_COVERED = 20.0

        const val CELL = 50.0
        fun cell(v: Double) = floor(v / CELL).toLong()
        fun key(cx: Long, cy: Long) = (cx shl 32) xor (cy and 0xffffffffL)
    }
}
