package com.example.rainroute.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.distance
import java.time.LocalDateTime
import kotlin.math.roundToInt

@Composable
internal fun RouteLegend() {
    Surface(shape = RoundedCornerShape(12.dp), shadowElevation = 2.dp) {
        Column(Modifier.padding(10.dp)) {
            listOf("In the rain" to RAIN_COLOR, "Subway" to SUBWAY_COLOR, "Bus" to BUS_COLOR,
                "Walk" to WALK_COLOR, "Covered path" to INDOOR_COLOR).forEach { (label, color) ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("━", color = color, style = MaterialTheme.typography.labelSmall)
                    Text(label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
internal fun RouteDetailScreen(
    route: Route,
    request: SearchRequest,
    departure: LocalDateTime?,
    canSave: Boolean,
    onSave: (String) -> Unit,
    onLogin: () -> Unit,
    repository: RainRouteRepository,
    travelStarted: Long?,
    onTravelStart: (Long?) -> Unit,
    arrival: LocalDateTime?,
) {
    var naming by rememberSaveable(route.id) { mutableStateOf(false) }
    var saveName by rememberSaveable(route.id) { mutableStateOf(tripName(route)) }
    val colors = MaterialTheme.colorScheme
    val covered = route.segments.filter { it.covered }.sumOf { it.minutes }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(tripName(route), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        val times = departure?.let {
                            "${it.format(tripClock)} → ${(arrival ?: it.plusMinutes(route.totalMinutes.toLong())).format(tripClock)} · "
                        }.orEmpty()
                        Text(times + tripFacts(route), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Text("${route.totalMinutes} min", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            item {
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.primaryContainer) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Umbrella(true)
                        Text(rainAdvice(route, detail = true), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (route.segments.isNotEmpty()) item {
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), shadowElevation = 2.dp) {
                    Column(Modifier.padding(16.dp)) {
                        route.segments.forEachIndexed { index, step ->
                            TimelineStep(step, request, index == 0, index == route.segments.lastIndex)
                        }
                    }
                }
            }
            route.note?.let { item { Text(it, style = MaterialTheme.typography.bodySmall) } }
            if (route.rainMinutes != null && route.rainTimeline.isNotEmpty()) item { RouteRainGraph(route) }
            item { TravelRain(route, travelStarted, onTravelStart, repository) }
            forecastFacts(route).takeIf { it.isNotEmpty() }?.let { item { Text(it, style = MaterialTheme.typography.bodySmall) } }
            if (covered > 0) item {
                Text("$covered min under cover · Covered paths: Kakao, © OpenStreetMap contributors",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            route.rainSource?.let { item { TripCredit(it) } }
        }
        Button(
            onClick = { if (canSave) naming = true else onLogin() },
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).heightIn(min = 50.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(painterResource(R.drawable.ic_star), null, Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text("Save this route")
        }
    }
    if (naming) AlertDialog(
        onDismissRequest = { naming = false },
        title = { Text("Save this route") },
        text = { OutlinedTextField(value = saveName, onValueChange = { saveName = it },
            label = { Text("Route name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(saveName.trim()); naming = false },
            enabled = saveName.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } }
    )
}

@Composable
private fun TimelineStep(step: RouteSegment, request: SearchRequest, first: Boolean, last: Boolean) {
    val color = segmentColor(step)
    val colors = MaterialTheme.colorScheme
    val meters = remember(step.path) { step.path.zipWithNext(::distance).sum().roundToInt() }
    Column(Modifier.fillMaxWidth().drawBehind {
        val dot = Offset(10.dp.toPx(), 10.dp.toPx())
        if (!first) drawLine(colors.outlineVariant, dot.copy(y = 0f), dot, 2.dp.toPx())
        if (!last) drawLine(color, dot, dot.copy(y = size.height), 2.dp.toPx(),
            pathEffect = if ((step.rainMinutes ?: 0) > 0)
                PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null)
        drawCircle(color, 6.dp.toPx(), dot)
        if (step.covered || step.type == SegmentType.INDOOR_WALK) drawCircle(colors.surface, 3.5.dp.toPx(), dot)
    }.padding(start = 32.dp, bottom = if (last) 0.dp else 16.dp)) {
        val length = if (meters > 0 && step.type in listOf(SegmentType.WALK, SegmentType.INDOOR_WALK))
            " / $meters m" else ""
        Text("${stepName(step)} · ${step.minutes} min$length", style = MaterialTheme.typography.titleSmall)
        Text(remember(step.description, request) { PlaceLabels.guidance(step.description, request) },
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        val exposure = when {
            step.rainMinutes == null -> NO_RAIN_INFO
            step.covered -> "Covered · " + (step.openingHours?.tripLabel() ?: "${step.minutes} min out of the rain")
            step.rainMinutes > 0 -> "In the rain: ${step.rainMinutes} min · ${rainKind(step.peakRainRate)}" +
                (step.peakRainRate?.let { " (max ${rainRateLabel(it)})" } ?: "")
            step.type in listOf(SegmentType.BUS, SegmentType.SUBWAY, SegmentType.INDOOR_WALK) -> "Indoors, you stay dry"
            else -> null
        }
        exposure?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer) }
    }
}
