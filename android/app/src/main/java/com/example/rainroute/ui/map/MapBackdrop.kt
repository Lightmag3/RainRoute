package com.example.rainroute.ui.map

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.rain.Point
import com.example.rainroute.ui.LocalAmbientMotion
import com.example.rainroute.ui.PlaceLabels
import com.example.rainroute.ui.RainFrame
import com.example.rainroute.ui.SCRUB_COLOR
import com.example.rainroute.ui.rainAreaColor
import com.example.rainroute.ui.segmentColor
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min

// The traveller on the map: where they are taken to be, the route line behind them, and
// whether that comes from a position fix (otherwise from the clock).
internal data class MapTraveller(val point: Point, val behind: List<Point>, val located: Boolean)

// No map tiles are available here. The streets, river and park are illustrative; the
// route line, its end points and the distance rings around the middle of the trip come
// from geographic data. Keep that distinction visible on the sketch.
@Composable
internal fun MapSketch(route: Route?, request: SearchRequest?, problem: String, coveredTop: Dp, retry: (() -> Unit)?,
    rain: RainFrame? = null, traveller: MapTraveller? = null, marker: Point? = null) {
    val path = remember(route) { route?.segments.orEmpty().flatMap { it.path } }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val street = if (dark) Color(0xFF344359) else Color.White
    val scan = MaterialTheme.colorScheme.primary
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurface)
    val ringStyle = MaterialTheme.typography.labelSmall.copy(color = scan.copy(alpha = .8f))
    val labelBackground = MaterialTheme.colorScheme.surfaceContainerLowest
    val labelEdge = MaterialTheme.colorScheme.outline
    val names = remember(request) { request?.let { listOf(PlaceLabels.stop(it.origin, it.originPoint),
        PlaceLabels.stop(it.destination, it.destinationPoint)) } }
    var info by remember { mutableStateOf(false) }
    val drawn = route != null && path.size >= 2
    val ground = if (dark) Color(0xFF192333) else Color(0xFFE9EDF3)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    // With nothing chosen a beam sweeps the sketch; a chosen route carries a pulse from
    // its start to its end. Neither moves when decoration may not (see LocalAmbientMotion).
    val turn = if (LocalAmbientMotion.current) rememberInfiniteTransition(label = "sketch").animateFloat(0f, 1f,
        infiniteRepeatable(tween(if (drawn) 2600 else 8000, easing = LinearEasing)), label = "turn") else null

    Box(Modifier.fillMaxSize()) {
        Spacer(Modifier.fillMaxSize().clipToBounds().drawWithCache {
            val w = size.width
            val h = size.height
            val top = coveredTop.toPx()
            val visible = (h - top - 64.dp.toPx()).coerceAtLeast(1f)
            val center = Offset(w / 2, top + visible / 2)
            val river = Path().apply {
                moveTo(-w * .1f, h * .37f)
                cubicTo(w * .24f, h * .30f, w * .42f, h * .59f, w * 1.1f, h * .33f)
            }

            // Fit the route into the part that can be seen: lat/lon to pixels, north up.
            var position: ((Point) -> Offset)? = null
            var metersPerPixel = 0.0
            // Without a route, rain is shown for the whole area the radar picture covers.
            val corners = if (drawn) path else rain?.preview?.bounds?.let { listOf(it.northWest, it.northEast, it.southWest, it.southEast) }
            if (corners != null) {
                val left = corners.minOf { it.lon }; val right = corners.maxOf { it.lon }
                val north = corners.maxOf { it.lat }; val south = corners.minOf { it.lat }
                val lonScale = cos(Math.toRadians((north + south) / 2))
                val across = ((right - left) * lonScale).coerceAtLeast(.00001)
                val down = (north - south).coerceAtLeast(.00001)
                val scale = if (drawn) min(w * .76 / across, visible * .72 / down) else maxOf(w / across, visible / down)
                metersPerPixel = METERS_PER_DEGREE / scale
                position = { p -> Offset((center.x + (p.lon - (left + right) / 2) * lonScale * scale).toFloat(),
                    (center.y + ((north + south) / 2 - p.lat) * scale).toFloat()) }
            }

            // Rings around the middle: a round number of metres apart when there is a
            // route to measure against, otherwise only a shape.
            val ringStep = if (metersPerPixel > 0) RING_STEPS.firstOrNull { it / metersPerPixel >= 36.dp.toPx() } ?: RING_STEPS.last() else null
            val ringGap = ringStep?.let { (it / metersPerPixel).toFloat() } ?: maxOf(min(w, visible) * .2f, 48.dp.toPx())
            val reach = maxOf(w, h)
            val rings = generateSequence(ringGap) { it + ringGap }.takeWhile { it < reach }.take(if (ringStep == null) 3 else 6).toList()
            val ringLabels = ringStep?.let { step ->
                rings.take(3).mapIndexed { index, _ -> textMeasurer.measure(distanceLabel(step * (index + 1)), ringStyle) }
            }.orEmpty()
            val northMark = textMeasurer.measure("N", ringStyle)

            fun line(points: List<Point>, place: (Point) -> Offset, closed: Boolean, into: Path = Path()) = into.apply {
                points.forEachIndexed { i, point ->
                    val p = place(point)
                    if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
                if (closed) close()
            }
            // Each area of rain with the dry places inside it left open.
            val wet = position?.let { place ->
                rain?.areas.orEmpty().map { area ->
                    Path().apply {
                        fillType = PathFillType.EvenOdd
                        line(area.outline, place, true, this)
                        area.holes.forEach { line(it, place, true, this) }
                    } to rainAreaColor(area.level)
                }
            }.orEmpty()
            val behind = position?.let { place -> traveller?.behind?.takeIf { it.size >= 2 }?.let { line(it, place, false) } }
            val me = position?.let { place -> traveller?.point?.let(place) }
            val picked = position?.let { place -> marker?.let(place) }
            val steps = position?.takeIf { drawn }?.let { place ->
                route!!.segments.filter { it.path.size >= 2 }.map { step ->
                    Path().apply {
                        step.path.forEachIndexed { i, point ->
                            val p = place(point)
                            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                        }
                    } to segmentColor(step)
                }
            }.orEmpty()
            val measure = position?.takeIf { drawn }?.let { place ->
                PathMeasure().apply {
                    setPath(Path().apply {
                        path.forEachIndexed { i, point ->
                            val p = place(point)
                            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                        }
                    }, false)
                }
            }
            val pulse = Path()
            val ends = position?.takeIf { drawn }?.let { place -> listOf(place(path.first()), place(path.last())) }
            val tags = if (ends != null && names != null) names.map { name ->
                textMeasurer.measure(name, labelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = (w * .4f).toInt()))
            } else emptyList()

            onDrawBehind {
                drawRect(ground)
                drawOval(if (dark) Color(0xFF233B37) else Color(0xFFDCE7DC), Offset(w * .12f, h * .17f), Size(w * .23f, h * .11f))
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

                wet.forEach { (area, color) -> drawPath(area, color) }
                rings.forEachIndexed { index, radius ->
                    drawCircle(scan.copy(alpha = .26f / (1f + index * .5f)), radius, center, style = Stroke(1.dp.toPx(),
                        pathEffect = if (index % 2 == 1) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())) else null))
                }
                // Which way is north in the corner, and cross hairs at the middle while no route covers it.
                val tick = 6.dp.toPx()
                val hair = scan.copy(alpha = .5f)
                if (!drawn) {
                    drawLine(hair, center - Offset(tick, 0f), center + Offset(tick, 0f), 1.dp.toPx())
                    drawLine(hair, center - Offset(0f, tick), center + Offset(0f, tick), 1.dp.toPx())
                }
                val compass = Offset(w - 22.dp.toPx(), top + 12.dp.toPx())
                drawLine(hair, compass, compass + Offset(0f, 14.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
                drawLine(hair, compass, compass + Offset(-4.dp.toPx(), 5.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
                drawLine(hair, compass, compass + Offset(4.dp.toPx(), 5.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
                drawText(northMark, topLeft = compass + Offset(-northMark.size.width / 2f, 16.dp.toPx()))
                ringLabels.forEachIndexed { index, label ->
                    val at = center + Offset(rings[index] + 5.dp.toPx(), 3.dp.toPx())
                    if (at.x + label.size.width < w - 4.dp.toPx()) drawText(label, topLeft = at)
                }

                if (!drawn) {
                    if (wet.isEmpty()) turn?.value?.let { drawSweep(center, rings.last(), it * 360f, scan) }
                    return@onDrawBehind
                }
                steps.forEach { (line, color) ->
                    drawPath(line, Color.White, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(line, color, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                val progress = turn?.value
                if (measure != null && progress != null && measure.length > 0f) {
                    val length = measure.length
                    val head = progress * length * 1.15f
                    pulse.rewind()
                    if (measure.getSegment((head - length * .15f).coerceIn(0f, length), head.coerceIn(0f, length), pulse, true)) {
                        drawPath(pulse, Color.White.copy(alpha = .9f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                // What is behind the traveller fades into the ground.
                behind?.let { drawPath(it, ground.copy(alpha = .62f), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                ends?.forEachIndexed { index, pin ->
                    drawCircle(Color.White, 8.dp.toPx(), pin)
                    drawCircle(if (index == 0) Color(0xFF529568) else Color(0xFFC35F65), 5.5.dp.toPx(), pin)
                    // The name goes on the side of its pin that faces away from the rest of the trip.
                    tags.getOrNull(index)?.let { drawTag(it, pin, pin.x >= ends[1 - index].x, w, labelBackground, labelEdge) }
                }
                picked?.let {
                    drawCircle(Color.White, 7.5.dp.toPx(), it)
                    drawCircle(SCRUB_COLOR, 5.dp.toPx(), it)
                }
                // The traveller: navy from a position fix, grey while it is only the clock.
                me?.let {
                    val ink = if (traveller?.located == true) scan else quiet
                    drawCircle(ink.copy(alpha = .2f), 16.dp.toPx(), it)
                    drawCircle(Color.White, 9.dp.toPx(), it)
                    drawCircle(ink, 6.dp.toPx(), it)
                }
            }
        })
        Surface(onClick = { info = true }, modifier = Modifier.align(Alignment.BottomStart)
            .padding(start = 10.dp, bottom = 30.dp),
            shape = RoundedCornerShape(12.dp)) {
            Text("Schematic · Map unavailable", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall)
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false }, title = { Text("Map unavailable") },
        text = { Text(problem) }, confirmButton = { TextButton(onClick = { info = false }) { Text("Close") } },
        dismissButton = { if (retry != null) TextButton(onClick = { info = false; retry() }) { Text("Retry") } })
}

// The beam of a radar scope inside its outer ring: a bright edge, and behind it an
// afterglow that fades over a quarter turn.
private fun DrawScope.drawSweep(center: Offset, radius: Float, degrees: Float, beam: Color) {
    rotate(degrees, center) {
        drawCircle(Brush.sweepGradient(0f to Color.Transparent, .75f to Color.Transparent,
            1f to beam.copy(alpha = .12f), center = center), radius, center)
        drawLine(beam.copy(alpha = .55f), center, center + Offset(radius, 0f), 1.5.dp.toPx())
    }
}

// The name of an end point in a small frame beside its pin, kept on the sketch.
private fun DrawScope.drawTag(text: TextLayoutResult, pin: Offset, toTheRight: Boolean, width: Float, fill: Color, edge: Color) {
    val inset = 5.dp.toPx()
    val tag = Size(text.size.width + inset * 2, text.size.height + inset)
    val reach = 11.dp.toPx()
    // On its preferred side unless it would run off the sketch there.
    val right = if (toTheRight) pin.x + reach + tag.width <= width - inset || pin.x - reach - tag.width < inset
        else pin.x - reach - tag.width < inset
    val x = if (right) pin.x + reach else pin.x - reach - tag.width
    val at = Offset(x.coerceIn(inset, (width - tag.width - inset).coerceAtLeast(inset)), pin.y - tag.height / 2)
    drawRoundRect(fill, at, tag, CornerRadius(inset))
    drawRoundRect(edge, at, tag, CornerRadius(inset), style = Stroke(1.dp.toPx()))
    drawText(text, topLeft = at + Offset(inset, inset / 2))
}

private fun distanceLabel(meters: Int): String = when {
    meters < 1000 -> "$meters m"
    meters % 1000 == 0 -> "${meters / 1000} km"
    else -> "%.1f km".format(Locale.ENGLISH, meters / 1000.0)
}

private const val METERS_PER_DEGREE = 111_320.0
private val RING_STEPS = listOf(50, 100, 200, 500, 1000, 2000, 5000, 10_000, 20_000, 50_000)
