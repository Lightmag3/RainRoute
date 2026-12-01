package com.example.rainroute.ui

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

// The parts that make the screen read as live: a reading that pulses while it is current,
// content that settles into place when it changes, outlines that stand in while data loads.

// Whether decoration may move. The app turns it on; a piece shown on its own (a test, a
// preview) stays still.
internal val LocalAmbientMotion = staticCompositionLocalOf { false }

// False while the phone has animations switched off, and follows the setting.
@Composable
internal fun animationsEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var enabled by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { enabled = ValueAnimator.areAnimatorsEnabled() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return enabled
}

// A reading that is live: a dot with a ring that leaves it, once every beat.
@Composable
internal fun LiveDot(color: Color, modifier: Modifier = Modifier, size: Dp = 7.dp, pulsing: Boolean = true) {
    val beat = if (pulsing && LocalAmbientMotion.current) {
        rememberInfiniteTransition(label = "live").animateFloat(0f, 1f,
            infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "beat")
    } else null
    Canvas(modifier.size(size * 2.4f)) {
        val core = size.toPx() / 2
        beat?.value?.let { drawCircle(color.copy(alpha = (1f - it) * .45f), core + (this.size.minDimension / 2 - core) * it) }
        drawCircle(color, core)
    }
}

// A small label in capitals for the eye; the words as written for a screen reader.
@Composable
internal fun CapsText(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    style: TextStyle = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp)) {
    Text(text.uppercase(Locale.ENGLISH), modifier.clearAndSetSemantics { this.text = AnnotatedString(text) },
        color = color, style = style)
}

// One fact of a route on its own: the fare, the transfers.
@Composable
internal fun FactChip(text: String, modifier: Modifier = Modifier) {
    val ink = LocalContentColor.current
    Surface(modifier, shape = RoundedCornerShape(8.dp), color = Color.Transparent, contentColor = ink,
        border = BorderStroke(1.dp, ink.copy(alpha = .22f))) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium,
            color = ink.copy(alpha = .86f))
    }
}

// Stands in for the route cards while the server is working: their outlines, breathing.
@Composable
internal fun ScanSkeleton(modifier: Modifier = Modifier, cards: Int = 3) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val fill = MaterialTheme.colorScheme.surfaceContainerLowest
    val breath = if (LocalAmbientMotion.current) {
        rememberInfiniteTransition(label = "scan").animateFloat(.45f, 1f,
            infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "breath")
    } else null
    Column(modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(cards) { index ->
            Canvas(Modifier.fillMaxWidth().height(if (index == 0) 132.dp else 104.dp)) {
                val strength = (breath?.value ?: .8f) * (1f - index * .25f)
                val round = CornerRadius(20.dp.toPx())
                drawRoundRect(fill.copy(alpha = strength), cornerRadius = round)
                drawRoundRect(line.copy(alpha = strength), cornerRadius = round, style = Stroke(1.dp.toPx()))
                val left = 16.dp.toPx()
                val bar = CornerRadius(4.dp.toPx())
                drawRoundRect(line.copy(alpha = strength), Offset(left, 18.dp.toPx()), Size(size.width * .42f, 10.dp.toPx()), bar)
                drawRoundRect(line.copy(alpha = strength), Offset(left, 42.dp.toPx()), Size(size.width * .24f, 24.dp.toPx()), bar)
                drawRoundRect(line.copy(alpha = strength), Offset(left, size.height - 26.dp.toPx()),
                    Size(size.width - left * 2, 8.dp.toPx()), bar)
            }
        }
    }
}

// New content settles into place instead of appearing: it fades in while it travels the
// last few dp, from the side it came from (`fromX`) or from below (`fromY`).
internal fun Modifier.settleIn(key: Any?, fromX: Dp = 0.dp, fromY: Dp = 0.dp): Modifier = composed {
    // Starts over, hidden, in the same frame as the new content, so that it never flashes.
    val arrival = remember(key) { Animatable(0f) }
    LaunchedEffect(arrival) { arrival.animateTo(1f, tween(240, easing = FastOutSlowInEasing)) }
    graphicsLayer {
        alpha = arrival.value
        translationX = (1f - arrival.value) * fromX.toPx()
        translationY = (1f - arrival.value) * fromY.toPx()
    }
}
