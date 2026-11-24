package com.example.rainroute

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import com.example.rainroute.data.FakeRainRouteRepository
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.ui.theme.RainRouteTheme
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

// The app works like a map app: it opens on the map, the buttons at the top open the
// functions in a panel under them, and logging in is only asked for when the user
// wants something that belongs to an account (saved routes).
// Uses the mock repository, so it needs no API keys. Demo account: demo / 1234.
class AppFlowTest {

    @get:Rule
    val compose = createComposeRule()

    // The best route of the mock repository with the default preferences.
    private val bestRoute = "7016번 버스 후 도보"

    // The mock repository, and what the app last asked it to search for.
    private class RecordingRepository(
        // Noon in Seoul, so the mock building shortcut (open 07:00-23:00) is open.
        private val inner: RainRouteRepository = FakeRainRouteRepository(now = { LocalDateTime.of(2026, 11, 17, 12, 0) })
    ) : RainRouteRepository by inner {
        var lastSearch: SearchRequest? = null

        override suspend fun findRoutes(request: SearchRequest): List<Route> {
            lastSearch = request
            return inner.findRoutes(request)
        }
    }

    private val repository = RecordingRepository()

    @Before
    fun openApp() {
        compose.setContent {
            RainRouteTheme {
                // No map key: the flows are tested without the real map.
                RainRouteApp(repository = repository, mapKey = "")
            }
        }
    }

    // A button at the top: 길찾기 shows its name, 저장 and 프로필 only an icon.
    private fun top(name: String) =
        compose.onNode((hasText(name) or hasContentDescription(name)) and isSelectable())

    // A button in the panel, and not a title or top button with the same text.
    private fun button(text: String) =
        compose.onNode(hasText(text) and hasClickAction() and !isSelectable())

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

    // The "비를 얼마나 피하고 싶나요?" slider on the profile page.
    private fun rainSlider() = compose.onNodeWithContentDescription("비를 얼마나 피하고 싶나요?")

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
        top("프로필").performClick()
        button("로그인").performClick()
        logIn(username, password)
    }

    private fun logIn(username: String, password: String) {
        compose.onNodeWithText("아이디").performTextInput(username)
        compose.onNodeWithText("비밀번호").performTextInput(password)
        button("로그인").performClick()
    }

    private fun search() {
        top("길찾기").performClick()
        compose.onNodeWithText("출발지").performTextInput("집")
        compose.onNodeWithText("도착지").performTextInput("학교")
        button("경로 찾기").performScrollTo().performClick()
        waitFor(bestRoute)
    }

    private fun searchAndOpenBestRoute() {
        search()
        compose.onNodeWithText(bestRoute).performClick()
    }

    @Test
    fun appOpensOnTheMapWithTheButtonsOnTop() {
        compose.onNodeWithContentDescription("지도").assertIsDisplayed()
        top("길찾기").assertIsDisplayed().assertIsNotSelected()
        top("저장").assertIsDisplayed()
        top("프로필").assertIsDisplayed()
        // There is no separate "map" button, no panel yet, and certainly no login screen.
        assertTrue(compose.onAllNodes(hasText("지도") and isSelectable()).fetchSemanticsNodes().isEmpty())
        assertTrue(!isShown("경로 찾기"))
        assertTrue(!isShown("아이디"))
    }

    @Test
    fun searchFormOnlyAsksWhereAndWhen() {
        top("길찾기").performClick()
        top("길찾기").assertIsSelected()
        compose.onNodeWithText("출발지").assertIsDisplayed()
        compose.onNodeWithText("도착지").assertIsDisplayed()
        button("지금 출발").assertIsDisplayed()
        // The rain preference is on the profile screen, not here.
        assertTrue(!isShown("비를 얼마나 피하고 싶나요?"))
    }

    @Test
    fun departureTimeIsChosenWithTheArrowsAndResetWithLeaveNow() {
        top("길찾기").performClick()
        // Leaving now: nothing to reset, and no going back into the past.
        button("지금 출발").assertIsNotEnabled()
        compose.onNodeWithContentDescription("시간 앞당기기").assertIsNotEnabled()

        compose.onNodeWithContentDescription("시간 늦추기").performClick()
        button("지금 출발").assertIsEnabled()
        compose.onNodeWithContentDescription("시간 앞당기기").assertIsEnabled()

        button("지금 출발").performClick()
        button("지금 출발").assertIsNotEnabled()
    }

    @Test
    fun typingAPlaceListsMatchingPlacesAndTappingOneFillsItIn() {
        top("길찾기").performClick()
        compose.onNodeWithText("도착지").performTextInput("강남")
        waitFor("강남역 2호선")
        compose.onNodeWithText("강남구청").assertIsDisplayed()

        compose.onNodeWithText("강남역 2호선").performClick()
        compose.onNodeWithText("도착지").assertTextContains("강남역 2호선")
        // The list closes once a place is chosen.
        compose.waitUntil(WAIT_MILLIS) { !isShown("강남구청") }
    }

    @Test
    fun aRouteIsDrawnOnTheMapOnlyOnceItIsChosen() {
        search()
        // The list alone draws nothing, and there is no separate "show on map" button.
        compose.onNodeWithContentDescription("지도").assertIsDisplayed()
        assertTrue(!isShown("지도에서 경로 보기"))

        compose.onNodeWithText(bestRoute).performClick()
        compose.onNodeWithText("집에서 7016번 버스").assertIsDisplayed()
        compose.onNodeWithContentDescription("지도, $bestRoute 경로 표시").assertIsDisplayed()
        // The page has only 뒤로 at the top, no name such as "버스 → 버스".
        assertTrue(!isShown(bestRoute))

        // Back to the list: the route is taken off the map again.
        button("뒤로").performClick()
        compose.onNodeWithContentDescription("지도").assertIsDisplayed()
    }

    @Test
    fun theSearchUsesThePickedPlaceTheTimeAndTheProfileSetting() {
        top("프로필").performClick()
        dragRainSlider(toTheRight = true)
        button("뒤로").performClick()

        top("길찾기").performClick()
        compose.onNodeWithContentDescription("시간 늦추기").performClick()
        compose.onNodeWithText("출발지").performTextInput("흑석")
        waitFor("흑석역 9호선")
        compose.onNodeWithText("흑석역 9호선").performClick()
        compose.onNodeWithText("도착지").performTextInput("학교")
        button("경로 찾기").performScrollTo().performClick()
        waitFor(bestRoute)

        val sent = repository.lastSearch!!
        assertEquals(RainAvoidance.VERY_HIGH, sent.rainAvoidance)
        assertEquals("흑석역 9호선", sent.origin)
        // The picked place comes with its position; the typed one does not.
        assertNotNull(sent.originPoint)
        assertNull(sent.destinationPoint)
        assertNotNull(sent.departure)
    }

    @Test
    fun routeSearchCarriesOnAfterVisitingTheProfile() {
        search()
        top("프로필").performClick()
        button("뒤로").performClick()
        top("길찾기").performClick()
        compose.onNodeWithText(bestRoute).assertIsDisplayed()
    }

    @Test
    fun backOnAFoldedRouteBringsItsDetailsBack() {
        searchAndOpenBestRoute()
        compose.onNodeWithContentDescription("패널 접기").performClick()
        Espresso.pressBack()
        compose.onNodeWithText("집에서 7016번 버스").assertIsDisplayed()
    }

    @Test
    fun cancellingLoginFromAFoldedRouteKeepsTheRouteOnTheMap() {
        searchAndOpenBestRoute()
        compose.onNodeWithContentDescription("패널 접기").performClick()
        top("저장").performClick() // a guest is asked to log in
        compose.onNodeWithText("아이디").assertIsDisplayed()

        button("뒤로").performClick()
        assertTrue(!isShown("아이디"))
        compose.onNodeWithContentDescription("지도, $bestRoute 경로 표시").assertIsDisplayed()
    }

    @Test
    fun aCoveredStepIsMarkedAndItsDryMinutesAreShown() {
        search()
        compose.onNodeWithText("도보 후 7016번 버스").performClick()
        compose.onNodeWithText("지붕 있는 길 4분 (이 동안은 비를 맞지 않습니다)").assertIsDisplayed()
        compose.onNodeWithText("지붕 있는 상가 통로 200m").assertIsDisplayed()
        compose.onNodeWithText("지붕 있음 · 비 안 맞는 시간 4분").assertIsDisplayed()
        // The open part of the same walk still counts its rain, and says how heavy it is.
        compose.onNodeWithText("비 맞는 시간: 6분 · 약한 비 (최대 2.4mm/h)").assertIsDisplayed()
    }

    @Test
    fun anOpenBuildingShortcutIsShownWithItsClosingTimeAndAnUnknownOneIsLeftOut() {
        search()
        // Its opening hours are not known, so the route is not offered.
        assertTrue(!isShown("상가 통과 지름길"))

        compose.onNodeWithText("건물 통과 지름길").performScrollTo().performClick()
        compose.onNodeWithText("센트럴빌딩 1층 통로로 지름길").assertIsDisplayed()
        compose.onNodeWithText("지붕 있음 · 23:00까지 열림").assertIsDisplayed()
    }

    @Test
    fun theResultsSayHowHeavyTheRainIs() {
        search()
        compose.onNodeWithText("40분 · 비 6분(약한 비) · 1,500원 · 환승 없음").assertExists()
        compose.onNodeWithText("35분 · 비 35분(보통 비) · 환승 없음").assertExists()
    }

    @Test
    fun theRainNumbersSayWhereTheyComeFrom() {
        // One line under the list and under the steps. The mock's numbers are made up, and
        // the line says so; a real search credits KMA's radar there.
        searchAndOpenBestRoute()
        scrollTo("비 정보: 예시 데이터")
        compose.onNodeWithText("비 정보: 예시 데이터").assertIsDisplayed()

        button("뒤로").performClick()
        scrollTo("비 정보: 예시 데이터")
        compose.onNodeWithText("비 정보: 예시 데이터").assertIsDisplayed()
    }

    @Test
    fun foldingThePanelKeepsTheRouteAndTheTopButtonBringsItBack() {
        searchAndOpenBestRoute()
        compose.onNodeWithContentDescription("패널 접기").performClick()
        assertTrue(!isShown("집에서 7016번 버스"))
        top("길찾기").assertIsNotSelected()
        compose.onNodeWithContentDescription("지도, $bestRoute 경로 표시").assertIsDisplayed()

        top("길찾기").performClick()
        compose.onNodeWithText("집에서 7016번 버스").assertIsDisplayed()
    }

    @Test
    fun guestCanOpenARouteButSavingAsksForLoginAndComesBack() {
        searchAndOpenBestRoute()
        // Only saving needs an account.
        scrollTo("로그인하고 이 경로 저장")
        assertTrue(!isShown("경로 저장"))
        button("로그인하고 이 경로 저장").performClick()
        logIn("demo", "1234")

        // Back on the same route, which can now be saved.
        compose.waitUntil(WAIT_MILLIS) { isShown("집에서 7016번 버스") }
        scrollTo("경로 저장")
        button("경로 저장").performClick()

        top("저장").performClick()
        waitFor("열기")
        compose.onNodeWithText("집 → 학교").assertIsDisplayed()
    }

    @Test
    fun savedAsGuestAsksForLoginThenOpens() {
        top("저장").performClick()
        compose.onNodeWithText("아이디").assertIsDisplayed()

        logIn("demo", "1234")
        waitFor("저장한 경로가 없습니다.")
        top("저장").assertIsSelected()
    }

    @Test
    fun backFromLoginKeepsTheGuestAndWhatWasTyped() {
        top("길찾기").performClick()
        compose.onNodeWithText("출발지").performTextInput("집")
        top("프로필").performClick()
        button("로그인").performClick()
        compose.onNodeWithText("아이디").assertIsDisplayed()

        button("뒤로").performClick()
        compose.onNodeWithText("로그인하지 않았습니다.").assertIsDisplayed()
        button("뒤로").performClick()
        top("길찾기").performClick()
        compose.onNodeWithText("출발지").assertTextContains("집")
    }

    @Test
    fun systemBackFoldsThePanel() {
        top("프로필").performClick()
        compose.onNodeWithText("로그인하지 않았습니다.").assertIsDisplayed()

        Espresso.pressBack()
        assertTrue(!isShown("로그인하지 않았습니다."))
        top("프로필").assertIsNotSelected()
    }

    @Test
    fun wrongPasswordStaysOnLoginAndDoesNotFollowTheUser() {
        logInFromProfile("demo", "wrong")
        waitFor("아이디 또는 비밀번호가 올바르지 않습니다.")

        button("뒤로").performClick()
        compose.onNodeWithText("로그인하지 않았습니다.").assertIsDisplayed() // still a guest
        button("뒤로").performClick()
        search()
        assertTrue(!isShown("아이디 또는 비밀번호가 올바르지 않습니다."))
    }

    @Test
    fun profileIsAPageOfItsOwn() {
        top("프로필").performClick()
        compose.onNodeWithText("로그인하지 않았습니다.").assertIsDisplayed()
        // The buttons over the map are gone while the page is open.
        assertTrue(compose.onAllNodes(hasText("길찾기") and isSelectable()).fetchSemanticsNodes().isEmpty())

        button("뒤로").performClick()
        top("길찾기").assertIsDisplayed()
        assertTrue(!isShown("로그인하지 않았습니다."))
    }

    @Test
    fun logInAndLogOutOnTheProfilePage() {
        logInFromProfile("demo", "1234")
        // Back on the profile page, and the profile button now shows the first letter.
        waitFor("demo 님")
        button("뒤로").performClick()
        top("프로필").assert(hasText("D"))

        top("프로필").performClick()
        button("로그아웃").performClick()
        compose.onNodeWithText("로그인하지 않았습니다.").assertIsDisplayed()
    }

    @Test
    fun rainPreferenceIsSetOnTheProfileAndKeptByTheAccount() {
        top("프로필").performClick()
        assertRainAvoidance("보통")
        setRainAvoidance(RainAvoidance.HIGH)
        assertRainAvoidance("많이")
        compose.onNodeWithText("조금 돌아가더라도 비를 덜 맞는 경로를 추천합니다.").assertIsDisplayed()

        // A new account starts with what the guest had chosen.
        button("로그인").performClick()
        compose.onNodeWithText("아이디").performTextInput("mina")
        compose.onNodeWithText("비밀번호").performTextInput("pw")
        button("회원가입").performClick()
        waitFor("mina 님")
        assertRainAvoidance("많이")

        // Logging out goes back to the default, logging in brings the choice back.
        button("로그아웃").performClick()
        assertRainAvoidance("보통")
        button("로그인").performClick()
        logIn("mina", "pw")
        waitFor("mina 님")
        assertRainAvoidance("많이")
    }

    @Test
    fun slidingTheRainSettingReordersTheRoutesAlreadyFound() {
        // In the middle (보통) the dry bus route comes first.
        search()
        compose.onNode(hasText("추천 경로") and hasText(bestRoute)).assertExists()

        // All the way to the left the travel time counts most, so the quicker route
        // through the building wins although it has 3 minutes of light rain.
        top("프로필").performClick()
        dragRainSlider(toTheRight = false)
        assertRainAvoidance("아주 조금")
        compose.onNodeWithText("비를 꽤 맞더라도 빠른 경로를 추천합니다.").assertIsDisplayed()
        button("뒤로").performClick()

        // The routes on the screen are in the new order straight away, without a new search.
        top("길찾기").performClick()
        compose.onNode(hasText("추천 경로") and hasText("건물 통과 지름길")).assertExists()
        assertEquals(RainAvoidance.MEDIUM, repository.lastSearch!!.rainAvoidance)

        // A new search with the new setting gives the same order.
        button("뒤로").performClick()
        button("경로 찾기").performScrollTo().performClick()
        compose.waitUntil(WAIT_MILLIS) { repository.lastSearch!!.rainAvoidance == RainAvoidance.VERY_LOW }
        waitFor(bestRoute)
        compose.onNode(hasText("추천 경로") and hasText("건물 통과 지름길")).assertExists()

        // And all the way to the right the dry route comes first again.
        top("프로필").performClick()
        dragRainSlider(toTheRight = true)
        button("뒤로").performClick()
        top("길찾기").performClick()
        compose.onNode(hasText("추천 경로") and hasText(bestRoute)).assertExists()
    }
}
