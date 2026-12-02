package com.example.rainroute.data

import android.content.Context
import com.example.rainroute.data.rain.RainRouteException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.format.DateTimeParseException
import java.time.LocalDateTime
import android.database.sqlite.SQLiteException
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

// Routes and place suggestions come from the route server (github.com/kyjae/rainroute-backend,
// /api/mad/*); accounts, preferences and saved routes stay on the phone.
internal class BackendRainRouteRepository(
    context: Context,
    private val backendUrl: String,
    private val local: LocalRainRouteStore = LocalRainRouteStore(context.applicationContext),
    // The route server's access key (RAINROUTE_API_KEY on the server). Empty: none is sent.
    private val apiKey: String = ""
) : RainRouteRepository {
    private val storageDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val storage = CoroutineScope(SupervisorJob() + storageDispatcher)

    override suspend fun suggestPlaces(query: String): List<PlaceSuggestion> = withContext(Dispatchers.IO) {
        val text = query.trim()
        if (text.length !in 1..100) return@withContext emptyList()
        val encoded = URLEncoder.encode(text, Charsets.UTF_8.name())
        try {
            RainRouteJson.places(call("/api/mad/places?q=$encoded", timeoutMillis = 12000))
        } catch (_: RainRouteException) {
            emptyList()
        } catch (_: JSONException) {
            emptyList()
        }
    }

    override suspend fun findRoutes(request: SearchRequest): List<Route> = withContext(Dispatchers.IO) {
        readForecast {
            RainRouteJson.routes(call("/api/mad/routes", RainRouteJson.request(request), timeoutMillis = 180000))
        }
    }

    override suspend fun timing(search: SearchRequest, arriveBy: LocalDateTime?) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("search", RainRouteJson.request(search)).put("arrive_by", arriveBy?.toString())
        readForecast { RainRouteJson.timing(call("/api/mad/timing", body, timeoutMillis = 180000)) }
    }

    override suspend fun exposure(segments: List<RouteSegment>, departure: LocalDateTime?, elapsedMinutes: Double) =
        withContext(Dispatchers.IO) {
            val body = RainRouteJson.exposureRequest(segments, departure, elapsedMinutes)
            readForecast { RainRouteJson.exposure(call("/api/mad/exposure", body, timeoutMillis = 75000)) }
        }

    private inline fun <T> readForecast(parse: () -> T): T = try {
        parse()
    } catch (_: JSONException) {
        throw RainRouteException("Invalid forecast response from the route server.")
    } catch (_: DateTimeParseException) {
        throw RainRouteException("Invalid forecast time from the route server.")
    } catch (_: IllegalArgumentException) {
        throw RainRouteException("Invalid route data from the route server.")
    }

    suspend fun radarPreview(replay: Boolean, leadMinutes: Int): RadarPreview = withContext(Dispatchers.IO) {
        try {
            val preview = RadarPreview.parse(call("/api/mad/radar?lead_minutes=$leadMinutes&replay=$replay", timeoutMillis = 75000))
            if (preview.replay != replay || preview.leadMinutes != leadMinutes) throw JSONException("Unexpected radar frame")
            preview
        } catch (_: JSONException) {
            throw RainRouteException("Could not read the radar response.")
        } catch (_: DateTimeParseException) {
            throw RainRouteException("Could not read the radar observation time.")
        }
    }

    override suspend fun login(username: String, password: String) = withContext(storageDispatcher) {
        local.login(username, password)
    }

    override suspend fun register(username: String, password: String) = withContext(storageDispatcher) {
        local.register(username, password)
    }

    // Logged out at once. Forgetting the login on disk takes its turn behind the storage
    // work already under way, and ahead of a login that follows.
    override fun logout() {
        local.leave()
        storage.launch {
            try {
                local.logout()
            } catch (failure: SQLiteException) {
                Log.e("RainRoute", "Could not forget the login", failure)
            }
        }
    }

    override suspend fun restoreSession() = withContext(storageDispatcher) { local.restoreSession() }

    override suspend fun getPreferences(username: String) = withContext(storageDispatcher) {
        local.getPreferences(username)
    }

    override suspend fun savePreferences(username: String, preferences: Preferences) = withContext(storageDispatcher) {
        local.savePreferences(username, preferences)
    }

    override suspend fun getSavedRoutes(username: String) = withContext(storageDispatcher) {
        local.getSavedRoutes(username)
    }

    override suspend fun saveRoute(username: String, name: String, request: SearchRequest, route: Route) =
        withContext(storageDispatcher) { local.saveRoute(username, name, request, route) }

    override suspend fun renameSavedRoute(username: String, id: Int, newName: String) =
        withContext(storageDispatcher) { local.renameSavedRoute(username, id, newName) }

    override suspend fun deleteSavedRoute(username: String, id: Int) =
        withContext(storageDispatcher) { local.deleteSavedRoute(username, id) }

    private fun call(path: String, body: JSONObject? = null, timeoutMillis: Int): JSONObject {
        if (backendUrl.isBlank()) throw RainRouteException("Set the route server address in RAINROUTE_BACKEND_URL.")
        val root = try {
            URI.create(backendUrl.trim().trimEnd('/'))
        } catch (_: IllegalArgumentException) {
            throw RainRouteException("Check the format of the route server address.")
        }
        if (root.scheme !in setOf("http", "https") || root.host == null ||
            root.userInfo != null || root.query != null || root.fragment != null
        ) {
            throw RainRouteException("Check the format of the route server address.")
        }
        try {
            val connection = URI.create("$root$path").toURL().openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 5000
                connection.readTimeout = timeoutMillis
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/json")
                if (apiKey.isNotBlank()) connection.setRequestProperty("X-RainRoute-Key", apiKey.trim())
                if (body != null) {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                val status = connection.responseCode
                if (status !in 200..299) {
                    val message = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?.let { runCatching { JSONObject(it).getString("detail") }.getOrNull() }
                    throw RainRouteException(message ?: "The route server request failed. (HTTP $status)")
                }
                return connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            throw RainRouteException("Could not connect to the route server. Check the address and that the server is running.")
        }
    }
}
