package com.example.rainroute.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.RainAvoidance
import kotlin.math.roundToInt

// "프로필" at the top opens this page: the account, and how the routes should be ranked.
// The setting also works for a guest; an account only keeps it for next time.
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader("Profile", onBack)
        PaperCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(Modifier.size(48.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Box(contentAlignment = Alignment.Center) { Text(username.take(1).uppercase().ifEmpty { "G" }) }
                }
                Column(Modifier.weight(1f)) {
                    Text(username.ifEmpty { "Guest" }, style = MaterialTheme.typography.titleMedium)
                    Text(if (username.isEmpty()) "Search without an account" else "Logged in · account saved on this phone only",
                        style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = if (username.isEmpty()) onLogin else onLogout) {
                    Text(if (username.isEmpty()) "Log in" else "Log out")
                }
            }
        }
        PaperCard { RainAvoidanceSlider(rainAvoidance, onRainAvoidanceChange) }
        PaperCard {
            Text("How we estimate rain", style = MaterialTheme.typography.titleMedium)
            listOf("Two KMA radar images, 5 minutes apart, show where the rain clouds are moving.",
                "We follow your route minute by minute and move the clouds along with you, up to about 2 hours ahead.",
                "Only time outside counts. Trains, buses, stations and covered paths stay dry.",
                "Heavier rain counts for more: 5 minutes of downpour weighs more than 10 of drizzle.").forEachIndexed { i, text ->
                Text("${i + 1}.  $text", style = MaterialTheme.typography.bodyMedium)
            }
            Text("Experimental estimate, not an official KMA forecast.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private const val QUESTION = "How much do you want to avoid rain?"

// The rain setting as a slider with a stop for each level. On the left the travel time
// counts most, on the right staying out of the rain.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RainAvoidanceSlider(level: RainAvoidance, onChange: (RainAvoidance) -> Unit) {
    val levels = RainAvoidance.entries
    val captionStyle = MaterialTheme.typography.labelMedium
    val captionColor = MaterialTheme.colorScheme.onSurfaceVariant
    val colors = MaterialTheme.colorScheme

    Column {
        Text(QUESTION, style = MaterialTheme.typography.titleMedium)
        Text(
            rainAvoidanceLabel(level),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(rainAvoidanceHint(level), style = MaterialTheme.typography.bodySmall)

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
            thumb = {
                Box(Modifier.size(24.dp).background(colors.surface, CircleShape)
                    .border(1.dp, colors.outlineVariant, CircleShape).padding(4.dp)
                    .background(colors.primary, CircleShape))
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                    val end = size.width * level.ordinal / levels.lastIndex
                    drawLine(colors.outlineVariant, Offset(0f, center.y), Offset(size.width, center.y),
                        3.dp.toPx(), StrokeCap.Round)
                    drawLine(colors.primary, Offset(0f, center.y), Offset(end, center.y), 4.dp.toPx(), StrokeCap.Round)
                    levels.forEach { stop ->
                        val dot = Offset(size.width * stop.ordinal / levels.lastIndex, center.y)
                        drawCircle(if (stop <= level) colors.primary else colors.surface, 5.dp.toPx(), dot)
                        if (stop > level) drawCircle(colors.outlineVariant, 5.dp.toPx(), dot, style = Stroke(1.5.dp.toPx()))
                    }
                }
            },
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
        Surface(modifier = Modifier.padding(top = 12.dp), shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer) {
            Text("Routes you already found re-sort right away. No need to search again.",
                Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun rainAvoidanceHint(level: RainAvoidance): String {
    return when (level) {
        RainAvoidance.VERY_LOW -> "Prioritize speed, even if you spend longer in the rain."
        RainAvoidance.LOW -> "Prefer a quicker trip if it means a little rain."
        RainAvoidance.MEDIUM -> "A balance of time and staying dry. This is the default."
        RainAvoidance.HIGH -> "Take a small detour to stay drier."
        RainAvoidance.VERY_HIGH -> "Prioritize staying dry, even on a longer trip."
    }
}
