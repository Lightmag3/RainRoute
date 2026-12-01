package com.example.rainroute.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.Exposure
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.RainRouteException
import com.example.rainroute.data.rain.distance
import com.example.rainroute.travel.Locating
import com.example.rainroute.travel.RouteLine
import com.example.rainroute.travel.TripFix
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// Where a step stands while the trip is under way, by the clock.
private enum class StepStage { NONE, DONE, NOW, AHEAD }

// While a trip is under way its rain is checked again by itself this often.
private const val RECHECK_MILLIS = 5 * 60_000L

// One route, step by step. While it is open it is also drawn on the map, each part
// in the colour of its dot here.
@Composable
internal fun RouteDetailScreen(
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
    modifier: Modifier = Modifier,
    // Where the traveller is taken to be. Null while the trip only knows when it started.
    fix: TripFix? = null,
    locating: Locating = Locating.OFF,
    onAllowLocation: (() -> Unit)? = null,
    // Null where the stand-in traveller is not offered.
    demoWalk: Boolean? = null,
    onDemoWalk: (Boolean) -> Unit = {},
    onFindAgain: (() -> Unit)? = null,
    // The minute of the trip picked on the rain graph, shown on the map as well.
    scrub: Double? = null,
    onScrub: ((Double?) -> Unit)? = null
) {
    val list = rememberLazyListState()
    val line = remember(route) { RouteLine(route) }
    val place by rememberUpdatedState(fix)
    val haptics = LocalHapticFeedback.current
    var showLegend by rememberSaveable(route.id) { mutableStateOf(false) }
    var refresh by remember(route, travelStarted) { mutableIntStateOf(0) }
    var check by remember(route, travelStarted, refresh) { mutableStateOf<Exposure?>(null) }
    var checkError by remember(route, travelStarted, refresh) { mutableStateOf<String?>(null) }
    LaunchedEffect(route, travelStarted, refresh) {
        if (travelStarted != null) {
            // The first check of a trip brings its status into view; a later one, by
            // hand or by itself, leaves the list where the traveller has scrolled it.
            if (refresh == 0) list.scrollToItem(0)
            // How far into the plan the traveller is: by position when it is known, else by the clock.
            val elapsed = place?.let { it.seconds / 60 } ?: ((SystemClock.elapsedRealtime() - travelStarted).coerceAtLeast(0L) / 60000.0)
            try { check = repository.exposure(route.segments, elapsedMinutes = elapsed) }
            catch (e: RainRouteException) { checkError = e.message ?: "Could not recheck rain." }
        }
    }
    // Whole minutes since the trip was started, ticking on the minute.
    val elapsed by produceState(initialValue = 0L, travelStarted) {
        if (travelStarted == null) { value = 0L; return@produceState }
        while (true) {
            val ms = (SystemClock.elapsedRealtime() - travelStarted).coerceAtLeast(0)
            value = ms / 60_000
            delay(60_000 - ms % 60_000)
        }
    }
    val arrived = travelStarted != null && route.totalMinutes > 0 &&
        (fix?.let { it.seconds >= line.totalSeconds - 1 } ?: (elapsed >= route.totalMinutes))
    // The radar moves on while the traveller does, so the answer is fetched again without
    // being asked for, until the planned time is up.
    LaunchedEffect(route, travelStarted, arrived) {
        while (travelStarted != null && !arrived) {
            delay(RECHECK_MILLIS)
            refresh++
        }
    }
    val coveredMinutes = route.segments.filter { it.covered }.sumOf { it.minutes }
    // The step the schedule has reached. Past the last one, every step is done.
    val current = if (travelStarted == null) -1 else fix?.let { line.stepAt(it.seconds) } ?: stepReached(route, elapsed)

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
            if (travelStarted != null) item {
                TravelStatus(route, elapsed, arrived, check, checkError, fix,
                    fix?.takeIf { line.totalSeconds > 0 }?.let { (it.seconds / line.totalSeconds).toFloat() },
                    locating, onAllowLocation, demoWalk, onDemoWalk, onFindAgain)
            }
            if (otherTripActive) item { Text("Another trip is in progress. Resume it to recheck rain or end it.",
                style = MaterialTheme.typography.bodyMedium) }
            // Under way, the bar is part of the status above, with a marker on it.
            if (travelStarted == null) item { JourneyBar(route) }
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
                if (showLegend) MapLegend(route)
            }
            item {
                RouteCard {
                    route.segments.forEachIndexed { index, segment ->
                        StepRow(segment, request, last = index == route.segments.lastIndex, stage = when {
                            travelStarted == null -> StepStage.NONE
                            index < current -> StepStage.DONE
                            index == current -> StepStage.NOW
                            else -> StepStage.AHEAD
                        })
                    }
                }
            }

            if (route.rainMinutes != null && route.rainTimeline.isNotEmpty()) item { RouteRainGraph(route, scrub, onScrub) }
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val checking = travelStarted != null && check == null && checkError == null
            val recheck: () -> Unit = { refresh++ }
            val end = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onEnd() }
            when {
                travelStarted == null -> {
                    SecondaryButton(if (saved) "Route saved" else "Save route", onSave, Modifier.weight(1f), settled = saved,
                        icon = if (saved) R.drawable.ic_star_filled else R.drawable.ic_star)
                    PrimaryButton(if (otherTripActive) "Resume current trip" else "Start trip",
                        onClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onStart() },
                        modifier = Modifier.weight(1.25f), enabled = otherTripActive || route.segments.isNotEmpty(),
                        icon = R.drawable.ic_navigation)
                }
                // Once the planned time is up there is little left to check: ending the trip leads.
                arrived -> {
                    SecondaryButton("Recheck rain", recheck, Modifier.weight(1f), enabled = !checking, icon = R.drawable.ic_refresh)
                    PrimaryButton("End trip", end, Modifier.weight(1.25f), icon = R.drawable.ic_check)
                }
                else -> {
                    SecondaryButton("End trip", end, Modifier.weight(1f), icon = R.drawable.ic_stop)
                    PrimaryButton("Recheck rain", recheck, Modifier.weight(1.25f), enabled = !checking, busy = checking,
                        icon = R.drawable.ic_refresh)
                }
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
    }, confirmButton = { Button(onClick = { onConfirm(name.trim()) }, enabled = !saving && name.isNotBlank(),
        shape = RoundedCornerShape(12.dp)) {
        Text(if (saving) "Saving…" else "Save")
    } }, dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") } })
}

// One step: a node on a rail in the step's colour, then what to do. A ride is a solid
// rail between filled nodes, walking and waiting a dotted one, rain a dashed one. Under
// way, the steps behind fade and the one the schedule has reached is marked.
@Composable
private fun StepRow(segment: RouteSegment, request: SearchRequest, last: Boolean, stage: StepStage) {
    val color = segmentColor(segment)
    val ground = MaterialTheme.colorScheme.surfaceContainerLowest
    val ride = segment.type == SegmentType.BUS || segment.type == SegmentType.SUBWAY
    val wet = isInRain(segment)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .alpha(if (stage == StepStage.DONE) .5f else 1f),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Canvas(Modifier.width(16.dp).fillMaxHeight()) {
            val x = size.width / 2
            val node = Offset(x, 10.dp.toPx())
            if (!last) {
                // Down to the next step's node, across the space between the two rows.
                val end = Offset(x, size.height + 10.dp.toPx() + node.y)
                val rail = 3.dp.toPx()
                when {
                    ride -> drawLine(color, node, end, rail)
                    wet -> drawLine(color, node, end, rail, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
                    else -> drawLine(color.copy(alpha = .75f), node, end, rail, StrokeCap.Round,
                        PathEffect.dashPathEffect(floatArrayOf(.1f, 7.dp.toPx())))
                }
            }
            if (stage == StepStage.NOW) drawCircle(color.copy(alpha = .28f), 10.dp.toPx(), node)
            drawCircle(ground, 7.dp.toPx(), node)
            if (ride) {
                drawCircle(color, 6.dp.toPx(), node)
                drawCircle(ground, 2.dp.toPx(), node)
            } else {
                drawCircle(color, 5.dp.toPx(), node, style = Stroke(2.dp.toPx()))
            }
        }
        Column(
            modifier = Modifier.padding(bottom = if (last) 0.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val meters = remember(segment.path) { segment.path.zipWithNext(::distance).sum().roundToInt() }
            val length = if (meters > 0 && segment.type in listOf(SegmentType.WALK, SegmentType.INDOOR_WALK)) " / $meters m" else ""
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${stepName(segment)} · ${durationLabel(segment.minutes)}$length",
                    style = MaterialTheme.typography.titleSmall
                )
                if (stage == StepStage.NOW) Pill("Now")
            }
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

// What the colours of this route on the map mean: only the kinds of step it has.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapLegend(route: Route) {
    val entries = remember(route) {
        route.segments.filter { it.path.size >= 2 }.map { segment ->
            when {
                segment.covered || segment.type == SegmentType.INDOOR_WALK -> "Covered"
                isInRain(segment) -> "In the rain"
                segment.type == SegmentType.SUBWAY -> "Subway"
                segment.type == SegmentType.BUS -> "Bus"
                else -> "Walk"
            } to segmentColor(segment)
        }.distinct()
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        entries.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(width = 16.dp, height = 4.dp).background(color, RoundedCornerShape(2.dp)))
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
