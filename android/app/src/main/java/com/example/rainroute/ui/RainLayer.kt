package com.example.rainroute.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.data.rain.RainArea
import com.example.rainroute.data.rain.RainAreas
import com.example.rainroute.data.rain.RainRouteException
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// One radar picture ready for the map: the areas of rain in it as outlines on the ground.
internal class RainFrame(val preview: RadarPreview, val areas: List<RainArea>)

// How far ahead the radar forecast goes, and how far apart its pictures are.
internal const val RAIN_LEAD_MAX = 120
internal const val RAIN_LEAD_STEP = 5
private const val PLAY_MILLIS = 900L

// The colour of an area of rain on the map, by its level in the radar picture (1 light,
// 2 moderate, 3 heavy, 4 no data). Heavier areas lie on top of the lighter ones around them.
internal fun rainAreaColor(level: Int): Color = when (level) {
    1 -> Color(0xFF72B8EE).copy(alpha = .42f)
    2 -> Color(0xFF2369B1).copy(alpha = .5f)
    3 -> Color(0xFFD88427).copy(alpha = .72f)
    else -> Color(0xFF7D8997).copy(alpha = .3f)
}

// The forecast picture that shows a minute of a trip: how many minutes after the radar
// observation that minute is, on the forecast's five-minute steps.
internal fun rainLeadAt(departure: Instant, observed: Instant, minute: Double): Int =
    (((Duration.between(observed, departure).seconds / 60.0 + minute) / RAIN_LEAD_STEP).roundToInt() * RAIN_LEAD_STEP)
        .coerceIn(0, RAIN_LEAD_MAX)

// The other way round: the minute of a trip that a forecast picture shows, or null when the
// trip has not begun by then or is already over.
internal fun tripMinuteAt(departure: Instant, observed: Instant, lead: Int, tripMinutes: Int): Double? =
    (lead - Duration.between(observed, departure).seconds / 60.0).takeIf { it >= 0 && it <= tripMinutes }

// Keeps `state.frame` the picture for `state.lead` while the layer is on, and steps the lead
// forward while it plays. The pictures of one observation are kept, so going back and forth
// (and playing round again) asks the server for each only once.
@Composable
internal fun RainLayerSource(state: RadarState, replay: Boolean, load: suspend (Boolean, Int) -> RadarPreview) {
    val observed = state.observation
    val frames = remember(observed?.observedAt, replay) { mutableMapOf<Int, RainFrame>() }
    LaunchedEffect(state.onMap, state.lead, frames) {
        if (!state.onMap) {
            state.frame = null
            state.playing = false
            state.layerError = null
            return@LaunchedEffect
        }
        val lead = state.lead
        val kept = frames[lead]
        if (kept != null) {
            state.frame = kept
            state.layerError = null
            return@LaunchedEffect
        }
        try {
            // Not for every value a dragged slider passes through.
            if (!state.playing) delay(150)
            val preview = if (lead == 0 && observed != null) observed else load(replay, lead)
            val bounds = preview.bounds
            if (bounds == null) {
                state.frame = null
                state.playing = false
                state.layerError = "This route server does not say where its radar picture lies, so it cannot be drawn on the map."
                return@LaunchedEffect
            }
            val frame = RainFrame(preview, withContext(Dispatchers.Default) {
                RainAreas.of(preview.width, preview.height, preview.cells, bounds)
            })
            frames[lead] = frame
            state.frame = frame
            state.layerError = null
        } catch (failure: RainRouteException) {
            state.playing = false
            state.layerError = failure.message ?: "Could not load the radar data."
        }
    }
    LaunchedEffect(state.playing) {
        while (state.playing) {
            delay(PLAY_MILLIS)
            // Only on from a picture that has arrived, so a slow server is not left behind.
            if (state.frame?.preview?.leadMinutes == state.lead) {
                state.lead = if (state.lead >= RAIN_LEAD_MAX) 0 else state.lead + RAIN_LEAD_STEP
            }
        }
    }
}

// "Rain now · 5:45 PM" or "Rain in 25 min · 6:10 PM", for the picture the layer is set to.
internal fun rainLayerLabel(state: RadarState): String {
    val time = state.observation?.validAt?.plusSeconds(state.lead * 60L)?.let { " · ${radarClock(it)}" }.orEmpty()
    return if (state.lead == 0) "Rain now$time" else "Rain in ${state.lead} min$time"
}

// Over the map while the rain layer is on: which moment it shows, a slider through the two
// hours of forecast, play, and a way to take the layer off again.
@Composable
internal fun RainTimeBar(state: RadarState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val problem = state.layerError
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerLowest, shadowElevation = 3.dp) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { state.playing = !state.playing }, enabled = problem == null) {
                    Icon(painterResource(if (state.playing) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = if (state.playing) "Pause the forecast" else "Play the forecast")
                }
                Column(Modifier.weight(1f)) {
                    Text(rainLayerLabel(state), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(when {
                        problem != null -> problem
                        state.frame?.preview?.leadMinutes != state.lead -> "Loading…"
                        state.lead == 0 -> if (state.frame?.preview?.replay == true) "Replayed radar observation" else "Radar observation"
                        else -> "Radar forecast"
                    }, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (problem != null) colors.error else colors.onSurfaceVariant)
                }
                IconButton(onClick = { state.onMap = false }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Hide rain on the map")
                }
            }
            Slider(value = state.lead.toFloat(), onValueChange = {
                    state.playing = false
                    state.lead = (it / RAIN_LEAD_STEP).roundToInt() * RAIN_LEAD_STEP
                }, valueRange = 0f..RAIN_LEAD_MAX.toFloat(), steps = RAIN_LEAD_MAX / RAIN_LEAD_STEP - 1,
                modifier = Modifier.padding(horizontal = 12.dp).height(32.dp).semantics { contentDescription = "Rain on the map, minutes ahead" })
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                listOf("Light" to 1, "Moderate" to 2, "Heavy" to 3, "No data" to 4).forEach { (name, level) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(rainAreaColor(level).copy(alpha = 1f), RoundedCornerShape(2.dp)))
                        Text(name, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
