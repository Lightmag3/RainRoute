package kr.rainroute.mad

import kr.rainroute.route.domain.Point
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos

// Moved here from the Android app (Lightmag3/MAD-RainRoute), whose own copy of the engine was removed.
class CoverTest {
    private val a = Point(37.50, 127.00)
    private val metersPerDegreeLat = 111195.0
    private val metersPerDegreeLon = metersPerDegreeLat * cos(Math.toRadians(37.55))

    // A point the given number of metres north and east of a.
    private fun at(north: Double, east: Double = 0.0) =
        Point(a.lat + north / metersPerDegreeLat, a.lon + east / metersPerDegreeLon)

    // A roofed walkway from a to 300 m north of it.
    private val arcade = CoveredWay("roof", "시장 아케이드", listOf(at(0.0), at(150.0), at(300.0)))
    private val cover = CoverMap(listOf(arcade))

    private fun walk(vararg points: Point, seconds: Double = 300.0) =
        RouteLeg("걷기", LegMode.WALK, seconds, points.toList())

    private fun length(leg: RouteLeg) = leg.geometry.zipWithNext { p, q -> distance(p, q) }.sum()

    @Test
    fun aWalkAlongTheArcadeIsCoveredOnlyWhereItIsUnderIt() {
        // 500 m north, 4 m beside the mapped line, starting 100 m before the arcade.
        val legs = cover.split(walk(at(-100.0, 4.0), at(400.0, 4.0)))

        assertEquals(listOf(false, true, false), legs.map { it.covered })
        assertEquals(300.0, length(legs[1]), 15.0)
        assertEquals("시장 아케이드", legs[1].label)
        assertEquals("걷기", legs[0].label)
        // The time is shared out by length, and none of it is lost.
        assertEquals(180.0, legs[1].seconds, 10.0)
        assertEquals(300.0, legs.sumOf { it.seconds }, 1e-6)
        // The parts join up into the original walk.
        assertEquals(legs[0].geometry.last(), legs[1].geometry.first())
        assertEquals(legs[1].geometry.last(), legs[2].geometry.first())
    }

    @Test
    fun aWalkOnTheOutsideOfABendStaysCoveredAllTheWay() {
        // An arcade that goes 150 m north, then turns 25 degrees to the east for 150 m.
        val sin = kotlin.math.sin(Math.toRadians(25.0))
        val cos = cos(Math.toRadians(25.0))
        val bent = CoverMap(
            listOf(CoveredWay("roof", "아케이드", listOf(at(0.0), at(150.0), at(150.0 + 150.0 * cos, 150.0 * sin))))
        )
        // The walk follows it 4 m to the west, the outside of the bend. Its own corner is
        // where the two offset lines meet (150.89 m north). The short stretch just before
        // that corner is past the end of the first piece and before the start of the
        // second one, so it is only covered when the corner itself counts.
        val offset = 4.0
        val walkCorner = 150.0 + offset * sin - offset * (1.0 - cos) / sin * cos
        val legs = bent.split(
            walk(
                at(1.0, -offset),
                at(150.3, -offset),
                at(walkCorner, -offset),
                at(150.0 + 150.0 * cos + offset * sin, 150.0 * sin - offset * cos)
            )
        )

        assertEquals(listOf(true), legs.map { it.covered })
    }

    @Test
    fun kakaosUndergroundStepsAreRecognisedButNotPlaceNames() {
        assertTrue(isUndergroundWalk("지하보도 이용"))
        assertTrue(isUndergroundWalk("지하도 이용"))
        assertTrue(isUndergroundWalk("시청역 지하상가 이용"))
        assertTrue(isUndergroundWalk("지하통로로 120m 이동"))
        assertFalse(isUndergroundWalk("횡단보도 이용"))
        // A place name that contains the word is not a walk underground.
        assertFalse(isUndergroundWalk("지하도입구사거리에서 횡단보도 이용"))
        assertFalse(isUndergroundWalk("을지로지하상가 앞에서 120m 이동"))
        assertFalse(isUndergroundWalk("강남역 11번 출구까지 역사 내 이동"))
    }

    @Test
    fun crossingTheArcadeIsNotCovered() {
        val across = walk(at(150.0, -100.0), at(150.0, 100.0))
        assertEquals(listOf(across), cover.split(across))
    }

    @Test
    fun aPathBesideTheArcadeIsNotCovered() {
        // The street on the other side, 25 m away, in the same direction.
        val beside = walk(at(0.0, 25.0), at(300.0, 25.0))
        assertEquals(listOf(beside), cover.split(beside))
    }

    @Test
    fun touchingTheEndOfTheArcadeIsNotCovered() {
        // Only the last 10 m of the walk run under the arcade.
        val legs = cover.split(walk(at(-200.0), at(10.0)))
        assertFalse(legs.any { it.covered })
    }

    @Test
    fun onlyOpenWalksAreLookedAt() {
        val bus = RouteLeg("버스", LegMode.BUS, 300.0, listOf(at(0.0), at(300.0)))
        val underground = RouteLeg("지하보도 이용", LegMode.WALK, 60.0, listOf(at(0.0), at(300.0)), covered = true)
        assertEquals(listOf(bus), cover.split(bus))
        assertEquals(listOf(underground), cover.split(underground))
    }

    @Test
    fun theFileFormatIsReadAndBadLinesAreSkipped() {
        val ways = parseCoveredWays(
            sequenceOf(
                "# a comment",
                "",
                "roof|피마길|37.57,126.98;37.571,126.981",
                "passage||37.5,127.0;37.5001,127.0;37.5002,127.0",
                "roof|only one point|37.5,127.0",
                "not a line"
            )
        )
        assertEquals(listOf("피마길", ""), ways.map { it.name })
        assertEquals(listOf("roof", "passage"), ways.map { it.kind })
        assertEquals(3, ways[1].points.size)
        assertTrue(CoverMap(emptyList()).mark(Journey("j", "t", listOf(walk(at(0.0), at(100.0))), 0, 0)).legs.none { it.covered })
    }
}
