package com.example.rainroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest

internal enum class AppTab(val label: String, val icon: Int) {
    PLAN("Plan", R.drawable.ic_directions), SAVED("Saved", R.drawable.ic_star), PROFILE("Profile", R.drawable.ic_person)
}

@Composable
internal fun TripNavigation(tab: AppTab, username: String, onSelect: (AppTab) -> Unit) {
    Surface(shadowElevation = 4.dp, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp,
            windowInsets = WindowInsets(0)) {
            AppTab.entries.forEach { item ->
                NavigationBarItem(selected = tab == item, onClick = { onSelect(item) },
                    modifier = Modifier.semantics {
                        if (item == AppTab.PROFILE) stateDescription = if (username.isEmpty()) "Guest" else "Signed in as $username"
                    },
                    icon = {
                        if (item == AppTab.PROFILE && username.isNotEmpty()) {
                            Surface(Modifier.size(24.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(username.take(1).uppercase(), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        } else Icon(painterResource(item.icon), null, Modifier.size(21.dp))
                    },
                    label = { Text(item.label) })
            }
        }
    }
}

@Composable
internal fun MapMasthead(radar: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, shadowElevation = 3.dp) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_umbrella), null, Modifier.size(19.dp))
                Text("RainRoute", style = MaterialTheme.typography.titleSmall)
            }
        }
        Spacer(Modifier.weight(1f))
        radar()
    }
}

@Composable
internal fun StageLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun SheetHeading(step: String, onBack: () -> Unit, onMap: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_chevron_left), "Back", Modifier.size(20.dp)) }
        StageLabel(step, Modifier.weight(1f))
        TextButton(onClick = onMap) {
            Icon(painterResource(R.drawable.ic_map), null, Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("View map", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun TripLanding(last: SearchRequest?, onPlan: () -> Unit, onResume: () -> Unit, onExample: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StageLabel("SEOUL  /  TRIP PLANNER")
        Text("Where are you headed?", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        Text("Compare the journey time and the rain you’ll walk through.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onPlan, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp))
            Text("Find a route", Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(20.dp))
        }
        OutlinedButton(onClick = if (last == null) onExample else onResume, modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Column(Modifier.weight(1f)) {
                Text(if (last == null) "Try an example trip" else "Last search", style = MaterialTheme.typography.labelSmall)
                Text(if (last == null) "Seoul Station → Gangnam Station" else PlaceLabels.journey(last), style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.ic_chevron_right), null)
        }
    }
}

@Composable
internal fun TripDock(route: Route, active: Boolean, onResume: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StageLabel(if (active) "TRIP IN PROGRESS" else "SELECTED TRIP")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("${durationLabel(route.totalMinutes)} · ${tripName(route)}", style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (active) "Open for remaining-trip rain" else rainAdvice(route), style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onResume, shape = RoundedCornerShape(14.dp)) { Text("Show itinerary") }
        }
        if (!active) route.rainSource?.let { RainCredit(it) }
    }
}

@Composable
internal fun PlannerDock(journey: String?, results: Boolean, onResume: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            StageLabel(if (results) "ROUTE OPTIONS" else "TRIP PLANNER")
            Text(journey?.takeIf(String::isNotBlank) ?: "Choose your stops",
                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Button(onClick = onResume, shape = RoundedCornerShape(14.dp)) { Text(if (results) "Show routes" else "Edit trip") }
    }
}
