package com.example.rainroute.travel

import com.example.rainroute.data.Route
import com.example.rainroute.data.rain.Point
import com.example.rainroute.data.rain.distance
import kotlin.math.cos
import kotlin.math.hypot

// The route as one line with the plan's clock on it: every stretch knows how far along the
// route it starts and ends, and when. A step without a line (a wait, a ride whose path is
// unknown) is a stretch of no length: time passes on it, the traveller stays put.
internal class RouteLine(route: Route) {
    class Stretch(val segment: Int, val from: Point, val to: Point,
        val startMeters: Double, val endMeters: Double, val startSeconds: Double, val endSeconds: Double)

    val stretches: List<Stretch>
    val totalSeconds: Double
    val totalMeters: Double
    // When each step of the route starts, and when the last one ends.
    val stepSeconds: DoubleArray

    init {
        val built = mutableListOf<Stretch>()
        val starts = DoubleArray(route.segments.size + 1)
        var meters = 0.0
        var seconds = 0.0
        var last: Point? = route.segments.firstNotNullOfOrNull { it.path.firstOrNull() }
        route.segments.forEachIndexed { index, step ->
            starts[index] = seconds
            val duration = (step.durationSeconds ?: (step.minutes * 60.0)).coerceAtLeast(0.0)
            val lengths = step.path.zipWithNext { a, b -> distance(a, b) }
            val length = lengths.sum()
            val here = last
            if (length <= 0.0) {
                val at = step.path.firstOrNull() ?: here
                if (at != null && duration > 0) built += Stretch(index, at, at, meters, meters, seconds, seconds + duration)
                if (at != null) last = at
            } else {
                var passed = 0.0
                lengths.forEachIndexed { i, part ->
                    if (part > 0) {
                        built += Stretch(index, step.path[i], step.path[i + 1], meters + passed, meters + passed + part,
                            seconds + duration * passed / length, seconds + duration * (passed + part) / length)
                    }
                    passed += part
                }
                meters += length
                last = step.path.last()
            }
            seconds += duration
        }
        starts[route.segments.size] = seconds
        stretches = built
        totalSeconds = seconds
        totalMeters = meters
        stepSeconds = starts
    }

    val end: Point? get() = stretches.lastOrNull()?.to

    // The step the plan has reached at this time. Equal to the number of steps once it is over.
    fun stepAt(seconds: Double): Int {
        for (index in 0 until stepSeconds.size - 1) if (seconds < stepSeconds[index + 1]) return index
        return stepSeconds.size - 1
    }

    // Where the plan puts the traveller at this time, or null for a route without a line.
    fun pointAt(seconds: Double): Point? {
        if (stretches.isEmpty()) return null
        val time = seconds.coerceIn(0.0, totalSeconds)
        val stretch = stretches.firstOrNull { time < it.endSeconds } ?: return stretches.last().to
        if (time <= stretch.startSeconds) return stretch.from
        val share = (time - stretch.startSeconds) / (stretch.endSeconds - stretch.startSeconds)
        return between(stretch.from, stretch.to, share)
    }

    // The route line from its start to where the plan is at this time.
    fun travelled(seconds: Double): List<Point> {
        val here = pointAt(seconds) ?: return emptyList()
        val time = seconds.coerceIn(0.0, totalSeconds)
        return buildList {
            add(stretches.first().from)
            stretches.takeWhile { it.endSeconds <= time }.forEach { add(it.to) }
            add(here)
        }
    }

    // How far along the route the plan is at this time.
    fun metersAt(seconds: Double): Double {
        if (stretches.isEmpty()) return 0.0
        val time = seconds.coerceIn(0.0, totalSeconds)
        val stretch = stretches.firstOrNull { time < it.endSeconds } ?: return totalMeters
        if (time <= stretch.startSeconds) return stretch.startMeters
        return stretch.startMeters + (stretch.endMeters - stretch.startMeters) *
            (time - stretch.startSeconds) / (stretch.endSeconds - stretch.startSeconds)
    }

    // The earliest and latest time the plan is at this distance along the route. They differ
    // where the traveller stands still (a wait).
    fun secondsAt(meters: Double): ClosedFloatingPointRange<Double> {
        if (stretches.isEmpty()) return 0.0..0.0
        var earliest = Double.NaN
        var latest = Double.NaN
        for (stretch in stretches) {
            if (meters < stretch.startMeters - 1e-6 || meters > stretch.endMeters + 1e-6) continue
            val length = stretch.endMeters - stretch.startMeters
            val low = if (length <= 0) stretch.startSeconds
                else stretch.startSeconds + (stretch.endSeconds - stretch.startSeconds) * ((meters - stretch.startMeters) / length).coerceIn(0.0, 1.0)
            val high = if (length <= 0) stretch.endSeconds else low
            if (earliest.isNaN() || low < earliest) earliest = low
            if (latest.isNaN() || high > latest) latest = high
        }
        if (earliest.isNaN()) return if (meters <= 0) 0.0..0.0 else totalSeconds..totalSeconds
        return earliest..latest
    }

    // A place between two distances along the route where the plan has the traveller stand
    // still until after the given time: the first such wait, or null.
    fun waitBetween(fromMeters: Double, toMeters: Double, afterSeconds: Double): Stretch? = stretches.firstOrNull {
        it.endMeters == it.startMeters && it.startMeters >= fromMeters - 1e-6 && it.startMeters <= toMeters && it.endSeconds > afterSeconds
    }

    class Projection(val meters: Double, val point: Point, val offset: Double)

    // The point of the route nearest to a position, looking only between two distances along it.
    fun nearest(position: Point, fromMeters: Double, toMeters: Double): Projection? {
        var best: Projection? = null
        for (stretch in stretches) {
            if (stretch.endMeters < fromMeters || stretch.startMeters > toMeters) continue
            val length = stretch.endMeters - stretch.startMeters
            val low = if (length <= 0) 0.0 else ((fromMeters - stretch.startMeters) / length).coerceIn(0.0, 1.0)
            val high = if (length <= 0) 0.0 else ((toMeters - stretch.startMeters) / length).coerceIn(0.0, 1.0)
            // Flat ground is close enough over one stretch of a city route.
            val east = cos(Math.toRadians(stretch.from.lat)) * METERS_PER_DEGREE
            val ax = (stretch.to.lon - stretch.from.lon) * east; val ay = (stretch.to.lat - stretch.from.lat) * METERS_PER_DEGREE
            val px = (position.lon - stretch.from.lon) * east; val py = (position.lat - stretch.from.lat) * METERS_PER_DEGREE
            val along = if (length <= 0) 0.0 else ((px * ax + py * ay) / (ax * ax + ay * ay)).coerceIn(low, high)
            val offset = hypot(px - ax * along, py - ay * along)
            if (best == null || offset < best.offset) {
                best = Projection(stretch.startMeters + length * along, between(stretch.from, stretch.to, along), offset)
            }
        }
        return best
    }

    private fun between(a: Point, b: Point, share: Double) =
        Point(a.lat + (b.lat - a.lat) * share, a.lon + (b.lon - a.lon) * share)

    private companion object { const val METERS_PER_DEGREE = 111_320.0 }
}

// Where the traveller is taken to be.
internal data class TripFix(
    // How far into the plan, in seconds: the time the plan has for the place they are at.
    val seconds: Double,
    // That place on the route line. Null for a route without a line.
    val point: Point?,
    // True while this comes from a recent position fix, false while it follows the clock.
    val located: Boolean,
    val offRoute: Boolean,
    val arrived: Boolean,
    // The last usable position as it was measured, for searching again from it.
    val here: Point?
)

// Follows a traveller along a route from position fixes of uneven quality.
//  - A fix is put on the nearest point of the route that lies ahead of the last matched one,
//    within reach of the time that has passed. Progress never runs backwards on noise.
//  - A fix worse than MAX_ACCURACY is not used.
//  - Leaving the route takes OFF_ROUTE_FIXES usable fixes in a row beyond OFF_ROUTE_METERS;
//    one fix back on the route ends it.
//  - Without fixes (underground, permission refused) the traveller is taken to keep to the
//    plan from the last matched place.
// Times are milliseconds of any clock that does not jump; the trip starts at `startedAt`.
internal class RouteMatcher(route: Route, private val startedAt: Long) {
    val line = RouteLine(route)

    private var matchedMeters = 0.0
    private var matchedSeconds = 0.0
    private var matchedAt = startedAt
    private var lastFixAt: Long? = null
    private var misses = 0
    private var offRoute = false
    private var arrived = false
    private var here: Point? = null

    fun onFix(position: Point, accuracyMeters: Float, at: Long) {
        if (arrived || line.stretches.isEmpty() || !accuracyMeters.isFinite() || accuracyMeters > MAX_ACCURACY) return
        here = position
        // The reach grows with the time since the last match, so a traveller who comes up
        // from underground far along the route is found again.
        val reach = REACH_METERS + REACH_SPEED * ((at - matchedAt).coerceAtLeast(0) / 1000.0)
        val ahead = line.nearest(position, matchedMeters, matchedMeters + reach)
        val tolerance = maxOf(ON_ROUTE_METERS, accuracyMeters * 1.5)
        lastFixAt = at
        if (ahead == null || ahead.offset > tolerance) {
            // Beside the part within reach. Off the route altogether only when it is also far
            // from every later part, several times in a row.
            val anywhere = line.nearest(position, matchedMeters, line.totalMeters)
            if (anywhere == null || anywhere.offset > OFF_ROUTE_METERS) {
                if (++misses >= OFF_ROUTE_FIXES) offRoute = true
            }
            return
        }
        misses = 0
        offRoute = false
        // Standing at a stop, noise can put a fix a little way down the line the bus will
        // take. Until the plan's wait there is over, such a fix is at the stop: only a fix
        // well beyond it shows that the ride has begun early.
        val clock = estimateSeconds(at)
        val stop = line.waitBetween(matchedMeters, ahead.meters, clock)
        val meters = if (stop != null && ahead.meters - stop.startMeters <= WAIT_SLACK_METERS) stop.startMeters else ahead.meters
        // The plan's time for this place; where the plan has a wait, the clock decides within it.
        val span = line.secondsAt(meters)
        matchedSeconds = clock.coerceIn(span.start, span.endInclusive)
        matchedMeters = meters
        matchedAt = at
        val end = line.end
        if (end != null && line.totalMeters - meters <= ARRIVAL_METERS && distance(position, end) <= ARRIVAL_METERS + accuracyMeters) {
            arrived = true
            matchedSeconds = line.totalSeconds
        }
    }

    private fun estimateSeconds(at: Long): Double =
        (matchedSeconds + (at - matchedAt).coerceAtLeast(0) / 1000.0).coerceAtMost(line.totalSeconds)

    fun estimate(at: Long): TripFix {
        val seconds = if (arrived) line.totalSeconds else estimateSeconds(at)
        val located = lastFixAt?.let { at - it <= FIX_FRESH_MILLIS } ?: false
        return TripFix(seconds, line.pointAt(seconds), located, offRoute, arrived, here)
    }

    companion object {
        // A fix has to be at least this good to be used.
        const val MAX_ACCURACY = 50f
        // Within this of the route, a fix is on it.
        const val ON_ROUTE_METERS = 45.0
        // Beyond this from all of the remaining route, a fix is off it.
        const val OFF_ROUTE_METERS = 90.0
        const val OFF_ROUTE_FIXES = 3
        // How far ahead a fix may be matched: a start-up allowance, and what a train covers since the last fix.
        const val REACH_METERS = 250.0
        const val REACH_SPEED = 35.0
        const val ARRIVAL_METERS = 40.0
        const val WAIT_SLACK_METERS = 60.0
        const val FIX_FRESH_MILLIS = 20_000L
    }
}
