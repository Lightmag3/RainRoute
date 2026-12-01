package com.example.rainroute.travel

import com.example.rainroute.data.ExposureSection
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TripAlertsTest {
    // The server's answer for the steps ahead: a dry walk now, a wet walk of 6 minutes that
    // begins in 10, a ride, and a walk whose rain is unknown.
    private val ahead = listOf(
        ExposureSection(0, 0.0, 4.0, 0.0, 0.0),
        ExposureSection(2, 10.0, 6.0, 4.5, 2.0),
        ExposureSection(3, 16.0, 9.0, 0.0, 0.0),
        ExposureSection(4, 25.0, 3.0, null, null)
    )

    @Test
    fun aWetStepIsAnnouncedThreeMinutesBeforeItBeginsAndOnlyOnce() {
        assertTrue(dueRainAlerts(ahead, 0.0, emptySet()).isEmpty())
        assertTrue(dueRainAlerts(ahead, 6.9, emptySet()).isEmpty())
        assertEquals(listOf(RainAlert(segment = 2, inMinutes = 3, minutes = 6, peak = 2.0)), dueRainAlerts(ahead, 7.0, emptySet()))
        assertEquals(listOf(RainAlert(2, 1, 6, 2.0)), dueRainAlerts(ahead, 9.5, emptySet()))
        assertTrue(dueRainAlerts(ahead, 7.0, setOf(2)).isEmpty())
    }

    @Test
    fun aStepAlreadyBegunIsAnnouncedForWhatIsLeftOfItAndNotOnceItIsOver() {
        // The answer was late (or the app was away): two minutes into the wet step.
        assertEquals(listOf(RainAlert(2, 0, 4, 2.0)), dueRainAlerts(ahead, 12.0, emptySet()))
        assertTrue(dueRainAlerts(ahead, 16.0, emptySet()).isEmpty())
    }

    @Test
    fun unknownRainIsNotAnnouncedAsRain() {
        assertTrue(dueRainAlerts(ahead, 24.0, setOf(2)).isEmpty())
    }

    @Test
    fun theRouteBehindTheTravellerEndsWhereTheyAre() {
        val a = Point(37.5000, 127.0000); val b = Point(37.5040, 127.0000); val c = Point(37.5040, 127.0200)
        val line = RouteLine(Route("r", "Route", 12, 0, 0, 0, listOf(
            RouteSegment(SegmentType.WALK, "walk", 6, 0, listOf(a, b)),
            RouteSegment(SegmentType.WAIT, "wait", 2, 0),
            RouteSegment(SegmentType.BUS, "ride", 4, 0, listOf(b, c)))))
        assertEquals(listOf(a, a), line.travelled(0.0))
        assertEquals(listOf(a, Point(37.5020, 127.0000)), line.travelled(180.0).map { Point(Math.round(it.lat * 1e6) / 1e6, it.lon) })
        // During the wait the traveller stands at the stop: the walk is behind, the ride is not.
        assertEquals(b, line.travelled(420.0).last())
        assertTrue(line.travelled(420.0).none { it.lon > 127.0 })
        assertEquals(c, line.travelled(720.0).last())
        assertEquals(b, line.travelled(720.0).dropLast(1).last { it != c })
    }
}
