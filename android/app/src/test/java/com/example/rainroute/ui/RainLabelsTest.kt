package com.example.rainroute.ui

import com.example.rainroute.data.Route
import org.junit.Assert.assertEquals
import org.junit.Test

class RainLabelsTest {
    @Test
    fun unknownExposureIsNotADryUmbrellaMeter() {
        assertEquals(listOf(null, 0, 1, 2, 3, 4, 5), listOf(null, 0, 1, 3, 6, 11, 21).map(::umbrellaCount))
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
        assertEquals("Rain estimate unavailable", rainAdvice(route(null, null)))
    }

    @Test
    fun theSummaryAttributesTheProbabilityToRainRoute() {
        val route = Route("r", "경로", 40, 6, 0, 0, listOf(), rainProbability = 0.7)
        assertEquals("70% chance of rain exposure (RainRoute estimate)", forecastFacts(route))
        assertEquals("", forecastFacts(route.copy(rainMinutes = null)))
    }
}
