package kr.rainroute.mad

import kr.rainroute.route.domain.Point
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

// Moved here from the Android app (Lightmag3/MAD-RainRoute), whose own copy of the engine was removed.
class RouteBuildingTest {
    // About 100 m north of the previous point.
    private fun north(from: Point, steps: Int) = Point(from.lat + steps * 0.0009, from.lon)

    private val a = Point(37.50, 127.00)

    private fun walk(label: String, from: Int, mode: LegMode = LegMode.WALK) =
        RouteLeg(label, mode, 60.0, listOf(north(a, from), north(a, from + 1)))

    @Test
    fun theTurnsOfOneWalkBecomeOneStepWithTheTotalDistance() {
        val journey = Journey(
            "t", "버스", listOf(
                walk("50m 직진", 0), walk("우회전", 1), walk("정류장 도착", 2),
                RouteLeg("7016번", LegMode.BUS, 600.0, listOf(north(a, 3), north(a, 20))),
                walk("횡단보도", 20), walk("목적지", 21)
            ), 1500, 0
        )
        val rain = RainExposure(5.0, 2.4, listOf(0.5, 0.5, 0.0, 0.0, 0.7, 0.7), listOf(1.0, 2.5, 0.0, 0.0, 6.0, 4.0))
        val route = journeyToRoute(journey, rain, "note")

        // How heavy at worst: per step, and for the whole route.
        assertEquals(listOf(2.5, 0.0, 6.0), route.segments.map { it.peakRainRate })
        assertEquals(6.0, route.peakRainRate)
        // Rain worked out from KMA's radar is credited, and says it was processed.
        assertEquals("KMA radar rainfall (HSR), processed by RainRoute", route.rainSource)

        assertEquals(listOf(SegmentType.WALK, SegmentType.BUS, SegmentType.WALK), route.segments.map { it.type })
        val first = route.segments[0]
        assertEquals("Walk 300m", first.description)
        assertEquals(3, first.minutes)
        assertEquals(1, first.rainMinutes) // 0.5 + 0.5 + 0.0, rounded up
        assertEquals(4, first.path.size) // the shared corner points are kept once
        assertEquals("7016번", route.segments[1].description)
        assertEquals(0, route.segments[1].rainMinutes)
        assertEquals("Walk 200m", route.segments[2].description)
        assertEquals(2, route.segments[2].rainMinutes)
    }

    @Test
    fun oneStepInsideAStationKeepsWhereItGoes() {
        val journey = Journey(
            "t", "지하철", listOf(
                walk("5번 출구까지 역사 내 이동", 0, LegMode.INDOOR),
                walk("출구로 나가기", 1, LegMode.WALK)
            ), 1500, 0
        )
        val route = journeyToRoute(journey, null, "note")
        assertNull(route.peakRainRate) // no radar data: unknown, not dry
        assertNull(route.rainSource) // and nothing to credit
        assertEquals("5번 출구까지 역사 내 이동", route.segments[0].description)
        assertEquals("Walk 100m", route.segments[1].description)
        // Without radar data the rain stays unknown, and indoors stays dry.
        assertEquals(0, route.segments[0].rainMinutes)
        assertNull(route.segments[1].rainMinutes)
    }

    @Test
    fun aCoveredPartOfAWalkStaysAStepOfItsOwn() {
        val journey = Journey(
            "t", "도보", listOf(
                walk("100m 이동", 0),
                RouteLeg("피마길", LegMode.WALK, 60.0, listOf(north(a, 1), north(a, 2)), covered = true),
                walk("50m 이동", 2),
                RouteLeg("지하보도 이용", LegMode.WALK, 60.0, listOf(north(a, 3), north(a, 4)), covered = true),
                walk("목적지", 4)
            ), null, 0
        )
        // Even if the engine had counted rain there, a covered step shows none.
        val rain = RainExposure(5.0, 5.0, listOf(1.0, 1.0, 1.0, 1.0, 1.0))
        val route = journeyToRoute(journey, rain, "note")

        assertEquals(listOf(false, true, false, true, false), route.segments.map { it.covered })
        assertEquals("피마길 100m", route.segments[1].description)
        assertEquals("Walk underground for 100m", route.segments[3].description)
        assertEquals(listOf(1, 0, 1, 0, 1), route.segments.map { it.rainMinutes })
    }

    @Test
    fun distancesAreRoundedLikeAMapApp() {
        assertEquals("850m", distanceLabel(848.0))
        assertEquals("10m", distanceLabel(3.0))
        assertEquals("1.2km", distanceLabel(1234.0))
        assertEquals("7.9km", distanceLabel(7890.0))
    }
}
