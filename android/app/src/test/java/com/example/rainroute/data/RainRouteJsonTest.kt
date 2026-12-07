package com.example.rainroute.data

import com.example.rainroute.data.rain.Point
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime

// What the app sends to the route server and reads back, in the server's snake_case JSON
// (github.com/kyjae/rainroute-backend, /api/mad/*), and how saved routes are stored.
class RainRouteJsonTest {

    // Shaped like the server's answer: Jackson writes every field, null ones included.
    private val serverAnswer = """
        {"routes": [
          {"id": "transit-0", "name": "버스 → 버스", "total_minutes": 27, "rain_minutes": 6,
           "fare": 1200, "transfers": 1, "note": null, "peak_rain_rate": 1.6, "rain_score": 4.2,
           "segments": [
             {"type": "INDOOR_WALK", "description": "상도역 1번 출구까지 역사 내 이동", "minutes": 2,
              "rain_minutes": 0, "covered": false, "peak_rain_rate": 0.0,
              "path": [{"lat": 37.5029, "lon": 126.9479}, {"lat": 37.5031, "lon": 126.9482}]},
             {"type": "WALK", "description": "60m 걷기", "minutes": 1, "rain_minutes": 1,
              "covered": false, "peak_rain_rate": 1.6,
              "path": [{"lat": 37.5031, "lon": 126.9482}, {"lat": 37.5036, "lon": 126.9485}]}
           ]},
          {"id": "walk", "name": "Walk all the way", "total_minutes": 41, "rain_minutes": null,
           "fare": 0, "transfers": 0, "note": "This trip falls outside the radar observation area or time window.",
           "peak_rain_rate": null, "rain_score": null,
           "segments": [{"type": "WALK", "description": "2.9km 걷기", "minutes": 41, "rain_minutes": null,
                         "covered": false, "peak_rain_rate": null, "path": []}]}
        ]}
    """.trimIndent()

    @Test
    fun aSearchIsSentWithTheServersFieldNames() {
        val json = RainRouteJson.request(
            SearchRequest(
                "서울역", "시청", LocalDateTime.of(2026, 11, 22, 15, 30), RainAvoidance.HIGH,
                originPoint = Point(37.5547, 126.9707)
            )
        )
        assertEquals("서울역", json.getString("origin"))
        assertEquals("시청", json.getString("destination"))
        assertEquals("2026-11-22T15:30", json.getString("departure"))
        assertEquals("HIGH", json.getString("rain_avoidance"))
        assertEquals(37.5547, json.getJSONObject("origin_point").getDouble("lat"), 0.0)
        assertEquals(126.9707, json.getJSONObject("origin_point").getDouble("lon"), 0.0)
        // Unknown fields are refused by the server, and a typed place has no point.
        assertFalse(json.has("destination_point"))
        // Leaving now: no departure at all.
        assertFalse(RainRouteJson.request(SearchRequest("a", "b", null, RainAvoidance.MEDIUM)).has("departure"))
    }

    @Test
    fun routesFromTheServerKeepTheirRainAndCreditKma() {
        val (ranked, unknown) = RainRouteJson.routes(JSONObject(serverAnswer))

        assertEquals("버스 → 버스", ranked.name)
        assertEquals(27, ranked.totalMinutes)
        assertEquals(6, ranked.rainMinutes)
        assertEquals(4.2, ranked.rainScore!!, 0.0)
        assertEquals(1.6, ranked.peakRainRate!!, 0.0)
        assertEquals(listOf(SegmentType.INDOOR_WALK, SegmentType.WALK), ranked.segments.map { it.type })
        assertEquals(Point(37.5031, 126.9482), ranked.segments[1].path.first())
        // The server's rain comes from KMA's radar, which has to be credited on the screen.
        assertEquals("KMA radar rainfall (HSR), processed by RainRoute", ranked.rainSource)

        // Unknown rain stays unknown: no numbers, no credit, and the reason.
        assertNull(unknown.rainMinutes)
        assertNull(unknown.rainScore)
        assertNull(unknown.rainProbability)
        assertNull(unknown.rainSource)
        assertNull(unknown.segments.single().rainMinutes)
        assertEquals("This trip falls outside the radar observation area or time window.", unknown.note)
    }

    @Test
    fun aSourceTheServerSendsIsShownAsItIs() {
        val answer = JSONObject(serverAnswer)
        answer.getJSONArray("routes").getJSONObject(0).put("rain_source", "기상청 레이더 자료(11월 18일 기록)를 재가공")
        assertEquals("기상청 레이더 자료(11월 18일 기록)를 재가공", RainRouteJson.routes(answer).first().rainSource)
    }

    @Test
    fun calibratedProbabilitySurvivesSavingAndOutOfRangeValuesAreOmitted() {
        val routeJson = JSONObject(serverAnswer).getJSONArray("routes").getJSONObject(0)
        assertNull(RainRouteJson.route(routeJson).rainProbability)
        val route = RainRouteJson.route(routeJson.put("rain_probability", 0.7))
        assertEquals(0.7, route.rainProbability!!, 0.0)
        assertEquals(route, RainRouteJson.route(RainRouteJson.route(route)))
        assertNull(RainRouteJson.route(routeJson.put("rain_probability", 1.01)).rainProbability)
    }

    @Test
    fun replaySendsAnExplicitRequestAndKeepsTheObservationOnSavedRoutes() {
        val live = SearchRequest("상도역", "흑석동", null, RainAvoidance.MEDIUM)
        assertFalse(RainRouteJson.request(live).has("radar_replay"))
        val replay = live.copy(radarReplay = true)
        assertEquals(replay, RainRouteJson.request(RainRouteJson.request(replay)))

        val answer = JSONObject(serverAnswer)
        val observation = Instant.parse("2026-11-18T02:40:00Z")
        answer.getJSONArray("routes").getJSONObject(0).put("radar_replay_at", observation.toString())
        val route = RainRouteJson.routes(answer).first()
        assertEquals(observation, RainRouteJson.route(RainRouteJson.route(route)).radarReplayAt)
    }

    @Test
    fun shortRadarGridsAreRejectedBeforeDrawing() {
        val answer = JSONObject("""{"width":3,"height":2,"cells":"01234"}""")

        assertThrows(JSONException::class.java) { RadarPreview.parse(answer) }
    }

    @Test
    fun placeSuggestionsAreRead() {
        val places = RainRouteJson.places(JSONObject(
            """{"places": [{"name": "서울역", "address": "서울 용산구 한강대로 405", "point": {"lat": 37.5547, "lon": 126.9707}}]}"""
        ))
        assertEquals(listOf(PlaceSuggestion("서울역", "서울 용산구 한강대로 405", Point(37.5547, 126.9707))), places)
    }

    @Test
    fun aSavedRouteAndItsSearchComeBackWhole() {
        // Everything a route on the screen can carry, also what the server does not send.
        val route = Route(
            id = "indoor-shortcut", name = "Building shortcut", totalMinutes = 37, rainMinutes = 3,
            fare = 1500, transfers = 0, note = null, peakRainRate = 1.5, rainScore = 3.45,
            rainSource = "Sample data",
            radarDepartureAt = Instant.parse("2026-11-18T02:50:00Z"),
            rainTimeline = listOf(RainMoment(0.5, 1.5, 15.5, 33.0), RainMoment(3.01, 0.0, null, null)),
            segments = listOf(
                RouteSegment(SegmentType.WALK, "Walk to the building entrance", 3, 3, listOf(Point(37.5, 127.0), Point(37.501, 127.0)), peakRainRate = 1.5),
                RouteSegment(
                    SegmentType.INDOOR_WALK, "Use the ground-floor passage in Central Building", 4, 0, covered = true,
                    indoorShortcut = true, exposed = false, durationSeconds = 227.5, openingHours = OpeningHours(LocalTime.of(7, 0), LocalTime.of(23, 0))
                )
            )
        )
        assertEquals(route, RainRouteJson.route(JSONObject(RainRouteJson.route(route).toString())))

        val request = SearchRequest("집", "학교", LocalDateTime.of(2026, 11, 23, 8, 5), RainAvoidance.VERY_LOW,
            originPoint = Point(37.5089, 126.9636), destinationPoint = Point(37.4979, 127.0276))
        assertEquals(request, RainRouteJson.request(JSONObject(RainRouteJson.request(request).toString())))
    }

    @Test
    fun aRadarPictureSaysWhereItLiesWhenTheServerSendsItsCorners() {
        val picture = JSONObject("""{"observed_at": "2025-07-01T08:40:00Z", "replay": false, "replay_available": true,
            "width": 2, "height": 2, "cells": "0124", "valid_at": "2025-07-01T08:45:00Z", "lead_minutes": 5,
            "rain_source": "KMA radar rainfall (HSR), processed by RainRoute"}""")
        // An older server: the picture is still good for the radar dialog.
        assertNull(RadarPreview.parse(picture).bounds)
        picture.put("bounds", JSONObject("""{"north_west": {"lat": 37.8, "lon": 126.7}, "north_east": {"lat": 37.8, "lon": 127.3},
            "south_west": {"lat": 37.3, "lon": 126.7}, "south_east": {"lat": 37.3, "lon": 127.3}}"""))
        val bounds = RadarPreview.parse(picture).bounds!!
        assertEquals(Point(37.8, 126.7), bounds.northWest)
        assertEquals(Point(37.3, 127.3), bounds.southEast)
        // The middle of the picture is the middle of its four corners.
        assertEquals(37.55, bounds.at(.5, .5).lat, 1e-9)
        assertEquals(127.0, bounds.at(.5, .5).lon, 1e-9)
    }
}
