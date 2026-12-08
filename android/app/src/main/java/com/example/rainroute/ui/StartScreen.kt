package com.example.rainroute.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import kotlin.math.hypot
import kotlinx.coroutines.delay

// How the start screen moves, in milliseconds: the icon pops in, rests, then the app opens
// from it in a growing circle.
private const val POP_MS = 400
private const val REST_MS = 350
private const val REVEAL_MS = 400

private val IconSize = 120.dp
// The launcher foreground is drawn for a 108 dp adaptive icon whose visible part is 72 dp.
private val ForegroundSize = IconSize * 108 / 72
private val IconTop = Color(0xFF49668F)
private val IconBottom = Color(0xFF19263D)

/**
 * The launcher icon on the app's background, which then opens onto the app beneath it.
 *
 * The opening is a hole cut in this overlay rather than a clip on the app, because the Kakao
 * map draws on its own surface, which a clip would not reach.
 */
@Composable
fun StartScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val pop = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, tween(POP_MS, easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)))
        delay(REST_MS.toLong())
        reveal.animateTo(1f, tween(REVEAL_MS, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
        onFinished()
    }
    val background = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            // Taps wait until the app is showing.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawRect(background)
                drawContent()
                val q = reveal.value
                if (q > 0f) {
                    val c = Offset(size.width / 2, size.height / 2)
                    val radius = q * hypot(size.width / 2, size.height / 2) * 1.08f
                    // A soft edge that sharpens as the circle grows.
                    val feather = (18.dp.toPx() * (1 - q) + 1f).coerceAtMost(radius)
                    if (radius > 0f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to Color.Black,
                                (1 - feather / radius) to Color.Black,
                                1f to Color.Transparent,
                                center = c,
                                radius = radius
                            ),
                            radius = radius,
                            center = c,
                            blendMode = BlendMode.DstOut
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(IconSize)
                .graphicsLayer {
                    val scale = (0.6f + 0.4f * pop.value) * (1 + 0.25f * reveal.value)
                    scaleX = scale
                    scaleY = scale
                    alpha = (pop.value * 2).coerceIn(0f, 1f) * (1 - reveal.value * 1.7f).coerceIn(0f, 1f)
                }
                .clip(RoundedCornerShape(24))
                .background(Brush.linearGradient(listOf(IconTop, IconBottom))),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "RainRoute",
                modifier = Modifier.requiredSize(ForegroundSize)
            )
        }
    }
}
