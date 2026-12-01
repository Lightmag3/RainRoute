package com.example.rainroute.travel

import com.example.rainroute.data.ExposureSection
import com.example.rainroute.data.Route
import com.example.rainroute.data.SearchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.ceil

// A trip that is under way. `startedAt` is on the clock that counts since the phone was
// started (SystemClock.elapsedRealtime). `tag` is whatever the screen wants back with it.
internal data class Journey(val route: Route, val request: SearchRequest, val startedAt: Long, val tag: Any? = null)

// How well the phone may be asked where it is.
internal enum class Locating { OFF, APPROXIMATE, PRECISE }

// What the screens need from a trip in progress. The app follows the traveller with the
// phone's position (DeviceTravel); a screen shown on its own follows the clock (ClockTravel).
internal interface TravelMode {
    val journey: StateFlow<Journey?>
    // Where the traveller is taken to be. Null while nothing but the clock is known.
    val fix: StateFlow<TripFix?>
    val locating: StateFlow<Locating>
    // The destination of a trip that ended by getting there, until the screen has said so.
    val arrival: StateFlow<String?>
    // A stand-in traveller who keeps to the plan at many times the speed, for showing the
    // trip without making it. Only offered in debug builds.
    val demoWalk: StateFlow<Boolean>
    val canDemoWalk: Boolean get() = false

    fun start(journey: Journey)
    fun end()
    fun askForLocation() {}
    fun acknowledgeArrival() {}
    fun setDemoWalk(on: Boolean) {}
}

// A trip that only knows when it started.
internal class ClockTravel : TravelMode {
    override val journey = MutableStateFlow<Journey?>(null)
    override val fix = MutableStateFlow<TripFix?>(null)
    override val locating = MutableStateFlow(Locating.OFF)
    override val arrival = MutableStateFlow<String?>(null)
    override val demoWalk = MutableStateFlow(false)
    override fun start(journey: Journey) { this.journey.value = journey }
    override fun end() { journey.value = null }
    override fun acknowledgeArrival() { arrival.value = null }
}

// A step in the rain that is about to begin.
internal data class RainAlert(val segment: Int, val inMinutes: Int, val minutes: Int, val peak: Double?)

// Which steps to warn about now. `sections` is the server's answer for the steps still
// ahead, `sinceMinutes` how long ago it was given, `alerted` the steps already warned
// about. A wet step is announced once, from `lead` minutes before it begins until it is over.
internal fun dueRainAlerts(sections: List<ExposureSection>, sinceMinutes: Double, alerted: Set<Int>, lead: Double = 3.0): List<RainAlert> =
    sections.filter { (it.rainMinutes ?: 0.0) > 0 && it.segmentIndex !in alerted }.mapNotNull { section ->
        val until = section.startsInMinutes - sinceMinutes
        if (until > lead || until + section.durationMinutes <= 0) null
        else RainAlert(section.segmentIndex, ceil(until.coerceAtLeast(0.0)).toInt(),
            ceil(section.durationMinutes + until.coerceAtMost(0.0)).toInt().coerceAtLeast(1), section.peakRainRate)
    }
