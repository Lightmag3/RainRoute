package com.example.rainroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.SavedRoute
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun SavedRoutesScreen(
    owner: String,
    savedRoutes: List<SavedRoute>,
    onOpen: (SavedRoute) -> Unit,
    onRename: (SavedRoute, String) -> Unit,
    onDelete: (SavedRoute) -> Unit,
    onBack: () -> Unit,
    onFindRoute: () -> Unit
) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var configure by rememberSaveable { mutableStateOf<Int?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    val actionShape = RoundedCornerShape(12.dp)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BackButton(onBack)
                Column {
                    Text("Saved routes", style = MaterialTheme.typography.titleMedium)
                    Text("${savedRoutes.size} ${if (savedRoutes.size == 1) "route" else "routes"} · stored on this phone",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (savedRoutes.isEmpty()) item { PaperCard { Text("No saved routes yet.") } }
        items(savedRoutes, key = { it.id }) { saved ->
            val edit = editing == saved.id
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), shadowElevation = 2.dp,
                border = if (edit) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (edit) {
                        OutlinedTextField(value = draft, onValueChange = { draft = it }, label = { Text("Route name") },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(saved.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            saved.savedOn?.let { Text(it.format(savedDate), style = MaterialTheme.typography.labelSmall) }
                        }
                        Text(PlaceLabels.journey(saved.request), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("${saved.route.totalMinutes} min  ·  ${tripName(saved.route)}  ·  ${rainAdvice(saved.route)}",
                        style = MaterialTheme.typography.bodyMedium)
                    forecastFacts(saved.route).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (!edit) TextButton(onClick = { configure = saved.id }, enabled = saved.route.segments.isNotEmpty()) {
                        Text("Commute alerts & widget")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(modifier = Modifier.weight(1f), shape = actionShape, enabled = !edit || draft.isNotBlank(),
                            contentPadding = PaddingValues(4.dp), onClick = {
                                if (edit) { onRename(saved, draft.trim()); editing = null } else onOpen(saved)
                            }) { Text(if (edit) "Save name" else "Open") }
                        OutlinedButton(modifier = Modifier.weight(1f), shape = actionShape, contentPadding = PaddingValues(4.dp),
                            onClick = { editing = if (edit) null else saved.id; draft = saved.name }) {
                            Text(if (edit) "Cancel" else "Rename")
                        }
                        if (!edit) OutlinedButton(modifier = Modifier.weight(1f), shape = actionShape,
                            contentPadding = PaddingValues(4.dp), onClick = { onDelete(saved) }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = onFindRoute, modifier = Modifier.fillMaxWidth(), shape = actionShape) { Text("+ Find a new route") }
        }
        savedRoutes.mapNotNull { it.route.rainSource }.distinct().forEach { item { TripCredit(it) } }
        item { Text("An experimental radar-based estimate, not an official KMA forecast.", style = MaterialTheme.typography.bodySmall) }
    }
    savedRoutes.find { it.id == configure }?.let { CommuteDialog(owner, it, onDismiss = { configure = null }) }
}

private val savedDate = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
