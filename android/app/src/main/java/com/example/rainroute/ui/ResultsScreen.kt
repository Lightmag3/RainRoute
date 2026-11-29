package com.example.rainroute.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.rainroute.R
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
    modifier: Modifier = Modifier
) {
    val routes = remember(state.routes, rainAvoidance) { rankRoutes(state.routes, rainAvoidance) }
    var tuning by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(PlaceLabels.journey(state.request), style = MaterialTheme.typography.titleLarge)
                    Text(if (state.arriveBy != null) "Leave now · ${tripTimeLabel(null, state.arriveBy)}"
                        else tripTimeLabel(state.request.departure, null), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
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
                    item {
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            AssistChip(onClick = { tuning = true }, label = { Text("Rain priority: ${rainAvoidanceLabel(rainAvoidance)}") },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_umbrella), null, Modifier.size(16.dp)) })
                            AssistChip(onClick = onTiming, label = { Text("Departure times") },
                                modifier = Modifier.semantics { contentDescription = "Compare departure times" },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_clock), null, Modifier.size(16.dp)) })
                        }
                        Text(when {
                            routes.isEmpty() -> "Later departures available"
                            routes.all { it.rainMinutes == null } -> "No route rain estimates · fastest first"
                            else -> "${routes.size} ${if (routes.size == 1) "route" else "routes"} · ranked for your rain priority"
                        }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    }
                    itemsIndexed(routes, key = { _, route -> route.id }) { index, route ->
                        RouteResultCard(route, index == 0, routes.first(), state.request.departure ?: state.startedAt) { onSelectRoute(route) }
                    }
                    if (routes.all { it.rainMinutes == null }) routes.firstNotNullOfOrNull { it.note }?.let {
                        item { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                    routes.firstNotNullOfOrNull { it.rainSource }?.let { source -> item { RainCredit(source) } }
                }
            }
        }
    }
    if (tuning) AlertDialog(onDismissRequest = { tuning = false }, title = { Text("Rain priority") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RainLevelButtons(rainAvoidance, {
                onRainAvoidanceChange(it)
                tuning = false
            })
            Text("Changing this reorders your routes without searching again.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = { tuning = false }) { Text("Done") } })
}

// One route: its name and time on the left, the umbrella meter on the right, the
// journey bar and the fare under them.
@Composable
private fun RouteResultCard(route: Route, first: Boolean, leading: Route, departure: LocalDateTime, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = if (first) colors.inverseOnSurface else colors.onSurface
    val muted = if (first) ink.copy(alpha = .9f) else colors.onSurfaceVariant
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = if (first) colors.inverseSurface else colors.surfaceContainerLowest, contentColor = ink,
        border = BorderStroke(1.dp, if (first) colors.primary else colors.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (first) Pill(if (route.rainMinutes == null) "Fastest" else "Recommended")
                Text(tripName(route), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp), tint = ink)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(durationLabel(route.totalMinutes), style = BigNumber)
                    Text(estimatedArrival(departure, route.totalMinutes), style = MaterialTheme.typography.bodySmall,
                        color = muted)
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f).padding(start = 8.dp, top = 2.dp)
                ) {
                    UmbrellaMeter(route, activeColor = if (first) ink else colors.primary,
                        inactiveColor = if (first) ink.copy(alpha = .65f) else colors.onSurfaceVariant)
                    Text(
                        rainAdvice(route),
                        style = MaterialTheme.typography.labelMedium,
                        color = muted,
                        textAlign = TextAlign.End
                    )
                }
            }
            JourneyBar(route)
            if (!first) Text(routeTradeoff(route, leading), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(
                listOfNotNull(tripFacts(route), route.segments.firstNotNullOfOrNull { if (it.indoorShortcut) it.openingHours?.tripLabel() else null },
                    forecastFacts(route).takeIf(String::isNotEmpty)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = muted
            )
        }
    }
}
