package com.example.rainroute.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import com.example.rainroute.R
import androidx.compose.ui.window.Dialog
import com.example.rainroute.BuildConfig
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.data.rain.RainRouteException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val radarTime = DateTimeFormatter.ofPattern("MMM d, uuuu HH:mm", Locale.ENGLISH)
    .withZone(ZoneId.of("Asia/Seoul"))

internal fun radarTimeLabel(time: Instant): String = radarTime.format(time)

private val legend = listOf(
    "No rain" to Color(0xFFE6EDF0),
    "Light" to Color(0xFF72B8EE),
    "Moderate" to Color(0xFF2369B1),
    "Heavy" to Color(0xFFD88427),
    "No data" to Color(0xFF7D8997)
)
private val pixelColors = legend.map { it.second.toArgb() }.toIntArray()

internal fun RadarPreview.weatherLabel(): String {
    val weather = when {
        cells.any { it in '1'..'3' } -> "Rain in the Seoul area"
        cells.all { it == '4' } -> "No radar coverage"
        else -> "No rain detected in observed areas"
    }
    val time = radarTimeLabel(validAt)
    return "$weather · KMA ${if (replay) "replay" else "radar"} $time KST"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RadarControl(
    replay: Boolean,
    onReplayChange: (Boolean) -> Unit,
    load: suspend (Boolean, Int) -> RadarPreview,
    modifier: Modifier = Modifier,
    onObservation: (RadarPreview?) -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    var requestedReplay by remember { mutableStateOf(replay) }
    var sliderMinutes by remember { mutableIntStateOf(0) }
    var leadMinutes by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<RadarPreview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var replayAvailable by remember { mutableStateOf<Boolean?>(null) }
    var observation by remember { mutableStateOf<RadarPreview?>(null) }
    LaunchedEffect(requestedReplay, leadMinutes, refresh) {
        preview = null
        if (leadMinutes == 0) { observation = null; onObservation(null) }
        error = null
        try {
            val frame = load(requestedReplay, leadMinutes)
            preview = frame
            if (leadMinutes == 0) { observation = frame; onObservation(frame) }
            replayAvailable = frame.replayAvailable
            onReplayChange(frame.replay)
        } catch (failure: RainRouteException) {
            error = failure.message ?: "Could not load the radar data."
        }
    }

    val current = observation
    Surface(onClick = { open = true }, modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = RoundedCornerShape(20.dp), shadowElevation = 2.dp) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_drop), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Text(current?.weatherLabel() ?: if (error == null) "Loading radar…" else "Radar unavailable",
                style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (!open) return
    fun close() { open = false; sliderMinutes = 0; leadMinutes = 0 }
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
                    else -> Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp))
                        Text("Loading observation…")
                    }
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
        if (frame.replay) Text("Applies to the next route search", style = MaterialTheme.typography.bodySmall)
    }
    Text("Seoul area · North ↑", style = MaterialTheme.typography.labelMedium)
    Image(
        painter = remember(image) { BitmapPainter(image, filterQuality = FilterQuality.None) },
        contentDescription = "Rainfall around Seoul on a 500 m grid",
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().height(200.dp)
    )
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
