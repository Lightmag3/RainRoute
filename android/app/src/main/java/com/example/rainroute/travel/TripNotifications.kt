package com.example.rainroute.travel

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.example.rainroute.MainActivity
import com.example.rainroute.R
import com.example.rainroute.ui.PlaceLabels
import com.example.rainroute.ui.durationLabel
import com.example.rainroute.ui.rainKind
import com.example.rainroute.ui.stepName
import com.example.rainroute.ui.tripClock
import java.time.LocalDateTime
import java.time.ZoneId

// What a trip in progress puts in the notification shade: one quiet notification that
// stays for the whole trip, and one that sounds shortly before a step in the rain.
internal object TripNotifications {
    const val PROGRESS_ID = 311
    private const val RAIN_ID = 312
    private const val ARRIVAL_ID = 313
    private const val PROGRESS_CHANNEL = "trip-progress"
    private const val RAIN_CHANNEL = "trip-rain"
    const val ACTION_END = "com.example.rainroute.END_TRIP"

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun createChannels(context: Context) {
        manager(context).createNotificationChannels(listOf(
            NotificationChannel(PROGRESS_CHANNEL, "Trip in progress", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Where you are on a trip you started, and when you arrive."
                setShowBadge(false)
            },
            NotificationChannel(RAIN_CHANNEL, "Rain ahead on your trip", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A few minutes before a step of your trip that is out in the rain."
            }
        ))
    }

    private fun open(context: Context): PendingIntent = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    // "Gangnam Station · arrive 8:52 AM", the step the traveller is on, and how far along they are.
    fun progress(context: Context, journey: Journey, line: RouteLine, fix: TripFix?): Notification {
        val seconds = fix?.seconds ?: 0.0
        val arrival = LocalDateTime.now(ZoneId.of("Asia/Seoul")).plusSeconds((line.totalSeconds - seconds).toLong())
        val step = journey.route.segments.getOrNull(line.stepAt(seconds))
        val doing = when {
            fix?.offRoute == true -> "You seem to be off the route"
            step == null -> "Arriving"
            else -> "${stepName(step)} · ${PlaceLabels.stepGuidance(step, journey.request)}"
        }
        val end = PendingIntent.getBroadcast(context, 0, Intent(context, TripActionReceiver::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val permille = if (line.totalSeconds > 0) (seconds / line.totalSeconds * 1000).toInt().coerceIn(0, 1000) else 0
        return Notification.Builder(context, PROGRESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_navigation)
            .setContentTitle("${destination(journey)} · arrive ${arrival.format(tripClock)}")
            .setContentText(if (fix?.located == true) doing else "$doing · by the clock")
            .setProgress(1000, permille, false)
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .setContentIntent(open(context))
            .addAction(Notification.Action.Builder(null, "End trip", end).build())
            .build()
    }

    // For a service that was asked to follow a trip which has ended meanwhile: Android wants
    // a notification from it all the same, for the moment before it stops.
    fun ended(context: Context): Notification = Notification.Builder(context, PROGRESS_CHANNEL)
        .setSmallIcon(R.drawable.ic_check).setContentTitle("Trip ended").setContentIntent(open(context)).build()

    fun showProgress(context: Context, notification: Notification) {
        if (allowed(context)) manager(context).notify(PROGRESS_ID, notification)
    }

    // "In 3 min: Walk 6 min · light rain"
    fun rain(context: Context, journey: Journey, alert: RainAlert) {
        if (!allowed(context)) return
        val step = journey.route.segments.getOrNull(alert.segment) ?: return
        val text = "${if (alert.inMinutes <= 0) "Now" else "In ${alert.inMinutes} min"}: " +
            "${stepName(step)} ${durationLabel(alert.minutes)} · ${rainKind(alert.peak)}"
        manager(context).notify(RAIN_ID, Notification.Builder(context, RAIN_CHANNEL)
            .setSmallIcon(R.drawable.ic_umbrella)
            .setContentTitle("Rain ahead")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText("$text\n${PlaceLabels.stepGuidance(step, journey.request)}"))
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .setContentIntent(open(context)).setAutoCancel(true)
            .build())
    }

    fun arrived(context: Context, journey: Journey) {
        if (!allowed(context)) return
        manager(context).notify(ARRIVAL_ID, Notification.Builder(context, PROGRESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_check)
            .setContentTitle("You’ve arrived")
            .setContentText(destination(journey))
            .setContentIntent(open(context)).setAutoCancel(true)
            .build())
    }

    fun clear(context: Context) {
        manager(context).cancel(PROGRESS_ID)
        manager(context).cancel(RAIN_ID)
    }

    fun destination(journey: Journey) = PlaceLabels.stop(journey.request.destination, journey.request.destinationPoint)
}

// "End trip" on the trip's notification.
class TripActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TripNotifications.ACTION_END) TripSession.end(context)
    }
}
