package com.example.rainroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.Route
import kotlin.math.min

@Composable
internal fun ResultsScreen(
    routes: List<Route>,
    avoidance: RainAvoidance,
    onAvoidanceChange: (RainAvoidance) -> Unit,
    isLoading: Boolean,
    errorMessage: String?,
    onTiming: () -> Unit,
    onSelectRoute: (Route) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("How much do you want to avoid rain?", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RainAvoidance.entries.forEach { level ->
                        val selected = level == avoidance
                        Surface(
                            selected = selected, onClick = { onAvoidanceChange(level) },
                            modifier = Modifier.weight(1f), shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(Modifier.heightIn(min = 38.dp), contentAlignment = Alignment.Center) {
                                Text(rainAvoidanceLabel(level), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("Fastest first", "Routes re-sort instantly", "Driest first").forEach {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!isLoading && errorMessage == null && routes.isNotEmpty()) {
                    TextButton(onClick = onTiming) { Text("Compare departure times") }
                }
            }
        }
        when {
            isLoading -> item { CircularProgressIndicator(Modifier.padding(8.dp)) }
            errorMessage != null -> item { Text(errorMessage, color = MaterialTheme.colorScheme.error) }
            routes.isEmpty() -> item { Text("No routes found. Try another origin or destination.") }
            else -> {
                if (routes.all { it.rainMinutes == null }) {
                    routes.firstNotNullOfOrNull { it.note }?.let { item { Text(it, style = MaterialTheme.typography.bodySmall) } }
                }
                itemsIndexed(routes) { index, route ->
                    RouteCard(route, index == 0 && route.rainMinutes != null, onSelectRoute)
                }
                routes.firstNotNullOfOrNull { it.rainSource }?.let { item { TripCredit(it) } }
            }
        }
    }
}

@Composable
private fun RouteCard(route: Route, recommended: Boolean, onSelectRoute: (Route) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { onSelectRoute(route) }, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp), shadowElevation = 2.dp,
        color = if (recommended) colors.surfaceContainerLow else colors.surface,
        border = BorderStroke(1.dp, if (recommended) colors.primary else colors.outlineVariant.copy(alpha = .6f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (recommended) Surface(shape = CircleShape, color = colors.primary) {
                        Text("Recommended", Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall)
                    }
                    Text(tripName(route), style = MaterialTheme.typography.bodyMedium)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val count = umbrellaCount(route.rainMinutes)
                    if (count != null) {
                        Row(Modifier.semantics { contentDescription = "Rain exposure: $count out of 5" },
                            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(5) { Umbrella(it < count) }
                        }
                    }
                    Text(rainAdvice(route), style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
            Text("${route.totalMinutes} min", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            SegmentBar(route)
            val hours = route.segments.firstNotNullOfOrNull { if (it.indoorShortcut) it.openingHours else null }
            Text(listOfNotNull(tripFacts(route), hours?.tripLabel()).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            forecastFacts(route).takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun Umbrella(filled: Boolean) {
    val color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.size(17.dp)) {
        val u = size.minDimension / 20f
        val canopy = Path().apply {
            moveTo(2*u, 10*u)
            cubicTo(2*u, 0f, 18*u, 0f, 18*u, 10*u)
            close()
        }
        drawPath(canopy, color, style = if (filled) Fill else Stroke(1.5f*u))
        val stem = Path().apply {
            moveTo(10*u, 10*u); lineTo(10*u, 14*u)
            cubicTo(10*u, 18*u, 15*u, 18*u, 15*u, 14*u)
        }
        drawPath(stem, color, style = Stroke(1.6f*u, cap = StrokeCap.Round))
    }
}

@Composable
private fun SegmentBar(route: Route) {
    val total = route.segments.sumOf { it.minutes }.takeIf { it > 0 } ?: return
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        var start = 0f
        route.segments.forEach { step ->
            val slot = size.width * step.minutes / total
            val width = (slot - min(3.dp.toPx(), slot * .15f)).coerceAtLeast(0f)
            drawRoundRect(segmentColor(step), Offset(start, 0f), Size(width, size.height), CornerRadius(size.height / 2))
            if ((step.rainMinutes ?: 0) > 0) clipRect(start, 0f, start + width, size.height) {
                var x = start
                while (x < start + width) {
                    drawLine(Color.White.copy(alpha = .6f), Offset(x, size.height), Offset(x + size.height, 0f), 1.dp.toPx())
                    x += 6.dp.toPx()
                }
            }
            start += slot
        }
    }
}

@Composable
internal fun TripCredit(source: String) {
    val label = when (source) {
        "기상청 레이더 자료를 재가공" -> com.example.rainroute.data.RADAR_CREDIT
        "기상청 「레이더 강수량(HSR)」을 RainRoute 팀이 재가공" -> "KMA radar rainfall (HSR), processed by RainRoute"
        "예시 데이터" -> "Sample data"
        else -> source
    }
    Text("Rain data: $label", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
