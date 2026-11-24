package com.example.rainroute.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import java.time.format.DateTimeFormatter

// One route, step by step. While it is open it is also drawn on the map, each part
// in the colour of its dot here.
@Composable
fun RouteDetailScreen(
    route: Route,
    // False for a guest: saved routes belong to an account.
    canSave: Boolean,
    onSave: (String) -> Unit,
    onLogin: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var saveName by remember(route.id) { mutableStateOf(route.name) }

    // Everything scrolls together, because the panel leaves room for the map.
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // No title: a name such as "버스 → 버스" says less than the steps below it.
        item { ScreenHeader(null, onBack) }
        item { Text(routeSummary(route)) }
        // The time spent under a roof, which the rain count leaves out.
        val coveredMinutes = route.segments.filter { it.covered }.sumOf { it.minutes }
        if (coveredMinutes > 0) {
            item {
                Text(
                    "지붕 있는 길 ${durationLabel(coveredMinutes)} (이 동안은 비를 맞지 않습니다)",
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

        items(route.segments) { segment ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("●", color = segmentColor(segment))
                    Column {
                        Text("${segmentLabel(segment.type)} · ${durationLabel(segment.minutes)}")
                        Text(segment.description)
                        if (segment.covered) {
                            Text(coveredLabel(segment), color = MaterialTheme.colorScheme.primary)
                        }
                        if (segment.rainMinutes != null && segment.rainMinutes > 0) {
                            // How long, and how heavy at worst.
                            val peak = segment.peakRainRate
                            val heavy = if (peak == null) "" else " · ${rainIntensityLabel(peak)} (최대 ${rainRateLabel(peak)})"
                            Text("비 맞는 시간: ${durationLabel(segment.rainMinutes)}$heavy", color = RAIN_COLOR)
                        }
                    }
                }
            }
        }

        val rainSource = route.rainSource
        if (rainSource != null) {
            item { RainCredit(rainSource) }
        }
        if (coveredMinutes > 0) {
            item {
                // The covered walkways come partly from OpenStreetMap, which asks to be named.
                Text(
                    "지붕 있는 길 정보: 카카오, © OpenStreetMap 기여자",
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
                        label = { Text("저장할 이름") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onSave(saveName) },
                        enabled = saveName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("경로 저장")
                    }
                }
            } else {
                OutlinedButton(onClick = onLogin, modifier = Modifier.fillMaxWidth()) {
                    Text("로그인하고 이 경로 저장")
                }
            }
        }
    }
}

// "지붕 있음" with what matters about it: until when a building on the way is open (it is
// only offered when that is known), otherwise how long the step stays dry.
private fun coveredLabel(segment: RouteSegment): String {
    val hours = segment.openingHours
    return when {
        segment.indoorShortcut && hours != null && hours.allDay -> "지붕 있음 · 24시간 열림"
        segment.indoorShortcut && hours != null ->
            "지붕 있음 · ${hours.closes.format(DateTimeFormatter.ofPattern("HH:mm"))}까지 열림"
        else -> "지붕 있음 · 비 안 맞는 시간 ${durationLabel(segment.minutes)}"
    }
}

// What the colours of the route on the map mean.
@Composable
private fun MapLegend() {
    val entries = listOf(
        "지하철" to SUBWAY_COLOR,
        "버스" to BUS_COLOR,
        "도보" to WALK_COLOR,
        "실내·지붕" to INDOOR_COLOR,
        "비 맞는 구간" to RAIN_COLOR
    )
    Text(
        buildAnnotatedString {
            entries.forEachIndexed { index, (label, color) ->
                if (index > 0) append("   ")
                withStyle(SpanStyle(color = color)) { append("●") }
                append(" $label")
            }
        },
        style = MaterialTheme.typography.bodySmall
    )
}
