package com.example.rainroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
    val departure: LocalDateTime? = null,
    val arriveBy: LocalDateTime? = null
)

// "Find a route" at the top: where from, where to, and when. It works without an account.
@Composable
fun SearchScreen(
    // The form is kept by the caller, so what was typed is not lost while
    // another screen (login, results) is open or the panel is hidden.
    form: SearchForm,
    onFormChange: (SearchForm) -> Unit,
    // Looks up places for the text typed so far.
    suggestPlaces: suspend (String) -> List<PlaceSuggestion>,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = LocalFocusManager.current
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Plan your trip", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(
                enabled = form.origin.isNotBlank() || form.destination.isNotBlank(),
                onClick = {
                    focus.clearFocus()
                    onFormChange(form.copy(origin = form.destination, originPoint = form.destinationPoint,
                        destination = form.origin, destinationPoint = form.originPoint))
                }
            ) {
                Icon(painterResource(R.drawable.ic_swap_stops), null, Modifier.size(18.dp))
                Text("Swap stops", Modifier.padding(start = 4.dp))
            }
        }

        PlaceField(
            origin = true,
            text = form.origin,
            picked = form.originPoint != null,
            onTextChange = { onFormChange(form.copy(origin = it, originPoint = null)) },
            onPick = { onFormChange(form.copy(origin = it.name, originPoint = it.point)) },
            suggestPlaces = suggestPlaces
        )
        PlaceField(
            origin = false,
            text = form.destination,
            picked = form.destinationPoint != null,
            onTextChange = { onFormChange(form.copy(destination = it, destinationPoint = null)) },
            onPick = { onFormChange(form.copy(destination = it.name, destinationPoint = it.point)) },
            suggestPlaces = suggestPlaces
        )

        TripTimeField(form.departure, form.arriveBy) { departure, arriveBy ->
            onFormChange(form.copy(departure = departure, arriveBy = arriveBy))
        }

        PrimaryButton(
            text = "Find routes",
            onClick = { focus.clearFocus(); onSearch() },
            enabled = form.origin.isNotBlank() && form.destination.isNotBlank()
        )
    }
}

// A text field for a place. While the user types, the places that match are listed
// under it, and tapping one fills it in.
@Composable
private fun PlaceField(
    origin: Boolean,
    text: String,
    // True when the text is a place that was picked from the list.
    picked: Boolean,
    onTextChange: (String) -> Unit,
    onPick: (PlaceSuggestion) -> Unit,
    suggestPlaces: suspend (String) -> List<PlaceSuggestion>
) {
    var focused by remember { mutableStateOf(false) }
    // Drop the old matches immediately, even during the next query's debounce.
    var suggestions by remember(text, picked, focused) { mutableStateOf(emptyList<PlaceSuggestion>()) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(text, picked, focused) {
        if (!focused || picked || text.isBlank()) {
            return@LaunchedEffect
        }
        // Wait until the user pauses, so not every letter starts a lookup.
        // Typing on cancels this and starts again.
        delay(300)
        suggestions = suggestPlaces(text.trim())
    }

    OutlinedTextField(
        value = if (picked && !focused) remember(text) { PlaceLabels.name(text) } else text,
        onValueChange = onTextChange,
        label = { Text(if (origin) "From" else "To") },
        placeholder = { Text("Station, address, or place") },
        leadingIcon = {
            val color = MaterialTheme.colorScheme.primary
            Box(if (origin) Modifier.size(12.dp).border(2.dp, color, CircleShape)
                else Modifier.size(11.dp).background(color, RoundedCornerShape(3.dp)))
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = if (origin) ImeAction.Next else ImeAction.Done),
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors(),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
    )

    if (suggestions.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(6.dp)) {
                for (place in suggestions) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onPick(place)
                                // Done with this field, like in a map app: the keyboard
                                // closes and the next tap puts the cursor where it lands.
                                focusManager.clearFocus()
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painterResource(R.drawable.ic_directions),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Column {
                            Text(remember(place.name) { PlaceLabels.name(place.name) }, style = MaterialTheme.typography.titleSmall)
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
}

// White text fields with a soft border that turns navy while typing.
@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline
)
