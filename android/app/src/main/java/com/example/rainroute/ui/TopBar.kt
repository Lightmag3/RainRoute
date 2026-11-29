package com.example.rainroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
    resumeItinerary: Boolean = false
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            selected = selected == TopItem.ROUTES,
            onClick = { onSelect(TopItem.ROUTES) },
            shape = RoundedCornerShape(26.dp),
            color = buttonColor(selected == TopItem.ROUTES),
            border = buttonBorder(selected == TopItem.ROUTES),
            shadowElevation = 6.dp,
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(if (resumeItinerary) R.drawable.ic_directions else R.drawable.ic_search),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    if (resumeItinerary) "Show itinerary" else "Find a route",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (selected == TopItem.ROUTES) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        RoundButton("Saved routes", selected == TopItem.SAVED, onClick = { onSelect(TopItem.SAVED) }) {
            Icon(
                painterResource(R.drawable.ic_star),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
        if (username.isEmpty()) {
            RoundButton("Profile", selected == TopItem.PROFILE, onClick = { onSelect(TopItem.PROFILE) }) {
                Icon(
                    painterResource(R.drawable.ic_person),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            // Logged in: the first letter of the name on navy, like a profile picture.
            Surface(
                selected = selected == TopItem.PROFILE,
                onClick = { onSelect(TopItem.PROFILE) },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(52.dp)
                    .semantics { contentDescription = "Profile" }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        username.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun RoundButton(
    // Read out by screen readers, because the button only shows a picture.
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        color = buttonColor(selected),
        border = buttonBorder(selected),
        shadowElevation = 6.dp,
        modifier = Modifier
            .size(52.dp)
            .semantics { contentDescription = name }
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun buttonColor(selected: Boolean) =
    if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest

@Composable
private fun buttonBorder(selected: Boolean): BorderStroke? =
    if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null

// The handle at the bottom edge of the panel that folds it away, so the whole map shows.
@Composable
fun PanelHandle(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_expand_less),
            contentDescription = "Hide panel",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
