package com.example.rainroute.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

@Composable
internal fun TripTimeField(departure: LocalDateTime?, arriveBy: LocalDateTime?,
    onChange: (departure: LocalDateTime?, arriveBy: LocalDateTime?) -> Unit) {
    val focus = LocalFocusManager.current
    var editing by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val time = arriveBy ?: departure?.takeIf { it.isAfter(seoulNow()) }
    Surface(
        onClick = { focus.clearFocus(); editing = true },
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLowest, border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = colors.primaryContainer) {
                Icon(painterResource(R.drawable.ic_clock), null, Modifier.padding(9.dp).size(20.dp),
                    tint = colors.onPrimaryContainer)
            }
            Column(Modifier.weight(1f)) {
                val day = time?.let { tripDayLabel(it.toLocalDate()).replaceFirstChar(Char::uppercaseChar) } ?: "Trip time"
                Text("$day · Seoul time", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Text(when {
                    time == null -> "Leave now"
                    arriveBy != null -> "Arrive by ${time.format(tripClock)}"
                    else -> "Leave at ${time.format(tripClock)}"
                }, style = MaterialTheme.typography.titleMedium)
            }
            Text("Change", style = MaterialTheme.typography.labelMedium, color = colors.primary)
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(16.dp), tint = colors.primary)
        }
    }
    if (editing) TripTimeDialog(departure, arriveBy, onDismiss = { editing = false }) { leave, deadline ->
        onChange(leave, deadline)
        editing = false
    }
}

private const val DAYS_AHEAD = 6L
private val shortDay = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)

private fun timeProblem(time: LocalDateTime?, arriving: Boolean, now: LocalDateTime): String? = when {
    arriving && (time == null || !time.isAfter(now)) -> "Choose an arrival time in the future."
    time != null && time.isBefore(now) -> "Choose a future departure or reset to now."
    time != null && time.isAfter(now.plusDays(DAYS_AHEAD)) -> "Choose a time within the next six days."
    else -> null
}

@Composable
private fun TripTimeDialog(departure: LocalDateTime?, arriveBy: LocalDateTime?, onDismiss: () -> Unit,
    onApply: (LocalDateTime?, LocalDateTime?) -> Unit) {
    var now by remember { mutableStateOf(seoulNow()) }
    var arriving by rememberSaveable { mutableStateOf(arriveBy != null) }
    var time by rememberSaveable { mutableStateOf(arriveBy ?: departure?.takeIf { it.isAfter(now) }) }
    val shown = time ?: now
    val earlier = shown.minusMinutes(if (shown.minute % 5 == 0) 5 else (shown.minute % 5).toLong())
    val later = shown.plusMinutes(5L - shown.minute % 5)
    val today = now.toLocalDate()
    val problem = timeProblem(time, arriving, now)
    var choosingClock by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Trip time") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Leave at", "Arrive by").forEachIndexed { index, label ->
                        SegmentedButton(selected = arriving == (index == 1), shape = SegmentedButtonDefaults.itemShape(index, 2),
                            onClick = {
                                arriving = index == 1
                                if (arriving && (time == null || !shown.isAfter(now))) {
                                    time = now.plusHours(1).plusMinutes(((5 - now.minute % 5) % 5).toLong())
                                }
                            }) { Text(label) }
                    }
                }
                Text("Day", style = MaterialTheme.typography.titleSmall)
                val days = rememberLazyListState(
                    initialFirstVisibleItemIndex = ChronoUnit.DAYS.between(today, shown.toLocalDate()).coerceIn(0, DAYS_AHEAD).toInt()
                )
                LazyRow(state = days, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(DAYS_AHEAD.toInt() + 1) { offset ->
                        val day = today.plusDays(offset.toLong())
                        FilterChip(selected = shown.toLocalDate() == day,
                            onClick = { time = day.atTime(shown.toLocalTime()) },
                            label = { Text(when (offset) { 0 -> "Today"; 1 -> "Tomorrow"; else -> day.format(shortDay) }) })
                    }
                }
                Text("Time in Seoul (KST)", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { time = earlier.takeIf { it.isAfter(now) } },
                        enabled = if (arriving) earlier.isAfter(now) else shown.isAfter(now)) {
                        Icon(painterResource(R.drawable.ic_remove), "5 minutes earlier")
                    }
                    OutlinedButton(onClick = { choosingClock = true },
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Choose time of day" }) {
                        Text(shown.format(tripClock), style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = { time = later }, enabled = !later.isAfter(now.plusDays(DAYS_AHEAD))) {
                        Icon(painterResource(R.drawable.ic_add), "5 minutes later")
                    }
                }
                Text(problem ?: if (arriving) "Compare trips leaving now or within 30 minutes that meet this deadline."
                    else "Tap the time to set it directly, or adjust it in five-minute steps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (problem == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                TextButton(onClick = { arriving = false; time = null }, enabled = time != null) { Text("Reset to now") }
            }
        },
        confirmButton = {
            Button(enabled = problem == null, onClick = {
                now = seoulNow()
                if (timeProblem(time, arriving, now) == null) {
                    if (arriving) onApply(null, time) else onApply(time?.takeIf { it.isAfter(now) }, null)
                }
            }) { Text("Apply time") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (choosingClock) {
        val context = LocalContext.current
        DisposableEffect(context) {
            val clock = TimePickerDialog(context, { _, h, m -> time = shown.toLocalDate().atTime(h, m) },
                shown.hour, shown.minute, android.text.format.DateFormat.is24HourFormat(context))
            clock.setOnDismissListener { choosingClock = false }
            clock.show()
            onDispose { clock.setOnDismissListener(null); clock.dismiss() }
        }
    }
}
