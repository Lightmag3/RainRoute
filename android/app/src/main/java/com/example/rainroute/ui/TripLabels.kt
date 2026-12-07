package com.example.rainroute.ui

import com.example.rainroute.data.OpeningHours
import com.example.rainroute.data.Route
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal val tripClock: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
internal const val NO_RAIN_INFO = "No rain data"
internal fun exposureLabel(minutes: Int?): String = minutes?.let { "$it min in rain" } ?: NO_RAIN_INFO
private val tripDay = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

internal fun tripDayLabel(date: LocalDate): String {
    val today = seoulNow().toLocalDate()
    return when (date) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> date.format(tripDay)
    }
}

internal fun tripTimeLabel(departure: LocalDateTime?, arriveBy: LocalDateTime?): String {
    val time = arriveBy ?: departure ?: return "Leave now"
    val day = tripDayLabel(time.toLocalDate())
    return if (arriveBy != null) "Arrive by ${time.format(tripClock)} $day" else "Leave $day at ${time.format(tripClock)}"
}

internal fun estimatedArrival(departure: LocalDateTime, minutes: Int): String {
    val arrival = departure.plusMinutes(minutes.toLong())
    val day = if (arrival.toLocalDate() == departure.toLocalDate()) "" else " · ${arrival.format(tripDay)}"
    return "Est. arrival ${arrival.format(tripClock)}$day"
}

internal fun tripName(route: Route): String {
    val parts = route.name.split(" → ")
    val rides = route.segments.filter { it.type == SegmentType.BUS || it.type == SegmentType.SUBWAY }
    return parts.mapIndexed { i, part ->
        when (part) {
            "걸어서 이동" -> "Walk all the way"
            "대중교통" -> "Public transit"
            "Bus", "버스", "Subway", "지하철" -> {
                val bus = part == "Bus" || part == "버스"
                val mode = if (bus) SegmentType.BUS else SegmentType.SUBWAY
                rides.getOrNull(i)?.takeIf { rides.size == parts.size && it.type == mode }?.let(PlaceLabels::service)
                    ?: if (bus) "Bus" else "Subway"
            }
            "건물 통과 지름길" -> "Building shortcut"
            "도보 후 7016번 버스" -> "Walk + Bus 7016"
            "7016번 버스 후 도보" -> "Bus 7016 + walk"
            "9호선 + 지하 통로" -> "Line 9 → Line 2"
            else -> PlaceLabels.name(part)
        }
    }.joinToString(" → ")
}

internal fun stepName(segment: RouteSegment) = when {
    segment.indoorShortcut -> "Building shortcut"
    else -> when (segment.type) {
        SegmentType.WALK -> "Walk"
        SegmentType.INDOOR_WALK -> "Indoor walk"
        SegmentType.WAIT -> "Wait"
        SegmentType.BUS -> PlaceLabels.service(segment) ?: "Bus"
        SegmentType.SUBWAY -> PlaceLabels.service(segment) ?: "Subway"
    }
}

// The step a trip has reached by the clock, `elapsed` whole minutes after it started.
// Equal to the number of steps once the planned time is up: every step is behind.
internal fun stepReached(route: Route, elapsed: Long): Int {
    var end = 0L
    return route.segments.indexOfFirst { end += it.minutes; elapsed < end }.let { if (it < 0) route.segments.size else it }
}

internal fun OpeningHours.tripLabel() = if (allDay) "Open 24 hours" else "Open until $closes"

// The fare and the transfers, one fact each.
internal fun tripFactList(route: Route) = buildList {
    if (route.fare > 0) add("₩%,d".format(Locale.ENGLISH, route.fare))
    add(when (route.transfers) {
        0 -> "No transfers"
        1 -> "1 transfer"
        else -> "${route.transfers} transfers"
    })
}

internal fun tripFacts(route: Route) = tripFactList(route).joinToString(" · ")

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

internal fun durationLabel(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

internal fun routeTradeoff(route: Route, first: Route): String {
    val duration = route.totalMinutes - first.totalMinutes
    val rain = route.rainMinutes?.let { wet -> first.rainMinutes?.let { wet - it } }
    val timePart = when {
        duration == 0 -> "Same duration"
        duration < 0 -> "${-duration} min faster"
        else -> "$duration min longer"
    }
    val rainPart = when {
        rain == null -> null
        rain == 0 -> "same time in rain"
        rain < 0 -> "${-rain} min less in rain"
        else -> "$rain min more in rain"
    }
    return listOfNotNull(timePart, rainPart).joinToString(" · ") + " vs. first route"
}

internal fun routeSummary(route: Route) =
    listOf(rainAdvice(route), tripFacts(route), forecastFacts(route)).filter(String::isNotBlank).joinToString(" · ")

internal fun umbrellaCount(route: Route): Int? {
    val minutes = route.rainMinutes ?: return null
    if (minutes <= 0) return 0
    val intensity = when {
        (route.peakRainRate ?: 0.0) >= 15 -> 2
        (route.peakRainRate ?: 0.0) >= 3 -> 1
        else -> 0
    }
    return ((minutes.coerceAtMost(10) + 1) / 2 + intensity).coerceAtMost(5)
}

internal fun rainAdvice(route: Route): String {
    val minutes = route.rainMinutes ?: return NO_RAIN_INFO
    if (minutes == 0) return "Keep your umbrella closed"
    val rain = rainKind(route.peakRainRate)
    return "${if (minutes <= 3) "Just " else ""}$minutes min of $rain"
}
