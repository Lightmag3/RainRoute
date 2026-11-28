package com.example.rainroute.ui.map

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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Route
import com.example.rainroute.data.rain.Point
import com.example.rainroute.ui.segmentColor
import kotlin.math.cos
import kotlin.math.min

// No map tiles are available here. The background is illustrative; only the route
// line comes from geographic data. Keep that distinction visible on the sketch.
@Composable
internal fun MapSketch(route: Route?, problem: String, coveredTop: Dp, retry: (() -> Unit)?) {
    val path = remember(route) { route?.segments.orEmpty().flatMap { it.path } }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val street = if (dark) Color(0xFF344359) else Color.White
    var info by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(if (dark) Color(0xFF192333) else Color(0xFFE9EDF3))
            drawOval(if (dark) Color(0xFF233B37) else Color(0xFFDCE7DC), Offset(w * .12f, h * .17f), androidx.compose.ui.geometry.Size(w * .23f, h * .11f))
            val river = Path().apply {
                moveTo(-w * .1f, h * .37f)
                cubicTo(w * .24f, h * .30f, w * .42f, h * .59f, w * 1.1f, h * .33f)
            }
            drawPath(river, if (dark) Color(0xFF2C415E) else Color(0xFFCAD8EA), style = Stroke(32.dp.toPx()))
            repeat(8) { i ->
                val x = (i - .7f) * w / 6
                drawLine(street.copy(alpha = .88f), Offset(x, 0f), Offset(x + w * .065f, h),
                    (if (i % 3 == 0) 5.dp else 2.dp).toPx())
            }
            repeat(6) { i ->
                val y = (i + .2f) * h / 5
                drawLine(street.copy(alpha = .92f), Offset(0f, y + h * .04f), Offset(w, y),
                    (if (i % 2 == 0) 4.dp else 2.dp).toPx())
            }
            if (route != null && path.size >= 2) {
                val left = path.minOf { it.lon }; val right = path.maxOf { it.lon }
                val top = path.maxOf { it.lat }; val bottom = path.minOf { it.lat }
                val lonScale = cos(Math.toRadians((top + bottom) / 2))
                val visible = (h - coveredTop.toPx() - 64.dp.toPx()).coerceAtLeast(1f)
                val scale = min(w * .76 / ((right - left) * lonScale).coerceAtLeast(.00001),
                    visible * .72 / (top - bottom).coerceAtLeast(.00001))
                fun position(p: Point) = Offset((w / 2 + (p.lon - (left + right) / 2) * lonScale * scale).toFloat(),
                    (coveredTop.toPx() + visible / 2 + ((top + bottom) / 2 - p.lat) * scale).toFloat())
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
            .padding(start = 10.dp, bottom = 16.dp),
            shape = RoundedCornerShape(12.dp)) {
            Text("Illustration · Map unavailable", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall)
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false }, title = { Text("Map unavailable") },
        text = { Text(problem) }, confirmButton = { TextButton(onClick = { info = false }) { Text("Close") } },
        dismissButton = { if (retry != null) TextButton(onClick = { info = false; retry() }) { Text("Retry") } })
}
