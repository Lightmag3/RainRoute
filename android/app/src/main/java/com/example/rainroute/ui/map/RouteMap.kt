package com.example.rainroute.ui.map

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import android.graphics.Paint
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.rainroute.R
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.rain.Point
import com.example.rainroute.ui.RainFrame
import com.example.rainroute.ui.SCRUB_COLOR
import com.example.rainroute.ui.rainAreaColor
import com.example.rainroute.ui.segmentColor
import com.example.rainroute.ui.tripName
import com.kakao.vectormap.GestureType
import com.kakao.vectormap.KakaoMap
import com.kakao.vectormap.KakaoMapReadyCallback
import com.kakao.vectormap.KakaoMapSdk
import com.kakao.vectormap.LatLng
import com.kakao.vectormap.MapAuthException
import com.kakao.vectormap.MapLifeCycleCallback
import com.kakao.vectormap.MapView
import com.kakao.vectormap.camera.CameraAnimation
import com.kakao.vectormap.camera.CameraUpdateFactory
import com.kakao.vectormap.label.LabelLayerOptions
import com.kakao.vectormap.label.LabelOptions
import com.kakao.vectormap.label.LabelStyle
import com.kakao.vectormap.label.LabelStyles
import com.kakao.vectormap.route.RouteLineOptions
import com.kakao.vectormap.route.RouteLineSegment
import com.kakao.vectormap.route.RouteLineStyle
import com.kakao.vectormap.route.RouteLineStyles
import com.kakao.vectormap.shape.LatLngVertex
import com.kakao.vectormap.shape.MapPoints
import com.kakao.vectormap.shape.PolygonOptions
import com.kakao.vectormap.shape.ShapeLayerOptions
import com.kakao.vectormap.utils.MapUtils

// The map behind the whole app (Kakao Maps SDK), with the chosen route drawn on it.
// When the map cannot be shown, a note says why in its place.
@Composable
internal fun RouteMap(
    // Null when no route is chosen.
    route: Route?,
    // How much of the top is hidden under the buttons and the panel. The route is
    // placed in the part that can be seen.
    coveredTop: Dp,
    // The Kakao native app key. Without it there is no map, only a note.
    nativeAppKey: String,
    modifier: Modifier = Modifier,
    mapControls: Boolean = true,
    tripRequest: SearchRequest? = null,
    // The areas of rain to lay over the map, where the traveller is on a trip under way,
    // and the place picked on the rain graph.
    rain: RainFrame? = null,
    traveller: MapTraveller? = null,
    marker: Point? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // Null when the Kakao SDK is ready to use, otherwise why it is not.
    val setupProblem = remember(nativeAppKey) { prepareKakaoMaps(context, nativeAppKey) }
    // Set once the map is ready, cleared again when it stops.
    var kakaoMap by remember { mutableStateOf<KakaoMap?>(null) }
    var mapError by remember { mutableStateOf<String?>(null) }

    val coveredPixels = with(density) { coveredTop.roundToPx() }
    val marginPixels = with(density) { 40.dp.roundToPx() }

    val map = kakaoMap
    LaunchedEffect(map, route) {
        if (map != null) drawRoute(map, route)
    }
    LaunchedEffect(map, rain) {
        if (map != null) drawRain(map, rain)
    }
    LaunchedEffect(map, traveller, marker) {
        if (map != null) drawProgress(map, traveller, marker)
    }
    // On a trip under way the camera follows the traveller's dot, closer in than the whole
    // route. Dragging or pinching the map stops that, so the traveller can look around;
    // the centre button starts it again. followZoom is kept here because the zoom buttons
    // change it while following.
    val onTrip = traveller != null
    var following by remember { mutableStateOf(true) }
    var followZoom by remember { mutableIntStateOf(FOLLOW_ZOOM_LEVEL) }
    LaunchedEffect(onTrip) { if (onTrip) following = true }
    val follow = following && onTrip
    // Tell the map which part is hidden, and move the route into the part that can
    // be seen. This is done again when the panel opens, folds or changes size.
    val bottomPixels = with(density) { 30.dp.roundToPx() }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    // The map keeps drawing in the area it had when the view grows (the panel folding away),
    // leaving the rest blank, so it is told its new size.
    LaunchedEffect(map, viewport) {
        if (map == null || viewport.width <= 0 || viewport.height <= 0) return@LaunchedEffect
        val drawn = map.viewport
        if (drawn.width() != viewport.width || drawn.height() != viewport.height) map.setViewport(viewport.width, viewport.height)
    }
    LaunchedEffect(map, route, coveredPixels, bottomPixels, viewport, onTrip) {
        if (map == null || viewport.height <= coveredPixels + bottomPixels) return@LaunchedEffect
        map.setPadding(0, coveredPixels, 0, bottomPixels)
        if (route != null && !onTrip) showWholeRoute(map, route, minOf(marginPixels, (viewport.height - coveredPixels - bottomPixels) / 4))
    }
    val here = traveller?.point
    LaunchedEffect(map, here, follow, followZoom, coveredPixels, viewport) {
        if (map == null || here == null || !follow) return@LaunchedEffect
        map.moveCamera(CameraUpdateFactory.newCenterPosition(LatLng.from(here.lat, here.lon), followZoom), CameraAnimation.from(400))
    }

    Box(
        modifier = modifier.onSizeChanged { viewport = it }
            .pointerInput(onTrip) {
                if (!onTrip) return@pointerInput
                // Only watches the touches (Initial pass, nothing consumed): the map still
                // gets them. A tap does not stop following; a drag or a second finger does.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!finger.pressed) break
                        if (event.changes.size > 1 || (finger.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            following = false
                            break
                        }
                    }
                }
            }
            .semantics {
            contentDescription = if (route == null) "Map" else "Map, ${tripName(route)}"
            val shown = listOfNotNull("rain areas".takeIf { rain != null },
                (if (follow) "your position, followed" else "your position").takeIf { traveller != null },
                "the moment picked on the rain graph".takeIf { marker != null })
            if (shown.isNotEmpty()) stateDescription = "Showing ${shown.joinToString(", ")}"
        }
    ) {
        val problem = setupProblem ?: mapError
        if (problem != null) {
            MapSketch(route, tripRequest, problem, coveredTop, if (setupProblem == null) ({ mapError = null }) else null,
                rain, traveller, marker)
        } else {
            KakaoMapView(
                onReady = { kakaoMap = it },
                onStopped = { kakaoMap = null },
                onError = { error ->
                    kakaoMap = null
                    mapError = describeMapError(context, error)
                }
            )
            if (map == null) {
                // Covers the empty surface until the first map picture is there.
                MapNotice("Loading map…")
            } else if (mapControls) {
                ZoomButtons(
                    map,
                    // While following, the zoom buttons set how close the camera follows.
                    onZoom = if (follow) ({ step -> followZoom = (followZoom + step).coerceIn(MIN_FOLLOW_ZOOM, MAX_FOLLOW_ZOOM) }) else null,
                    recenterLabel = if (onTrip && !follow) "Follow my position" else "Recenter map",
                    onRecenter = {
                        if (onTrip) following = true
                        else if (route != null && drawableParts(route).isNotEmpty()) showWholeRoute(map, route, marginPixels)
                        else map.moveCamera(CameraUpdateFactory.newCenterPosition(SEOUL_CITY_HALL, START_ZOOM_LEVEL))
                    },
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }
        }
    }
}

// Starts the Kakao SDK once. Returns null when it is ready, otherwise a text for the user.
private fun prepareKakaoMaps(context: Context, nativeAppKey: String): String? {
    if (nativeAppKey.isBlank()) {
        if (com.example.rainroute.BuildConfig.BUILD_TYPE == "preview") return "RainRoute Preview uses a schematic unless a Kakao map key is registered for its separate package. Set RAINROUTE_PREVIEW_MAP_KEY to enable street maps. Routes and radar still come from your server."
        return "No Kakao native app key is configured. See secrets.example.properties to enable the live map."
    }
    if (KakaoMapSdk.isInitialized()) return null
    return try {
        KakaoMapSdk.init(context.applicationContext, nativeAppKey)
        null
    } catch (e: IllegalArgumentException) {
        "Could not start Kakao Maps: ${e.message}"
    } catch (e: LinkageError) {
        // The SDK only has ARM libraries, so it cannot run on an x86 emulator.
        "Kakao Maps requires an ARM device or emulator."
    }
}

private fun describeMapError(context: Context, error: Exception?): String {
    if (error is MapAuthException) {
        // The usual cause is the registration in the Kakao developer console, so the
        // two values that have to be registered there are shown as well.
        return "Kakao Maps authentication failed (error ${error.errorCode}).\n" +
            "Check the native app key, Android platform registration and Kakao Maps settings in the developer console.\n\n" +
            "Package name: ${context.packageName}\n" +
            "Key hash: ${MapUtils.getHashKey(context)}"
    }
    Log.e("RouteMap", "Kakao map error", error)
    return "Could not display the map."
}

// The Kakao map itself, which is an Android view.
@Composable
private fun KakaoMapView(
    onReady: (KakaoMap) -> Unit,
    onStopped: () -> Unit,
    onError: (Exception?) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var mapView by remember { mutableStateOf<MapView?>(null) }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { viewContext ->
            val view = MapView(viewContext)
            mapView = view
            view.start(
                object : MapLifeCycleCallback() {
                    // These arrive later on the main thread, possibly after the view
                    // has been let go, so each one checks that it is still the current view.
                    override fun onMapDestroy() {
                        if (mapView === view) onStopped()
                    }

                    override fun onMapError(error: Exception?) {
                        if (mapView === view) onError(error)
                    }
                },
                object : KakaoMapReadyCallback() {
                    override fun getPosition(): LatLng = SEOUL_CITY_HALL

                    override fun getZoomLevel(): Int = START_ZOOM_LEVEL

                    override fun onMapReady(map: KakaoMap) {
                        if (mapView !== view) return
                        // The app only needs a flat map, north up.
                        map.setGestureEnable(GestureType.Tilt, false)
                        map.setGestureEnable(GestureType.Rotate, false)
                        if (!map.setPoiLanguage("en")) Log.i("RouteMap", "English map labels are unavailable")
                        onReady(map)
                    }
                }
            )
            view
        },
        onRelease = { view ->
            if (mapView === view) {
                mapView = null
                onStopped()
            }
            // The SDK only does this by itself when the whole activity is closing.
            view.finish()
        }
    )

    // The SDK asks to be told when the app goes to the background and comes back.
    val view = mapView
    DisposableEffect(lifecycleOwner, view) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view?.resume()
                Lifecycle.Event.ON_PAUSE -> view?.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun ZoomButtons(
    map: KakaoMap,
    // Null: the buttons zoom the map itself. Otherwise they are passed +1 or -1.
    onZoom: ((Int) -> Unit)?,
    recenterLabel: String,
    onRecenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Above the Kakao logo in the bottom right corner, which must stay visible.
    Surface(
        shape = RoundedCornerShape(8.dp),
        shadowElevation = 4.dp,
        modifier = modifier.padding(end = 12.dp, bottom = 40.dp)
    ) {
        Column {
            IconButton(onClick = { if (onZoom != null) onZoom(1) else map.moveCamera(CameraUpdateFactory.zoomIn(), CameraAnimation.from(200)) }) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "Zoom in")
            }
            IconButton(onClick = { if (onZoom != null) onZoom(-1) else map.moveCamera(CameraUpdateFactory.zoomOut(), CameraAnimation.from(200)) }) {
                Icon(painterResource(R.drawable.ic_remove), contentDescription = "Zoom out")
            }
            IconButton(onClick = onRecenter) {
                Icon(painterResource(R.drawable.ic_center), contentDescription = recenterLabel)
            }
        }
    }
}

// Shown in place of the map when it cannot be displayed (or is not there yet).
@Composable
private fun MapNotice(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE8E6E1)),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.Black, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
    }
}

// The parts of the route that can be drawn: the SDK needs at least two points per line.
private fun drawableParts(route: Route) = route.segments.filter { it.path.size >= 2 }

// Removes what was drawn before and draws the route, each part in its own colour,
// with a dot at the start and at the end.
private fun drawRoute(map: KakaoMap, route: Route?) {
    // The route gets layers of its own (made on first use), so clearing it does
    // not touch anything else on the map.
    val lineLayer = map.routeLineManager?.addLayer(LINE_LAYER)
    val markerLayer = map.labelManager?.addLayer(LabelLayerOptions.from(MARKER_LAYER))
    lineLayer?.removeAll()
    markerLayer?.removeAll()

    val parts = if (route == null) listOf() else drawableParts(route)
    if (parts.isEmpty()) return

    val lineParts = parts.map { segment ->
        val style = RouteLineStyle.from(
            LINE_WIDTH, segmentColor(segment).toArgb(),
            LINE_EDGE_WIDTH, Color.White.toArgb()
        )
        RouteLineSegment.from(segment.path.map { LatLng.from(it.lat, it.lon) }, RouteLineStyles.from(style))
    }
    lineLayer?.addRouteLine(RouteLineOptions.from(lineParts))

    val start = parts.first().path.first()
    val end = parts.last().path.last()
    markerLayer?.addLabel(LabelOptions.from(LatLng.from(start.lat, start.lon)).setStyles(startMarker).setClickable(false))
    markerLayer?.addLabel(LabelOptions.from(LatLng.from(end.lat, end.lon)).setStyles(endMarker).setClickable(false))
}

// Lays the areas of rain over the map, under the route. Each is a filled outline with the
// dry places inside it cut out; heavier rain goes on top of the lighter rain around it.
private fun drawRain(map: KakaoMap, rain: RainFrame?) {
    try {
        val shapes = map.shapeManager ?: return
        val layer = shapes.getLayer(RAIN_LAYER) ?: shapes.addLayer(ShapeLayerOptions.from(RAIN_LAYER, RAIN_Z_ORDER)) ?: return
        layer.removeAll()
        rain?.areas?.forEach { area ->
            if (area.outline.size < 3) return@forEach
            val points = MapPoints.fromLatLng(area.outline.map { LatLng.from(it.lat, it.lon) })
            val holes = area.holes.filter { it.size >= 3 }.map { hole -> LatLngVertex.from(hole.map { LatLng.from(it.lat, it.lon) }) }
            if (holes.isNotEmpty()) points.setHolePoints(*holes.toTypedArray())
            layer.addPolygon(PolygonOptions.from(points, rainAreaColor(area.level).toArgb()))
        }
    } catch (failure: RuntimeException) {
        // The map and the route on it are worth more than the layer over them.
        Log.e("RouteMap", "Could not draw the rain areas", failure)
    }
}

// The traveller's dot with the route behind them faded, and the place picked on the rain graph.
private fun drawProgress(map: KakaoMap, traveller: MapTraveller?, marker: Point?) {
    try {
        val lines = map.routeLineManager?.let { it.getLayer(TRAVELLED_LAYER) ?: it.addLayer(TRAVELLED_LAYER, PROGRESS_Z_ORDER) }
        val places = map.labelManager?.let {
            it.getLayer(PLACE_LAYER) ?: it.addLayer(LabelLayerOptions.from(PLACE_LAYER).setZOrder(PROGRESS_Z_ORDER + 2))
        }
        lines?.removeAll()
        places?.removeAll()
        if (traveller != null) {
            if (traveller.behind.size >= 2) {
                val faded = RouteLineStyle.from(LINE_WIDTH, Color.White.copy(alpha = .62f).toArgb())
                lines?.addRouteLine(RouteLineOptions.from(listOf(RouteLineSegment.from(
                    traveller.behind.map { LatLng.from(it.lat, it.lon) }, RouteLineStyles.from(faded)))))
            }
            places?.addLabel(LabelOptions.from(LatLng.from(traveller.point.lat, traveller.point.lon))
                .setStyles(if (traveller.located) locatedMarker else clockMarker).setClickable(false))
        }
        if (marker != null) {
            places?.addLabel(LabelOptions.from(LatLng.from(marker.lat, marker.lon)).setStyles(pickedMarker).setClickable(false))
        }
    } catch (failure: RuntimeException) {
        Log.e("RouteMap", "Could not draw the trip's progress", failure)
    }
}

// Moves the camera so that the whole route fits in the part of the map that can be seen.
private fun showWholeRoute(map: KakaoMap, route: Route, marginPixels: Int) {
    val points = drawableParts(route).flatMap { it.path }.map { LatLng.from(it.lat, it.lon) }
    if (points.isEmpty()) return
    val fit = CameraUpdateFactory.fitMapPoints(points.toTypedArray(), marginPixels) ?: return
    map.moveCamera(fit, CameraAnimation.from(400))
}

// A round dot, drawn here so that no image file is needed. Each one is made only
// once, because the SDK keeps a copy of every bitmap it is given.
private fun dotMarker(styleId: String, color: Int): LabelStyles {
    val size = (22 * Resources.getSystem().displayMetrics.density).toInt()
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val middle = size / 2f
    paint.color = Color.White.toArgb()
    canvas.drawCircle(middle, middle, middle, paint)
    paint.color = color
    canvas.drawCircle(middle, middle, middle * 0.7f, paint)
    val style = LabelStyle.from(bitmap)
        // The bitmap already has the right size for this screen.
        .setApplyDpScale(false)
        // The middle of the dot is on the place (the default is the bottom edge).
        .setAnchorPoint(0.5f, 0.5f)
    return LabelStyles.from(styleId, style)
}

private val startMarker by lazy { dotMarker("rainroute_start", Color(0xFF2E7D32).toArgb()) }
private val endMarker by lazy { dotMarker("rainroute_end", Color(0xFFC62828).toArgb()) }
private val locatedMarker by lazy { dotMarker("rainroute_me", Color(0xFF44628F).toArgb()) }
private val clockMarker by lazy { dotMarker("rainroute_me_clock", Color(0xFF7D8997).toArgb()) }
private val pickedMarker by lazy { dotMarker("rainroute_picked", SCRUB_COLOR.toArgb()) }

private val SEOUL_CITY_HALL = LatLng.from(37.5665, 126.9780)
// Kakao zoom levels: a higher number is closer. 11 shows most of Seoul.
private const val START_ZOOM_LEVEL = 11
// How close the camera follows the traveller: 16 shows a few streets around them.
private const val FOLLOW_ZOOM_LEVEL = 16
private const val MIN_FOLLOW_ZOOM = 12
private const val MAX_FOLLOW_ZOOM = 19

private const val LINE_LAYER = "rainroute_lines"
private const val MARKER_LAYER = "rainroute_markers"
private const val RAIN_LAYER = "rainroute_rain"
private const val TRAVELLED_LAYER = "rainroute_travelled"
private const val PLACE_LAYER = "rainroute_places"
// The SDK's own layers for route lines and shapes sit at 10000 and its labels at 10001:
// the rain goes under the route, the trip's progress over it.
private const val RAIN_Z_ORDER = 9000
private const val PROGRESS_Z_ORDER = 10001
// The SDK scales these with its own screen density setting.
private const val LINE_WIDTH = 12f
private const val LINE_EDGE_WIDTH = 2f
