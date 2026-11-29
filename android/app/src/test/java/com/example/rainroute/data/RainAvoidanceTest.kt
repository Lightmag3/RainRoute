package com.example.rainroute.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

// The stops of the "비를 얼마나 피하고 싶나요?" slider, from left to right.
class RainAvoidanceTest {

    @Test
    fun sampleArrivalSearchIncludesTheDeadlineButNotLaterArrivals() = runBlocking {
        val noon = LocalDateTime.of(2026, 11, 17, 12, 0)
        val sample = FakeRainRouteRepository(now = { noon })
        val result = sample.timing(SearchRequest("A", "B", null, RainAvoidance.MEDIUM), noon.plusMinutes(37))
        assertEquals(setOf("indoor-shortcut", "fast-walk"), result.routes.map { it.id }.toSet())
    }

    @Test
    fun eachStopToTheRightCountsTheRainMore() {
        RainAvoidance.entries.zipWithNext().forEach { (left, right) ->
            assertTrue("$left should count the rain less than $right", left.weight < right.weight)
        }
        // A guest and a new account start in the middle.
        assertEquals(RainAvoidance.MEDIUM, Preferences().rainAvoidance)
        assertEquals(RainAvoidance.entries.size / 2, RainAvoidance.MEDIUM.ordinal)
    }

    @Test
    fun theMockRecommendsTheQuickerRouteOnTheLeftAndTheDryOneFromTheMiddleOn() = runBlocking {
        // At noon, so the building on the shortcut is open.
        val repository = FakeRainRouteRepository(now = { LocalDateTime.of(2026, 11, 17, 12, 0) })
        suspend fun best(level: RainAvoidance) =
            repository.findRoutes(SearchRequest("집", "학교", null, level)).first().name

        // 37 minutes with 3 minutes of light rain against 40 minutes and dry.
        assertEquals("Building shortcut", best(RainAvoidance.VERY_LOW))
        assertEquals("Bus 7016 + walk", best(RainAvoidance.MEDIUM))
        assertEquals("Bus 7016 + walk", best(RainAvoidance.VERY_HIGH))
    }

    @Test
    fun routesAlreadyFoundAreReorderedByTheSettingAndUnknownRainComesLast() {
        fun route(id: String, minutes: Int, rainScore: Double?) =
            Route(id, id, minutes, rainScore?.let { 5 }, 0, 0, emptyList(), rainScore = rainScore)
        val routes = listOf(
            route("dry", 27, 1.0),
            route("unknown", 20, null),
            route("quick", 24, 5.0)
        )
        fun order(level: RainAvoidance) = rankRoutes(routes, level).map { it.id }

        // 24 + 0.2 × 5 = 25 against 27 + 0.2 × 1 = 27.2: the quick route first.
        assertEquals(listOf("quick", "dry", "unknown"), order(RainAvoidance.VERY_LOW))
        // 24 + 10 × 5 = 74 against 27 + 10 × 1 = 37: the dry route first.
        assertEquals(listOf("dry", "quick", "unknown"), order(RainAvoidance.VERY_HIGH))
        // Unknown rain is not dry, so that route stays last although it is the quickest.
        assertEquals(listOf("unknown"), rankRoutes(listOf(route("unknown", 20, null)), RainAvoidance.MEDIUM).map { it.id })
    }
}
