package com.example.rainroute.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.TimingResult
import com.example.rainroute.data.rankRoutes
import com.example.rainroute.ui.theme.BigNumber
import java.time.LocalDateTime

internal data class RouteResultsState(
    val request: SearchRequest,
    val startedAt: LocalDateTime,
    val arriveBy: LocalDateTime?,
    val loading: Boolean = true,
    val routes: List<Route> = emptyList(),
    val timing: TimingResult? = null,
    val error: String? = null
)

// The routes that were found. Tapping one opens it and draws it on the map.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ResultsScreen(
    state: RouteResultsState,
    // The same setting as the slider on the profile page. Changing it here re-sorts the list.
    rainAvoidance: RainAvoidance,
    onRainAvoidanceChange: (RainAvoidance) -> Unit,
    listState: LazyListState,
    onSelectRoute: (Route) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onTiming: () -> Unit,
    weather: String?,
    modifier: Modifier = Modifier
) {
    val routes = remember(state.routes, rainAvoidance) { rankRoutes(state.routes, rainAvoidance) }
    Column(
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ScreenHeader(PlaceLabels.journey(state.request), onBack)
        Text(
            listOfNotNull(if (state.arriveBy != null) "Leave now · ${tripTimeLabel(null, state.arriveBy)}"
                else tripTimeLabel(state.request.departure, null), weather).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 54.dp, bottom = 8.dp)
        )

        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)) {
            when {
                state.loading -> item {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp))
                        Text(if (state.arriveBy == null) "Finding routes…" else "Finding routes that arrive on time…")
                    }
                }
                state.error != null || (routes.isEmpty() && state.timing?.options.isNullOrEmpty()) -> item {
                    RouteCard {
                        Text(when {
                            state.error != null -> "Couldn’t load routes"
                            state.arriveBy != null -> "No routes by this time"
                            else -> "No routes found"
                        }, style = MaterialTheme.typography.titleMedium)
                        Text(state.error ?: state.timing?.note ?: if (state.arriveBy != null) "Try a later arrival or different stops."
                            else "Try changing the places or trip time.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.error != null) Button(onClick = onRetry) { Text("Try again") }
                            OutlinedButton(onClick = onBack) { Text("Edit trip") }
                        }
                    }
                }
                else -> {
                    if (routes.isNotEmpty()) item {
                        RainLevelButtons(rainAvoidance, onRainAvoidanceChange)
                    }
                    val reason = routes.firstNotNullOfOrNull { it.note }
                    if (routes.all { it.rainMinutes == null } && reason != null) {
                        item { Text(reason, style = MaterialTheme.typography.bodySmall) }
                    }
                    item {
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            Text(when (routes.size) { 0 -> "Departure options"; 1 -> "1 route"; else -> "${routes.size} routes" },
                                Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = onTiming) { Text("Compare departure times") }
                        }
                    }
                    itemsIndexed(routes, key = { _, route -> route.id }) { index, route ->
                        val recommended = index == 0 && route.rainMinutes != null
                        RouteResultCard(route, recommended, state.request.departure ?: state.startedAt) { onSelectRoute(route) }
                    }
                    routes.firstNotNullOfOrNull { it.rainSource }?.let { source -> item { RainCredit(source) } }
                }
            }
        }
    }
}

// One route: its name and time on the left, the umbrella meter on the right, the
// journey bar and the fare under them.
@Composable
private fun RouteResultCard(route: Route, recommended: Boolean, departure: LocalDateTime, onClick: () -> Unit) {
    RouteCard(highlighted = recommended, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (recommended) {
                    Pill("Recommended", modifier = Modifier.padding(bottom = 4.dp))
                }
                Text(
                    tripName(route),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(durationLabel(route.totalMinutes), style = BigNumber)
                Text(estimatedArrival(departure, route.totalMinutes), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).padding(start = 8.dp, top = 2.dp)
            ) {
                UmbrellaMeter(route)
                Text(
                    rainAdvice(route),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (route.rainMinutes == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.End
                )
            }
        }
        JourneyBar(route)
        Text(
            listOfNotNull(tripFacts(route), route.segments.firstNotNullOfOrNull { if (it.indoorShortcut) it.openingHours?.tripLabel() else null },
                forecastFacts(route).takeIf(String::isNotEmpty)).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
