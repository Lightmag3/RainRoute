package com.example.rainroute.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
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
internal fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BackButton(onBack)
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun BackButton(onBack: () -> Unit) {
    Surface(onClick = onBack, modifier = Modifier.size(44.dp), shape = CircleShape, shadowElevation = 2.dp) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_chevron_left), "Back", Modifier.size(22.dp))
        }
    }
}

@Composable
internal fun PaperCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), shadowElevation = 2.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

internal val SUBWAY_COLOR = Color(0xFFB9AF97)
internal val BUS_COLOR = Color(0xFF57A648)
internal val WALK_COLOR = Color(0xFF9BA9BA)
internal val INDOOR_COLOR = Color(0xFFCFD9E6)
internal val RAIN_COLOR = Color(0xFF44628F)

internal fun segmentColor(segment: RouteSegment): Color = when {
    segment.covered -> INDOOR_COLOR
    (segment.rainMinutes ?: 0) > 0 -> RAIN_COLOR
    else -> when (segment.type) {
        SegmentType.SUBWAY -> SUBWAY_COLOR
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
