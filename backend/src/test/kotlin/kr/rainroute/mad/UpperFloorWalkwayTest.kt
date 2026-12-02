package kr.rainroute.mad

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UpperFloorWalkwayTest {

    @Test
    fun namesOnTheSecondFloorOrHigherAreUpperFloors() {
        listOf("평화시장 2층 3층 연결 통로", "4층 통로", "12층 연결통로", "10 층", "롯데 3F 통로").forEach {
            assertTrue(isUpperFloorName(it), it)
        }
        listOf("", "1층 통로", "1F", "타워 21", "2호선 연결통로", "광화문 지하보도").forEach {
            assertFalse(isUpperFloorName(it), it)
        }
    }

    @Test
    fun theTwoKnownUpperFloorWaysAreInTheShippedDataAndGetDropped() {
        val ways = javaClass.classLoader.getResourceAsStream("covered_paths_osm.txt")!!
            .bufferedReader().useLines { parseCoveredWays(it) }
        assertEquals(setOf("평화시장 2층 3층 연결 통로", "4층 통로"),
            ways.filter { isUpperFloorName(it.name) }.map { it.name }.toSet())
    }
}
