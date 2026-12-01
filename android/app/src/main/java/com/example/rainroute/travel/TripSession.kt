package com.example.rainroute.travel

import android.content.Context
import android.os.SystemClock
import com.example.rainroute.RainRouteApplication
import com.example.rainroute.data.Exposure
import com.example.rainroute.data.rain.Point
import com.example.rainroute.data.rain.RainRouteException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Random

// The one trip that can be under way, kept for the whole app process so that it outlasts
// the screen. It follows the traveller (RouteMatcher), keeps the notification current,
// asks the server about the rain ahead and warns before a wet step. Positions come from
// TripService while the phone may be located; without them it follows the clock.
// Everything here runs on the main thread.
internal object TripSession {
    val journey = MutableStateFlow<Journey?>(null)
    val fix = MutableStateFlow<TripFix?>(null)
    val locating = MutableStateFlow(Locating.OFF)
    val arrival = MutableStateFlow<String?>(null)
    val demoWalk = MutableStateFlow(false)

    private const val TICK_MILLIS = 5_000L
    private const val RECHECK_MILLIS = 5 * 60_000L
    // How many times faster than life the stand-in traveller makes the trip.
    private const val DEMO_SPEED = 12

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var matcher: RouteMatcher? = null
    private var running: Job? = null
    private var walker: Job? = null
    // The stand-in traveller makes time itself run faster: these mark where that began.
    private var demoSince = 0L
    private var demoOffset = 0L

    // The trip's own time: the phone's clock, run faster while the stand-in traveller walks.
    private fun now(): Long {
        val real = SystemClock.elapsedRealtime()
        return if (demoWalk.value) demoOffset + demoSince + (real - demoSince) * DEMO_SPEED else demoOffset + real
    }

    fun begin(context: Context, trip: Journey) {
        val app = context.applicationContext
        stop(app)
        demoOffset = 0
        arrival.value = null
        val following = RouteMatcher(trip.route, trip.startedAt)
        matcher = following
        journey.value = trip
        fix.value = following.estimate(now())
        TripNotifications.createChannels(app)
        running = scope.launch {
            val repository = (app as RainRouteApplication).repository
            var ahead: Exposure? = null
            var askedAt = 0L
            var nextAsk = Long.MIN_VALUE
            var shown: Any? = null
            val alerted = mutableSetOf<Int>()
            while (isActive) {
                val state = following.estimate(now())
                fix.value = state
                if (state.arrived) {
                    TripNotifications.arrived(app, trip)
                    arrival.value = TripNotifications.destination(trip)
                    end(app)
                    return@launch
                }
                // The notification is only posted again when what it says has changed.
                val says = listOf(following.line.stepAt(state.seconds), (state.seconds / 60).toInt(), state.located, state.offRoute)
                if (says != shown) {
                    shown = says
                    TripNotifications.showProgress(app, TripNotifications.progress(app, trip, following.line, state))
                }
                val asked = now()
                if (asked >= nextAsk) {
                    nextAsk = asked + RECHECK_MILLIS
                    launch {
                        try {
                            ahead = repository.exposure(trip.route.segments, elapsedMinutes = following.estimate(asked).seconds / 60)
                            askedAt = asked
                        } catch (_: RainRouteException) {
                            // No answer: no warning. The trip's screen says so when it asks itself.
                        }
                    }
                }
                ahead?.let { answer ->
                    for (alert in dueRainAlerts(answer.sections, (now() - askedAt) / 60_000.0, alerted)) {
                        alerted += alert.segment
                        TripNotifications.rain(app, trip, alert)
                    }
                }
                delay(if (demoWalk.value) 1_000 else TICK_MILLIS)
            }
        }
    }

    fun end(context: Context) {
        stop(context.applicationContext)
        journey.value = null
        fix.value = null
    }

    private fun stop(app: Context) {
        running?.cancel(); running = null
        walker?.cancel(); walker = null
        demoWalk.value = false
        matcher = null
        TripNotifications.clear(app)
    }

    // A position from the phone, with the time it was measured on the phone's own clock.
    fun onLocation(position: Point, accuracyMeters: Float, at: Long) {
        if (demoWalk.value) return
        val following = matcher ?: return
        following.onFix(position, accuracyMeters, demoOffset + at)
        fix.value = following.estimate(now())
    }

    // The notification for the trip as it stands, for the service to hold on to.
    fun notification(context: Context) = journey.value?.let { trip ->
        matcher?.let { TripNotifications.progress(context, trip, it.line, fix.value) }
    }

    fun setDemoWalk(on: Boolean) {
        val following = matcher ?: return
        if (on == demoWalk.value) return
        val real = SystemClock.elapsedRealtime()
        if (on) {
            // Time speeds up from here on, without a jump.
            demoOffset = now() - real
            demoSince = real
            demoWalk.value = true
            val noise = Random()
            walker = scope.launch {
                while (isActive && matcher === following) {
                    val at = now()
                    // Where the plan has the traveller right now: the stand-in is never late.
                    following.line.pointAt(following.estimate(at).seconds)?.let { place ->
                        // A few metres of scatter, as a real receiver has.
                        following.onFix(Point(place.lat + noise.nextGaussian() * 0.00003, place.lon + noise.nextGaussian() * 0.00004), 8f, at)
                        fix.value = following.estimate(at)
                    }
                    delay(1_000)
                }
            }
        } else {
            // Time goes back to its own pace, again without a jump.
            val reached = now()
            walker?.cancel(); walker = null
            demoWalk.value = false
            demoOffset = reached - real
        }
    }
}
