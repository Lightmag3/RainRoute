package com.example.rainroute.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ScreenHeader("프로필", onBack)

        if (username.isEmpty()) {
            Text("로그인하지 않았습니다.")
            Text(
                "로그인하면 경로를 저장하고 아래 설정을 계정에 보관할 수 있습니다.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = onLogin) {
                Text("로그인")
            }
        } else {
            Text("$username 님")
            OutlinedButton(onClick = onLogout) {
                Text("로그아웃")
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        RainAvoidanceSlider(rainAvoidance, onRainAvoidanceChange)
    }
}

private const val QUESTION = "비를 얼마나 피하고 싶나요?"

// The rain setting as a slider with a stop for each level. On the left the travel time
// counts most, on the right staying out of the rain.
@Composable
private fun RainAvoidanceSlider(level: RainAvoidance, onChange: (RainAvoidance) -> Unit) {
    val levels = RainAvoidance.entries
    val captionStyle = MaterialTheme.typography.labelMedium
    val captionColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(QUESTION, modifier = Modifier.weight(1f))
            Text(
                rainAvoidanceLabel(level),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text("경로를 추천하는 순서에 반영됩니다.", style = MaterialTheme.typography.bodySmall)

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
            Text("빠른 경로 우선", style = captionStyle, color = captionColor, modifier = Modifier.weight(1f))
            Text("비 피하기 우선", style = captionStyle, color = captionColor)
        }

        // Under the slider, so that the slider does not move when this text gets longer
        // or shorter while it is dragged.
        Text(
            rainAvoidanceHint(level),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

private fun rainAvoidanceHint(level: RainAvoidance): String {
    return when (level) {
        RainAvoidance.VERY_LOW -> "비를 꽤 맞더라도 빠른 경로를 추천합니다."
        RainAvoidance.LOW -> "비를 조금 맞더라도 빠른 경로를 추천합니다."
        RainAvoidance.MEDIUM -> "걸리는 시간과 비를 함께 고려합니다."
        RainAvoidance.HIGH -> "조금 돌아가더라도 비를 덜 맞는 경로를 추천합니다."
        RainAvoidance.VERY_HIGH -> "많이 돌아가더라도 비를 덜 맞는 경로를 추천합니다."
    }
}
