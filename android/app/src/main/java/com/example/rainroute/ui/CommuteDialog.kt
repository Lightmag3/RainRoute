package com.example.rainroute.ui

import android.Manifest
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.rainroute.commute.Commutes
import com.example.rainroute.data.SavedRoute
import java.time.LocalTime

@Composable
internal fun CommuteDialog(owner: String, saved: SavedRoute, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val current = remember(saved.id, owner) { Commutes.plan(context)?.takeIf { it.owner == owner && it.savedId == saved.id } }
    var time by remember { mutableStateOf(current?.time ?: saved.request.departure?.toLocalTime()?.withSecond(0)?.withNano(0)
        ?: LocalTime.of(8, 0)) }
    var notify by remember { mutableStateOf(current?.notify ?: false) }
    var denied by remember { mutableStateOf(false) }
    fun save() {
        Commutes.configure(context, owner, saved, time, notify)
        onDismiss()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else denied = true
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Commute forecast") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Use ${saved.name} for the RainRoute home-screen widget. This replaces any previous commute.")
            OutlinedButton(onClick = {
                TimePickerDialog(context, { _, h, m -> time = LocalTime.of(h, m) }, time.hour, time.minute, true).show()
            }) { Text("Weekday departure: ${time.format(tripClock)} KST") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notify about 20 min before departure", Modifier.weight(1f))
                Switch(checked = notify, onCheckedChange = { notify = it; denied = false })
            }
            if (denied) Text("Allow notifications in Settings, or turn reminders off to use only the widget.",
                color = MaterialTheme.colorScheme.error)
            if (current != null) TextButton(onClick = { Commutes.clear(context); onDismiss() }) { Text("Remove commute") }
        }
    }, confirmButton = { TextButton(onClick = {
        if (notify && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else if (notify && !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) denied = true
        else save()
    }) { Text("Use this commute") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
