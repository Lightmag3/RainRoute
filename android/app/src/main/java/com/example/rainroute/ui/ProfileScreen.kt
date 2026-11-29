package com.example.rainroute.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.RainAvoidance
import kotlin.math.roundToInt

// The profile button at the top opens this page: the account, and how the routes should be
// ranked. The setting also works for a guest; an account only keeps it for next time.
@Composable
fun ProfileScreen(
    // Empty when nobody is logged in.
    username: String,
    onBack: () -> Unit,
    rainAvoidance: RainAvoidance,
    onRainAvoidanceChange: (RainAvoidance) -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BackButton(onBack)
            Column {
                StageLabel("ACCOUNT  /  PREFERENCES")
                Text("Profile", style = MaterialTheme.typography.headlineSmall)
            }
        }

        RouteCard {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (username.isEmpty()) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            if (username.isEmpty()) "?" else username.take(1).uppercase(),
                            style = MaterialTheme.typography.titleLarge,
                            color = if (username.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (username.isEmpty()) {
                        Text("You're not logged in.", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Log in to save routes and keep the setting below in your account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text("Hi, $username", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Logged in · account saved on this phone",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = if (username.isEmpty()) onLogin else onLogout,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (username.isEmpty()) "Log in" else "Log out")
            }
        }

        RouteCard {
            RainAvoidanceSlider(rainAvoidance, onRainAvoidanceChange)
        }

        var explain by rememberSaveable { mutableStateOf(false) }
        RouteCard(onClick = { explain = !explain }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("How we estimate rain", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(if (explain) "Hide" else "Read", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (explain) HOW_IT_WORKS.forEachIndexed { index, line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${index + 1}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// What the route server does, in short (see "How the rain is estimated" in FEATURES.md).
private val HOW_IT_WORKS = listOf(
    "Two KMA radar images, 5 minutes apart, show where the rain is and how it is moving.",
    "Each route is followed minute by minute. Only time outdoors counts: walking and waiting at a bus stop. Buses, subways, stations and covered paths stay dry.",
    "Heavier rain counts for more: 5 minutes in a downpour weigh more than 10 minutes of drizzle.",
    "The radar reaches about 2 hours ahead. Later trips are sorted by time only."
)

private const val QUESTION = "How much do you want to avoid rain?"

// The rain setting as a slider with a stop for each level. On the left the travel time
// counts most, on the right staying out of the rain.
@Composable
private fun RainAvoidanceSlider(level: RainAvoidance, onChange: (RainAvoidance) -> Unit) {
    val levels = RainAvoidance.entries
    val captionStyle = MaterialTheme.typography.labelMedium
    val captionColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column {
        Text(QUESTION, style = MaterialTheme.typography.titleSmall)
        Text(
            rainAvoidanceLabel(level),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            "Used to rank the routes you get.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Slider(
            value = level.ordinal.toFloat(),
            onValueChange = { value ->
                val chosen = levels[value.roundToInt().coerceIn(0, levels.lastIndex)]
                // This is called again and again while the thumb is dragged; only a new
                // stop is a change.
                if (chosen != level) onChange(chosen)
            },
            valueRange = 0f..levels.lastIndex.toFloat(),
            // The stops between the two ends.
            steps = levels.size - 2,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                activeTickColor = MaterialTheme.colorScheme.onPrimary,
                inactiveTickColor = MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                // At both ends the thumb is close to the edge of the screen, where a swipe
                // is Android's Back gesture. On the slider itself a swipe moves the thumb.
                .systemGestureExclusion()
                .semantics {
                    contentDescription = QUESTION
                    // TalkBack reads the word on the screen instead of a number.
                    stateDescription = rainAvoidanceLabel(level)
                }
        )
        Row {
            Text("Fastest first", style = captionStyle, color = captionColor, modifier = Modifier.weight(1f))
            Text("Driest first", style = captionStyle, color = captionColor)
        }

        // Under the slider, so that the slider does not move when this text gets longer
        // or shorter while it is dragged.
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            Text(
                rainAvoidanceHint(level),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}

private fun rainAvoidanceHint(level: RainAvoidance): String {
    return when (level) {
        RainAvoidance.VERY_LOW -> "Recommends fast routes, even with quite a lot of rain."
        RainAvoidance.LOW -> "Recommends fast routes, even with a little rain."
        RainAvoidance.MEDIUM -> "Weighs travel time and rain together."
        RainAvoidance.HIGH -> "Recommends drier routes, even if they take a little longer."
        RainAvoidance.VERY_HIGH -> "Recommends drier routes, even if they take much longer."
    }
}
