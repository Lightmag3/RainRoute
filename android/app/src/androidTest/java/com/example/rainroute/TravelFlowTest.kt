package com.example.rainroute

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.example.rainroute.data.FakeRainRouteRepository
import com.example.rainroute.data.RainMoment
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.rain.Point
import com.example.rainroute.travel.ClockTravel
import com.example.rainroute.travel.Locating
import com.example.rainroute.travel.RouteLine
import com.example.rainroute.travel.TripFix
import com.example.rainroute.ui.theme.RainRouteTheme
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

// A trip under way as the screens show it: followed by position, off the route, arrived,
// and still there after Android has made the screen again. The positions are set by hand
// (the matcher that makes them from GPS fixes has unit tests of its own).
class TravelFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private val bestRoute = "Bus 7016 + walk"

    private class Repository(
        private val inner: RainRouteRepository = FakeRainRouteRepository(now = { LocalDateTime.of(2026, 11, 17, 12, 0) })
    ) : RainRouteRepository by inner {
        var session: String? = null
        var lastSearch: SearchRequest? = null

        override suspend fun restoreSession() = session

        // The routes of the mock with rain measured along them: dry at first, then 2 mm/h.
        override suspend fun findRoutes(request: SearchRequest): List<Route> {
            lastSearch = request
            return inner.findRoutes(request).map { route ->
                route.copy(rainTimeline = (0..route.totalMinutes step 5).map { RainMoment(it.toDouble(), if (it >= 10) 2.0 else 0.0, null, null) })
            }
        }
    }

    private val repository = Repository()
    private val travel = ClockTravel()
    // Counts the screens: a new number is a new screen, as after Android has destroyed the old one.
    private var screen by mutableIntStateOf(0)

    private fun open() {
        compose.setContent {
            RainRouteTheme {
                key(screen) { RainRouteApp(repository = repository, mapKey = "", rainAnimation = false, travel = travel) }
            }
        }
    }

    private fun tab(name: String) = compose.onNode((hasText(name) or hasContentDescription(name)) and isSelectable())

    private fun button(text: String) =
        compose.onNode((hasText(text) or hasContentDescription(text)) and hasClickAction() and !isSelectable())

    private fun waitFor(text: String) {
        compose.waitUntil(30_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun says(text: String) = SemanticsMatcher("state says '$text'") {
        it.config.getOrNull(SemanticsProperties.StateDescription)?.contains(text) == true
    }

    private fun map() = compose.onNodeWithContentDescription("Map, $bestRoute")

    private fun startBestRoute() {
        tab("Plan").performClick()
        compose.onNodeWithText("From").performTextInput("집")
        compose.onNodeWithText("To").performTextInput("학교")
        button("Find routes").performClick()
        waitFor(bestRoute)
        compose.onNodeWithText(bestRoute).performClick()
        button("Start trip").performClick()
        button("End trip").assertIsDisplayed()
    }

    // Where the plan has the traveller half a minute into its second step.
    private fun onTheSecondStep(): TripFix {
        val line = RouteLine(travel.journey.value!!.route)
        val seconds = line.stepSeconds[1] + 30
        return TripFix(seconds, line.pointAt(seconds), located = true, offRoute = false, arrived = false, here = line.pointAt(seconds))
    }

    @Test
    fun aTripOutlivesTheScreenItWasStartedOn() {
        open()
        startBestRoute()
        compose.runOnIdle { screen++ }

        // The new screen opens on the map, with the trip on it.
        compose.onNodeWithText("TRIP IN PROGRESS").assertIsDisplayed()
        map().assertIsDisplayed()
        button("Show itinerary").performClick()
        button("End trip").assertIsDisplayed()
        // The list it was chosen from went with the old screen: Back leads to a new search.
        button("Back").performClick()
        button("Find routes").assertIsDisplayed()
        tab("Plan").performClick()
        button("End trip").performClick()
        button("Start trip").assertIsDisplayed()
        assertNull(travel.journey.value)
    }

    @Test
    fun aPositionPutsTheTravellerOnTheMapAndWithoutOneTheTripSaysItFollowsTheClock() {
        open()
        startBestRoute()
        // Only the clock so far.
        compose.onNodeWithText("Based on time since you started, not GPS. Rechecked every 5 min.").assertExists()
        map().assert(!says("your position"))

        val fix = onTheSecondStep()
        compose.runOnIdle {
            travel.locating.value = Locating.PRECISE
            travel.fix.value = fix
        }
        compose.onNodeWithText("Live position").assertIsDisplayed()
        compose.onNode(hasText("to go · arrive", substring = true)).assertIsDisplayed()
        map().assert(says("your position"))

        // Location refused: the trip goes on, says what it follows, and offers to ask again.
        compose.runOnIdle {
            travel.locating.value = Locating.OFF
            travel.fix.value = fix.copy(located = false)
        }
        compose.onNodeWithText("By the clock").assertIsDisplayed()
        compose.onNodeWithText("Location is off, so this follows the clock.").assertExists()
        button("Allow location").assertExists()
    }

    @Test
    fun offTheRouteANewSearchStartsFromWhereTheTravellerIs() {
        open()
        startBestRoute()
        val here = Point(37.6100, 127.1100)
        compose.runOnIdle {
            travel.locating.value = Locating.PRECISE
            travel.fix.value = onTheSecondStep().copy(offRoute = true, here = here)
        }
        compose.onNodeWithText("OFF THE ROUTE").assertIsDisplayed()
        button("Find a route from here").performClick()

        waitFor(bestRoute)
        assertEquals("Current location", repository.lastSearch!!.origin)
        assertEquals(here, repository.lastSearch!!.originPoint)
        assertEquals("학교", repository.lastSearch!!.destination)
        // The old trip is over, so the new list offers to start.
        assertNull(travel.journey.value)
        button("Start trip").assertIsDisplayed()
    }

    @Test
    fun arrivingEndsTheTripAndSaysSo() {
        open()
        startBestRoute()
        compose.runOnIdle {
            travel.arrival.value = "School"
            travel.end()
        }
        compose.onNodeWithText("You’ve arrived").assertIsDisplayed()
        compose.onNodeWithText("You are at School. The trip has ended.").assertIsDisplayed()
        button("OK").performClick()
        compose.onNodeWithText("You’ve arrived").assertDoesNotExist()
        button("Start trip").assertIsDisplayed()
    }

    @Test
    fun aMinutePickedOnTheRainGraphIsMarkedOnTheMap() {
        open()
        tab("Plan").performClick()
        compose.onNodeWithText("From").performTextInput("집")
        compose.onNodeWithText("To").performTextInput("학교")
        button("Find routes").performClick()
        waitFor(bestRoute)
        compose.onNodeWithText(bestRoute).performClick()
        map().assert(!says("the moment picked on the rain graph"))

        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Touch the graph to see that moment on the map."))
        val graph = compose.onNode(hasContentDescription("Rainfall over", substring = true))
        // Four fifths of the way along: in the wet part.
        graph.performTouchInput { click(percentOffset(.8f, .5f)) }
        graph.assert(says("2.0 mm/h"))
        compose.onNode(hasText("marked on the map", substring = true)).assertIsDisplayed()
        map().assert(says("the moment picked on the rain graph"))

        button("Clear").performClick()
        map().assert(!says("the moment picked on the rain graph"))
    }

    @Test
    fun whoeverWasLoggedInLastTimeStillIs() {
        repository.session = "demo"
        open()
        tab("Profile").performClick()
        compose.onNodeWithText("Hi, demo").assertIsDisplayed()
        button("Log out").assertIsDisplayed()
    }
}
