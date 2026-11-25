package com.example.rainroute.data

import com.example.rainroute.data.rain.Point
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import org.json.JSONArray
import org.json.JSONObject

// The credit for rain worked out from KMA's radar. The numbers are processed (moved forward in
// time, added up along the route), and KMA's guide asks that the credit then says so.
internal const val RADAR_CREDIT = "KMA radar data, processed by RainRoute"

// The JSON of the route server (snake_case, as its Jackson setup writes it), and of the routes
// kept in the local database.
internal object RainRouteJson {
    fun request(request: SearchRequest): JSONObject = JSONObject().apply {
        put("origin", request.origin)
        put("destination", request.destination)
        put("departure", request.departure?.toString())
        put("rain_avoidance", request.rainAvoidance.name)
        put("origin_point", request.originPoint?.let(::point))
        put("destination_point", request.destinationPoint?.let(::point))
        if (request.radarReplay) put("radar_replay", true)
    }

    fun request(json: JSONObject): SearchRequest = SearchRequest(
        origin = json.getString("origin"),
        destination = json.getString("destination"),
        departure = json.stringOrNull("departure")?.let(LocalDateTime::parse),
        rainAvoidance = RainAvoidance.valueOf(json.getString("rain_avoidance")),
        originPoint = json.optJSONObject("origin_point")?.let(::point),
        destinationPoint = json.optJSONObject("destination_point")?.let(::point),
        radarReplay = json.optBoolean("radar_replay")
    )

    fun places(json: JSONObject): List<PlaceSuggestion> = json.getJSONArray("places").objects().map {
        PlaceSuggestion(it.getString("name"), it.getString("address"), point(it.getJSONObject("point")))
    }

    fun routes(json: JSONObject): List<Route> = json.getJSONArray("routes").objects().map(::route)

    fun route(route: Route): JSONObject = JSONObject().apply {
        put("id", route.id)
        put("name", route.name)
        put("total_minutes", route.totalMinutes)
        put("rain_minutes", route.rainMinutes)
        put("fare", route.fare)
        put("transfers", route.transfers)
        put("segments", JSONArray(route.segments.map(::segment)))
        put("note", route.note)
        put("peak_rain_rate", route.peakRainRate)
        put("rain_score", route.rainScore)
        put("rain_source", route.rainSource)
        put("radar_replay_at", route.radarReplayAt?.toString())
        put("rain_probability", route.rainProbability)
    }

    fun route(json: JSONObject): Route = Route(
        id = json.getString("id"),
        name = json.getString("name"),
        totalMinutes = json.getInt("total_minutes"),
        rainMinutes = json.intOrNull("rain_minutes"),
        fare = json.getInt("fare"),
        transfers = json.getInt("transfers"),
        segments = json.getJSONArray("segments").objects().map(::segment),
        note = json.stringOrNull("note"),
        peakRainRate = json.doubleOrNull("peak_rain_rate"),
        rainScore = json.doubleOrNull("rain_score"),
        // The server computes rain only from KMA's radar, so rain numbers without a source
        // still get KMA's credit: it has to be shown wherever KMA data is shown.
        rainSource = json.stringOrNull("rain_source")
            ?: if (json.isNull("rain_minutes")) null else RADAR_CREDIT,
        radarReplayAt = json.stringOrNull("radar_replay_at")?.let(Instant::parse),
        rainProbability = json.doubleOrNull("rain_probability")?.takeIf { it in 0.0..1.0 },
    )

    private fun segment(segment: RouteSegment): JSONObject = JSONObject().apply {
        put("type", segment.type.name)
        put("description", segment.description)
        put("minutes", segment.minutes)
        put("rain_minutes", segment.rainMinutes)
        put("path", JSONArray(segment.path.map(::point)))
        put("covered", segment.covered)
        put("peak_rain_rate", segment.peakRainRate)
        put("indoor_shortcut", segment.indoorShortcut)
        put("opening_hours", segment.openingHours?.let {
            JSONObject().put("opens", it.opens.toString()).put("closes", it.closes.toString())
        })
    }

    private fun segment(json: JSONObject): RouteSegment = RouteSegment(
        type = SegmentType.valueOf(json.getString("type")),
        description = json.getString("description"),
        minutes = json.getInt("minutes"),
        rainMinutes = json.intOrNull("rain_minutes"),
        path = json.getJSONArray("path").objects().map(::point),
        covered = json.getBoolean("covered"),
        peakRainRate = json.doubleOrNull("peak_rain_rate"),
        indoorShortcut = json.optBoolean("indoor_shortcut"),
        openingHours = json.optJSONObject("opening_hours")?.let {
            OpeningHours(LocalTime.parse(it.getString("opens")), LocalTime.parse(it.getString("closes")))
        }
    )

    private fun point(point: Point): JSONObject = JSONObject().put("lat", point.lat).put("lon", point.lon)
    private fun point(json: JSONObject): Point = Point(json.getDouble("lat"), json.getDouble("lon"))
    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
    private fun JSONObject.stringOrNull(key: String) = if (isNull(key)) null else getString(key)
    private fun JSONObject.intOrNull(key: String) = if (isNull(key)) null else getInt(key)
    private fun JSONObject.doubleOrNull(key: String) = if (isNull(key)) null else getDouble(key)
}
