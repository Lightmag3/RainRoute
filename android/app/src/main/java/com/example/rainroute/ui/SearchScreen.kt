package com.example.rainroute.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.PlaceSuggestion
import com.example.rainroute.data.rain.Point
import kotlinx.coroutines.delay
import java.time.LocalDateTime

// What is filled in on the route search screen.
data class SearchForm(
    val origin: String = "",
    val destination: String = "",
    // Set when the text was picked from the suggestions, so the exact place is known.
    // Typing in the field again clears it.
    val originPoint: Point? = null,
    val destinationPoint: Point? = null,
    // Seoul time. Null means leaving now.
    val departure: LocalDateTime? = null
)

// "길찾기" at the top: where from, where to, and when. It works without an account.
@Composable
fun SearchScreen(
    // The form is kept by the caller, so what was typed is not lost while
    // another screen (login, results) is open or the panel is hidden.
    form: SearchForm,
    onFormChange: (SearchForm) -> Unit,
    // Looks up places for the text typed so far.
    suggestPlaces: suspend (String) -> List<PlaceSuggestion>,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ScreenHeader("Find a route", onBack)
        PaperCard {
            PlaceField(
                label = "From",
                origin = true,
                text = form.origin,
                picked = form.originPoint != null,
                onTextChange = { onFormChange(form.copy(origin = it, originPoint = null)) },
                onPick = { onFormChange(form.copy(origin = it.name, originPoint = it.point)) },
                suggestPlaces = suggestPlaces
            )
            PlaceField(
                label = "To",
                text = form.destination,
                picked = form.destinationPoint != null,
                onTextChange = { onFormChange(form.copy(destination = it, destinationPoint = null)) },
                onPick = { onFormChange(form.copy(destination = it.name, destinationPoint = it.point)) },
                suggestPlaces = suggestPlaces
            )
        }

        PaperCard {
            DepartureTimePicker(
                departure = form.departure,
                onChange = { onFormChange(form.copy(departure = it)) }
            )
        }

        Button(
            onClick = onSearch,
            enabled = form.origin.isNotBlank() && form.destination.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(18.dp))
            Text("Find routes", Modifier.padding(start = 8.dp))
        }
    }
}

// A text field for a place. While the user types, the places that match are listed
// under it, and tapping one fills it in.
@Composable
private fun PlaceField(
    label: String,
    origin: Boolean = false,
    text: String,
    // True when the text is a place that was picked from the list.
    picked: Boolean,
    onTextChange: (String) -> Unit,
    onPick: (PlaceSuggestion) -> Unit,
    suggestPlaces: suspend (String) -> List<PlaceSuggestion>
) {
    var focused by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf(listOf<PlaceSuggestion>()) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(text, picked, focused) {
        if (!focused || picked || text.isBlank()) {
            suggestions = listOf()
            return@LaunchedEffect
        }
        // Wait until the user pauses, so not every letter starts a lookup.
        // Typing on cancels this and starts again.
        delay(300)
        suggestions = suggestPlaces(text.trim())
    }

    OutlinedTextField(
        // Show the label when selected, but edit/search the original place name on focus.
        value = if (picked && !focused) remember(text) { PlaceLabels.name(text) } else text,
        onValueChange = onTextChange,
        label = { Text(label) },
        leadingIcon = { Text("●", color = if (origin) androidx.compose.ui.graphics.Color(0xFF54966E)
            else androidx.compose.ui.graphics.Color(0xFFC15C61)) },
        keyboardOptions = KeyboardOptions(imeAction = if (origin) ImeAction.Next else ImeAction.Done),
        shape = RoundedCornerShape(12.dp),
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
    )

    if (suggestions.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            tonalElevation = 2.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                for (place in suggestions) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onPick(place)
                                // Done with this field, like in a map app: the keyboard
                                // closes and the next tap puts the cursor where it lands.
                                focusManager.clearFocus()
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(remember(place.name) { PlaceLabels.name(place.name) })
                        // An address on its own has nothing to add under it.
                        if (place.address.isNotBlank() && place.address != place.name) {
                            Text(
                                remember(place.address) { PlaceLabels.bilingual(place.address) },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

// When to leave: a day, an hour and a minute, each with an arrow on both sides, and a
// button to go back to "now". Times in the past cannot be chosen.
@Composable
private fun DepartureTimePicker(
    departure: LocalDateTime?,
    onChange: (LocalDateTime?) -> Unit
) {
    val now = seoulNow()
    val latest = now.plusDays(MAX_DAYS_AHEAD)
    // A chosen time that has passed in the meantime counts as "now" again.
    val chosen = departure?.takeIf { it.isAfter(now) }
    // While no time is chosen, the arrows start from the current time.
    val shown = chosen ?: now

    // Going back stops at the current time, which means "leave now".
    fun goTo(time: LocalDateTime) {
        onChange(if (time.isAfter(now)) time else null)
    }

    // The minutes move to the next (or previous) multiple of five.
    val minutesBack = if (shown.minute % 5 == 0) 5L else (shown.minute % 5).toLong()
    val minutesForward = 5L - shown.minute % 5

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The time the arrows show, also while it is simply "now".
            Text(tripDeparture(shown), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { onChange(null) }, enabled = chosen != null) {
                Text("Leave now")
            }
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stepper(
                    text = if (shown.toLocalDate() == now.toLocalDate()) "Today" else "${shown.dayOfMonth}",
                    name = "Day",
                    // There is no day before today.
                    canGoBack = shown.toLocalDate().isAfter(now.toLocalDate()),
                    onBack = { goTo(shown.minusDays(1)) },
                    canGoForward = !shown.plusDays(1).isAfter(latest),
                    onForward = { goTo(shown.plusDays(1)) }
                )
                Stepper(
                    text = "%02d".format(shown.hour),
                    name = "Hour",
                    canGoBack = shown.isAfter(now),
                    onBack = { goTo(shown.minusHours(1)) },
                    canGoForward = !shown.plusHours(1).isAfter(latest),
                    onForward = { goTo(shown.plusHours(1)) }
                )
                Stepper(
                    text = "%02d".format(shown.minute),
                    name = "Minute",
                    canGoBack = shown.isAfter(now),
                    onBack = { goTo(shown.minusMinutes(minutesBack)) },
                    canGoForward = !shown.plusMinutes(minutesForward).isAfter(latest),
                    onForward = { goTo(shown.plusMinutes(minutesForward)) }
                )
            }
        }
        Text("5-minute steps · up to 6 days ahead", style = MaterialTheme.typography.bodySmall)
    }
}

// One part of the time picker: ‹ value ›
@Composable
private fun RowScope.Stepper(
    text: String,
    // Used by screen readers: "날짜 앞당기기", "날짜 늦추기" and so on.
    name: String,
    canGoBack: Boolean,
    onBack: () -> Unit,
    canGoForward: Boolean,
    onForward: () -> Unit
) {
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(name, style = MaterialTheme.typography.labelSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepperArrow(R.drawable.ic_chevron_left, "Previous $name", canGoBack, onBack)
            // On one line; if it ever does not fit, the "…" shows that something is missing.
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            StepperArrow(R.drawable.ic_chevron_right, "Next $name", canGoForward, onForward)
        }
    }
}

@Composable
private fun StepperArrow(icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 24.dp, height = 44.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(icon),
            contentDescription = description,
            // An arrow that cannot be used is shown faded.
            tint = LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.3f)
        )
    }
}

private const val MAX_DAYS_AHEAD = 6L
