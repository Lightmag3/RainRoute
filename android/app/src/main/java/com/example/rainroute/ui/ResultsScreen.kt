package com.example.rainroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.rainroute.R
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.TimingResult
import com.example.rainroute.data.rankRoutes
import com.example.rainroute.ui.theme.BigNumber
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

internal data class RouteResultsState(
    val request: SearchRequest,
    val startedAt: LocalDateTime,
    val arriveBy: LocalDateTime?,
    val loading: Boolean = true,
    val routes: List<Route> = emptyList(),
    val timing: TimingResult? = null,
    val error: String? = null
)

// After this long a "leave now" answer no longer describes leaving now.
private const val STALE_MINUTES = 5L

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
    // Sets off on the recommended route straight from the list. Null when that makes no
    // sense: the search is for a later time, or another trip is under way.
    onStart: ((Route) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val routes = remember(state.routes, rainAvoidance) { rankRoutes(state.routes, rainAvoidance) }
    var tuning by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    // How old the answer is, in whole minutes, counted while the list is on screen.
    val age by produceState(0L, state.startedAt) {
        while (true) {
            value = ChronoUnit.MINUTES.between(state.startedAt, seoulNow()).coerceAtLeast(0)
            delay(20_000)
        }
    }
    val stale = !state.loading && state.request.departure == null && state.arriveBy == null && age >= STALE_MINUTES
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
                        color = colors.onSurfaceVariant)
                }
            }
            when {
                state.loading -> item {
                    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            LiveDot(colors.primary)
                            Text(if (state.arriveBy == null) "Finding routes…" else "Finding routes that arrive on time…",
                                style = MaterialTheme.typography.titleSmall)
                        }
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Checking transit options and the latest radar.", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                        ScanSkeleton()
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
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.error != null) PrimaryButton("Try again", onRetry, fill = false, compact = true,
                                icon = R.drawable.ic_refresh)
                            SecondaryButton("Edit trip", onBack, compact = true, icon = R.drawable.ic_edit)
                        }
                    }
                }
                else -> {
                    item {
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            ControlChip(R.drawable.ic_umbrella, buildAnnotatedString {
                                append("Rain priority: ")
                                withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) {
                                    append(rainAvoidanceLabel(rainAvoidance))
                                }
                            }, onClick = { tuning = true })
                            ControlChip(R.drawable.ic_clock, AnnotatedString("Departure times"), onClick = onTiming,
                                modifier = Modifier.semantics { contentDescription = "Compare departure times" })
                            // Searches again for leaving now; lit once the answer has aged.
                            ControlChip(R.drawable.ic_refresh, null, onClick = onRetry, lit = stale,
                                modifier = Modifier.semantics { contentDescription = "Refresh routes" })
                        }
                        Text(when {
                            routes.isEmpty() -> "Later departures available"
                            routes.all { it.rainMinutes == null } -> "No route rain estimates · fastest first"
                            else -> "${routes.size} ${if (routes.size == 1) "route" else "routes"} · ranked for your rain priority"
                        } + when {
                            stale -> " · found $age min ago"
                            else -> ""
                        }, color = if (stale) colors.primary else colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    }
                    itemsIndexed(routes, key = { _, route -> route.id }) { index, route ->
                        // A route keeps its card when the order changes, and the card moves to its new place.
                        RouteResultCard(route, index == 0, routes.first(), state.request.departure ?: state.startedAt,
                            onStart = onStart?.takeIf { index == 0 && route.segments.isNotEmpty() }?.let { start -> { start(route) } },
                            modifier = Modifier.animateItem()) { onSelectRoute(route) }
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

// A control of the list above it: what it is, and its value in navy. Without text it is
// only its icon; `lit` fills it to ask for attention.
@Composable
private fun ControlChip(icon: Int, text: AnnotatedString?, onClick: () -> Unit, modifier: Modifier = Modifier,
    lit: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(12.dp),
        color = if (lit) colors.primaryContainer else colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (lit) colors.primary else colors.outline)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(16.dp), tint = colors.primary)
            if (text != null) Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

// One route: its name and time on the left, the umbrella meter on the right, the
// journey bar and the fare under them. The recommended one can be started from here.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RouteResultCard(route: Route, first: Boolean, leading: Route, departure: LocalDateTime,
    onStart: (() -> Unit)?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = if (first) colors.inverseOnSurface else colors.onSurface
    val muted = if (first) ink.copy(alpha = .9f) else colors.onSurfaceVariant
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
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
                    Text(durationReading(route.totalMinutes), style = BigNumber)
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompositionLocalProvider(LocalContentColor provides muted) {
                    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (tripFactList(route) + listOfNotNull(route.segments.firstNotNullOfOrNull {
                            if (it.indoorShortcut) it.openingHours?.tripLabel() else null
                        })).forEach { FactChip(it) }
                    }
                }
                // On the navy card the button is the card's colours the other way round.
                if (onStart != null) Button(onClick = onStart, shape = ActionShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.inverseOnSurface, contentColor = colors.inverseSurface),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), modifier = Modifier.heightIn(min = 40.dp)) {
                    Icon(painterResource(R.drawable.ic_navigation), null, Modifier.padding(end = 6.dp).size(16.dp))
                    Text("Start trip", style = MaterialTheme.typography.labelLarge)
                }
            }
            forecastFacts(route).takeIf(String::isNotEmpty)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
    }
}

// "33 min" with the figure large and its unit small, as one reading.
internal fun durationReading(minutes: Int): AnnotatedString = buildAnnotatedString {
    val unit = SpanStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp)
    // The space before a unit is set at the unit's size, so the pair stays together.
    durationLabel(minutes).split(' ').forEachIndexed { index, part ->
        if (index > 0) withStyle(unit) { append(' ') }
        if (part.first().isDigit()) append(part) else withStyle(unit) { append(part) }
    }
}
