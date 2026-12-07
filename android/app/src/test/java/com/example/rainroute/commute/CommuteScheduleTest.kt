package com.example.rainroute.commute

import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class CommuteScheduleTest {
    @Test fun lateFridayChecksRollToMondayRatherThanUsingAnExpiredDeparture() {
        val friday = LocalDateTime.parse("2026-11-27T08:00")
        val departure = LocalTime.of(8, 0)
        assertEquals(friday, nextCommute(departure, friday.minusMinutes(1)))
        assertEquals(friday.plusDays(3), nextCommute(departure, friday))
        assertEquals(friday.plusDays(3), nextCommute(departure, friday.plusDays(1)))
    }

    @Test fun theForecastIsOfferedOnceTheRadarReachesTheWholeTrip() {
        val trip = LocalDateTime.parse("2026-12-08T08:00")
        assertEquals(LocalDateTime.parse("2026-12-08T06:50"), forecastFrom(trip, 30))
        assertEquals("Forecast from 06:50 (the radar reaches about 2 hours ahead)", waitingForRadar(trip, 30))
        val early = LocalDateTime.parse("2026-12-08T00:30")
        assertEquals("Forecast from Dec 7, 23:20 (the radar reaches about 2 hours ahead)", waitingForRadar(early, 30))
        assertEquals("This trip is longer than the radar forecast reaches (about 2 hours).", waitingForRadar(trip, 100))
    }

    @Test fun theReminderWaitsForTheForecastOnALongTrip() {
        val trip = LocalDateTime.parse("2026-12-08T08:00")
        assertEquals(LocalDateTime.parse("2026-12-08T07:40"), reminderTime(trip, 30))
        // 90 minutes: the radar reaches the whole trip only 10 minutes before leaving.
        assertEquals(LocalDateTime.parse("2026-12-08T07:50"), reminderTime(trip, 90))
        // Longer than the radar reaches: the usual time, which then says so.
        assertEquals(LocalDateTime.parse("2026-12-08T07:40"), reminderTime(trip, 120))
    }
}
