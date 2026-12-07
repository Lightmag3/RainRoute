package com.example.rainroute

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.example.rainroute.data.FakeRainRouteRepository
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.TimingOption
import com.example.rainroute.data.TimingResult
import com.example.rainroute.data.Exposure
import com.example.rainroute.data.RainMoment
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.RainRouteException
import com.example.rainroute.data.rain.Point
import com.example.rainroute.ui.PlaceLabels
import com.example.rainroute.ui.seoulNow
import com.example.rainroute.ui.theme.RainRouteTheme
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

// Exercise the map, trip sheets and bottom tabs. Sign-in is only required for saved trips.
// Uses the mock repository, so it needs no API keys. Demo account: demo / 1234.
class AppFlowTest {

    @get:Rule
    val compose = createComposeRule()

    // The best route of the mock repository with the default preferences.
    private val bestRoute = "Bus 7016 + walk"

    // The mock repository, and what the app last asked it to search for.
    private class RecordingRepository(
        // Noon in Seoul, so the mock building shortcut (open 07:00-23:00) is open.
        private val inner: RainRouteRepository = FakeRainRouteRepository(now = { LocalDateTime.of(2026, 11, 17, 12, 0) })
    ) : RainRouteRepository by inner {
        var lastSearch: SearchRequest? = null
        var routeSearches = 0
        var recommendations: List<TimingOption> = emptyList()
        var baseline: List<Route> = emptyList()
        var timingError: String? = null
        val timingRequests = mutableListOf<Pair<SearchRequest, LocalDateTime?>>()
        val rechecks = mutableListOf<Pair<List<RouteSegment>, Double>>()

        override suspend fun timing(search: SearchRequest, arriveBy: LocalDateTime?): TimingResult {
            timingRequests.add(search to arriveBy)
            timingError?.let { throw RainRouteException(it) }
            return TimingResult(baseline, recommendations, null)
        }

        override suspend fun exposure(segments: List<RouteSegment>, departure: LocalDateTime?, elapsedMinutes: Double): Exposure {
            rechecks.add(segments to elapsedMinutes)
            return Exposure(null, null, null, null, null, emptyList())
        }

        override suspend fun findRoutes(request: SearchRequest): List<Route> {
            lastSearch = request
            routeSearches++
            return inner.findRoutes(request)
        }
    }

    private val repository = RecordingRepository()

    @Test
    fun pickingRecommendedDepartureOpensTheReturnedRouteWithoutFetchingAgain() {
        val departure = LocalDateTime.of(2026, 11, 27, 13, 15)
        val steps = listOf(RouteSegment(SegmentType.WALK, "Station exit", 15, 1, exposed = true, durationSeconds = 899.5))
        repository.recommendations = listOf(TimingOption(departure, departure.plusMinutes(15),
            Route("recommended", "Indoor detour", 15, 1, 1500, 0, steps,
                rainTimeline = listOf(RainMoment(0.5, 4.2, null, null), RainMoment(1.5, 0.0, null, null))), emptyList()))
        search()
        button("Compare departure times").performClick()
        compose.onNodeWithText("Leave 1:15 PM → 1:30 PM").performClick()
        compose.onNodeWithContentDescription("Map, Indoor detour").assertIsDisplayed()
        compose.onNodeWithText("1:15 PM → 1:30 PM", substring = true).assertIsDisplayed()
        scrollTo("Rain along the route")
        compose.onNodeWithContentDescription("Rainfall over 15 min, peak 4.2 mm/h").assertExists()
        button("Start trip").performClick()
        button("Recheck rain").performClick()
        compose.onNodeWithText("No rain data").assertExists()
        compose.runOnIdle {
            assertEquals(2, repository.rechecks.size)
            assertEquals(steps, repository.rechecks.last().first)
            assertTrue(repository.rechecks.last().second > 0.0)
        }
        assertEquals(1, repository.routeSearches)
    }

    @Before
    fun openApp() {
        compose.setContent {
            RainRouteTheme {
                // No map key: the flows are tested without the real map.
                RainRouteApp(repository = repository, mapKey = "", rainAnimation = false)
            }
        }
    }

    // A labeled destination in the bottom navigation.
    private fun tab(name: String) =
        compose.onNode((hasText(name) or hasContentDescription(name)) and isSelectable())

    // A button in the panel, and not a title or top button with the same text.
    private fun button(text: String) =
        compose.onNode((hasText(text) or hasContentDescription(text)) and hasClickAction() and !isSelectable())

    private fun isShown(text: String): Boolean {
        return compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    // How long to wait for the screen to change. In a Compose test the mock's delays run on
    // the test clock, one frame at a time, so an emulator that draws without the GPU needs
    // several seconds for the 0.8-second mock search. The wait ends as soon as the screen is ready.
    private val WAIT_MILLIS = 10_000L

    private fun waitFor(text: String) {
        compose.waitUntil(WAIT_MILLIS) { isShown(text) }
    }

    // Scrolls the list in the panel until the given text is on screen.
    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
    }

    // The "How much do you want to avoid rain?" slider on the profile page.
    private fun rainSlider() = compose.onNodeWithContentDescription("How much do you want to avoid rain?")

    // Drags the thumb with a finger from the middle (보통) all the way to one end. For
    // TalkBack, Material makes the slider's box 10dp wider on each side than the part that
    // takes touches, so the finger has to stop well inside the box.
    private fun dragRainSlider(toTheRight: Boolean) {
        rainSlider().performTouchInput {
            val end = if (toTheRight) right - 20.dp.toPx() else left + 20.dp.toPx()
            swipe(start = center, end = Offset(end, centerY), durationMillis = 500)
        }
    }

    // Moves the slider to a stop the way TalkBack does.
    private fun setRainAvoidance(level: RainAvoidance) {
        rainSlider().performSemanticsAction(SemanticsActions.SetProgress) { it(level.ordinal.toFloat()) }
    }

    // The slider stands at the stop with this name, on the screen and for TalkBack.
    private fun assertRainAvoidance(label: String) {
        rainSlider().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label))
        compose.onNodeWithText(label).assertIsDisplayed()
    }

    // From the profile screen to the login screen, and log in there.
    private fun logInFromProfile(username: String, password: String) {
        tab("Profile").performClick()
        button("Log in").performClick()
        logIn(username, password)
    }

    private fun logIn(username: String, password: String) {
        compose.onNodeWithText("ID").performTextInput(username)
        compose.onNodeWithText("Password").performTextInput(password)
        button("Log in").performClick()
    }

    private fun search() {
        tab("Plan").performClick()
        compose.onNodeWithText("From").performTextInput("집")
        compose.onNodeWithText("To").performTextInput("학교")
        button("Find routes").assertIsDisplayed().performClick()
        waitFor(bestRoute)
    }

    private fun searchAndOpenBestRoute() {
        search()
        compose.onNodeWithText(bestRoute).performClick()
    }

    @Test
    fun mapLandingOffersPlanningAndTheThreeDestinations() {
        compose.onNodeWithContentDescription("Map").assertIsDisplayed()
        tab("Plan").assertIsDisplayed().assertIsSelected()
        button("Find a route").assertIsDisplayed()
        button("Try an example trip").assertIsDisplayed()
        tab("Saved").assertIsDisplayed()
        tab("Profile").assertIsDisplayed()
        // There is no separate "map" button, no panel yet, and certainly no login screen.
        assertTrue(compose.onAllNodes(hasText("Map") and isSelectable()).fetchSemanticsNodes().isEmpty())
        assertTrue(!isShown("Find routes"))
        assertTrue(!isShown("ID"))
    }

    @Test
    fun searchFormOnlyAsksWhereAndWhen() {
        tab("Plan").performClick()
        compose.onNodeWithText("Your trip").assertIsDisplayed()
        compose.onNodeWithText("From").assertIsDisplayed()
        compose.onNodeWithText("To").assertIsDisplayed()
        button("Leave now").assertIsDisplayed()
        // The rain preference is on the profile screen, not here.
        assertTrue(!isShown("How much do you want to avoid rain?"))
    }

    @Test
    fun editingTheTimeIsTransactionalAndCanResetToNow() {
        tab("Plan").performClick()
        button("Change").performClick()
        compose.onNodeWithContentDescription("5 minutes earlier").assertIsNotEnabled()
        compose.onNodeWithText("Arrive by").performClick()
        compose.onNodeWithContentDescription("Choose time of day").performClick()
        Espresso.onView(withId(android.R.id.button1)).perform(click())
        button("Cancel").performClick()
        button("Leave now").assertIsDisplayed()

        button("Change").performClick()
        compose.onNodeWithContentDescription("5 minutes later").performClick()
        button("Apply time").performClick()
        button("Change").performClick()
        button("Reset to now").performClick()
        button("Apply time").performClick()
        button("Leave now").assertIsDisplayed()
    }

    @Test
    fun typingAPlaceListsMatchingPlacesAndTappingOneFillsItIn() {
        tab("Plan").performClick()
        compose.onNodeWithText("To").performTextInput("Gangnam")
        waitFor("Gangnam-gu Office")
        compose.onNodeWithText("To").performTextReplacement("")
        compose.onNodeWithText("To").performTextInput("강남")
        // A Korean query gets Kakao's Korean names back; the list shows them in English only.
        val office = PlaceLabels.name("강남구청")
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithText(office).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(office).assertIsDisplayed()
        compose.onNodeWithText("강남구청", substring = true).assertDoesNotExist()

        compose.onNodeWithText("Gangnam Station (Line 2)").performClick()
        compose.onNodeWithText("To").assertTextContains("Gangnam Station (Line 2)")
        // The list closes once a place is chosen.
        compose.onNodeWithText(office).assertDoesNotExist()
        compose.onNodeWithText("To").performClick()
        compose.onNodeWithText("To").assertTextContains("강남역 2호선")
    }

    @Test
    fun aRouteIsDrawnOnTheMapOnlyOnceItIsChosen() {
        search()
        // The list alone draws nothing, and there is no separate "show on map" button.
        compose.onNodeWithContentDescription("Map").assertIsDisplayed()
        assertTrue(!isShown("Show on map"))

        compose.onNodeWithText(bestRoute).performClick()
        scrollTo("Take Bus 7016 from 집")
        compose.onNodeWithText("Take Bus 7016 from 집").assertIsDisplayed()
        compose.onNodeWithContentDescription("Map, $bestRoute").assertIsDisplayed()
        compose.onNodeWithText(bestRoute).assertDoesNotExist()

        // Back to the list: the route is taken off the map again.
        button("Back").performClick()
        compose.onNodeWithContentDescription("Map").assertIsDisplayed()
    }

    @Test
    fun theSearchUsesThePickedPlaceTheTimeAndTheProfileSetting() {
        tab("Profile").performClick()
        dragRainSlider(toTheRight = true)
        button("Back").performClick()

        tab("Plan").performClick()
        button("Change").performClick()
        compose.onNodeWithText("Tomorrow").performClick()
        button("Apply time").performClick()
        compose.onNodeWithText("From").performTextInput("흑석")
        waitFor("Heukseok Station (Line 9)")
        compose.onNodeWithText("Heukseok Station (Line 9)").performClick()
        compose.onNodeWithText("To").performTextInput("학교")
        button("Find routes").assertIsDisplayed().performClick()
        waitFor(bestRoute)

        val sent = repository.lastSearch!!
        assertEquals(RainAvoidance.VERY_HIGH, sent.rainAvoidance)
        assertEquals("흑석역 9호선", sent.origin)
        // The picked place comes with its position; the typed one does not.
        assertEquals(com.example.rainroute.data.rain.Point(37.5089, 126.9636), sent.originPoint)
        assertNull(sent.destinationPoint)
        assertNotNull(sent.departure)
        compose.onNodeWithText("Heukseok Station (Line 9) → 학교").assertIsDisplayed()
        compose.onNodeWithText(bestRoute).performClick()
        scrollTo("Take Bus 7016 from Heukseok Station (Line 9)")
        compose.onNodeWithText("Take Bus 7016 from Heukseok Station (Line 9)").assertIsDisplayed()
    }

    @Test
    fun routeSearchCarriesOnAfterVisitingTheProfile() {
        search()
        tab("Profile").performClick()
        button("Back").performClick()
        tab("Plan").performClick()
        compose.onNodeWithText(bestRoute).assertIsDisplayed()
    }

    @Test
    fun backFromAnAlternativeKeepsItsCardInView() {
        search()
        scrollTo("Walk all the way")
        compose.onNodeWithText("Walk all the way").performClick()
        button("Back").performClick()
        compose.onNodeWithText("Walk all the way").assertIsDisplayed()
    }

    @Test
    fun mapAndTabsResumeTheTripWithoutStartingAnother() {
        search()
        button("View map").performClick()
        button("Show routes").assertIsDisplayed().performClick()
        compose.onNodeWithText(bestRoute).performClick()
        button("Start trip").assertIsDisplayed().performClick()
        button("Back").performClick()
        scrollTo("Walk all the way")
        compose.onNodeWithText("Walk all the way").performClick()
        button("Resume current trip").performClick()
        compose.onNodeWithContentDescription("Map, $bestRoute").assertIsDisplayed()
        tab("Profile").performClick()
        tab("Plan").performClick()
        button("End trip").assertIsDisplayed().performClick()
        button("Start trip").assertIsDisplayed()
        assertEquals(1, repository.routeSearches)
    }

    @Test
    fun theRecommendedRouteStartsFromTheListOnlyWhenLeavingNow() {
        search()
        button("Refresh routes").performClick()
        waitFor(bestRoute)
        assertEquals(2, repository.routeSearches)

        // Straight from the list into the trip, on its first step.
        button("Start trip").performClick()
        compose.onNodeWithContentDescription("Map, $bestRoute").assertIsDisplayed()
        compose.onNodeWithText("Now").assertExists()
        // While it is under way the list does not offer to start another.
        button("Back").performClick()
        button("Start trip").assertDoesNotExist()
        tab("Plan").performClick()
        button("End trip").performClick()

        // A trip planned for later is opened and read, not started.
        button("Back").performClick()
        button("Back").performClick()
        button("Change").performClick()
        compose.onNodeWithText("Tomorrow").performClick()
        button("Apply time").performClick()
        button("Find routes").performClick()
        waitFor(bestRoute)
        button("Start trip").assertDoesNotExist()
    }

    @Test
    fun pullingTheHeadingDownFoldsTheSheetAndTheDockOpensItAgain() {
        search()
        compose.onNodeWithText("02  /  COMPARE ROUTES").performTouchInput {
            swipe(start = center, end = center + Offset(0f, 120.dp.toPx()), durationMillis = 200)
        }
        compose.onNodeWithText(bestRoute).assertDoesNotExist()
        button("Show routes").performClick()
        compose.onNodeWithText(bestRoute).assertIsDisplayed()
    }

    @Test
    fun exampleTripIsEditableBeforeItsFirstLookup() {
        button("Try an example trip").performClick()
        compose.onNodeWithText("From").assertTextContains("Seoul Station")
        compose.onNodeWithText("To").assertTextContains("Gangnam Station (Line 2)")
        assertEquals(0, repository.routeSearches)
        button("Find routes").performClick()
        waitFor(bestRoute)
        assertEquals(Point(37.5547, 126.9707), repository.lastSearch!!.originPoint)
        assertEquals(Point(37.4979, 127.0276), repository.lastSearch!!.destinationPoint)
    }

    @Test
    fun arriveBySearchKeepsSwappedCoordinatesAndReusesOnlyMatchingRecommendations() {
        val route = Route("direct", "Direct train", 35, 6, 1500, 0, emptyList(), rainScore = 6.0)
        val later = seoulNow().plusMinutes(15)
        repository.baseline = listOf(route)
        repository.recommendations = listOf(TimingOption(later, later.plusMinutes(32),
            route.copy(id = "sheltered", name = "Sheltered train", totalMinutes = 32, rainMinutes = 1), emptyList()))
        tab("Plan").performClick()
        button("Swap stops").assertIsNotEnabled()
        compose.onNodeWithText("From").performTextInput("흑석")
        waitFor("Heukseok Station (Line 9)")
        compose.onNodeWithText("Heukseok Station (Line 9)").performClick()
        compose.onNodeWithText("To").performTextInput("강남")
        waitFor("Gangnam Station (Line 2)")
        compose.onNodeWithText("Gangnam Station (Line 2)").performClick()
        button("Swap stops").performClick()
        compose.onNodeWithText("From").assertTextContains("Gangnam Station (Line 2)")
        compose.onNodeWithText("To").assertTextContains("Heukseok Station (Line 9)")
        button("Change").performClick()
        compose.onNodeWithText("Arrive by").performClick()
        compose.onNodeWithText("Tomorrow").performClick()
        button("Apply time").performClick()
        button("Find routes").assertIsDisplayed().performClick()
        waitFor("Direct train")

        val (sent, deadline) = repository.timingRequests.single()
        assertNull(sent.departure)
        assertEquals(seoulNow().toLocalDate().plusDays(1), deadline!!.toLocalDate())
        assertEquals("강남역 2호선", sent.origin)
        assertEquals(Point(37.4979, 127.0276), sent.originPoint)
        assertEquals("흑석역 9호선", sent.destination)
        assertEquals(Point(37.5089, 126.9636), sent.destinationPoint)
        button("Compare departure times").performClick()
        compose.onNodeWithText("As planned · Direct train").assertIsDisplayed()
        button("Close").performClick()
        assertEquals(1, repository.timingRequests.size)
        button("Rain priority: Medium").performClick()
        compose.onNodeWithText("High").performClick()
        button("Compare departure times").performClick()
        compose.onNodeWithText("Sheltered train").performClick()
        compose.onNodeWithContentDescription("Map, Sheltered train").assertIsDisplayed()
        assertEquals(listOf(sent to deadline, sent.copy(rainAvoidance = RainAvoidance.HIGH) to deadline), repository.timingRequests)
        assertEquals(0, repository.routeSearches)
    }

    @Test
    fun deadlineErrorsCanBeRetriedAndEmptyResultsPreserveTheForm() {
        repository.timingError = "Server unavailable"
        tab("Plan").performClick()
        compose.onNodeWithText("From").performTextInput("Home")
        compose.onNodeWithText("To").performTextInput("Work")
        button("Change").performScrollTo().performClick()
        compose.onNodeWithText("Arrive by").performClick()
        button("Apply time").performClick()
        button("Find routes").assertIsDisplayed().performClick()
        waitFor("Server unavailable")
        repository.timingError = null
        button("Try again").performClick()
        waitFor("No routes by this time")
        assertEquals(repository.timingRequests.first(), repository.timingRequests.last())
        assertEquals(2, repository.timingRequests.size)
        assertEquals(0, repository.routeSearches)
        button("Edit trip").performClick()
        compose.onNodeWithText("From").assertTextContains("Home")
        compose.onNodeWithText("To").assertTextContains("Work")
        compose.onNodeWithText("Arrive by", substring = true).assertExists()
    }

    @Test
    fun backOnAFoldedRouteBringsItsDetailsBack() {
        searchAndOpenBestRoute()
        button("View map").performClick()
        Espresso.pressBack()
        scrollTo("Take Bus 7016 from 집")
        compose.onNodeWithText("Take Bus 7016 from 집").assertIsDisplayed()
    }

    @Test
    fun cancellingLoginFromAFoldedRouteKeepsTheRouteOnTheMap() {
        searchAndOpenBestRoute()
        button("View map").performClick()
        tab("Saved").performClick() // a guest is asked to log in
        compose.onNodeWithText("ID").assertIsDisplayed()

        button("Back").performClick()
        assertTrue(!isShown("ID"))
        compose.onNodeWithContentDescription("Map, $bestRoute").assertIsDisplayed()
    }

    @Test
    fun aCoveredStepIsMarkedAndItsDryMinutesAreShown() {
        search()
        scrollTo("Walk + Bus 7016")
        compose.onNodeWithText("Walk + Bus 7016").performClick()
        scrollTo("Covered shopping arcade, 200 m")
        compose.onNodeWithText("Covered shopping arcade, 200 m").assertIsDisplayed()
        compose.onNodeWithText("Covered · 4 min out of the rain").performScrollTo().assertIsDisplayed()
        // The open part of the same walk still counts its rain, and says how heavy it is.
        compose.onNodeWithText("In the rain: 6 min · light rain (max 2.4 mm/h)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anOpenBuildingShortcutIsShownWithItsClosingTimeAndAnUnknownOneIsLeftOut() {
        search()
        // Its opening hours are not known, so the route is not offered.
        assertTrue(!isShown("Shopping arcade shortcut"))

        scrollTo("Building shortcut")
        compose.onNodeWithText("Building shortcut").performClick()
        scrollTo("Use the ground-floor passage in Central Building")
        compose.onNodeWithText("Use the ground-floor passage in Central Building").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Covered · open until 23:00").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theResultsSayHowHeavyTheRainIs() {
        search()
        scrollTo("6 min of light rain")
        compose.onNodeWithText("6 min of light rain").assertIsDisplayed()
        scrollTo("35 min of moderate rain")
        compose.onNodeWithText("35 min of moderate rain").assertIsDisplayed()
    }

    @Test
    fun theRainNumbersSayWhereTheyComeFrom() {
        // One line under the list and under the steps. The mock's numbers are made up, and
        // the line says so; a real search credits KMA's radar there.
        searchAndOpenBestRoute()
        scrollTo("Rain data: Sample data")
        compose.onNodeWithText("Rain data: Sample data").assertIsDisplayed()

        button("Back").performClick()
        scrollTo("Rain data: Sample data")
        compose.onNodeWithText("Rain data: Sample data").assertIsDisplayed()
    }

    @Test
    fun mapDockKeepsTheRouteAndReopensTheItinerary() {
        searchAndOpenBestRoute()
        button("View map").performClick()
        assertTrue(!isShown("Take Bus 7016 from 집"))
        compose.onNodeWithContentDescription("Map, $bestRoute").assertIsDisplayed()

        button("Show itinerary").performClick()
        scrollTo("Take Bus 7016 from 집")
        compose.onNodeWithText("Take Bus 7016 from 집").assertIsDisplayed()
    }

    @Test
    fun guestCanOpenARouteButSavingAsksForLoginAndComesBack() {
        searchAndOpenBestRoute()
        button("Save route").assertIsDisplayed().performClick()
        compose.onNodeWithText("Log in to save this trip").assertIsDisplayed()
        logIn("demo", "1234")

        // Continue the original save action instead of asking the user to find it again.
        waitFor("Save this trip")
        button("Save").performClick()
        waitFor("Route saved")
        button("Route saved").assertIsNotEnabled()
        tab("Saved").performClick()
        waitFor("Open itinerary")
        compose.onNodeWithText("집 → 학교").assertIsDisplayed()
        compose.onNodeWithContentDescription("Manage $bestRoute").performClick()
        button("Rename").performClick()
        compose.onNodeWithText("Name").performTextReplacement("Rainy-day commute")
        button("Save").performClick()
        compose.onNodeWithText("Rainy-day commute").assertIsDisplayed()
        button("Open itinerary").performClick()
        compose.onNodeWithContentDescription("Map, $bestRoute").assertIsDisplayed()
        button("Back").performClick()
        compose.onNodeWithContentDescription("Manage Rainy-day commute").performClick()
        button("Delete").performClick()
        button("Keep route").performClick()
        compose.onNodeWithText("Rainy-day commute").assertIsDisplayed()
        compose.onNodeWithContentDescription("Manage Rainy-day commute").performClick()
        button("Delete").performClick()
        button("Delete route").performClick()
        compose.onNodeWithText("No saved routes yet.").assertIsDisplayed()
    }

    @Test
    fun savedAsGuestAsksForLoginThenOpens() {
        tab("Saved").performClick()
        compose.onNodeWithText("ID").assertIsDisplayed()

        logIn("demo", "1234")
        waitFor("No saved routes yet.")
        compose.onNodeWithText("Saved routes").assertIsDisplayed()
    }

    @Test
    fun backFromLoginKeepsTheGuestAndWhatWasTyped() {
        tab("Plan").performClick()
        compose.onNodeWithText("From").performTextInput("집")
        Espresso.closeSoftKeyboard()
        tab("Profile").performClick()
        button("Log in").performClick()
        compose.onNodeWithText("ID").assertIsDisplayed()

        button("Back").performClick()
        compose.onNodeWithText("You're not logged in.").assertIsDisplayed()
        button("Back").performClick()
        tab("Plan").performClick()
        compose.onNodeWithText("From").assertTextContains("집")
    }

    @Test
    fun systemBackFoldsThePanel() {
        tab("Profile").performClick()
        compose.onNodeWithText("You're not logged in.").assertIsDisplayed()

        Espresso.pressBack()
        assertTrue(!isShown("You're not logged in."))
        tab("Profile").assertIsNotSelected()
    }

    @Test
    fun wrongPasswordStaysOnLoginAndDoesNotFollowTheUser() {
        logInFromProfile("demo", "wrong")
        waitFor("Incorrect ID or password.")

        button("Back").performClick()
        compose.onNodeWithText("You're not logged in.").assertIsDisplayed() // still a guest
        button("Back").performClick()
        search()
        assertTrue(!isShown("Incorrect ID or password."))
    }

    @Test
    fun profileIsAPageOfItsOwn() {
        tab("Profile").performClick()
        compose.onNodeWithText("You're not logged in.").assertIsDisplayed()
        tab("Profile").assertIsSelected()
        button("View map").assertDoesNotExist()

        button("Back").performClick()
        tab("Plan").assertIsDisplayed()
        assertTrue(!isShown("You're not logged in."))
    }

    @Test
    fun logInAndLogOutOnTheProfilePage() {
        logInFromProfile("demo", "1234")
        // The bottom tab identifies the signed-in account even when the profile page is closed.
        waitFor("Log out")
        button("Back").performClick()
        tab("Profile").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Signed in as demo"))

        tab("Profile").performClick()
        button("Log out").performClick()
        compose.onNodeWithText("You're not logged in.").assertIsDisplayed()
    }

    @Test
    fun rainPreferenceIsSetOnTheProfileAndKeptByTheAccount() {
        tab("Profile").performClick()
        assertRainAvoidance("Medium")
        setRainAvoidance(RainAvoidance.HIGH)
        assertRainAvoidance("High")
        compose.onNodeWithText("Recommends drier routes, even if they take a little longer.").assertIsDisplayed()

        // A new account starts with what the guest had chosen.
        button("Log in").performClick()
        compose.onNodeWithText("ID").performTextInput("mina")
        compose.onNodeWithText("Password").performTextInput("pw")
        compose.onNodeWithText("Sign up").performClick()
        waitFor("Log out")
        assertRainAvoidance("High")

        // Logging out goes back to the default, logging in brings the choice back.
        button("Log out").performClick()
        assertRainAvoidance("Medium")
        button("Log in").performClick()
        logIn("mina", "pw")
        waitFor("Log out")
        assertRainAvoidance("High")
    }

    @Test
    fun slidingTheRainSettingReordersTheRoutesAlreadyFound() {
        // In the middle (보통) the dry bus route comes first.
        search()
        compose.onNode(hasText("Recommended") and hasText(bestRoute)).assertExists()

        button("Rain priority: Medium").performClick()
        compose.onNodeWithText("Lowest").performClick()
        compose.onNode(hasText("Recommended") and hasText("Building shortcut")).assertExists()
        button("Rain priority: Lowest").performClick()
        compose.onNodeWithText("Medium").performClick()
        compose.onNode(hasText("Recommended") and hasText(bestRoute)).assertExists()

        // All the way to the left the travel time counts most, so the quicker route
        // through the building wins although it has 3 minutes of light rain.
        tab("Profile").performClick()
        dragRainSlider(toTheRight = false)
        assertRainAvoidance("Lowest")
        compose.onNodeWithText("Recommends fast routes, even with quite a lot of rain.").assertIsDisplayed()
        button("Back").performClick()

        // The routes on the screen are in the new order straight away, without a new search.
        tab("Plan").performClick()
        compose.onNode(hasText("Recommended") and hasText("Building shortcut")).assertExists()
        assertEquals(RainAvoidance.MEDIUM, repository.lastSearch!!.rainAvoidance)

        button("Back").performClick()
        button("Find routes").assertIsDisplayed().performClick()
        compose.waitUntil(WAIT_MILLIS) { repository.lastSearch!!.rainAvoidance == RainAvoidance.VERY_LOW }
        waitFor(bestRoute)
        compose.onNode(hasText("Recommended") and hasText("Building shortcut")).assertExists()

        // And all the way to the right the dry route comes first again.
        tab("Profile").performClick()
        dragRainSlider(toTheRight = true)
        button("Back").performClick()
        tab("Plan").performClick()
        compose.onNode(hasText("Recommended") and hasText(bestRoute)).assertExists()
    }
}
