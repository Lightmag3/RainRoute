package com.example.rainroute.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.*
import com.example.rainroute.data.rain.RainRouteException

@Composable
internal fun TimingDialog(request: SearchRequest, repository: RainRouteRepository, onDismiss: () -> Unit,
    onChoose: (TimingOption) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(request, attempt) { mutableStateOf<TimingResult?>(null) }
    var error by remember(request, attempt) { mutableStateOf<String?>(null) }
    LaunchedEffect(request, attempt) {
        try { result = repository.timing(request) }
        catch (failure: RainRouteException) { error = failure.message }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Departure recommendations") }, text = {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val answer = result
            when {
                error != null -> item { Text(error!!, color = MaterialTheme.colorScheme.error) }
                answer == null -> item { CircularProgressIndicator() }
                else -> {
                    if (answer.note != null || answer.options.isEmpty()) item {
                        Text(answer.note ?: "No alternative departure recommended.")
                    }
                    items(answer.options) { option ->
                        OutlinedButton(onClick = { onChoose(option) }, modifier = Modifier.fillMaxWidth()) {
                            Column {
                                Text("Leave ${option.departure.format(tripClock)} → ${option.arrival.format(tripClock)}")
                                Text("${tripName(option.route)} · ${exposureLabel(option.route.rainMinutes)}")
                                option.waits.forEach { Text("Wait ${it.minutes} min · ${PlaceLabels.guidance(it.place, request)}") }
                            }
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { if (error != null) TextButton(onClick = { attempt++ }) { Text("Retry") } })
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
internal fun TravelRain(route: Route, started: Long?, onStart: (Long?) -> Unit, repository: RainRouteRepository) {
    var refresh by remember { mutableIntStateOf(0) }
    var result by remember(route, started, refresh) { mutableStateOf<Exposure?>(null) }
    var error by remember(route, started, refresh) { mutableStateOf<String?>(null) }
    LaunchedEffect(route, started, refresh) {
        if (started != null) {
            val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L) / 60000.0
            try { result = repository.exposure(route.segments, elapsedMinutes = elapsed) }
            catch (failure: RainRouteException) { error = failure.message }
        }
    }
    RouteCard {
        Text("Rain during travel", style = MaterialTheme.typography.titleSmall)
        if (started == null) {
            Text("Start when you leave to check rain on the remaining steps.")
            OutlinedButton(onClick = { onStart(SystemClock.elapsedRealtime()) }, enabled = route.segments.isNotEmpty()) {
                Text("Start trip")
            }
        } else {
            val estimate = result
            when {
                estimate != null -> {
                    Text(exposureLabel(estimate.rainMinutes))
                    estimate.note?.let { Text(it) }
                    estimate.observedAt?.let { Text("Radar: ${radarTimeLabel(it)} KST") }
                    estimate.sections.firstOrNull { (it.rainMinutes ?: 0.0) > 0 }?.let {
                        Text("Next wet step: ${it.segmentIndex + 1}, in ${kotlin.math.ceil(it.startsInMinutes).toInt()} min")
                    }
                    estimate.rainSource?.let { RainCredit(it) }
                }
                error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                else -> Text("Checking remaining steps…")
            }
            Row {
                TextButton(onClick = { refresh++ }, enabled = result != null || error != null) { Text("Recheck rain") }
                TextButton(onClick = { onStart(null) }) { Text("End trip") }
            }
        }
    }
}
