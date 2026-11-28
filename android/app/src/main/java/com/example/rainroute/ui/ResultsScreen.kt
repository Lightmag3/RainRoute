package com.example.rainroute.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.ui.theme.BigNumber

// The routes that were found. Tapping one opens it and draws it on the map.
@Composable
fun ResultsScreen(
    request: SearchRequest,
    routes: List<Route>,
    isLoading: Boolean,
    errorMessage: String?,
    // The same setting as the slider on the profile page. Changing it here re-sorts the list.
    rainAvoidance: RainAvoidance,
    onRainAvoidanceChange: (RainAvoidance) -> Unit,
    onSelectRoute: (Route) -> Unit,
    onBack: () -> Unit,
    onTiming: () -> Unit,
    weather: String?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ScreenHeader(PlaceLabels.journey(request), onBack)
        Text(
            listOfNotNull(tripDeparture(request.departure), weather).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 54.dp, bottom = 8.dp)
        )

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        } else if (errorMessage != null) {
            Text(errorMessage, color = MaterialTheme.colorScheme.error)
        } else if (routes.isEmpty()) {
            Text("No routes found.")
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                item {
                    RainLevelButtons(rainAvoidance, onRainAvoidanceChange)
                }
                // When no route could be ranked by rain, the reason is the same for all of them.
                val reason = routes.firstNotNullOfOrNull { it.note }
                if (routes.all { it.rainMinutes == null } && reason != null) {
                    item { Text(reason, style = MaterialTheme.typography.bodySmall) }
                }
                item {
                    TextButton(onClick = onTiming) { Text("Compare departure times") }
                    Text("Tap a route to see it on the map.", style = MaterialTheme.typography.bodySmall)
                }
                itemsIndexed(routes) { index, route ->
                    val recommended = index == 0 && route.rainMinutes != null
                    RouteResultCard(route, recommended, onClick = { onSelectRoute(route) })
                }
                // Under the list: where the rain numbers come from.
                val credit = routes.firstNotNullOfOrNull { it.rainSource }
                if (credit != null) {
                    item { RainCredit(credit) }
                }
            }
        }
    }
}

// One route: its name and time on the left, the umbrella meter on the right, the
// journey bar and the fare under them.
@Composable
private fun RouteResultCard(route: Route, recommended: Boolean, onClick: () -> Unit) {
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
