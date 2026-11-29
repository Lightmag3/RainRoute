package com.example.rainroute.ui

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.Route

// A white card with a thin border and rounded corners. The highlighted one (the
// recommended route, a saved route being renamed) gets a navy border and a light tint.
@Composable
fun RouteCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    val color = if (highlighted) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceContainerLowest
    val border = if (highlighted) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val inside: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
    // Ink text on both kinds of card (Material would make it grey on the tinted one).
    val textColor = MaterialTheme.colorScheme.onSurface
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = color, contentColor = textColor, border = border, modifier = modifier.fillMaxWidth()) {
            inside()
        }
    } else {
        Surface(shape = shape, color = color, contentColor = textColor, border = border, modifier = modifier.fillMaxWidth()) {
            inside()
        }
    }
}

// A small filled label, such as "Recommended".
@Composable
fun Pill(text: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary, modifier = modifier) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}

// The main button of a screen: navy, full width, 52dp high.
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

// A tinted note with an umbrella, such as "Only the first 3 min are in light rain."
@Composable
fun TipCard(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_umbrella),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

// The whole trip as one bar: a part for each step, as long as the step takes, in the
// colour it has on the map. Steps in the rain are striped navy.
@Composable
fun JourneyBar(route: Route, modifier: Modifier = Modifier) {
    val parts = remember(route.segments) { route.segments.filter { it.minutes > 0 } }
    val total = parts.sumOf { it.minutes }
    if (total == 0) return
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        var left = 0f
        parts.forEach { segment ->
            val slot = size.width * segment.minutes / total
            // A fixed gap for every short step can consume the whole bar on long routes.
            val width = slot - minOf(slot * .15f, 3.dp.toPx())
            val corner = CornerRadius(minOf(width, size.height) / 2)
            if (isInRain(segment)) {
                val pill = Path().apply { addRoundRect(RoundRect(left, 0f, left + width, size.height, corner)) }
                clipPath(pill) {
                    drawRect(RAIN_STRIPE_COLOR, Offset(left, 0f), Size(width, size.height))
                    var x = left - size.height
                    while (x < left + width) {
                        drawLine(RAIN_COLOR, Offset(x, size.height), Offset(x + size.height, 0f), 3.dp.toPx())
                        x += 6.dp.toPx()
                    }
                }
            } else {
                drawRoundRect(segmentColor(segment), Offset(left, 0f), Size(width, size.height), corner)
            }
            left += slot
        }
    }
}

// Five umbrellas, filled for how much rain the route gets (see umbrellaCount).
@Composable
fun UmbrellaMeter(route: Route, modifier: Modifier = Modifier, activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val filled = umbrellaCount(route)
    if (filled == null) return // The card shows the explicit unknown label instead of a dry meter.
    val description = "Rain exposure: $filled of 5 umbrellas"
    Row(
        modifier = modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        repeat(5) { index ->
            val on = index < filled
            Icon(
                painterResource(if (on) R.drawable.ic_umbrella else R.drawable.ic_umbrella_outline),
                contentDescription = null,
                tint = if (on) activeColor else inactiveColor,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

// The five answers to "How much do you want to avoid rain?" as buttons, on the results.
// Choosing one re-sorts the routes at once, the same as the slider on the profile page.
@Composable
fun RainLevelButtons(level: RainAvoidance, onChange: (RainAvoidance) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("How much do you want to avoid rain?", style = MaterialTheme.typography.titleSmall)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 6.dp
            val levels = RainAvoidance.entries
            val minimum = ((maxWidth - gap * (levels.size - 1)) / levels.size).coerceAtLeast(48.dp)
            Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                levels.forEach { option ->
                    val selected = option == level
                    Surface(
                        selected = selected,
                        onClick = { onChange(option) },
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                        modifier = Modifier.widthIn(min = minimum).heightIn(min = 48.dp)
                    ) {
                        Box(Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                            Text(rainAvoidanceLabel(option), style = MaterialTheme.typography.labelMedium, softWrap = false)
                        }
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                "Fastest first",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                "Driest first",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// Light rain falling over the map, shown while the routes found have rain on them.
// Nothing is drawn when the phone has animations switched off.
@Composable
fun RainOverlay(modifier: Modifier = Modifier) {
    val resolver = LocalContext.current.contentResolver
    var animationsOn by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { animationsOn = ValueAnimator.areAnimatorsEnabled() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    if (!animationsOn) return
    val color = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "rain")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1700, easing = LinearEasing)),
        label = "falling"
    )
    // The canvas has no touch handling, so taps and drags still reach the map under it.
    Canvas(modifier = modifier.fillMaxSize()) {
        val drops = 12
        val length = 64.dp.toPx()
        val stroke = 1.5.dp.toPx()
        for (i in 0 until drops) {
            val x = size.width * (i + 0.5f) / drops
            val offset = (i * 0.37f) % 1f
            val fallen = (progress.value + offset) % 1f
            val y = -length + fallen * (size.height + length)
            drawLine(
                brush = Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = 0f), color.copy(alpha = 0.42f)),
                    startY = y,
                    endY = y + length
                ),
                start = Offset(x, y),
                end = Offset(x, y + length),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}
