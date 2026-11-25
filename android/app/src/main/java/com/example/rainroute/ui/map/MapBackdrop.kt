package com.example.rainroute.ui.map

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Route
import com.example.rainroute.data.rain.Point
import com.example.rainroute.ui.segmentColor
import kotlin.math.cos
import kotlin.math.min

@Composable
internal fun RainOverlay(modifier: Modifier = Modifier) {
    val resolver = LocalContext.current.contentResolver
    var enabled by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { enabled = ValueAnimator.areAnimatorsEnabled() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    if (!enabled) return
    val progress = rememberInfiniteTransition(label = "Rain").animateFloat(0f, 1f,
        infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "Falling drops")
    Canvas(modifier) {
        repeat(22) { i ->
            val x = size.width * ((i * .618f + .08f) % 1f)
            val y = (size.height + 22.dp.toPx()) * ((progress.value + i * .373f) % 1f) - 22.dp.toPx()
            drawLine(Color(0x3044628F), Offset(x, y), Offset(x - 1.dp.toPx(), y + 16.dp.toPx()), 1.dp.toPx())
        }
    }
}

// No map tiles are available here. The background is illustrative; only the route
// line comes from geographic data. Keep that distinction visible on the sketch.
@Composable
internal fun MapSketch(route: Route?, problem: String, compact: Boolean, retry: (() -> Unit)?) {
    val path = remember(route) { route?.segments.orEmpty().flatMap { it.path } }
    var info by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Color(0xFFE9EDF3))
            drawOval(Color(0xFFDCE7DC), Offset(w * .12f, h * .17f), androidx.compose.ui.geometry.Size(w * .23f, h * .11f))
            val river = Path().apply {
                moveTo(-w * .1f, h * .37f)
                cubicTo(w * .24f, h * .30f, w * .42f, h * .59f, w * 1.1f, h * .33f)
            }
            drawPath(river, Color(0xFFCAD8EA), style = Stroke(32.dp.toPx()))
            repeat(8) { i ->
                val x = (i - .7f) * w / 6
                drawLine(Color.White.copy(alpha = .88f), Offset(x, 0f), Offset(x + w * .065f, h),
                    (if (i % 3 == 0) 5.dp else 2.dp).toPx())
            }
            repeat(6) { i ->
                val y = (i + .2f) * h / 5
                drawLine(Color.White.copy(alpha = .92f), Offset(0f, y + h * .04f), Offset(w, y),
                    (if (i % 2 == 0) 4.dp else 2.dp).toPx())
            }
            if (route != null && path.size >= 2) {
                val left = path.minOf { it.lon }; val right = path.maxOf { it.lon }
                val top = path.maxOf { it.lat }; val bottom = path.minOf { it.lat }
                val lonScale = cos(Math.toRadians((top + bottom) / 2))
                val scale = min(w * .76 / ((right - left) * lonScale).coerceAtLeast(.00001),
                    h * .48 / (top - bottom).coerceAtLeast(.00001))
                fun position(p: Point) = Offset((w / 2 + (p.lon - (left + right) / 2) * lonScale * scale).toFloat(),
                    (h * .56 + ((top + bottom) / 2 - p.lat) * scale).toFloat())
                route.segments.forEach { step ->
                    val line = Path().apply {
                        step.path.forEachIndexed { i, point ->
                            val p = position(point)
                            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                        }
                    }
                    drawPath(line, Color.White, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(line, segmentColor(step), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                listOf(path.first() to Color(0xFF529568), path.last() to Color(0xFFC35F65)).forEach { (p, color) ->
                    drawCircle(Color.White, 8.dp.toPx(), position(p)); drawCircle(color, 5.5.dp.toPx(), position(p))
                }
            }
        }
        Surface(onClick = { info = true }, modifier = Modifier.align(Alignment.BottomStart)
            .padding(start = 10.dp, bottom = if (compact) 24.dp else 108.dp),
            shape = RoundedCornerShape(12.dp)) {
            Text("Illustration · Map unavailable", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall)
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false }, title = { Text("Map unavailable") },
        text = { Text(problem) }, confirmButton = { TextButton(onClick = { info = false }) { Text("Close") } },
        dismissButton = { if (retry != null) TextButton(onClick = { info = false; retry() }) { Text("Retry") } })
}
