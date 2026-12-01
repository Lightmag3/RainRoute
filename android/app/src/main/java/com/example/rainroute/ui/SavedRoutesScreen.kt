package com.example.rainroute.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.SavedRoute
import java.time.format.DateTimeFormatter
import java.util.Locale

private val savedDate = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

@Composable
fun SavedRoutesScreen(
    owner: String,
    savedRoutes: List<SavedRoute>,
    loading: Boolean,
    error: String?,
    onReload: () -> Unit,
    onOpen: (SavedRoute) -> Unit,
    onRename: (SavedRoute, String) -> Unit,
    onDelete: (SavedRoute) -> Unit,
    onBack: () -> Unit,
    onFindRoute: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The saved route being renamed, or null when the dialog is closed.
    var renaming by rememberSaveable { mutableStateOf<Int?>(null) }
    var configure by rememberSaveable { mutableStateOf<Int?>(null) }
    var newName by rememberSaveable { mutableStateOf("") }
    var menu by rememberSaveable { mutableStateOf<Int?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BackButton(onBack)
            Column(Modifier.weight(1f)) {
                StageLabel("YOUR LIBRARY")
                Text("Saved routes", style = MaterialTheme.typography.headlineSmall)
            }
            Text("${savedRoutes.size} ${if (savedRoutes.size == 1) "trip" else "trips"}", style = MaterialTheme.typography.labelMedium)
        }

        if (loading) LinearProgressIndicator()
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onReload) { Text("Reload library") }
        }
        if (savedRoutes.isEmpty() && !loading && error == null) {
            RouteCard {
                Icon(painterResource(R.drawable.ic_star), null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                Text("No saved routes yet.", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Save an itinerary to open it again or set up a weekday commute.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PrimaryButton("Find a route", onFindRoute, icon = R.drawable.ic_search)
            }
        } else if (savedRoutes.isNotEmpty()) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(savedRoutes, key = { it.id }) { saved ->
                    RouteCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                StageLabel(saved.savedOn?.let { "SAVED  /  ${it.format(savedDate)}" } ?: "SAVED TRIP")
                                Text(saved.name, style = MaterialTheme.typography.titleLarge)
                            }
                            Box {
                                IconButton(onClick = { menu = saved.id }) {
                                    Icon(painterResource(R.drawable.ic_more), "Manage ${saved.name}")
                                }
                                DropdownMenu(expanded = menu == saved.id, onDismissRequest = { menu = null }) {
                                    DropdownMenuItem(text = { Text("Rename") }, onClick = {
                                        menu = null; renaming = saved.id; newName = saved.name
                                    })
                                    DropdownMenuItem(text = { Text("Commute alerts & widget") }, onClick = {
                                        menu = null; configure = saved.id
                                    }, enabled = saved.route.segments.isNotEmpty())
                                    DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, onClick = {
                                        menu = null; deleting = saved.id
                                    })
                                }
                            }
                        }
                        Text(PlaceLabels.journey(saved.request), style = MaterialTheme.typography.bodyMedium)
                        JourneyBar(saved.route)
                        Text("${tripName(saved.route)} · ${routeSummary(saved.route)}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(durationLabel(saved.route.totalMinutes), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                            PrimaryButton("Open itinerary", { onOpen(saved) }, fill = false, compact = true, icon = R.drawable.ic_list)
                        }
                    }
                }
                // Under the list: where the rain numbers come from.
                item { TonalButton("Find a new route", onFindRoute, icon = R.drawable.ic_search) }
                savedRoutes.mapNotNull { it.route.rainSource }.distinct().forEach { item { RainCredit(it) } }
            }
        }
    }

    savedRoutes.find { it.id == configure }?.let { CommuteDialog(owner, it, onDismiss = { configure = null }) }
    savedRoutes.find { it.id == deleting }?.let { saved ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete saved route?") },
            text = { Text("“${saved.name}” will be removed from this phone, along with any commute alerts linked to it.") },
            confirmButton = { TextButton(onClick = { deleting = null; onDelete(saved) }) {
                Text("Delete route", color = MaterialTheme.colorScheme.error)
            } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep route") } })
    }
    val current = savedRoutes.find { it.id == renaming }
    if (current != null) {
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename route") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(current, newName.trim())
                        renaming = null
                    },
                    enabled = newName.isNotBlank()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
