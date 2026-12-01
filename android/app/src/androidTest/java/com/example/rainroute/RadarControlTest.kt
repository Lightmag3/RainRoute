package com.example.rainroute

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.data.rain.Point
import com.example.rainroute.data.rain.RadarBounds
import com.example.rainroute.ui.RadarControl
import com.example.rainroute.ui.RadarState
import com.example.rainroute.ui.RainLayerSource
import com.example.rainroute.ui.RainTimeBar
import com.example.rainroute.ui.theme.RainRouteTheme
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RadarControlTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun selectingRecordedRadarShowsTheGridAndAppliesReplayToTheNextSearch() {
        val replay = mutableStateOf(false)
        val instant = Instant.parse("2026-11-18T02:40:00Z")
        compose.setContent {
            RainRouteTheme {
                RadarControl(
                    replay = replay.value,
                    onReplayChange = { replay.value = it },
                    load = { requested, lead ->
                        val observedAt = if (requested) instant else instant.plusSeconds(300)
                        RadarPreview(observedAt, requested, true, 2, 2, "0124",
                            observedAt.plusSeconds(60L * lead), lead, "KMA")
                    }
                )
            }
        }
        compose.onNodeWithText("KMA radar", substring = true).performClick()

        compose.onNodeWithText("Replay observation").performClick()

        compose.onNodeWithContentDescription("Rainfall around Seoul on a 500 m grid").assertIsDisplayed()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        compose.onNodeWithText("Replay · Forecast Nov 18, 2026 12:10 KST").assertIsDisplayed()
        compose.runOnIdle { assertTrue(replay.value) }
    }

    private val instant = Instant.parse("2026-11-18T02:40:00Z")
    private val seoulArea = RadarBounds(Point(37.8, 126.7), Point(37.8, 127.3), Point(37.3, 126.7), Point(37.3, 127.3))

    @Test
    fun theRainGoesOnTheMapAtTheMomentTheSliderIsOnAndRunsThroughTheForecast() {
        val state = RadarState()
        // A little light rain with moderate rain in it, on every picture.
        val load: suspend (Boolean, Int) -> RadarPreview = { replay, lead ->
            RadarPreview(instant, replay, true, 2, 2, "0121", instant.plusSeconds(60L * lead), lead, "KMA", seoulArea)
        }
        compose.setContent {
            RainRouteTheme {
                Column {
                    RadarControl(replay = false, onReplayChange = {}, load = load, state = state)
                    RainLayerSource(state, false, load)
                    if (state.onMap) RainTimeBar(state)
                }
            }
        }
        compose.onNodeWithText("KMA radar", substring = true).performClick()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        compose.onNodeWithText("Show rain on the map").performClick()

        // The picture closes and the map layer takes over, half an hour ahead.
        compose.onNodeWithText("Rain radar").assertDoesNotExist()
        compose.waitUntil(10_000) { state.frame?.preview?.leadMinutes == 30 }
        compose.runOnIdle { assertEquals(listOf(1, 2), state.frame!!.areas.map { it.level }) }
        compose.onAllNodesWithText("Rain in 30 min · 12:10 PM").assertCountEquals(2)   // the radar chip and the time bar
        compose.onNodeWithText("Radar forecast").assertIsDisplayed()

        compose.onNodeWithContentDescription("Play the forecast").performClick()
        compose.waitUntil(20_000) { state.lead >= 40 }
        compose.onNodeWithContentDescription("Pause the forecast").performClick()
        compose.runOnIdle { assertFalse(state.playing) }

        compose.onNodeWithContentDescription("Hide rain on the map").performClick()
        compose.runOnIdle {
            assertFalse(state.onMap)
            assertNull(state.frame)
        }
        compose.onNodeWithText("KMA radar", substring = true).assertIsDisplayed()
    }

    @Test
    fun aPictureTheServerDoesNotPlaceCannotGoOnTheMap() {
        val state = RadarState()
        compose.setContent {
            RainRouteTheme {
                RadarControl(replay = false, onReplayChange = {}, state = state, load = { replay, lead ->
                    RadarPreview(instant, replay, true, 2, 2, "0121", instant.plusSeconds(60L * lead), lead, "KMA")
                })
            }
        }
        compose.onNodeWithText("KMA radar", substring = true).performClick()
        compose.onNodeWithText("Not available from this route server.").assertIsDisplayed()
        compose.onNodeWithText("Show rain on the map").assertIsNotEnabled()
    }
}
