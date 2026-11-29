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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.distance
import com.example.rainroute.ui.theme.BigNumber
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
    // False for a guest: saved routes belong to an account.
    canSave: Boolean,
    onSave: (String) -> Unit,
    onLogin: () -> Unit,
    onBack: () -> Unit,
    repository: RainRouteRepository,
    travelStarted: Long?,
    onTravelStart: (Long?) -> Unit,
    arrival: LocalDateTime?,
    modifier: Modifier = Modifier
) {
    var saveName by rememberSaveable(route.id) { mutableStateOf(tripName(route)) }
    // The time spent under a roof, which the rain count leaves out.
    val coveredMinutes = route.segments.filter { it.covered }.sumOf { it.minutes }

    Column(modifier = modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Column(Modifier.weight(1f)) {
                Text(durationLabel(route.totalMinutes), style = BigNumber)
                val times = departure?.let {
                    "${it.format(tripClock)} → ${(arrival ?: it.plusMinutes(route.totalMinutes.toLong())).format(tripClock)}"
                }
                Text(listOfNotNull(times, tripFacts(route)).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { JourneyBar(route) }
            forecastFacts(route).takeIf(String::isNotBlank)?.let { facts ->
                item { Text(facts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            item { TipCard(rainTip(route)) }
            if (coveredMinutes > 0) {
                item {
                    Text(
                        "Covered for ${durationLabel(coveredMinutes)} (no rain during this time)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (route.note != null) {
                item {
                    Text(
                        route.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (route.segments.any { it.path.isNotEmpty() }) {
                item { MapLegend() }
            }

            item {
                RouteCard {
                    route.segments.forEachIndexed { index, segment ->
                        StepRow(segment, request, last = index == route.segments.lastIndex)
                    }
                }
            }

            if (route.rainMinutes != null && route.rainTimeline.isNotEmpty()) item { RouteRainGraph(route) }
            item { TravelRain(route, travelStarted, onTravelStart, repository) }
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

            item {
                if (canSave) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = saveName,
                            onValueChange = { saveName = it },
                            label = { Text("Name for this route") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        PrimaryButton(
                            text = "Save route",
                            onClick = { onSave(saveName.trim()) },
                            enabled = saveName.isNotBlank()
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onLogin,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Text("Log in to save this route", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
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
                remember(segment.description, request) { PlaceLabels.guidance(segment.description, request) },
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
    if (minutes == 0) return "No rain on this route. Keep your umbrella closed."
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
