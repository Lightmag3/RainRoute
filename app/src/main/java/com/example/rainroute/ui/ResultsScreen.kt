package com.example.rainroute.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest

// The routes that were found. Tapping one opens it and draws it on the map.
@Composable
fun ResultsScreen(
    request: SearchRequest,
    routes: List<Route>,
    isLoading: Boolean,
    errorMessage: String?,
    onSelectRoute: (Route) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ScreenHeader("${request.origin} → ${request.destination}", onBack)
        Text(departureLabel(request.departure))

        if (isLoading) {
            CircularProgressIndicator()
        } else if (errorMessage != null) {
            Text(errorMessage)
        } else if (routes.isEmpty()) {
            Text("경로를 찾지 못했습니다.")
        } else {
            // When no route could be ranked by rain, the reason is the same for all of them.
            val reason = routes.first().note
            if (routes.all { it.rainMinutes == null } && reason != null) {
                Text(reason, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "경로를 누르면 지도에 표시됩니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(routes) { index, route ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectRoute(route) }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (index == 0 && route.rainMinutes != null) {
                                Text("추천 경로", color = MaterialTheme.colorScheme.primary)
                            }
                            Text(route.name)
                            Text(routeSummary(route))
                        }
                    }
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
