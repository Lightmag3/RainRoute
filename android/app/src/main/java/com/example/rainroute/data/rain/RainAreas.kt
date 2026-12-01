package com.example.rainroute.data.rain

import kotlin.math.abs

// The ground under a radar picture: the corners of its outer edge. Between them the grid is
// close enough to even that a place in the picture is found by its share of the way across
// (`u`, west to east) and down (`v`, north to south).
data class RadarBounds(val northWest: Point, val northEast: Point, val southWest: Point, val southEast: Point) {
    fun at(u: Double, v: Double): Point {
        fun mix(a: Double, b: Double, c: Double, d: Double) = (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v
        return Point(
            mix(northWest.lat, northEast.lat, southWest.lat, southEast.lat),
            mix(northWest.lon, northEast.lon, southWest.lon, southEast.lon)
        )
    }
}

// One area of the radar picture on the ground: everywhere the rain is at least `level`
// (1 light, 2 moderate, 3 heavy), or where there is no data (NO_DATA). Holes are parts
// inside the outline that do not belong to it.
internal data class RainArea(val level: Int, val outline: List<Point>, val holes: List<List<Point>>)

// Turns the radar's cells into outlines that a map can draw as polygons, since the map SDK
// draws shapes and not pictures: marching squares around the cells of each level, the
// outlines thinned with Douglas–Peucker, holes given to the outline they lie in.
internal object RainAreas {
    const val NO_DATA = 4

    // A closed outline in cell units: (0, 0) is the centre of the north-west cell.
    class Ring(val xs: DoubleArray, val ys: DoubleArray) {
        val size get() = xs.size
        // Twice the enclosed area, signed by the direction of travel.
        val doubleArea: Double by lazy {
            var sum = 0.0
            for (i in xs.indices) { val j = (i + 1) % xs.size; sum += xs[i] * ys[j] - xs[j] * ys[i] }
            sum
        }

        fun contains(x: Double, y: Double): Boolean {
            var inside = false
            var j = xs.size - 1
            for (i in xs.indices) {
                if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) inside = !inside
                j = i
            }
            return inside
        }
    }

    fun of(width: Int, height: Int, cells: String, bounds: RadarBounds, tolerance: Double = 0.3): List<RainArea> {
        fun place(ring: Ring) = List(ring.size) { bounds.at((ring.xs[it] + .5) / width, (ring.ys[it] + .5) / height) }
        val levels = listOf(NO_DATA to { level: Int -> level == NO_DATA }) +
            (1..3).map { least -> least to { level: Int -> level in least..3 } }
        return levels.flatMap { (level, belongs) ->
            nest(trace(width, height) { x, y -> belongs(cells[y * width + x] - '0') }.map { simplify(it, tolerance) })
                .map { (outline, holes) -> RainArea(level, place(outline), holes.map(::place)) }
        }
    }

    // Marching squares: an outline passes between a cell that belongs and a neighbour that
    // does not, halfway between their centres. Two cells that touch only at a corner are
    // kept apart. The picture is taken to be surrounded by cells that do not belong, so
    // every outline closes.
    fun trace(width: Int, height: Int, inside: (x: Int, y: Int) -> Boolean): List<Ring> {
        fun filled(x: Int, y: Int) = x in 0 until width && y in 0 until height && inside(x, y)
        // The ends of every piece of outline, as doubled coordinates so that half cells are whole numbers.
        val pieces = ArrayList<IntArray>()
        for (y in -1 until height) for (x in -1 until width) {
            val nw = filled(x, y); val ne = filled(x + 1, y); val sw = filled(x, y + 1); val se = filled(x + 1, y + 1)
            val top = intArrayOf(2 * x + 1, 2 * y); val bottom = intArrayOf(2 * x + 1, 2 * y + 2)
            val left = intArrayOf(2 * x, 2 * y + 1); val right = intArrayOf(2 * x + 2, 2 * y + 1)
            fun cut(a: IntArray, b: IntArray) { pieces += intArrayOf(a[0], a[1], b[0], b[1]) }
            when ((if (nw) 8 else 0) + (if (ne) 4 else 0) + (if (se) 2 else 0) + (if (sw) 1 else 0)) {
                1, 14 -> cut(left, bottom)
                2, 13 -> cut(bottom, right)
                4, 11 -> cut(top, right)
                8, 7 -> cut(top, left)
                3, 12 -> cut(left, right)
                6, 9 -> cut(top, bottom)
                5 -> { cut(top, right); cut(left, bottom) }   // north-east and south-west, kept apart
                10 -> { cut(top, left); cut(bottom, right) }  // north-west and south-east, kept apart
            }
        }
        // Every end is shared by exactly two pieces, so following them leads back to the start.
        val span = 2 * width + 4
        fun key(x: Int, y: Int) = (y + 2) * span + x + 2
        val meeting = HashMap<Int, IntArray>(pieces.size * 2)
        pieces.forEachIndexed { index, piece ->
            for (end in 0..1) {
                val at = meeting.getOrPut(key(piece[end * 2], piece[end * 2 + 1])) { intArrayOf(-1, -1) }
                if (at[0] < 0) at[0] = index else at[1] = index
            }
        }
        val used = BooleanArray(pieces.size)
        val rings = ArrayList<Ring>()
        for (start in pieces.indices) {
            if (used[start]) continue
            val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
            var piece = start
            var x = pieces[start][0]; var y = pieces[start][1]
            while (!used[piece]) {
                used[piece] = true
                xs += x / 2.0; ys += y / 2.0
                // Leave this piece by its other end, into the other piece that meets there.
                val p = pieces[piece]
                if (p[0] == x && p[1] == y) { x = p[2]; y = p[3] } else { x = p[0]; y = p[1] }
                val next = meeting.getValue(key(x, y))
                piece = if (next[0] == piece) next[1] else next[0]
                if (piece < 0) break
            }
            if (xs.size >= 3) rings += Ring(xs.toDoubleArray(), ys.toDoubleArray())
        }
        return rings
    }

    // Douglas–Peucker on a closed outline: points nearer than `tolerance` cells to the line
    // between their kept neighbours are dropped. The outline keeps at least three points.
    fun simplify(ring: Ring, tolerance: Double): Ring {
        val n = ring.size
        if (n <= 4 || tolerance <= 0) return ring
        // A closed line has no ends to hold on to: use the first point and the one farthest from it.
        var far = 0
        var farthest = -1.0
        for (i in 1 until n) {
            val d = (ring.xs[i] - ring.xs[0]).let { it * it } + (ring.ys[i] - ring.ys[0]).let { it * it }
            if (d > farthest) { farthest = d; far = i }
        }
        val keep = BooleanArray(n)
        keep[0] = true; keep[far] = true
        fun thin(from: Int, to: Int) {
            // `to` may be n, standing for the first point again.
            val ax = ring.xs[from]; val ay = ring.ys[from]; val bx = ring.xs[to % n]; val by = ring.ys[to % n]
            val length = kotlin.math.hypot(bx - ax, by - ay)
            var worst = -1
            var most = tolerance
            for (i in from + 1 until to) {
                val d = if (length == 0.0) kotlin.math.hypot(ring.xs[i] - ax, ring.ys[i] - ay)
                    else abs((bx - ax) * (ay - ring.ys[i]) - (ax - ring.xs[i]) * (by - ay)) / length
                if (d > most) { most = d; worst = i }
            }
            if (worst >= 0) { keep[worst] = true; thin(from, worst); thin(worst, to) }
        }
        thin(0, far); thin(far, n)
        val kept = (0 until n).filter { keep[it] }
        if (kept.size < 3) return ring
        return Ring(DoubleArray(kept.size) { ring.xs[kept[it]] }, DoubleArray(kept.size) { ring.ys[kept[it]] })
    }

    // Outlines of one level do not cross, so one that lies inside an odd number of others
    // is a hole, and it belongs to the smallest outline around it.
    fun nest(rings: List<Ring>): List<Pair<Ring, List<Ring>>> {
        val around = rings.map { ring -> rings.filter { it !== ring && it.contains(ring.xs[0], ring.ys[0]) } }
        val holes = HashMap<Ring, MutableList<Ring>>()
        rings.forEachIndexed { index, ring ->
            if (around[index].size % 2 == 1) {
                holes.getOrPut(around[index].minBy { abs(it.doubleArea) }) { mutableListOf() } += ring
            }
        }
        return rings.filterIndexed { index, _ -> around[index].size % 2 == 0 }.map { it to holes[it].orEmpty() }
    }
}
