package com.example.rainroute.travel

import android.content.Context
import com.example.rainroute.BuildConfig

// A trip followed with the phone's position. `askPermission` puts Android's questions on
// screen (for notifications, and for the phone's position when `location` is true); the
// answer comes back through `permissionAnswered`.
internal class DeviceTravel(context: Context, private val askPermission: (location: Boolean) -> Unit) : TravelMode {
    private val app = context.applicationContext
    override val journey = TripSession.journey
    override val fix = TripSession.fix
    override val locating = TripSession.locating
    override val arrival = TripSession.arrival
    override val demoWalk = TripSession.demoWalk
    override val canDemoWalk = BuildConfig.DEBUG

    override fun start(journey: Journey) {
        TripSession.begin(app, journey)
        refresh()
        TripService.follow(app)
        // Asked when a trip starts. A refusal leaves the trip following the clock, and whoever
        // chose approximate location is not asked about it again on every trip.
        if (locating.value == Locating.OFF || !TripNotifications.allowed(app)) askPermission(locating.value == Locating.OFF)
    }

    override fun end() = TripSession.end(app)
    override fun askForLocation() = askPermission(true)
    override fun acknowledgeArrival() { arrival.value = null }
    override fun setDemoWalk(on: Boolean) = TripSession.setDemoWalk(on)

    // What the phone allows now. It can change while the app is away, in Settings.
    fun refresh() { locating.value = TripService.locating(app) }

    fun permissionAnswered() {
        refresh()
        TripService.follow(app)
    }
}
