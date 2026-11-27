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
}
