package com.example.rainroute.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import com.example.rainroute.BuildConfig
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.data.rain.RainRouteException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val seoul = ZoneId.of("Asia/Seoul")
private val radarTime = DateTimeFormatter.ofPattern("MMM d, uuuu HH:mm", Locale.ENGLISH).withZone(seoul)

internal fun radarTimeLabel(time: Instant): String = radarTime.format(time)

// The time of a radar picture as the trip times are written: "5:45 PM".
internal fun radarClock(time: Instant): String = time.atZone(seoul).format(tripClock)

// What a radar picture says about the Seoul area as a whole.
internal fun RadarPreview.skyLabel() = when {
    cells.any { it in '1'..'3' } -> "Rain in the Seoul area"
    cells.all { it == '4' } -> "No radar coverage"
    else -> "No rain detected in observed areas"
}

// The radar as the rest of the screen sees it: whether its picture is open, and the
// latest observation (never a forecast frame) for saying what the sky is doing now.
internal class RadarState {
    var open by mutableStateOf(false)
    var observation by mutableStateOf<RadarPreview?>(null)

    // The same rain laid over the map (see RainLayerSource): whether it is on, how many
    // minutes ahead of the observation it shows, and whether it is running through them.
    var onMap by mutableStateOf(false)
    var lead by mutableIntStateOf(0)
    var playing by mutableStateOf(false)
    // The picture for `lead`. While the next one loads, the one before stays.
    var frame by mutableStateOf<RainFrame?>(null)
    var layerError by mutableStateOf<String?>(null)
}

// KMA publishes a new radar picture every five minutes.
private const val RADAR_REFRESH_MILLIS = 5 * 60_000L

private val legend = listOf(
    "No rain" to Color(0xFFE6EDF0),
    "Light" to Color(0xFF72B8EE),
    "Moderate" to Color(0xFF2369B1),
    "Heavy" to Color(0xFFD88427),
    "No data" to Color(0xFF7D8997)
)
private val pixelColors = legend.map { it.second.toArgb() }.toIntArray()

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RadarControl(
    replay: Boolean,
    onReplayChange: (Boolean) -> Unit,
    load: suspend (Boolean, Int) -> RadarPreview,
    modifier: Modifier = Modifier,
    state: RadarState = remember { RadarState() },
) {
    var requestedReplay by remember { mutableStateOf(replay) }
    var sliderMinutes by remember { mutableIntStateOf(0) }
    var leadMinutes by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<RadarPreview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var replayAvailable by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(requestedReplay, leadMinutes, refresh) {
        preview = null
        error = null
        try {
            val frame = load(requestedReplay, leadMinutes)
            preview = frame
            if (leadMinutes == 0) state.observation = frame
            replayAvailable = frame.replayAvailable
            onReplayChange(frame.replay)
        } catch (failure: RainRouteException) {
            // The last observation stays on screen while a newer one is fetched, but not
            // once fetching has failed: an old sky must not pass for the current one.
            if (leadMinutes == 0) state.observation = null
            error = failure.message ?: "Could not load the radar data."
        }
    }
    // Keeps the reading current while the app is open. Not while the picture is being
    // looked at: it would be replaced under the user's eyes.
    LaunchedEffect(state.open) {
        while (!state.open) {
            delay(RADAR_REFRESH_MILLIS)
            if (leadMinutes == 0) refresh++
        }
    }

    val current = state.observation
    val colors = MaterialTheme.colorScheme
    Surface(onClick = { state.open = true }, modifier = modifier,
        color = colors.surfaceContainerLowest, shape = RoundedCornerShape(20.dp), shadowElevation = 2.dp) {
        Row(Modifier.padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // Pulses while the reading is a current observation.
            LiveDot(when {
                current != null -> colors.primary
                error != null -> colors.error
                else -> colors.onSurfaceVariant
            }, pulsing = current != null)
            Text(when {
                state.onMap -> rainLayerLabel(state)
                current != null -> "KMA ${if (current.replay) "replay" else "radar"} · ${radarClock(current.validAt)}"
                error == null -> "Loading radar…"
                else -> "Radar unavailable"
            },
                style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (!state.open) return
    fun close() { state.open = false; sliderMinutes = 0; leadMinutes = 0 }
    Dialog(onDismissRequest = ::close) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Rain radar", style = MaterialTheme.typography.titleLarge)
                Text("Forecast lead: $sliderMinutes min")
                Slider(value = sliderMinutes.toFloat(), onValueChange = { sliderMinutes = it.roundToInt() },
                    onValueChangeFinished = { leadMinutes = sliderMinutes }, valueRange = 0f..120f, steps = 23,
                    modifier = Modifier.semantics { contentDescription = "Forecast lead in minutes" })
                if (BuildConfig.DEBUG) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !requestedReplay,
                            onClick = {
                                onReplayChange(false)
                                requestedReplay = false
                            },
                            label = { Text("Live radar") }
                        )
                        FilterChip(
                            selected = requestedReplay,
                            enabled = replayAvailable != false,
                            onClick = { requestedReplay = true },
                            label = { Text("Replay observation") }
                        )
                    }
                }
                val frame = preview
                val problem = error
                when {
                    frame != null -> RadarObservation(frame)
                    problem != null -> Text(problem, color = MaterialTheme.colorScheme.error)
                    else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Loading observation…", style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                // The same rain over the map, starting at the moment the slider is on.
                val placed = frame?.bounds != null
                // The whole row is the switch.
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(state.onMap, enabled = state.onMap || placed,
                        role = Role.Switch) { on ->
                        state.playing = false
                        state.onMap = on
                        if (on) {
                            state.lead = sliderMinutes
                            close()
                        }
                    }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Show rain on the map", style = MaterialTheme.typography.titleSmall)
                        Text(if (frame != null && !placed) "Not available from this route server."
                            else "Rain areas over the map, with a time slider.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = state.onMap, onCheckedChange = null, enabled = state.onMap || placed)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { refresh++ }, enabled = frame != null || problem != null) {
                        Text(if (problem == null) "Refresh" else "Retry")
                    }
                    TextButton(onClick = ::close) { Text("Close") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RadarObservation(frame: RadarPreview) {
    val image = remember(frame) {
        val pixels = IntArray(frame.cells.length) { pixelColors[frame.cells[it] - '0'] }
        Bitmap.createBitmap(pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val time = radarTimeLabel(frame.validAt)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            "${if (frame.replay) "Replay · " else ""}${if (frame.leadMinutes > 0) "Forecast" else "Observed"} $time KST",
            style = MaterialTheme.typography.bodyMedium,
            color = if (frame.replay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
        Text(frame.skyLabel(), style = MaterialTheme.typography.bodySmall)
        if (frame.replay) Text("Applies to the next route search", style = MaterialTheme.typography.bodySmall)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Seoul area · North ↑", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
        CapsText("500 m cells")
    }
    // The picture in a frame, its cells exactly as sent, with a faint graticule over them.
    val frameShape = RoundedCornerShape(12.dp)
    val rule = MaterialTheme.colorScheme.primary.copy(alpha = .12f)
    Box(Modifier.fillMaxWidth().aspectRatio(frame.width.toFloat() / frame.height).clip(frameShape)
        .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), frameShape)) {
        Image(
            painter = remember(image) { BitmapPainter(image, filterQuality = FilterQuality.None) },
            contentDescription = "Rainfall around Seoul on a 500 m grid",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize().drawWithContent {
                drawContent()
                for (i in 1..3) {
                    drawLine(rule, Offset(size.width * i / 4, 0f), Offset(size.width * i / 4, size.height), 1.dp.toPx())
                    drawLine(rule, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 1.dp.toPx())
                }
            }
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        legend.forEach { (label, color) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Text(
        frame.rainSource,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
