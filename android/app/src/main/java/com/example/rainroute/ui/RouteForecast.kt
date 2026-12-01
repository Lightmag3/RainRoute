package com.example.rainroute.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.*
import com.example.rainroute.R
import com.example.rainroute.data.rain.RainRouteException
import com.example.rainroute.travel.Locating
import com.example.rainroute.travel.TripFix
import java.time.LocalDateTime
import kotlin.math.ceil
import kotlin.math.roundToInt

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
                answer == null -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Comparing departures…", style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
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

// The rain rate along the trip, minute by minute, as a filled trace on a ruled panel.
// A finger on it picks a minute (`scrub`), which the map shows as a place on the route.
@Composable
internal fun RouteRainGraph(route: Route, scrub: Double? = null, onScrub: ((Double?) -> Unit)? = null) {
    RouteCard {
        val samples = route.rainTimeline
        val peak = samples.maxOf { it.rate }
        val duration = maxOf(route.totalMinutes.toDouble(), samples.maxOf { it.minute }, 1.0)
        val trace = MaterialTheme.colorScheme.primary
        val rule = MaterialTheme.colorScheme.outlineVariant
        val caption = MaterialTheme.colorScheme.onSurfaceVariant
        val cursor = MaterialTheme.colorScheme.onSurface
        val picked = scrub?.coerceIn(0.0, duration)
        val pickedRate = picked?.let { rainRateAt(samples, it) }
        val description = "Rainfall over ${route.totalMinutes} min, peak ${rainRateLabel(peak)}"
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Rain along the route", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            CapsText("Peak ${rainRateLabel(peak)}", color = trace)
        }
        val pick by rememberUpdatedState(onScrub)
        val touch = if (onScrub == null) Modifier else Modifier
            .pointerInput(duration) { detectTapGestures { pick?.invoke((it.x / size.width * duration).coerceIn(0.0, duration)) } }
            .pointerInput(duration) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    pick?.invoke((change.position.x / size.width * duration).coerceIn(0.0, duration))
                }
            }
        Canvas(Modifier.fillMaxWidth().height(84.dp).then(touch).semantics {
            contentDescription = description
            if (picked != null && pickedRate != null) stateDescription = "${picked.roundToInt()} min, ${rainRateLabel(pickedRate)}"
        }) {
            val base = size.height - 1.dp.toPx()
            val ceiling = 6.dp.toPx()
            val dashes = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))
            fun height(rate: Double) = (base - rate / peak.coerceAtLeast(1.0) * (base - ceiling)).toFloat()
            for (i in 1..3) {
                val y = base - (base - ceiling) * i / 3
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dashes)
            }
            drawLine(rule, Offset(0f, base), Offset(size.width, base), 2.dp.toPx())
            val points = samples.map { Offset((it.minute / duration * size.width).toFloat(), height(it.rate)) }
            if (points.size >= 2) {
                val fill = Path().apply {
                    moveTo(points.first().x, base)
                    points.forEach { lineTo(it.x, it.y) }
                    lineTo(points.last().x, base)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(trace.copy(alpha = .3f), Color.Transparent), ceiling, base))
                points.zipWithNext { from, to -> drawLine(trace, from, to, 2.dp.toPx(), StrokeCap.Round) }
            }
            points.forEach { drawCircle(trace, 2.dp.toPx(), it) }
            // The heaviest moment stands out.
            if (peak > 0) samples.indexOfFirst { it.rate == peak }.takeIf { it >= 0 }?.let {
                drawCircle(trace.copy(alpha = .25f), 6.dp.toPx(), points[it])
                drawCircle(trace, 3.dp.toPx(), points[it])
            }
            if (picked != null && pickedRate != null) {
                val x = (picked / duration * size.width).toFloat()
                drawLine(cursor, Offset(x, 0f), Offset(x, base), 1.5.dp.toPx())
                drawCircle(Color.White, 5.5.dp.toPx(), Offset(x, height(pickedRate)))
                drawCircle(SCRUB_COLOR, 4.dp.toPx(), Offset(x, height(pickedRate)))
            }
        }
        Row {
            Text("0 min", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = caption)
            Text(durationLabel(route.totalMinutes), style = MaterialTheme.typography.labelSmall, color = caption)
        }
        if (onScrub != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 32.dp)) {
            if (picked != null && pickedRate != null) {
                Box(Modifier.padding(end = 6.dp).size(9.dp).background(SCRUB_COLOR, CircleShape))
                Text("${picked.roundToInt()} min in · ${if (pickedRate > 0) rainRateLabel(pickedRate) else "no rain"} · marked on the map",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { onScrub(null) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Clear") }
            } else {
                Text("Touch the graph to see that moment on the map.", style = MaterialTheme.typography.bodySmall, color = caption)
            }
        }
    }
}

// The place on the map that goes with the minute picked on the graph.
internal val SCRUB_COLOR = Color(0xFFD88427)

// The rain rate at a minute of the trip, between the two samples around it.
internal fun rainRateAt(samples: List<RainMoment>, minute: Double): Double? {
    if (samples.isEmpty()) return null
    val after = samples.indexOfFirst { it.minute >= minute }
    if (after < 0) return samples.last().rate
    if (after == 0) return samples.first().rate
    val from = samples[after - 1]; val to = samples[after]
    val span = to.minute - from.minute
    return if (span <= 0) to.rate else from.rate + (to.rate - from.rate) * (minute - from.minute) / span
}

// The trip under way: how far it has got against the plan, the journey bar with a marker
// there, and the rain still ahead. `fix` is where the traveller is taken to be; without it
// the trip only knows the time since it started.
@Composable
internal fun TravelStatus(route: Route, elapsed: Long, arrived: Boolean, estimate: Exposure?, error: String?,
    fix: TripFix? = null, progress: Float? = null, locating: Locating = Locating.OFF, onAllowLocation: (() -> Unit)? = null,
    demoWalk: Boolean? = null, onDemoWalk: (Boolean) -> Unit = {}, onFindAgain: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val duration = route.totalMinutes
    val offRoute = fix?.offRoute == true
    RouteCard(highlighted = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LiveDot(if (offRoute) colors.error else colors.primary, pulsing = !arrived)
            StageLabel(when {
                offRoute -> "OFF THE ROUTE"
                arrived -> "PLANNED TIME IS UP"
                else -> "ON THE WAY"
            }, Modifier.weight(1f))
            if (fix != null) CapsText(if (fix.located) "Live position" else "By the clock",
                color = if (fix.located) colors.primary else colors.onSurfaceVariant)
        }
        if (fix == null) {
            Text("$elapsed min elapsed · ${durationLabel(duration)} planned", style = MaterialTheme.typography.titleMedium)
        } else {
            val left = ceil(((1f - (progress ?: 0f)) * duration).toDouble()).toInt().coerceAtLeast(0)
            Text(if (left == 0) "At the end of the plan" else "${durationLabel(left)} to go · arrive ${seoulNow().plusMinutes(left.toLong()).format(tripClock)}",
                style = MaterialTheme.typography.titleMedium)
        }
        if (duration > 0) JourneyBar(route, progress = progress ?: (elapsed.toFloat() / duration).coerceIn(0f, 1f))
        if (offRoute) {
            Text("You are well away from the planned route. The rain below is still for the plan.", style = MaterialTheme.typography.bodyMedium)
            if (onFindAgain != null) SecondaryButton("Find a route from here", onFindAgain, compact = true, icon = R.drawable.ic_search)
        }
        if (arrived) Text("You should be arriving. End the trip when you are there.", style = MaterialTheme.typography.bodyMedium)
        Text("Rain on your remaining steps", style = MaterialTheme.typography.labelLarge)
        when {
            estimate != null -> {
                Text(exposureLabel(estimate.rainMinutes), style = MaterialTheme.typography.titleLarge)
                estimate.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                estimate.sections.firstOrNull { (it.rainMinutes ?: 0.0) > 0 }?.let {
                    Text("Next wet step: ${it.segmentIndex + 1}, in ${ceil(it.startsInMinutes).toInt()} min")
                }
                estimate.observedAt?.let { Text("Radar: ${radarTimeLabel(it)} KST", style = MaterialTheme.typography.bodySmall) }
                estimate.rainSource?.let { RainCredit(it) }
            }
            error != null -> Text(error, color = colors.error)
            else -> Text("Checking remaining steps…")
        }
        val basis = when {
            fix == null -> "Based on time since you started, not GPS. Rechecked every 5 min."
            fix.located -> "Following your position. Rain is rechecked every 5 min, and you are warned before a wet step."
            locating == Locating.OFF -> "Location is off, so this follows the clock."
            locating == Locating.APPROXIMATE -> "Approximate location is too coarse to follow a route, so this follows the clock."
            else -> "No position right now (indoors or underground?). Keeping to the plan from where you were last seen."
        }
        Text(basis, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (fix != null && !fix.located && locating != Locating.PRECISE && onAllowLocation != null) {
            SecondaryButton(if (locating == Locating.OFF) "Allow location" else "Allow precise location", onAllowLocation,
                compact = true, icon = R.drawable.ic_center)
        }
        if (demoWalk != null) TextButton(onClick = { onDemoWalk(!demoWalk) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
            Text(if (demoWalk) "Stop the demo walk" else "Demo: walk this trip at 12× speed")
        }
    }
}
