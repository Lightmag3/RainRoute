package kr.rainroute.mad

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// The order of the routes the app shows: travel time plus the slider's weight times the rain
// score. The app re-sorts with the same rule when the slider moves, so both must agree.
class RankingTest {
    private fun route(id: String, minutes: Int, rainScore: Double?) =
        Route(id, id, minutes, rainScore?.let { 5 }, 0, 0, emptyList(), rainScore = rainScore)

    @Test
    fun eachStopToTheRightCountsTheRainMore() {
        RainAvoidance.entries.zipWithNext().forEach { (left, right) -> assertTrue(left.weight < right.weight, "$left < $right") }
        assertEquals(listOf(0.2, 0.5, 1.5, 4.0, 10.0), RainAvoidance.entries.map { it.weight })
    }

    @Test
    fun theSettingDecidesBetweenQuickAndDryAndUnknownRainComesLast() {
        val routes = listOf(route("dry", 27, 1.0), route("unknown", 20, null), route("quick", 24, 5.0))
        // 24 + 0.2 × 5 = 25 against 27 + 0.2 × 1 = 27.2: the quick route first.
        assertEquals(listOf("quick", "dry", "unknown"), rankRoutes(routes, RainAvoidance.VERY_LOW).map { it.id })
        // 24 + 10 × 5 = 74 against 27 + 10 × 1 = 37: the dry route first.
        assertEquals(listOf("dry", "quick", "unknown"), rankRoutes(routes, RainAvoidance.VERY_HIGH).map { it.id })
    }
}
