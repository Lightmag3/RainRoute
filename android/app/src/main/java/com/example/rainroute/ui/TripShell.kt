package com.example.rainroute.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest

internal enum class AppTab(val label: String, val icon: Int) {
    PLAN("Plan", R.drawable.ic_directions), SAVED("Saved", R.drawable.ic_star), PROFILE("Profile", R.drawable.ic_person)
}

// The three destinations in a low bar. The tint behind the open one's icon moves over
// when another is chosen.
@Composable
internal fun TripNavigation(tab: AppTab, username: String, onSelect: (AppTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shadowElevation = 4.dp, color = colors.surfaceContainerLowest) {
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            AppTab.entries.forEach { item ->
                val selected = tab == item
                val wash by animateColorAsState(if (selected) colors.primaryContainer else Color.Transparent, label = "tab")
                val ink = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                Column(
                    Modifier.weight(1f).heightIn(min = 64.dp)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(item) })
                        .semantics {
                            if (item == AppTab.PROFILE) stateDescription = if (username.isEmpty()) "Guest" else "Signed in as $username"
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    Box(Modifier.size(width = 56.dp, height = 28.dp).background(wash, CircleShape), contentAlignment = Alignment.Center) {
                        if (item == AppTab.PROFILE && username.isNotEmpty()) {
                            Surface(Modifier.size(22.dp), shape = CircleShape, color = colors.primary) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(username.take(1).uppercase(), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        } else Icon(painterResource(item.icon), null, Modifier.size(21.dp), tint = ink)
                    }
                    Text(item.label, style = MaterialTheme.typography.labelMedium, color = ink,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                }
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

// A sheet can be pulled by this: down to the map, up to open (see RainRouteApp). It
// widens and turns navy while a finger has hold of it.
@Composable
internal fun SheetHandle(held: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val width by animateDpAsState(if (held) 52.dp else 36.dp, label = "handle")
    val color by animateColorAsState(if (held) colors.primary else colors.outline, label = "handleColor")
    Box(modifier.fillMaxWidth().height(20.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = width, height = 4.dp).background(color, CircleShape))
    }
}

// Where the user is on the way from two stops to a trip: the stage in words, and under it
// a track of three that fills as they go.
@Composable
internal fun SheetHeading(step: String, stage: Int, onBack: () -> Unit, onMap: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_chevron_left), "Back", Modifier.size(20.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            StageLabel(step)
            Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { index ->
                    val fill by animateColorAsState(if (index <= stage) colors.primary else colors.outlineVariant, label = "stage")
                    Box(Modifier.size(width = 24.dp, height = 3.dp).background(fill, CircleShape))
                }
            }
        }
        TonalButton("View map", onMap, icon = R.drawable.ic_map)
    }
}

// What the radar shows right now, in a line that opens the radar.
@Composable
private fun LiveConditions(radar: RadarPreview, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = ActionShape,
        color = colors.surfaceContainerLowest, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            LiveDot(colors.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CapsText("${if (radar.replay) "Radar replay" else "Live radar"} · ${radarClock(radar.validAt)}")
                Text(radar.skyLabel(), style = MaterialTheme.typography.bodyMedium)
            }
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TripLanding(last: SearchRequest?, radar: RadarPreview?, onRadar: () -> Unit, onPlan: () -> Unit,
    onResume: () -> Unit, onExample: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StageLabel("SEOUL  /  TRIP PLANNER")
        Text("Where are you headed?", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        Text("Compare the journey time and the rain you’ll walk through.",
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        if (radar != null) LiveConditions(radar, onRadar)
        ActionButton(onClick = onPlan, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp))
            Text("Find a route", Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(20.dp))
        }
        Surface(onClick = if (last == null) onExample else onResume, modifier = Modifier.fillMaxWidth(), shape = ActionShape,
            color = colors.surfaceContainerLowest, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(if (last == null) R.drawable.ic_directions else R.drawable.ic_clock), null,
                    Modifier.size(18.dp), tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(if (last == null) "Try an example trip" else "Last search", style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant)
                    Text(if (last == null) "Seoul Station → Gangnam Station" else PlaceLabels.journey(last),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            }
        }
        // How the planner works, as its three working figures.
        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("500 m radar grid", "2 h forecast", "Minute-by-minute").forEach { FactChip(it) }
            }
        }
    }
}

@Composable
internal fun TripDock(route: Route, active: Boolean, onResume: () -> Unit,
    // Under way and followed: how far along the plan the traveller is (0 to 1), and whether by position.
    progress: Float? = null, located: Boolean = false) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (active) LiveDot(MaterialTheme.colorScheme.primary)
            StageLabel(if (active) "TRIP IN PROGRESS" else "SELECTED TRIP")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("${durationLabel(route.totalMinutes)} · ${tripName(route)}", style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(when {
                    !active -> rainAdvice(route)
                    progress != null -> {
                        val left = kotlin.math.ceil((1f - progress) * route.totalMinutes).toInt().coerceAtLeast(0)
                        "${durationLabel(left)} to go · ${if (located) "live position" else "by the clock"}"
                    }
                    else -> "Open for remaining-trip rain"
                }, style = MaterialTheme.typography.bodySmall)
            }
            PrimaryButton("Show itinerary", onResume, fill = false, compact = true, icon = R.drawable.ic_list)
        }
        JourneyBar(route, progress = progress.takeIf { active })
        if (!active) route.rainSource?.let { RainCredit(it) }
    }
}

@Composable
internal fun PlannerDock(journey: String?, results: Boolean, onResume: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            StageLabel(if (results) "ROUTE OPTIONS" else "TRIP PLANNER")
            Text(journey?.takeIf(String::isNotBlank) ?: "Choose your stops",
                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        PrimaryButton(if (results) "Show routes" else "Edit trip", onResume, fill = false, compact = true,
            icon = if (results) R.drawable.ic_list else R.drawable.ic_edit)
    }
}
