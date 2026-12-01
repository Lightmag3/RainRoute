package com.example.rainroute.ui

import com.example.rainroute.data.RainMoment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class RainLayerTest {
    private val observed = Instant.parse("2025-07-01T08:40:00Z")
    // The route was searched for leaving seven minutes after that radar picture.
    private val departure = Instant.parse("2025-07-01T08:47:00Z")

    @Test
    fun aMinuteOfTheTripPicksTheForecastPictureNearestToIt() {
        assertEquals(5, rainLeadAt(departure, observed, 0.0))       // 7 min after the picture
        assertEquals(10, rainLeadAt(departure, observed, 1.0))      // 8 min: nearer to 10
        assertEquals(30, rainLeadAt(departure, observed, 22.4))
        assertEquals(120, rainLeadAt(departure, observed, 400.0))   // the forecast ends there
        // A trip that began before the newest picture: what is behind shows the observation.
        assertEquals(0, rainLeadAt(Instant.parse("2025-07-01T08:10:00Z"), observed, 12.0))
    }

    @Test
    fun aForecastPictureMarksTheMinuteOfTheTripItShowsWhileTheTripLasts() {
        assertNull(tripMinuteAt(departure, observed, 5, 30))                // two minutes before leaving
        assertEquals(3.0, tripMinuteAt(departure, observed, 10, 30)!!, 1e-9)
        assertEquals(28.0, tripMinuteAt(departure, observed, 35, 30)!!, 1e-9)
        assertNull(tripMinuteAt(departure, observed, 40, 30))               // already there
    }

    @Test
    fun theRainRateBetweenTwoSamplesIsReadOffTheLineBetweenThem() {
        val samples = listOf(RainMoment(0.0, 0.0, null, null), RainMoment(10.0, 4.0, null, null), RainMoment(20.0, 1.0, null, null))
        assertEquals(0.0, rainRateAt(samples, 0.0)!!, 1e-9)
        assertEquals(1.0, rainRateAt(samples, 2.5)!!, 1e-9)
        assertEquals(4.0, rainRateAt(samples, 10.0)!!, 1e-9)
        assertEquals(2.5, rainRateAt(samples, 15.0)!!, 1e-9)
        assertEquals(1.0, rainRateAt(samples, 45.0)!!, 1e-9)
        assertNull(rainRateAt(emptyList(), 3.0))
    }
}
