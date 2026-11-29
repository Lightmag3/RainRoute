package com.example.rainroute.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class IndoorShortcutTest {
    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 11, 17, hour, minute)
    private fun time(hour: Int, minute: Int = 0) = LocalTime.of(hour, minute)

    // 5 minutes of walking, then 4 minutes through a building, then 20 minutes by bus.
    private fun route(hours: OpeningHours?) = Route(
        "r", "지름길", 29, 1, 1500, 0, listOf(
            RouteSegment(SegmentType.WALK, "도보", 5, 1),
            RouteSegment(
                SegmentType.INDOOR_WALK, "건물 통로", 4, 0,
                covered = true, indoorShortcut = true, openingHours = hours
            ),
            RouteSegment(SegmentType.BUS, "버스", 20, 0)
        )
    )

    private val daytime = OpeningHours(time(7), time(23))

    @Test
    fun anOpenBuildingIsUsed() {
        assertTrue(shortcutsOpen(route(daytime), at(12)))
        // Through the building at 22:59, just before it closes.
        assertTrue(shortcutsOpen(route(daytime), at(22, 50)))
    }

    @Test
    fun aBuildingThatClosesOnTheWayOrIsClosedAtTheStartIsNotUsed() {
        // It would be 23:04 when the traveller has walked through: the doors are shut.
        assertFalse(shortcutsOpen(route(daytime), at(22, 55)))
        // Closed at the departure time, even though it opens before the traveller gets there.
        assertFalse(shortcutsOpen(route(daytime), at(6, 55)))
        assertFalse(shortcutsOpen(route(daytime), at(23, 30)))
    }

    @Test
    fun unknownOpeningHoursCountAsClosed() {
        assertFalse(shortcutsOpen(route(null), at(12)))
    }

    @Test
    fun hoursPastMidnightAndAllDayWork() {
        val night = OpeningHours(time(18), time(2))
        assertTrue(shortcutsOpen(route(night), at(23, 55)))
        assertTrue(shortcutsOpen(route(night), at(1, 0)))
        assertFalse(shortcutsOpen(route(night), at(1, 55)))
        assertFalse(shortcutsOpen(route(night), at(12)))
        assertTrue(shortcutsOpen(route(OpeningHours(time(0), time(0))), at(3, 30)))
    }

    @Test
    fun routesWithoutAShortcutAreAlwaysKept() {
        val plain = route(null).copy(segments = listOf(RouteSegment(SegmentType.WALK, "도보", 30, 30)))
        assertEquals(listOf(plain), withOpenShortcutsOnly(listOf(plain, route(null)), at(3)))
    }

    @Test
    fun theMockDataOffersTheShortcutOnlyWhileTheBuildingIsOpen() = runBlocking {
        val request = SearchRequest("집", "학교", null, RainAvoidance.MEDIUM)
        val noon = FakeRainRouteRepository(now = { at(12) }).findRoutes(request).map { it.name }
        assertTrue("Building shortcut" in noon)
        assertFalse("Shopping arcade shortcut" in noon)

        val lateNight = FakeRainRouteRepository(now = { at(23, 30) }).findRoutes(request).map { it.name }
        assertFalse("Building shortcut" in lateNight)
        // A chosen departure time wins over the current time.
        val chosen = FakeRainRouteRepository(now = { at(23, 30) })
            .findRoutes(request.copy(departure = at(9))).map { it.name }
        assertTrue("Building shortcut" in chosen)
    }
}
