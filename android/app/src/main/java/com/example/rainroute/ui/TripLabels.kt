package com.example.rainroute.ui

import com.example.rainroute.data.OpeningHours
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal val tripClock: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
internal const val NO_RAIN_INFO = "강수 정보 없음"
internal fun exposureLabel(minutes: Int?): String = minutes?.let { "$it min in rain" } ?: NO_RAIN_INFO
private val tripDay = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

internal fun tripDeparture(departure: LocalDateTime?): String {
    if (departure == null) return "Leaving now"
    val today = seoulNow().toLocalDate()
    val day = when (departure.toLocalDate()) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> departure.format(tripDay)
    }
    return "Leaving $day ${departure.format(tripClock)}"
}

internal fun tripName(route: Route) = route.name.split(" → ").joinToString(" → ") {
    when (it) {
        "걸어서 이동" -> "Walk all the way"
        "대중교통" -> "Public transit"
        "버스" -> "Bus"
        "지하철" -> "Subway"
        "건물 통과 지름길" -> "Building shortcut"
        "도보 후 7016번 버스" -> "Walk + Bus 7016"
        "7016번 버스 후 도보" -> "Bus 7016 + walk"
        "9호선 + 지하 통로" -> "Line 9 → Line 2"
        else -> PlaceLabels.name(it)
    }
}

internal fun stepName(segment: RouteSegment) = when {
    segment.indoorShortcut -> "Building shortcut"
    else -> when (segment.type) {
        SegmentType.WALK -> "Walk"
        SegmentType.INDOOR_WALK -> "Indoor walk"
        SegmentType.WAIT -> "Wait"
        SegmentType.BUS -> "Bus"
        SegmentType.SUBWAY -> "Subway"
    }
}

internal fun OpeningHours.tripLabel() = if (allDay) "Open 24 hours" else "Open until $closes"

internal fun tripFacts(route: Route) = buildList {
    if (route.fare > 0) add("₩%,d".format(Locale.ENGLISH, route.fare))
    add(when (route.transfers) {
        0 -> "No transfers"
        1 -> "1 transfer"
        else -> "${route.transfers} transfers"
    })
}.joinToString(" · ")

internal fun forecastFacts(route: Route) = buildList {
    if (route.rainMinutes != null) route.rainProbability?.let {
        add("${(it * 100).roundToInt()}% chance of rain exposure (RainRoute estimate)")
    }
    route.radarReplayAt?.let {
        val time = it.atZone(ZoneId.of("Asia/Seoul"))
        add("Radar replay · ${time.format(tripDay)}, ${time.format(tripClock)} KST")
    }
}.joinToString(" · ")

internal fun rainKind(peak: Double?) = when {
    peak == null -> "rain"
    peak < 0.1 -> "drizzle"
    peak < 3 -> "light rain"
    peak < 15 -> "moderate rain"
    peak < 30 -> "heavy rain"
    else -> "very heavy rain"
}

// Absolute exposure bands keep the same journey comparable across different searches.
internal fun umbrellaCount(minutes: Int?): Int? = when {
    minutes == null -> null
    minutes == 0 -> 0
    minutes <= 2 -> 1
    minutes <= 5 -> 2
    minutes <= 10 -> 3
    minutes <= 20 -> 4
    else -> 5
}

internal fun rainAdvice(route: Route, detail: Boolean = false): String {
    val minutes = route.rainMinutes ?: return NO_RAIN_INFO
    if (minutes == 0) return "Keep your umbrella closed"
    val rain = rainKind(route.peakRainRate)
    val first = route.segments.firstOrNull()
    if (detail && route.segments.size > 1 && first?.minutes == minutes && first.rainMinutes == minutes &&
        route.segments.drop(1).all { it.rainMinutes == 0 }) {
        return "Only the first $minutes ${if (minutes == 1) "minute is" else "minutes are"} in $rain. " +
            "You can close your umbrella after the first step."
    }
    return "${if (minutes <= 3) "Just " else ""}$minutes min of $rain"
}
