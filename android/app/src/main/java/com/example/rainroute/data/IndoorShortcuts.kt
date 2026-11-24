package com.example.rainroute.data

import java.time.LocalDateTime

// A route that cuts through a building is only offered when the building is known to be
// open: at the departure time, and still when the traveller has walked through it, so a
// door does not close in their face on the way. Unknown opening hours count as closed.
internal fun shortcutsOpen(route: Route, departure: LocalDateTime): Boolean {
    var minutesSoFar = 0L
    for (segment in route.segments) {
        minutesSoFar += segment.minutes
        if (!segment.indoorShortcut) continue
        val hours = segment.openingHours ?: return false
        val leaves = departure.plusMinutes(minutesSoFar)
        if (!hours.isOpenAt(departure.toLocalTime()) || !hours.isOpenAt(leaves.toLocalTime())) return false
    }
    return true
}

// The routes without a closed or unknown indoor shortcut, in the same order.
internal fun withOpenShortcutsOnly(routes: List<Route>, departure: LocalDateTime): List<Route> {
    return routes.filter { shortcutsOpen(it, departure) }
}
