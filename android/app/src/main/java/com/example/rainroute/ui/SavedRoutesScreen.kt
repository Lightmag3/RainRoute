package com.example.rainroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.SavedRoute
import java.time.format.DateTimeFormatter
import java.util.Locale

private val savedDate = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

@Composable
fun SavedRoutesScreen(
    owner: String,
    savedRoutes: List<SavedRoute>,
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

    Column(
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader("Saved routes", onBack)

        if (savedRoutes.isEmpty()) {
            RouteCard {
                Text("No saved routes yet.", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Open a route and tap \"Save route\" to keep it here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onFindRoute) { Text("+ Find a new route") }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(savedRoutes, key = { it.id }) { saved ->
                    RouteCard {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(saved.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                saved.savedOn?.let { Text(it.format(savedDate), style = MaterialTheme.typography.labelSmall) }
                            }
                            Text(
                                PlaceLabels.journey(saved.request),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("${durationLabel(saved.route.totalMinutes)} · ${tripName(saved.route)} · ${routeSummary(saved.route)}",
                            style = MaterialTheme.typography.bodySmall)
                        JourneyBar(saved.route)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val shape = RoundedCornerShape(12.dp)
                            val padding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                            Button(
                                onClick = { onOpen(saved) },
                                shape = shape,
                                contentPadding = padding,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                            ) {
                                Text("Open")
                            }
                            OutlinedButton(
                                onClick = {
                                    renaming = saved.id
                                    newName = saved.name
                                },
                                shape = shape,
                                contentPadding = padding,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                            ) {
                                Text("Rename")
                            }
                            OutlinedButton(
                                onClick = { onDelete(saved) },
                                shape = shape,
                                contentPadding = padding,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                            ) {
                                Text("Delete")
                            }
                        }
                        TextButton(onClick = { configure = saved.id }, enabled = saved.route.segments.isNotEmpty()) {
                            Text("Commute alerts & widget")
                        }
                    }
                }
                // Under the list: where the rain numbers come from.
                item { TextButton(onClick = onFindRoute) { Text("+ Find a new route") } }
                savedRoutes.mapNotNull { it.route.rainSource }.distinct().forEach { item { RainCredit(it) } }
            }
        }
    }

    savedRoutes.find { it.id == configure }?.let { CommuteDialog(owner, it, onDismiss = { configure = null }) }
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
