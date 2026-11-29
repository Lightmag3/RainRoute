package com.example.rainroute.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.*
import com.example.rainroute.R
import com.example.rainroute.data.rain.RainRouteException
import java.time.LocalDateTime
import android.os.SystemClock
import kotlinx.coroutines.delay

@Composable
internal fun TimingDialog(request: SearchRequest, repository: RainRouteRepository, arriveBy: LocalDateTime?,
    cached: TimingResult?, onDismiss: () -> Unit, onChoose: (TimingOption) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(request, arriveBy, attempt) { mutableStateOf(cached) }
    var error by remember(request, arriveBy, attempt) { mutableStateOf<String?>(null) }
    LaunchedEffect(request, arriveBy, attempt) {
        if (cached != null) return@LaunchedEffect
        try { result = repository.timing(request, arriveBy) }
        catch (failure: RainRouteException) { error = failure.message }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Departure options") }, text = {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val answer = result
            if (arriveBy != null) item { Text(tripTimeLabel(null, arriveBy), style = MaterialTheme.typography.titleSmall) }
            when {
                error != null -> item { Text(error!!, color = MaterialTheme.colorScheme.error) }
                answer == null -> item { CircularProgressIndicator() }
                else -> {
                    if (answer.note != null || answer.options.isEmpty()) item {
                        Text(answer.note ?: "No alternative departure recommended.")
                    }
                    val baseline = answer.routes.firstOrNull()
                    val knownMinutes = (listOfNotNull(baseline?.rainMinutes) + answer.options.mapNotNull { it.route.rainMinutes }).distinct()
                    val barScale = knownMinutes.maxOrNull()?.takeIf { knownMinutes.size > 1 }
                    if (answer.options.isNotEmpty()) item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Time in the rain", style = MaterialTheme.typography.titleMedium)
                            Text(if (barScale == null) "Select a departure to see its steps."
                                else "Shorter bars mean less time in rain. Select a departure to see its steps.",
                                style = MaterialTheme.typography.bodySmall)
                            if (baseline != null) {
                                Text("As planned · ${tripName(baseline)}", style = MaterialTheme.typography.labelLarge)
                                WetMinutes(baseline.rainMinutes, barScale)
                            }
                        }
                    }
                    items(answer.options) { option ->
                        RouteCard(onClick = { onChoose(option) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Leave ${option.departure.format(tripClock)} → ${option.arrival.format(tripClock)}",
                                    Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                            Text(tripName(option.route), style = MaterialTheme.typography.bodyMedium)
                            WetMinutes(option.route.rainMinutes, barScale)
                            option.waits.forEach { Text("Wait ${it.minutes} min · ${PlaceLabels.guidance(it.place, request)}",
                                style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    if (answer.options.isNotEmpty()) {
                        (listOfNotNull(baseline?.rainSource) + answer.options.mapNotNull { it.route.rainSource })
                            .distinct().forEach { source -> item { RainCredit(source) } }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { if (error != null) TextButton(onClick = { attempt++ }) { Text("Retry") } })
}

@Composable
private fun WetMinutes(minutes: Int?, largest: Int?) {
    val colors = MaterialTheme.colorScheme
    Text(exposureLabel(minutes), style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer)
    if (minutes != null && largest != null && largest > 0) Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.primaryContainer)) {
        if (minutes > 0) Box(Modifier.fillMaxWidth(minutes.toFloat() / largest).fillMaxHeight().background(colors.primary, CircleShape))
    }
}

@Composable
internal fun RouteRainGraph(route: Route) {
    RouteCard {
        Text("Rain along the route", style = MaterialTheme.typography.titleSmall)
        val samples = route.rainTimeline
        val peak = samples.maxOf { it.rate }
        val duration = maxOf(route.totalMinutes.toDouble(), samples.maxOf { it.minute }, 1.0)
        val color = MaterialTheme.colorScheme.primary
        val axis = MaterialTheme.colorScheme.outlineVariant
        val description = "Rainfall over ${route.totalMinutes} min, peak ${rainRateLabel(peak)}"
        Canvas(Modifier.fillMaxWidth().height(64.dp).semantics { contentDescription = description }) {
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx())
            var previous: Offset? = null
            samples.forEach {
                val point = Offset((it.minute / duration * size.width).toFloat(),
                    (size.height - it.rate / peak.coerceAtLeast(1.0) * size.height).toFloat())
                previous?.let { from -> drawLine(color, from, point, 2.dp.toPx()) }
                drawCircle(color, 2.dp.toPx(), point)
                previous = point
            }
        }
        Text("0–${route.totalMinutes} min · Peak ${rainRateLabel(peak)}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun TravelStatus(started: Long, duration: Int, estimate: Exposure?, error: String?) {
    val elapsed by produceState(initialValue = 0L, started) {
        while (true) {
            val ms = (SystemClock.elapsedRealtime() - started).coerceAtLeast(0)
            value = ms / 60_000
            delay(60_000 - ms % 60_000)
        }
    }
    RouteCard(highlighted = true) {
        StageLabel("ON THE WAY")
        Text("$elapsed min elapsed · ${durationLabel(duration)} planned", style = MaterialTheme.typography.titleMedium)
        if (duration > 0) LinearProgressIndicator(progress = { (elapsed.toFloat() / duration).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth())
        Text("Rain on your remaining steps", style = MaterialTheme.typography.labelLarge)
        when {
            estimate != null -> {
                Text(exposureLabel(estimate.rainMinutes), style = MaterialTheme.typography.titleLarge)
                estimate.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                estimate.sections.firstOrNull { (it.rainMinutes ?: 0.0) > 0 }?.let {
                    Text("Next wet step: ${it.segmentIndex + 1}, in ${kotlin.math.ceil(it.startsInMinutes).toInt()} min")
                }
                estimate.observedAt?.let { Text("Radar: ${radarTimeLabel(it)} KST", style = MaterialTheme.typography.bodySmall) }
                estimate.rainSource?.let { RainCredit(it) }
            }
            error != null -> Text(error, color = MaterialTheme.colorScheme.error)
            else -> Text("Checking remaining steps…")
        }
        Text("Based on time since you started, not GPS.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
