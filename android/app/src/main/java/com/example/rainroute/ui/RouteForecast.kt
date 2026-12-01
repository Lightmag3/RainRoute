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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.*
import com.example.rainroute.R
import com.example.rainroute.data.rain.RainRouteException
import java.time.LocalDateTime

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
@Composable
internal fun RouteRainGraph(route: Route) {
    RouteCard {
        val samples = route.rainTimeline
        val peak = samples.maxOf { it.rate }
        val duration = maxOf(route.totalMinutes.toDouble(), samples.maxOf { it.minute }, 1.0)
        val trace = MaterialTheme.colorScheme.primary
        val rule = MaterialTheme.colorScheme.outlineVariant
        val caption = MaterialTheme.colorScheme.onSurfaceVariant
        val description = "Rainfall over ${route.totalMinutes} min, peak ${rainRateLabel(peak)}"
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Rain along the route", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            CapsText("Peak ${rainRateLabel(peak)}", color = trace)
        }
        Canvas(Modifier.fillMaxWidth().height(84.dp).semantics { contentDescription = description }) {
            val base = size.height - 1.dp.toPx()
            val ceiling = 6.dp.toPx()
            val dashes = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))
            for (i in 1..3) {
                val y = base - (base - ceiling) * i / 3
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dashes)
            }
            drawLine(rule, Offset(0f, base), Offset(size.width, base), 2.dp.toPx())
            val points = samples.map {
                Offset((it.minute / duration * size.width).toFloat(),
                    (base - it.rate / peak.coerceAtLeast(1.0) * (base - ceiling)).toFloat())
            }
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
        }
        Row {
            Text("0 min", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = caption)
            Text(durationLabel(route.totalMinutes), style = MaterialTheme.typography.labelSmall, color = caption)
        }
    }
}

// The trip under way: time against the plan, the journey bar with a marker where the
// schedule has got to, and the rain still ahead.
@Composable
internal fun TravelStatus(route: Route, elapsed: Long, arrived: Boolean, estimate: Exposure?, error: String?) {
    val colors = MaterialTheme.colorScheme
    val duration = route.totalMinutes
    RouteCard(highlighted = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LiveDot(colors.primary, pulsing = !arrived)
            StageLabel(if (arrived) "PLANNED TIME IS UP" else "ON THE WAY")
        }
        Text("$elapsed min elapsed · ${durationLabel(duration)} planned", style = MaterialTheme.typography.titleMedium)
        if (duration > 0) JourneyBar(route, progress = (elapsed.toFloat() / duration).coerceIn(0f, 1f))
        if (arrived) Text("You should be arriving. End the trip when you are there.", style = MaterialTheme.typography.bodyMedium)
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
            error != null -> Text(error, color = colors.error)
            else -> Text("Checking remaining steps…")
        }
        Text("Based on time since you started, not GPS. Rechecked every 5 min.", style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant)
    }
}
