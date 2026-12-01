package com.example.rainroute.travel

import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.Point
import com.example.rainroute.data.rain.distance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class RouteMatcherTest {
    // About 111 m north per 0.001 of latitude, 88 m east per 0.001 of longitude at Seoul.
    private val a = Point(37.5000, 127.0000)
    private val b = Point(37.5040, 127.0000)   // 445 m north of a
    private val c = Point(37.5040, 127.0200)   // 1.77 km east of b
    private val d = Point(37.5060, 127.0200)   // 223 m north of c

    // A 6-minute walk, a 2-minute wait at the stop, a 4-minute ride, a 3-minute walk.
    private val route = Route("r", "Route", 15, 0, 0, 0, listOf(
        RouteSegment(SegmentType.WALK, "walk", 6, 0, listOf(a, b)),
        RouteSegment(SegmentType.WAIT, "wait", 2, 0),
        RouteSegment(SegmentType.BUS, "ride", 4, 0, listOf(b, c)),
        RouteSegment(SegmentType.WALK, "walk", 3, 0, listOf(c, d))
    ))
    private val line = RouteLine(route)

    private fun minutes(value: Double) = (value * 60_000).toLong()

    @Test
    fun thePlanPutsTheTravellerOnTheLineAndKeepsThemStillDuringAWait() {
        assertEquals(900.0, line.totalSeconds, 1e-9)
        assertEquals(listOf(0.0, 360.0, 480.0, 720.0, 900.0), line.stepSeconds.toList())
        assertEquals(a, line.pointAt(0.0))
        assertEquals(37.5020, line.pointAt(180.0)!!.lat, 1e-9)
        assertEquals(b, line.pointAt(360.0))
        assertEquals(b, line.pointAt(470.0))                    // still waiting
        assertEquals(127.0100, line.pointAt(600.0)!!.lon, 1e-9) // halfway through the ride
        assertEquals(d, line.pointAt(5000.0))
        assertEquals(listOf(0, 0, 1, 2, 3, 4), listOf(0.0, 359.0, 360.0, 480.0, 899.0, 900.0).map(line::stepAt))
        // The stop is where the walk ends, the whole wait, and where the ride begins.
        assertEquals(360.0..480.0, line.secondsAt(line.metersAt(400.0)))
        assertNull(RouteLine(route.copy(segments = listOf(route.segments[1]))).pointAt(30.0))
    }

    @Test
    fun noisyFixesMoveTheTravellerForwardAndNeverBack() {
        val matcher = RouteMatcher(route, 0)
        val noise = Random(7)
        var last = 0.0
        // Walking the first step at the planned pace, a fix every 3 seconds, each up to about 20 m out.
        for (second in 3..360 step 3) {
            val truth = line.pointAt(second.toDouble())!!
            val fix = Point(truth.lat + noise.nextGaussian() * 0.00008, truth.lon + noise.nextGaussian() * 0.0001)
            matcher.onFix(fix, 15f, second * 1000L)
            val now = matcher.estimate(second * 1000L)
            assertTrue("went back at $second s", now.seconds >= last - 1e-9)
            assertTrue(now.located && !now.offRoute && !now.arrived)
            // Sideways noise does not matter. Noise along the line can only push forward, so the
            // traveller is taken to be a little ahead: within the reach of the noise, 40 m here.
            assertEquals(second.toDouble(), now.seconds, 40 / (distance(a, b) / 360))
            last = now.seconds
        }
    }

    @Test
    fun aSlowWalkerIsWhereTheyAreNotWhereTheClockSays() {
        val matcher = RouteMatcher(route, 0)
        // Ten minutes in, still a quarter of the way up the first walk.
        val place = line.pointAt(90.0)!!
        for (t in 0..600 step 5) matcher.onFix(place, 10f, t * 1000L)
        val now = matcher.estimate(minutes(10.0))
        assertEquals(90.0, now.seconds, 1.0)
        assertTrue(distance(place, now.point!!) < 2)
    }

    @Test
    fun aPoorFixIsNotUsed() {
        val matcher = RouteMatcher(route, 0)
        matcher.onFix(line.pointAt(300.0)!!, 120f, 10_000)
        val now = matcher.estimate(10_000)
        assertEquals(10.0, now.seconds, 1e-9) // still by the clock
        assertFalse(now.located)
        assertNull(now.here)
    }

    @Test
    fun withoutFixesTheTravellerKeepsToThePlanFromTheLastMatchedPlace() {
        val matcher = RouteMatcher(route, 0)
        // Reaches the stop early, after four minutes, then goes underground for the ride.
        matcher.onFix(b, 8f, minutes(4.0))
        assertEquals(360.0, matcher.estimate(minutes(4.0)).seconds, 1e-9)
        val later = matcher.estimate(minutes(7.0))
        assertEquals(540.0, later.seconds, 1e-9)
        assertFalse(later.located)
        // Standing at the stop while the plan has a wait there: the clock runs on, the place does not.
        matcher.onFix(b, 8f, minutes(5.0))
        assertEquals(420.0, matcher.estimate(minutes(5.0)).seconds, 1e-9)
        assertEquals(b, matcher.estimate(minutes(5.0)).point)
        // Noise that reaches a little way down the bus's line does not end the wait...
        matcher.onFix(Point(37.5040, 127.0004), 8f, minutes(5.5))
        assertEquals(450.0, matcher.estimate(minutes(5.5)).seconds, 1e-9)
        // ...but a fix well down it does: the bus came early.
        matcher.onFix(Point(37.5040, 127.0050), 8f, minutes(5.75))
        assertEquals(540.0, matcher.estimate(minutes(5.75)).seconds, 1.0)
        // Comes up at the far end of the ride sooner than planned, and is found there.
        matcher.onFix(c, 8f, minutes(7.0))
        assertEquals(720.0, matcher.estimate(minutes(7.0)).seconds, 1e-9)
    }

    @Test
    fun leavingTheRouteTakesSeveralFixesInARowAndOneFixBackEndsIt() {
        val matcher = RouteMatcher(route, 0)
        val astray = Point(37.5020, 127.0030) // about 260 m east of the first walk
        matcher.onFix(astray, 10f, 10_000)
        matcher.onFix(astray, 10f, 13_000)
        assertFalse(matcher.estimate(13_000).offRoute)
        // A fix back on the route in between starts the count again.
        matcher.onFix(line.pointAt(20.0)!!, 10f, 16_000)
        matcher.onFix(astray, 10f, 19_000)
        matcher.onFix(astray, 10f, 22_000)
        assertFalse(matcher.estimate(22_000).offRoute)
        matcher.onFix(astray, 10f, 25_000)
        val off = matcher.estimate(25_000)
        assertTrue(off.offRoute)
        assertEquals(astray, off.here)
        matcher.onFix(line.pointAt(40.0)!!, 10f, 28_000)
        assertFalse(matcher.estimate(28_000).offRoute)
    }

    @Test
    fun aLaterPartOfTheRouteThatPassesNearbyIsNotJumpedTo() {
        // Out along a street and back along the next one, 40 m apart.
        val out = listOf(Point(37.5000, 127.0000), Point(37.5000, 127.0100))
        val back = listOf(Point(37.50036, 127.0100), Point(37.50036, 127.0000))
        val loop = Route("loop", "Loop", 24, 0, 0, 0, listOf(
            RouteSegment(SegmentType.WALK, "out", 12, 0, out), RouteSegment(SegmentType.WALK, "back", 12, 0, back)))
        val matcher = RouteMatcher(loop, 0)
        // Thirty seconds in, a fix drifts halfway towards the street back.
        matcher.onFix(Point(37.50020, 127.0004), 12f, 30_000)
        val now = matcher.estimate(30_000)
        assertTrue("jumped to ${now.seconds} s", now.seconds < 120)
    }

    @Test
    fun theTripEndsAtTheDestinationAndNotMerelyWhenTheTimeIsUp() {
        val late = RouteMatcher(route, 0)
        assertFalse(late.estimate(minutes(40.0)).arrived)
        assertEquals(900.0, late.estimate(minutes(40.0)).seconds, 1e-9)

        val matcher = RouteMatcher(route, 0)
        matcher.onFix(c, 8f, minutes(9.0))
        assertFalse(matcher.estimate(minutes(9.0)).arrived)
        matcher.onFix(Point(37.50585, 127.0200), 8f, minutes(11.0)) // 17 m short of the door
        val there = matcher.estimate(minutes(11.0))
        assertTrue(there.arrived)
        assertEquals(900.0, there.seconds, 1e-9)
    }
}
