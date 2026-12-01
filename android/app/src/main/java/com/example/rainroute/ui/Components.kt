package com.example.rainroute.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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

// Every action button has the same corners; what differs is how much it asks for attention.
internal val ActionShape = RoundedCornerShape(16.dp)

// A button gives a little under the finger.
@Composable
private fun Modifier.pressScale(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .97f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

// The lit button all main actions share: the navy runs into the deep navy across it and
// throws a soft shadow of its own colour. Dimmed to a flat tint when it cannot be used.
@Composable
internal fun ActionButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    compact: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val beam = if (enabled) Brush.horizontalGradient(listOf(colors.primary, colors.secondary))
        else SolidColor(colors.surfaceContainerHighest)
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = ActionShape,
        interactionSource = source,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = colors.onPrimary,
            disabledContainerColor = Color.Transparent, disabledContentColor = colors.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = if (compact) 8.dp else 12.dp),
        modifier = modifier
            .heightIn(min = if (compact) 44.dp else 52.dp)
            .pressScale(source)
            .shadow(if (enabled) 6.dp else 0.dp, ActionShape, ambientColor = colors.primary, spotColor = colors.primary)
            .background(beam, ActionShape),
        content = content
    )
}

// The main action of a screen: full width and 52dp high, or as wide as its label and
// 44dp high in a row of actions. `busy` puts a spinner where the icon is.
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    fill: Boolean = true, icon: Int? = null, busy: Boolean = false, compact: Boolean = false) {
    ActionButton(onClick, modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier), enabled, compact) {
        if (busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
        else if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 8.dp).size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

// The action beside it: the same shape as an outline. `settled` is for one that records
// something already done ("Route saved"): it cannot be pressed, but it is not greyed out.
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    icon: Int? = null, settled: Boolean = false, compact: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled && !settled,
        shape = ActionShape,
        interactionSource = source,
        border = BorderStroke(1.dp, when {
            settled -> colors.primary.copy(alpha = .35f)
            enabled -> colors.outline
            else -> colors.outlineVariant
        }),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surfaceContainerLowest, contentColor = colors.primary,
            disabledContainerColor = if (settled) colors.primaryContainer else Color.Transparent,
            disabledContentColor = if (settled) colors.onPrimaryContainer else colors.onSurfaceVariant.copy(alpha = .6f)),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = if (compact) 8.dp else 12.dp),
        modifier = modifier.heightIn(min = if (compact) 44.dp else 52.dp).pressScale(source)
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 6.dp).size(17.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

// A small action inside a heading or a row: tinted, not outlined, so it does not compete.
@Composable
fun TonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: Int? = null) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        interactionSource = source,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = modifier.heightIn(min = 36.dp).pressScale(source)
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 6.dp).size(16.dp))
        Text(text, style = MaterialTheme.typography.labelMedium)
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
// colour it has on the map. Steps in the rain are striped navy. While the trip is under
// way, `progress` (0 to 1) fades what is behind and marks how far the schedule has got.
@Composable
fun JourneyBar(route: Route, modifier: Modifier = Modifier, progress: Float? = null) {
    val parts = remember(route.segments) { route.segments.filter { it.minutes > 0 } }
    val total = parts.sumOf { it.minutes }
    if (total == 0) return
    val ground = MaterialTheme.colorScheme.surfaceContainerLowest
    val marker = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.fillMaxWidth().height(if (progress == null) 8.dp else 16.dp)) {
        val bar = 8.dp.toPx()
        val top = (size.height - bar) / 2
        var left = 0f
        parts.forEach { segment ->
            val slot = size.width * segment.minutes / total
            // A fixed gap for every short step can consume the whole bar on long routes.
            val width = slot - minOf(slot * .15f, 3.dp.toPx())
            val corner = CornerRadius(minOf(width, bar) / 2)
            val fade = if (progress != null && (left + width) / size.width <= progress) .35f else 1f
            if (isInRain(segment)) {
                val pill = Path().apply { addRoundRect(RoundRect(left, top, left + width, top + bar, corner)) }
                clipPath(pill) {
                    drawRect(RAIN_STRIPE_COLOR.copy(alpha = fade), Offset(left, top), Size(width, bar))
                    var x = left - bar
                    while (x < left + width) {
                        drawLine(RAIN_COLOR.copy(alpha = fade), Offset(x, top + bar), Offset(x + bar, top), 3.dp.toPx())
                        x += 6.dp.toPx()
                    }
                }
            } else {
                drawRoundRect(segmentColor(segment).copy(alpha = fade), Offset(left, top), Size(width, bar), corner)
            }
            left += slot
        }
        if (progress != null) {
            val x = (size.width * progress.coerceIn(0f, 1f)).coerceIn(3.dp.toPx(), size.width - 3.dp.toPx())
            drawLine(ground, Offset(x, 0f), Offset(x, size.height), 7.dp.toPx(), StrokeCap.Round)
            drawLine(marker, Offset(x, 1.5.dp.toPx()), Offset(x, size.height - 1.5.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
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
// Nothing is drawn when decoration may not move (see LocalAmbientMotion).
@Composable
fun RainOverlay(modifier: Modifier = Modifier) {
    if (!LocalAmbientMotion.current) return
    val color = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "rain")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1700, easing = LinearEasing)),
        label = "falling"
    )
    // The canvas has no touch handling, so taps and drags still reach the map under it.
    // Drops enter from above its top edge, so it is clipped to the map.
    Canvas(modifier = modifier.fillMaxSize().clipToBounds()) {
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
