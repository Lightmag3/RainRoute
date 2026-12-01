package com.example.rainroute.travel

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.IBinder
import android.util.Log
import com.example.rainroute.data.rain.Point
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

// Keeps listening for the phone's position while a trip is under way, also with the screen
// off: a foreground service of the "location" kind, which Android 14 and later only let an
// app start while it is on screen and may be located. It holds the trip's notification and
// hands every position to TripSession; it ends when the trip does.
class TripService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val listener = LocationListener { location ->
        TripSession.onLocation(Point(location.latitude, location.longitude),
            if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE,
            location.elapsedRealtimeNanos / 1_000_000)
    }
    // Whether positions are being asked for, and at which quality.
    private var listening: Locating? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        TripNotifications.createChannels(this)
        scope.launch { TripSession.journey.collect { if (it == null) stopSelf() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = TripSession.notification(this)
        try {
            startForeground(TripNotifications.PROGRESS_ID, notification ?: TripNotifications.ended(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (refused: RuntimeException) {
            // Not allowed right now (the app is no longer on screen, or may no longer be
            // located). The trip goes on by the clock.
            Log.w("RainRoute", "Could not follow the trip in the background", refused)
            stopSelf()
            return START_NOT_STICKY
        }
        if (notification == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            listen()
        }
        return START_NOT_STICKY
    }

    // The fused provider when the phone has one (it also answers with only approximate
    // location allowed), otherwise GPS, which needs precise location. Asked again when what
    // the phone allows has changed.
    private fun listen() {
        val allowed = locating(this)
        if (listening == allowed) return
        val manager = getSystemService(LocationManager::class.java)
        if (listening != null) manager.removeUpdates(listener)
        listening = null
        val precise = allowed == Locating.PRECISE
        val provider = listOfNotNull(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER.takeIf { precise },
            LocationManager.NETWORK_PROVIDER).firstOrNull { it in manager.allProviders } ?: return
        try {
            // Asked for at its best: at the default quality the fused provider leaves GPS off,
            // and a position from the mobile network is too coarse to follow a route.
            val request = LocationRequest.Builder(UPDATE_MILLIS)
                .setQuality(if (precise) LocationRequest.QUALITY_HIGH_ACCURACY else LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                .build()
            manager.requestLocationUpdates(provider, request, mainExecutor, listener)
            listening = allowed
        } catch (refused: SecurityException) {
            Log.w("RainRoute", "Location was refused for $provider", refused)
        }
    }

    override fun onDestroy() {
        if (listening != null) getSystemService(LocationManager::class.java).removeUpdates(listener)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val UPDATE_MILLIS = 3_000L

        internal fun locating(context: Context) = when (PackageManager.PERMISSION_GRANTED) {
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) -> Locating.PRECISE
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) -> Locating.APPROXIMATE
            else -> Locating.OFF
        }

        // Starts following the trip in progress, if there is one and the phone may be located.
        internal fun follow(context: Context) {
            if (TripSession.journey.value == null || locating(context) == Locating.OFF) return
            try {
                context.startForegroundService(Intent(context, TripService::class.java))
            } catch (refused: RuntimeException) {
                Log.w("RainRoute", "Could not start following the trip", refused)
            }
        }
    }
}
