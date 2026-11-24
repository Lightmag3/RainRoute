package com.example.rainroute.ui.map

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.rainroute.R
import com.example.rainroute.data.Route
import com.example.rainroute.ui.segmentColor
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
import com.kakao.vectormap.utils.MapUtils

// The map behind the whole app (Kakao Maps SDK), with the chosen route drawn on it.
// When the map cannot be shown, a note says why in its place.
@Composable
fun RouteMap(
    // Null when no route is chosen.
    route: Route?,
    // How much of the top is hidden under the buttons and the panel. The route is
    // placed in the part that can be seen.
    coveredTop: Dp,
    // The Kakao native app key. Without it there is no map, only a note.
    nativeAppKey: String,
    modifier: Modifier = Modifier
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
    // Tell the map which part is hidden, and move the route into the part that can
    // be seen. This is done again when the panel opens, folds or changes size.
    LaunchedEffect(map, route, coveredPixels) {
        if (map == null) return@LaunchedEffect
        map.setPadding(0, coveredPixels, 0, 0)
        if (route != null) showWholeRoute(map, route, marginPixels)
    }

    Box(
        modifier = modifier.semantics {
            contentDescription = if (route == null) "지도" else "지도, ${route.name} 경로 표시"
        }
    ) {
        val problem = setupProblem ?: mapError
        if (problem != null) {
            MapNotice(problem)
            if (setupProblem == null) {
                // Starts the map again.
                TextButton(
                    onClick = { mapError = null },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 48.dp)
                ) {
                    Text("다시 시도")
                }
            }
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
                MapNotice("지도를 불러오는 중입니다…")
            } else {
                ZoomButtons(map, modifier = Modifier.align(Alignment.BottomEnd))
            }
        }
    }
}

// Starts the Kakao SDK once. Returns null when it is ready, otherwise a text for the user.
private fun prepareKakaoMaps(context: Context, nativeAppKey: String): String? {
    if (nativeAppKey.isBlank()) {
        return "카카오 네이티브 앱 키가 설정되지 않아 지도를 표시할 수 없습니다.\n" +
            "secrets.example.properties를 참고하세요."
    }
    if (KakaoMapSdk.isInitialized()) return null
    return try {
        KakaoMapSdk.init(context.applicationContext, nativeAppKey)
        null
    } catch (e: IllegalArgumentException) {
        "카카오 지도를 시작할 수 없습니다: ${e.message}"
    } catch (e: LinkageError) {
        // The SDK only has ARM libraries, so it cannot run on an x86 emulator.
        "이 기기에서는 카카오 지도를 사용할 수 없습니다. ARM 기기나 ARM 에뮬레이터가 필요합니다."
    }
}

private fun describeMapError(context: Context, error: Exception?): String {
    if (error is MapAuthException) {
        // The usual cause is the registration in the Kakao developer console, so the
        // two values that have to be registered there are shown as well.
        return "카카오 지도 인증에 실패했습니다 (오류 ${error.errorCode}).\n" +
            "카카오 개발자 콘솔에서 네이티브 앱 키, Android 플랫폼 등록, 카카오맵 사용 설정을 확인하세요.\n\n" +
            "패키지 이름: ${context.packageName}\n" +
            "키 해시: ${MapUtils.getHashKey(context)}"
    }
    Log.e("RouteMap", "Kakao map error", error)
    return "지도를 표시하지 못했습니다."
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
private fun ZoomButtons(map: KakaoMap, modifier: Modifier = Modifier) {
    // Above the Kakao logo in the bottom right corner, which must stay visible.
    Surface(
        shape = RoundedCornerShape(8.dp),
        shadowElevation = 4.dp,
        modifier = modifier.padding(end = 12.dp, bottom = 40.dp)
    ) {
        Column {
            IconButton(onClick = { map.moveCamera(CameraUpdateFactory.zoomIn(), CameraAnimation.from(200)) }) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "확대")
            }
            IconButton(onClick = { map.moveCamera(CameraUpdateFactory.zoomOut(), CameraAnimation.from(200)) }) {
                Icon(painterResource(R.drawable.ic_remove), contentDescription = "축소")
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

// Moves the camera so that the whole route fits in the part of the map that can be seen.
private fun showWholeRoute(map: KakaoMap, route: Route, marginPixels: Int) {
    val points = drawableParts(route).flatMap { it.path }.map { LatLng.from(it.lat, it.lon) }
    val fit = CameraUpdateFactory.fitMapPoints(points.toTypedArray(), marginPixels) ?: return
    map.moveCamera(fit, CameraAnimation.from(400))
}

// A round dot, drawn here so that no image file is needed. Each one is made only
// once, because the SDK keeps a copy of every bitmap it is given.
private fun dotMarker(styleId: String, color: Int): LabelStyles {
    val size = (22 * Resources.getSystem().displayMetrics.density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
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

private val SEOUL_CITY_HALL = LatLng.from(37.5665, 126.9780)
// Kakao zoom levels: a higher number is closer. 11 shows most of Seoul.
private const val START_ZOOM_LEVEL = 11

private const val LINE_LAYER = "rainroute_lines"
private const val MARKER_LAYER = "rainroute_markers"
// The SDK scales these with its own screen density setting.
private const val LINE_WIDTH = 12f
private const val LINE_EDGE_WIDTH = 2f
