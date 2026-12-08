package com.example.rainroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.rainroute.R
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun ScreenHeader(title: String?, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BackButton(onBack)
        if (title != null) Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun BackButton(onBack: () -> Unit) {
    Surface(onClick = onBack, modifier = Modifier.size(44.dp), shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_chevron_left), "Back", Modifier.size(22.dp))
        }
    }
}

@Composable
internal fun RainCredit(source: String) {
    val credit = if ("기상청" in source) "$source (KMA radar data, processed)" else source
    Text("Rain data: $credit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal val SUBWAY_COLOR = Color(0xFFB59A4A)
internal val BUS_COLOR = Color(0xFF3E9A5B)
internal val WALK_COLOR = Color(0xFF6F7C90)
internal val INDOOR_COLOR = Color(0xFFA9B8CE)
internal val RAIN_COLOR = Color(0xFF44628F)
internal val RAIN_STRIPE_COLOR = Color(0xFFA9BEDD)

// The colours the lines have on Seoul's subway maps and signs, by PlaceLabels.subwayLine.
private val subwayLineColors = mapOf(
    "01호선" to 0xFF0052A4, "02호선" to 0xFF00A84D, "03호선" to 0xFFEF7C1C, "04호선" to 0xFF00A5DE,
    "05호선" to 0xFF996CAC, "06호선" to 0xFFCD7C2F, "07호선" to 0xFF747F00, "08호선" to 0xFFE6186C,
    "09호선" to 0xFFBDB092, "경의선" to 0xFF77C4A3, "경춘선" to 0xFF0C8E72, "경강선" to 0xFF0054A6,
    "공항철도" to 0xFF0090D2, "수인분당선" to 0xFFF5A200, "신분당선" to 0xFFD4003B, "신림선" to 0xFF6789CA,
    "서해선" to 0xFF8FC31F, "우이신설경전철" to 0xFFB0CE18, "김포도시철도" to 0xFFA17800,
    "용인경전철" to 0xFF509F22, "의정부경전철" to 0xFFFDA600, "인천선" to 0xFF7CA8D5,
    "인천2호선" to 0xFFED8B00, "GTX-A" to 0xFF9A6292,
).mapValues { Color(it.value) }

internal fun isInRain(segment: RouteSegment) = !segment.covered && (segment.rainMinutes ?: 0) > 0

internal fun segmentColor(segment: RouteSegment): Color = when {
    segment.covered -> INDOOR_COLOR
    isInRain(segment) -> RAIN_COLOR
    else -> when (segment.type) {
        SegmentType.SUBWAY -> PlaceLabels.subwayLine(segment)?.let(subwayLineColors::get) ?: SUBWAY_COLOR
        SegmentType.BUS -> BUS_COLOR
        SegmentType.INDOOR_WALK -> INDOOR_COLOR
        SegmentType.WALK, SegmentType.WAIT -> WALK_COLOR
    }
}

internal fun rainRateLabel(rate: Double) =
    if (rate < 10) "%.1f mm/h".format(Locale.ENGLISH, rate) else "${rate.roundToInt()} mm/h"

internal fun rainAvoidanceLabel(level: RainAvoidance) = when (level) {
    RainAvoidance.VERY_LOW -> "Lowest"
    RainAvoidance.LOW -> "Low"
    RainAvoidance.MEDIUM -> "Medium"
    RainAvoidance.HIGH -> "High"
    RainAvoidance.VERY_HIGH -> "Highest"
}

internal fun seoulNow(): LocalDateTime = LocalDateTime.now(ZoneId.of("Asia/Seoul")).truncatedTo(ChronoUnit.MINUTES)
