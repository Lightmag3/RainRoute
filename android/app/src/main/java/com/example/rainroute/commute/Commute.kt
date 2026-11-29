package com.example.rainroute.commute

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.work.*
import com.example.rainroute.R
import com.example.rainroute.RainRouteApplication
import com.example.rainroute.data.*
import com.example.rainroute.data.rain.RainRouteException
import com.example.rainroute.ui.exposureLabel
import com.example.rainroute.ui.radarTimeLabel
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

internal val seoulZone: ZoneId = ZoneId.of("Asia/Seoul")
private val displayTime = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH)
private const val REMINDER = "reminder"
private const val DEPARTURE = "departure"
private const val TOKEN = "token"
private const val CHANNEL = "commute-rain"
private const val NOTICE = 207

internal data class CommutePlan(val token: String, val owner: String, val savedId: Int,
    val time: LocalTime, val notify: Boolean, val route: Route)

internal fun nextCommute(time: LocalTime, after: LocalDateTime): LocalDateTime {
    var trip = after.toLocalDate().atTime(time)
    if (!trip.isAfter(after)) trip = trip.plusDays(1)
    while (trip.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) trip = trip.plusDays(1)
    return trip
}

// WorkManager inputs are capped at 10 KB. Keep the opted-in route on the phone, not in
// the work request. Replacing or removing the selection invalidates in-flight responses.
internal object Commutes {
    private fun prefs(c: Context) = c.getSharedPreferences("commute-forecast", Context.MODE_PRIVATE)
    fun token(c: Context): String? = prefs(c).getString(TOKEN, null)
    @Synchronized fun plan(c: Context): CommutePlan? {
        val p = prefs(c)
        val key = p.getString(TOKEN, null) ?: return null
        return CommutePlan(key, p.getString("owner", null)!!, p.getInt("id", -1),
            LocalTime.parse(p.getString("time", null)), p.getBoolean(REMINDER, false),
            RainRouteJson.route(JSONObject(p.getString("route", null)!!)))
    }

    @Synchronized fun configure(c: Context, owner: String, saved: SavedRoute, time: LocalTime, notify: Boolean) {
        clear(c)
        val key = UUID.randomUUID().toString()
        prefs(c).edit().putString(TOKEN, key).putString("owner", owner).putInt("id", saved.id)
            .putString("time", time.toString()).putBoolean(REMINDER, notify)
            .putString("route", RainRouteJson.route(saved.route).toString()).apply()
        val trip = nextCommute(time, LocalDateTime.now(seoulZone))
        if (notify) enqueue(c, key, trip, reminder = true)
        CommuteWidget.render(c)
        if (CommuteWidget.installed(c)) refresh(c)
    }

    @Synchronized fun clear(c: Context) {
        val old = token(c)
        prefs(c).edit().clear().apply()
        if (old != null) WorkManager.getInstance(c).cancelAllWorkByTag(old)
        c.getSystemService(NotificationManager::class.java).cancel(NOTICE)
        CommuteWidget.render(c)
    }

    @Synchronized fun clearOtherOwner(c: Context, owner: String) {
        prefs(c).getString("owner", null)?.let { if (it != owner) clear(c) }
    }

    @Synchronized fun clearForRoute(c: Context, owner: String, id: Int) {
        val p = prefs(c)
        if (owner == p.getString("owner", null) && id == p.getInt("id", -1)) clear(c)
    }

    @Synchronized fun refresh(c: Context) {
        val key = token(c) ?: return
        val trip = nextCommute(LocalTime.parse(prefs(c).getString("time", null)), LocalDateTime.now(seoulZone))
        enqueue(c, key, trip, reminder = false)
    }

    fun enqueue(c: Context, key: String, trip: LocalDateTime, reminder: Boolean): Operation {
        val delay = if (reminder) Duration.between(Instant.now(), trip.atZone(seoulZone).minusMinutes(20).toInstant())
            .toMillis().coerceAtLeast(0L) else 0L
        val request = OneTimeWorkRequestBuilder<CommuteWorker>()
            .setInputData(workDataOf(TOKEN to key, REMINDER to reminder, DEPARTURE to trip.toString()))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(delay, TimeUnit.MILLISECONDS).addTag(key).build()
        return WorkManager.getInstance(c).enqueueUniqueWork("commute-$key-$reminder-$trip", ExistingWorkPolicy.KEEP, request)
    }

    fun status(c: Context): String = prefs(c).getString("status", null) ?:
        if (token(c) == null) "Choose a commute in Saved routes." else "Waiting for a forecast · tap to refresh"

    @Synchronized fun publish(c: Context, key: String, message: String, notify: Boolean) {
        if (token(c) != key) return
        prefs(c).edit().putString("status", message).apply()
        CommuteWidget.render(c)
        if (!notify || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = c.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Commute rain", NotificationManager.IMPORTANCE_DEFAULT))
        manager.notify(NOTICE, Notification.Builder(c, CHANNEL).setContentTitle("RainRoute · Commute")
            .setSmallIcon(R.drawable.ic_directions).setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message)).setContentIntent(CommuteWidget.openApp(c))
            .setAutoCancel(true).build())
    }
}

class CommuteWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val plan = Commutes.plan(c) ?: return Result.success()
        if (inputData.getString(TOKEN) != plan.token) return Result.success()
        val trip = LocalDateTime.parse(inputData.getString(DEPARTURE))
        val reminder = inputData.getBoolean(REMINDER, false)
        if (reminder && !plan.notify) return Result.success()
        val now = LocalDateTime.now(seoulZone)
        if (trip.isAfter(now)) {
            val repository = (c as RainRouteApplication).repository
            val summary = try {
                val answer = repository.exposure(plan.route.segments, departure = trip)
                listOfNotNull(exposureLabel(answer.rainMinutes), answer.observedAt?.let { "Radar ${radarTimeLabel(it)} KST" },
                    answer.rainSource, answer.note).joinToString("\n")
            } catch (failure: RainRouteException) {
                "Could not refresh: ${failure.message}"
            }
            if (Commutes.token(c) != plan.token) return Result.success()
            if (trip.isAfter(LocalDateTime.now(seoulZone))) {
                Commutes.publish(c, plan.token, "${trip.format(displayTime)} KST\n$summary", reminder)
            }
        }
        if (reminder && Commutes.token(c) == plan.token) {
            Commutes.enqueue(c, plan.token, nextCommute(plan.time, maxOf(trip, LocalDateTime.now(seoulZone))), true).await()
        }
        return Result.success()
    }
}
