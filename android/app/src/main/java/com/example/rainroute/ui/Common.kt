package com.example.rainroute.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

// "뒤로" and the title of the screen. Null leaves out the title.
@Composable
fun ScreenHeader(title: String?, onBack: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            TextButton(onClick = onBack) {
                Text("뒤로")
            }
        }
        if (title != null) Text(title)
    }
}

// Where the rain numbers on a screen come from, one line under them like the OpenStreetMap
// credit, e.g. "비 정보: 기상청 레이더 자료를 재가공". KMA's data has to be credited on the
// screen that shows it.
@Composable
fun RainCredit(source: String) {
    Text(
        "비 정보: $source",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

// The colours of the parts of a route, on the map and in the list of its steps.
val SUBWAY_COLOR = Color(0xFF1E5BC6)
val BUS_COLOR = Color(0xFF2E9E44)
val WALK_COLOR = Color(0xFF6B6B6B)
val INDOOR_COLOR = Color(0xFFA8A8A8)
val RAIN_COLOR = Color(0xFFE53935)

fun segmentColor(segment: RouteSegment): Color {
    // Under a roof is as dry as indoors.
    if (segment.covered) return INDOOR_COLOR
    // Outdoors in the rain is what the user wants to know about most.
    if (segment.rainMinutes != null && segment.rainMinutes > 0) return RAIN_COLOR
    return when (segment.type) {
        SegmentType.SUBWAY -> SUBWAY_COLOR
        SegmentType.BUS -> BUS_COLOR
        SegmentType.INDOOR_WALK -> INDOOR_COLOR
        SegmentType.WALK, SegmentType.WAIT -> WALK_COLOR
    }
}

fun routeSummary(route: Route): String {
    val rain = when {
        route.rainMinutes == null -> "비 정보 없음"
        route.rainMinutes > 0 && route.peakRainRate != null ->
            "비 ${durationLabel(route.rainMinutes)}(${rainIntensityLabel(route.peakRainRate)})"
        else -> "비 ${durationLabel(route.rainMinutes)}"
    }
    val parts = mutableListOf(durationLabel(route.totalMinutes), rain)
    route.rainProbability?.takeIf { route.rainMinutes != null }?.let {
        parts.add("비 맞을 확률 ${(it * 100).roundToInt()}% (RainRoute 추정)")
    }
    route.radarReplayAt?.let { parts.add("레이더 재생 ${radarTimeLabel(it)}") }
    // A walk is free, and the fare is 0 when the provider did not give one.
    if (route.fare > 0) parts.add("${"%,d".format(Locale.KOREA, route.fare)}원")
    parts.add(if (route.transfers > 0) "환승 ${route.transfers}회" else "환승 없음")
    return parts.joinToString(" · ")
}

// How heavy rain is, in the words of the Korea Meteorological Administration for rain
// per hour (예보용어해설, 강수 표현): 약한 비 1~3mm, (보통) 비 3~15mm, 강한 비 15~30mm,
// 매우 강한 비 30mm 이상, and 빗방울 below 0.1mm. KMA leaves 0.1~1mm without a name;
// it is counted as 약한 비 here, because even light rain wets the traveller.
fun rainIntensityLabel(mmPerHour: Double): String {
    return when {
        mmPerHour < 0.1 -> "빗방울"
        mmPerHour < 3.0 -> "약한 비"
        mmPerHour < 15.0 -> "보통 비"
        mmPerHour < 30.0 -> "강한 비"
        else -> "매우 강한 비"
    }
}

// "2.4mm/h", "18mm/h".
fun rainRateLabel(mmPerHour: Double): String {
    return if (mmPerHour < 10) "%.1fmm/h".format(Locale.KOREA, mmPerHour) else "${mmPerHour.roundToInt()}mm/h"
}

// "45분", "1시간 53분", "2시간".
fun durationLabel(minutes: Int): String {
    if (minutes < 60) return "${minutes}분"
    val rest = minutes % 60
    return if (rest == 0) "${minutes / 60}시간" else "${minutes / 60}시간 ${rest}분"
}

fun segmentLabel(type: SegmentType): String {
    return when (type) {
        SegmentType.WALK -> "도보"
        SegmentType.BUS -> "버스"
        SegmentType.SUBWAY -> "지하철"
        SegmentType.INDOOR_WALK -> "실내 이동"
        SegmentType.WAIT -> "대기"
    }
}

// The answers to "비를 얼마나 피하고 싶나요?", from the left end of the slider to the right.
fun rainAvoidanceLabel(level: RainAvoidance): String {
    return when (level) {
        RainAvoidance.VERY_LOW -> "아주 조금"
        RainAvoidance.LOW -> "조금"
        RainAvoidance.MEDIUM -> "보통"
        RainAvoidance.HIGH -> "많이"
        RainAvoidance.VERY_HIGH -> "아주 많이"
    }
}

// The app is about Seoul, so times are Seoul times whatever the phone is set to.
private val SEOUL = ZoneId.of("Asia/Seoul")
private val TIME_OF_DAY = DateTimeFormatter.ofPattern("a hh:mm", Locale.KOREAN)

// The current time in Seoul, without seconds.
fun seoulNow(): LocalDateTime {
    return LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.MINUTES)
}

// "오늘", "내일", "모레", or the date for days further away: "11월 20일 (금)", or
// short "20일" where there is little room. The time picker only reaches six days ahead.
fun dayLabel(day: LocalDate, today: LocalDate, short: Boolean = false): String {
    val weekday = day.format(DateTimeFormatter.ofPattern("E", Locale.KOREAN))
    return when (ChronoUnit.DAYS.between(today, day)) {
        0L -> "오늘"
        1L -> "내일"
        2L -> "모레"
        else -> if (short) "${day.dayOfMonth}일" else "${day.monthValue}월 ${day.dayOfMonth}일 ($weekday)"
    }
}

// For example "오늘 오후 03:22 출발". Null means leaving now.
fun departureLabel(departure: LocalDateTime?): String {
    if (departure == null) return "지금 출발"
    val day = dayLabel(departure.toLocalDate(), seoulNow().toLocalDate())
    return "$day ${departure.format(TIME_OF_DAY)} 출발"
}
