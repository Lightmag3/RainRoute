package com.example.rainroute.ui

import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class RainLabelsTest {
    @Test fun compareDurationAndKnownWetMinutesWithoutTreatingMissingRadarAsDry() {
        val first = Route("a", "Walk", 30, 2, 0, 0, emptyList())
        assertEquals("4 min faster · 3 min more in rain vs. first route",
            routeTradeoff(first.copy(totalMinutes = 26, rainMinutes = 5), first))
        assertEquals("Same duration vs. first route", routeTradeoff(first.copy(rainMinutes = null), first))
    }

    @Test
    fun theStepReachedFollowsTheScheduleAndEndsPastTheLastStep() {
        fun step(minutes: Int) = RouteSegment(SegmentType.WALK, "", minutes, 0)
        // A step of no length (a transfer on the spot) is never the current one.
        val route = Route("r", "Route", 15, 0, 0, 0, listOf(step(5), step(0), step(10)))
        assertEquals(listOf(0, 0, 2, 2, 3, 3), listOf(0L, 4L, 5L, 14L, 15L, 90L).map { stepReached(route, it) })
        assertEquals(0, stepReached(route.copy(segments = emptyList()), 0))
    }

    @Test
    fun estimatedArrivalIdentifiesOvernightTrips() {
        val departure = LocalDateTime.of(2026, 12, 31, 23, 35)
        assertEquals("Est. arrival 11:50 PM", estimatedArrival(departure, 15))
        assertEquals("Est. arrival 12:15 AM · Jan 1", estimatedArrival(departure, 40))
    }

    @Test
    fun umbrellaMeterDistinguishesUnknownDryAndHeavierRain() {
        val route = Route("r", "Route", 40, null, 0, 0, emptyList())
        assertEquals(listOf(null, 0, 1, 2, 3, 4, 5), listOf(null, 0, 1, 3, 6, 8, 21).map {
            umbrellaCount(route.copy(rainMinutes = it))
        })
        assertEquals(3, umbrellaCount(route.copy(rainMinutes = 3, peakRainRate = 3.0)))
        assertEquals(4, umbrellaCount(route.copy(rainMinutes = 3, peakRainRate = 15.0)))
    }

    @Test
    fun intensityFollowsTheKmaWords() {
        assertEquals("drizzle", rainKind(0.05))
        assertEquals("light rain", rainKind(0.1))
        assertEquals("light rain", rainKind(2.99))
        assertEquals("moderate rain", rainKind(3.0))
        assertEquals("moderate rain", rainKind(14.9))
        assertEquals("heavy rain", rainKind(15.0))
        assertEquals("heavy rain", rainKind(29.9))
        assertEquals("very heavy rain", rainKind(30.0))
        assertEquals("2.4 mm/h", rainRateLabel(2.43))
        assertEquals("18 mm/h", rainRateLabel(18.2))
    }

    @Test
    fun theSummarySaysHowHeavyOnlyWhenItRains() {
        fun route(rain: Int?, peak: Double?) = Route("r", "경로", 40, rain, 1500, 0, listOf(), peakRainRate = peak)
        assertEquals("6 min of light rain", rainAdvice(route(6, 2.4)))
        assertEquals("Keep your umbrella closed", rainAdvice(route(0, 0.0)))
        assertEquals("No rain data", rainAdvice(route(null, null)))
    }

    @Test
    fun theSummaryAttributesTheProbabilityToRainRoute() {
        val route = Route("r", "경로", 40, 6, 0, 0, listOf(), rainProbability = 0.7)
        assertEquals("70% chance of rain exposure (RainRoute estimate)", forecastFacts(route))
        assertEquals("", forecastFacts(route.copy(rainMinutes = null)))
    }
}
