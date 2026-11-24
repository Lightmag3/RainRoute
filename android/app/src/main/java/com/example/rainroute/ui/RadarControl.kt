package com.example.rainroute.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.rainroute.BuildConfig
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.data.rain.RainRouteException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val radarTime = DateTimeFormatter.ofPattern("uuuu년 M월 d일 HH:mm", Locale.KOREA)
    .withZone(ZoneId.of("Asia/Seoul"))

internal fun radarTimeLabel(time: Instant): String = radarTime.format(time)

private val legend = listOf(
    "무강수" to Color(0xFFE6EDF0),
    "약함" to Color(0xFF72B8EE),
    "보통" to Color(0xFF2369B1),
    "강함" to Color(0xFFD88427),
    "자료 없음" to Color(0xFF7D8997)
)
private val pixelColors = legend.map { it.second.toArgb() }.toIntArray()

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RadarControl(
    replay: Boolean,
    onReplayChange: (Boolean) -> Unit,
    load: suspend (Boolean) -> RadarPreview,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    ElevatedButton(onClick = { open = true }, modifier = modifier) {
        Text(if (replay) "레이더 재생 중" else "레이더")
    }
    if (!open) return

    var requestedReplay by remember { mutableStateOf(replay) }
    var refresh by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<RadarPreview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var replayAvailable by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(requestedReplay, refresh) {
        preview = null
        error = null
        try {
            val frame = load(requestedReplay)
            preview = frame
            replayAvailable = frame.replayAvailable
            onReplayChange(frame.replay)
        } catch (failure: RainRouteException) {
            error = failure.message ?: "레이더 자료를 불러오지 못했습니다."
        }
    }

    Dialog(onDismissRequest = { open = false }) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("강수 레이더", style = MaterialTheme.typography.titleLarge)
                if (BuildConfig.DEBUG) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !requestedReplay,
                            onClick = {
                                onReplayChange(false)
                                requestedReplay = false
                            },
                            label = { Text("현재 관측") }
                        )
                        FilterChip(
                            selected = requestedReplay,
                            enabled = replayAvailable != false,
                            onClick = { requestedReplay = true },
                            label = { Text("과거 관측 재생") }
                        )
                    }
                }
                val frame = preview
                val problem = error
                when {
                    frame != null -> RadarObservation(frame)
                    problem != null -> Text(problem, color = MaterialTheme.colorScheme.error)
                    else -> Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp))
                        Text("관측을 불러오는 중")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { refresh++ }, enabled = frame != null || problem != null) {
                        Text(if (problem == null) "새로고침" else "다시 시도")
                    }
                    TextButton(onClick = { open = false }) { Text("닫기") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RadarObservation(frame: RadarPreview) {
    val image = remember(frame) {
        val pixels = IntArray(frame.cells.length) { pixelColors[frame.cells[it] - '0'] }
        Bitmap.createBitmap(pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val time = radarTimeLabel(frame.observedAt)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            if (frame.replay) "$time 관측 재생" else "$time 관측 · 한국시간",
            style = MaterialTheme.typography.bodyMedium,
            color = if (frame.replay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
        if (frame.replay) Text("이후 길찾기에 적용", style = MaterialTheme.typography.bodySmall)
    }
    Text("서울 주변 · 북쪽 ↑", style = MaterialTheme.typography.labelMedium)
    Image(
        painter = remember(image) { BitmapPainter(image, filterQuality = FilterQuality.None) },
        contentDescription = "서울 주변 500m 격자 강수 관측",
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().height(200.dp)
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        legend.forEach { (label, color) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Text(
        "기상청 「레이더 강수량(HSR)」을 RainRoute 팀이 재가공",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
