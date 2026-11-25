package com.example.rainroute.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.R

// The functions of the app. Each one opens in the panel under the top bar.
enum class TopItem { ROUTES, SAVED, PROFILE }

// The buttons that float over the top of the map, like the search bar of a map app:
// a wide one for the main function (route search) and round ones for the rest.
@Composable
fun TopBar(
    // The function whose panel is open, or null when only the map is shown.
    selected: TopItem?,
    // Empty when nobody is logged in.
    username: String,
    onSelect: (TopItem) -> Unit,
    modifier: Modifier = Modifier,
    request: SearchRequest? = null,
    weather: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = if (request == null) Alignment.CenterVertically else Alignment.Top
    ) {
        Surface(
            selected = selected == TopItem.ROUTES,
            onClick = { onSelect(TopItem.ROUTES) },
            shape = RoundedCornerShape(if (request == null) 28.dp else 18.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 4.dp,
            modifier = Modifier
                .weight(1f)
                .then(if (request == null) Modifier.height(52.dp) else Modifier)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (request == null) {
                    Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp))
                    Text("Where are you going?", style = MaterialTheme.typography.bodyMedium)
                } else Column(Modifier.padding(vertical = 10.dp)) {
                    Text("${request.origin} → ${request.destination}", style = MaterialTheme.typography.titleSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(tripDeparture(request.departure), weather).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        val controls: @Composable () -> Unit = {
            RoundButton("Saved routes", selected == TopItem.SAVED, onClick = { onSelect(TopItem.SAVED) }) {
                Icon(painterResource(R.drawable.ic_star), null, Modifier.size(18.dp))
            }
            RoundButton("Profile", selected == TopItem.PROFILE, onClick = { onSelect(TopItem.PROFILE) }, navy = true) {
                if (username.isEmpty()) Icon(painterResource(R.drawable.ic_person), null, Modifier.size(19.dp))
                else Text(username.take(1).uppercase())
            }
        }
        if (request == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { controls() }
        else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { controls() }
    }
}

@Composable
internal fun RoundButton(
    // Read out by screen readers, because the button only shows a picture.
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    navy: Boolean = false,
    content: @Composable () -> Unit
) {
    Surface(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        color = if (navy) MaterialTheme.colorScheme.primary else buttonColor(selected),
        shadowElevation = 4.dp,
        modifier = Modifier
            .size(44.dp)
            .semantics { contentDescription = name }
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun buttonColor(selected: Boolean) =
    if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface

// The strip at the bottom edge of the panel that folds it away, so the whole map shows.
@Composable
fun PanelHandle(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(R.drawable.ic_expand_less), contentDescription = "Hide panel", modifier = Modifier.size(16.dp).rotate(180f))
    }
}
