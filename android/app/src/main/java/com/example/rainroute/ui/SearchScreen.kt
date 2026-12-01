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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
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
    val haptics = LocalHapticFeedback.current
    val fromField = remember { FocusRequester() }
    val toField = remember { FocusRequester() }
    val ready = form.origin.isNotBlank() && form.destination.isNotBlank()
    fun submit() {
        when {
            form.origin.isBlank() -> fromField.requestFocus()
            form.destination.isBlank() -> toField.requestFocus()
            else -> { focus.clearFocus(); onSearch() }
        }
    }
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your trip", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TonalButton("Swap stops", icon = R.drawable.ic_swap_stops,
                    enabled = form.origin.isNotBlank() || form.destination.isNotBlank(),
                    onClick = {
                        focus.clearFocus()
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFormChange(form.copy(origin = form.destination, originPoint = form.destinationPoint,
                            destination = form.origin, destinationPoint = form.originPoint))
                    })
            }

            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column {
                    PlaceField(true, form.origin, form.originPoint != null,
                        onTextChange = { onFormChange(form.copy(origin = it, originPoint = null)) },
                        onPick = {
                            onFormChange(form.copy(origin = it.name, originPoint = it.point))
                            if (form.destination.isBlank()) toField.requestFocus() else focus.clearFocus()
                        }, suggestPlaces = suggestPlaces, modifier = Modifier.focusRequester(fromField))
                    HorizontalDivider(Modifier.padding(start = 48.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    PlaceField(false, form.destination, form.destinationPoint != null,
                        onTextChange = { onFormChange(form.copy(destination = it, destinationPoint = null)) },
                        onPick = {
                            onFormChange(form.copy(destination = it.name, destinationPoint = it.point))
                            if (form.origin.isBlank()) fromField.requestFocus() else focus.clearFocus()
                        }, suggestPlaces = suggestPlaces, modifier = Modifier.focusRequester(toField), onSearch = ::submit)
                }
            }

            TripTimeField(form.departure, form.arriveBy) { departure, arriveBy ->
                onFormChange(form.copy(departure = departure, arriveBy = arriveBy))
            }

        }
        PrimaryButton("Find routes", ::submit, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), enabled = ready,
            icon = R.drawable.ic_search)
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
    suggestPlaces: suspend (String) -> List<PlaceSuggestion>,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    // Drop the old matches immediately, even during the next query's debounce.
    var suggestions by remember(text, picked, focused) { mutableStateOf(emptyList<PlaceSuggestion>()) }

    LaunchedEffect(text, picked, focused) {
        if (!focused || picked || text.isBlank()) {
            return@LaunchedEffect
        }
        // Wait until the user pauses, so not every letter starts a lookup.
        // Typing on cancels this and starts again.
        delay(300)
        suggestions = suggestPlaces(text.trim())
    }

    TextField(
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
        trailingIcon = if (focused && text.isNotEmpty()) ({
            IconButton(onClick = { onTextChange("") }) {
                Icon(painterResource(R.drawable.ic_close), if (origin) "Clear origin" else "Clear destination", Modifier.size(18.dp))
            }
        }) else null,
        keyboardOptions = KeyboardOptions(imeAction = if (origin) ImeAction.Next else ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = MaterialTheme.colorScheme.primary, unfocusedIndicatorColor = Color.Transparent),
        modifier = modifier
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
                            .clickable { onPick(place) }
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
