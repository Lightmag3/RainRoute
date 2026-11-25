package com.example.rainroute

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.ui.RadarControl
import com.example.rainroute.ui.theme.RainRouteTheme
import java.time.Instant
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
                    load = { requested ->
                        val observedAt = if (requested) instant else instant.plusSeconds(300)
                        RadarPreview(observedAt, requested, true, 2, 2, "0124")
                    }
                )
            }
        }
        compose.onNodeWithText("KMA radar", substring = true).performClick()

        compose.onNodeWithText("Replay observation").performClick()

        compose.onNodeWithContentDescription("Rainfall around Seoul on a 500 m grid").assertIsDisplayed()
        compose.runOnIdle { assertTrue(replay.value) }
    }
}
