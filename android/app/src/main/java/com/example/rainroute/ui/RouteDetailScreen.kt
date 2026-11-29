package com.example.rainroute.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Route
import com.example.rainroute.R
import com.example.rainroute.data.Exposure
import com.example.rainroute.data.rain.RainRouteException
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.distance
import java.time.format.DateTimeFormatter
import java.time.LocalDateTime
import kotlin.math.roundToInt

// One route, step by step. While it is open it is also drawn on the map, each part
// in the colour of its dot here.
@Composable
fun RouteDetailScreen(
    route: Route,
    request: SearchRequest,
    departure: LocalDateTime?,
    saved: Boolean,
    onSave: () -> Unit,
    repository: RainRouteRepository,
    travelStarted: Long?,
    otherTripActive: Boolean,
    onStart: () -> Unit,
    onEnd: () -> Unit,
    arrival: LocalDateTime?,
    modifier: Modifier = Modifier
) {
    val list = rememberLazyListState()
    var showLegend by rememberSaveable(route.id) { mutableStateOf(false) }
    var refresh by remember(route, travelStarted) { mutableIntStateOf(0) }
    var check by remember(route, travelStarted, refresh) { mutableStateOf<Exposure?>(null) }
    var checkError by remember(route, travelStarted, refresh) { mutableStateOf<String?>(null) }
    LaunchedEffect(route, travelStarted, refresh) {
        if (travelStarted != null) {
            list.scrollToItem(0)
            val elapsed = (android.os.SystemClock.elapsedRealtime() - travelStarted).coerceAtLeast(0L) / 60000.0
            try { check = repository.exposure(route.segments, elapsedMinutes = elapsed) }
            catch (e: RainRouteException) { checkError = e.message ?: "Could not recheck rain." }
        }
    }
    val coveredMinutes = route.segments.filter { it.covered }.sumOf { it.minutes }

    Column(modifier = modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("To ${PlaceLabels.stop(request.destination, request.destinationPoint)}", style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val times = departure?.let {
                    "${it.format(tripClock)} → ${(arrival ?: it.plusMinutes(route.totalMinutes.toLong())).format(tripClock)}"
                }
                Text(listOfNotNull(times, tripFacts(route)).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(durationLabel(route.totalMinutes), style = MaterialTheme.typography.headlineSmall)
        }
        LazyColumn(modifier = Modifier.weight(1f), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (travelStarted != null) item { TravelStatus(travelStarted, route.totalMinutes, check, checkError) }
            if (otherTripActive) item { Text("Another trip is in progress. Resume it to recheck rain or end it.",
                style = MaterialTheme.typography.bodyMedium) }
            item { JourneyBar(route) }
            forecastFacts(route).takeIf(String::isNotBlank)?.let { facts ->
                item { Text(facts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (travelStarted == null) item { TipCard(listOfNotNull(rainTip(route), route.note).joinToString("\n")) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Journey steps", style = MaterialTheme.typography.titleMedium)
                        if (coveredMinutes > 0) Text("${durationLabel(coveredMinutes)} under cover",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (route.segments.any { it.path.isNotEmpty() }) TextButton(onClick = { showLegend = !showLegend }) {
                        Text(if (showLegend) "Hide map key" else "Map key")
                    }
                }
                if (showLegend) MapLegend()
            }
            item {
                RouteCard {
                    route.segments.forEachIndexed { index, segment ->
                        StepRow(segment, request, last = index == route.segments.lastIndex)
                    }
                }
            }

            if (route.rainMinutes != null && route.rainTimeline.isNotEmpty()) item { RouteRainGraph(route) }
            val rainSource = route.rainSource
            if (rainSource != null) {
                item { RainCredit(rainSource) }
            }
            if (coveredMinutes > 0) {
                item {
                    // The covered walkways come partly from OpenStreetMap, which asks to be named.
                    Text(
                        "Covered paths: Kakao, © OpenStreetMap contributors",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val shape = RoundedCornerShape(14.dp)
            OutlinedButton(onClick = if (travelStarted == null) onSave else onEnd, enabled = travelStarted != null || !saved,
                shape = shape, modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp)) {
                if (travelStarted == null) Icon(painterResource(R.drawable.ic_star), null, Modifier.size(16.dp))
                Text(if (travelStarted != null) "End trip" else if (saved) "Route saved" else "Save route", Modifier.padding(start = 4.dp))
            }
            Button(onClick = { if (travelStarted == null) onStart() else refresh++ },
                enabled = if (travelStarted == null) otherTripActive || route.segments.isNotEmpty() else check != null || checkError != null,
                shape = shape, modifier = Modifier.weight(1.25f), contentPadding = PaddingValues(12.dp)) {
                Text(if (travelStarted != null) "Recheck rain" else if (otherTripActive) "Resume current trip" else "Start trip")
            }
        }
    }
}

@Composable
internal fun SaveTripDialog(initialName: String, saving: Boolean, error: String?, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Save this trip") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Give it a name to find it in Saved.", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, enabled = !saving,
                colors = fieldColors(), shape = RoundedCornerShape(14.dp), label = { Text("Name for this route") })
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { Button(onClick = { onConfirm(name.trim()) }, enabled = !saving && name.isNotBlank()) {
        Text(if (saving) "Saving…" else "Save")
    } }, dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") } })
}

// One step: a dot in the step's colour and a line down to the next step, then what to do.
@Composable
private fun StepRow(segment: RouteSegment, request: SearchRequest, last: Boolean) {
    val color = segmentColor(segment)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(16.dp)
                .fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            if (!last) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .weight(1f)
                        .background(if (isInRain(segment)) RAIN_COLOR else color.copy(alpha = 0.6f))
                )
            }
        }
        Column(
            modifier = Modifier.padding(bottom = if (last) 0.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val meters = remember(segment.path) { segment.path.zipWithNext(::distance).sum().roundToInt() }
            val length = if (meters > 0 && segment.type in listOf(SegmentType.WALK, SegmentType.INDOOR_WALK)) " / $meters m" else ""
            Text(
                "${stepName(segment)} · ${durationLabel(segment.minutes)}$length",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                remember(segment, request) { PlaceLabels.stepGuidance(segment, request) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (segment.rainMinutes == null) {
                Text(NO_RAIN_INFO, style = MaterialTheme.typography.bodySmall)
            } else if (segment.covered) {
                Text(
                    coveredLabel(segment),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (segment.rainMinutes != null && segment.rainMinutes > 0) {
                // How long, and how heavy at worst.
                val peak = segment.peakRainRate
                val heavy = if (peak == null) "" else " · ${rainKind(peak)} (max ${rainRateLabel(peak)})"
                Text(
                    "In the rain: ${durationLabel(segment.rainMinutes)}$heavy",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

// The note in the tinted card: what the rain on this route means for the traveller.
private fun rainTip(route: Route): String {
    val minutes = route.rainMinutes ?: return NO_RAIN_INFO
    if (minutes == 0) return "No rain expected on this route. Keep your umbrella closed."
    val heavy = rainKind(route.peakRainRate)
    return "You'll be out in the rain for ${durationLabel(minutes)} ($heavy). " +
        "Keep your umbrella open on the steps marked in navy."
}

// "Covered" with what matters about it: until when a building on the way is open (it is
// only offered when that is known), otherwise how long the step stays dry.
private fun coveredLabel(segment: RouteSegment): String {
    val hours = segment.openingHours
    return when {
        segment.indoorShortcut && hours != null && hours.allDay -> "Covered · open 24 hours"
        segment.indoorShortcut && hours != null ->
            "Covered · open until ${hours.closes.format(DateTimeFormatter.ofPattern("HH:mm"))}"
        else -> "Covered · ${durationLabel(segment.minutes)} out of the rain"
    }
}

// What the colours of the route on the map mean.
@Composable
private fun MapLegend() {
    val entries = listOf(
        "Subway" to SUBWAY_COLOR,
        "Bus" to BUS_COLOR,
        "Walk" to WALK_COLOR,
        "Covered" to INDOOR_COLOR,
        "In the rain" to RAIN_COLOR
    )
    Text(
        buildAnnotatedString {
            entries.forEachIndexed { index, (label, color) ->
                if (index > 0) append("   ")
                withStyle(SpanStyle(color = color)) { append("●") }
                append(" $label")
            }
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
