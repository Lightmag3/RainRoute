package com.example.rainroute.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.SavedRoute

@Composable
fun SavedRoutesScreen(
    savedRoutes: List<SavedRoute>,
    onOpen: (SavedRoute) -> Unit,
    onRename: (SavedRoute, String) -> Unit,
    onDelete: (SavedRoute) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The saved route being renamed, or null when the dialog is closed.
    var renaming by remember { mutableStateOf<SavedRoute?>(null) }
    var newName by remember { mutableStateOf("") }

    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ScreenHeader("저장한 경로", onBack)

        if (savedRoutes.isEmpty()) {
            Text("저장한 경로가 없습니다.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(savedRoutes) { saved ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(saved.name)
                            Text("${saved.request.origin} → ${saved.request.destination}")
                            Text(routeSummary(saved.route))
                            Row {
                                TextButton(onClick = { onOpen(saved) }) {
                                    Text("열기")
                                }
                                TextButton(onClick = {
                                    renaming = saved
                                    newName = saved.name
                                }) {
                                    Text("이름 변경")
                                }
                                TextButton(onClick = { onDelete(saved) }) {
                                    Text("삭제")
                                }
                            }
                        }
                    }
                }
                // Under the list: where the rain numbers come from.
                val credit = savedRoutes.firstNotNullOfOrNull { it.route.rainSource }
                if (credit != null) {
                    item { RainCredit(credit) }
                }
            }
        }
    }

    val current = renaming
    if (current != null) {
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("경로 이름 변경") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("이름") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(current, newName)
                        renaming = null
                    },
                    enabled = newName.isNotBlank()
                ) {
                    Text("저장")
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) {
                    Text("취소")
                }
            }
        )
    }
}
