package com.example.rainroute.data

import java.time.LocalDateTime

// Data operations used by the screens.
interface RainRouteRepository {
    // Accounts. Returns true on success.
    suspend fun login(username: String, password: String): Boolean
    suspend fun register(username: String, password: String): Boolean
    fun logout() {}
    // The account that was still logged in when the app was last closed, or null.
    suspend fun restoreSession(): String? = null

    // Places that match what the user has typed so far, best match first.
    // Empty when nothing matches or the lookup fails: it is only a help while typing.
    suspend fun suggestPlaces(query: String): List<PlaceSuggestion>

    // Routes ranked for the user, best first.
    suspend fun findRoutes(request: SearchRequest): List<Route>
    suspend fun timing(search: SearchRequest, arriveBy: LocalDateTime? = null): TimingResult
    suspend fun exposure(segments: List<RouteSegment>, departure: LocalDateTime? = null, elapsedMinutes: Double = 0.0): Exposure

    // Per-account preferences.
    suspend fun getPreferences(username: String): Preferences
    suspend fun savePreferences(username: String, preferences: Preferences)

    // Saved routes for one account.
    suspend fun getSavedRoutes(username: String): List<SavedRoute>
    suspend fun saveRoute(username: String, name: String, request: SearchRequest, route: Route)
    suspend fun renameSavedRoute(username: String, id: Int, newName: String)
    suspend fun deleteSavedRoute(username: String, id: Int)
}
