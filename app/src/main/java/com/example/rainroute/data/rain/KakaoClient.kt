package com.example.rainroute.data.rain

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// Place search and real walking / public transit routes from the Kakao REST API.
internal class KakaoClient(private val key: String) {

    private fun get(path: String, params: Map<String, String>): JSONObject {
        if (key.isBlank()) {
            throw RainRouteException("카카오 REST API 키가 설정되지 않았습니다. secrets.example.properties를 참고하세요.")
        }
        val body = Network.get("https://dapi.kakao.com/v2/$path", params, key)
        return try {
            JSONObject(String(body, Charsets.UTF_8))
        } catch (e: JSONException) {
            throw RainRouteException("카카오 응답을 읽을 수 없습니다.")
        }
    }

    // Tries an exact address first, then a place name. Only the Seoul area is supported.
    fun search(query: String): List<Place> {
        val text = query.trim()
        if (text.length !in 1..100) {
            throw RainRouteException("장소는 1자 이상 100자 이하로 입력해 주세요.")
        }
        val addresses = get(
            "local/search/address.json",
            mapOf("query" to text, "size" to "8", "analyze_type" to "exact")
        )
        val found = places(addresses.getJSONArray("documents"), true)
        if (found.isNotEmpty()) return found
        val keywords = get(
            "local/search/keyword.json",
            mapOf("query" to text, "size" to "8", "rect" to "126.7,37.3,127.3,37.8")
        )
        return places(keywords.getJSONArray("documents"), false)
    }

    // For the suggestions while the user types: places by name (stations, buildings,
    // shops) and addresses together.
    fun suggest(query: String): List<Place> {
        val text = query.trim()
        if (text.length !in 1..100) return emptyList()
        val keywords = get(
            "local/search/keyword.json",
            mapOf("query" to text, "size" to "8", "rect" to "126.7,37.3,127.3,37.8")
        )
        val addresses = get("local/search/address.json", mapOf("query" to text, "size" to "5"))
        val found = places(keywords.getJSONArray("documents"), false) +
            places(addresses.getJSONArray("documents"), true)
        // Kakao puts places in an area of that name first (typing "흑석" gives parks in
        // 흑석동), so places whose own name has the typed text are moved to the front.
        return found.distinctBy { it.id }.sortedBy { place ->
            when {
                place.name.startsWith(text) -> 0
                place.name.contains(text) -> 1
                else -> 2
            }
        }
    }

    private fun places(array: JSONArray, address: Boolean): List<Place> {
        return (0 until array.length()).mapNotNull {
            val doc = array.getJSONObject(it)
            val point = Point(doc.getString("y").toDouble(), doc.getString("x").toDouble())
            if (point.lat !in 37.3..37.8 || point.lon !in 126.7..127.3) return@mapNotNull null
            if (address) {
                val road = doc.optJSONObject("road_address")
                val label = road?.optString("address_name").orEmpty()
                    .ifBlank { doc.getString("address_name") }
                val name = road?.optString("building_name").orEmpty().ifBlank { label }
                Place("address:$label", name, label, point)
            } else {
                val label = doc.optString("road_address_name")
                    .ifBlank { doc.getString("address_name") }
                Place(doc.getString("id"), doc.getString("place_name"), label, point)
            }
        }.distinctBy { it.id }
    }

    fun walkingRoute(origin: Place, destination: Place): Journey {
        val response = route("walk", origin, destination)
        val source = response.getJSONObject("route")
        val legs = source.getJSONArray("legs")
        val steps = (0 until legs.length()).flatMap {
            parseSteps(legs.getJSONObject(it).getJSONArray("steps"))
        }
        return journey("walk", "걸어서 이동", steps, source.getJSONObject("properties"), false)
    }

    // Up to 3 alternatives, as returned by the provider.
    fun transitRoutes(origin: Place, destination: Place): List<Journey> {
        val sources = route("publictraffic", origin, destination).getJSONArray("routes")
        if (sources.length() == 0) throw RainRouteException("대중교통 경로를 찾지 못했습니다.")
        return (0 until minOf(3, sources.length())).map { index ->
            val source = sources.getJSONObject(index)
            val steps = parseSteps(source.getJSONArray("steps"))
            val points = steps.flatMap { it.geometry }
            if (points.isEmpty()) throw RainRouteException("대중교통 경로에 좌표가 없습니다.")

            // The transit answer leaves out the walk to the first stop and from the last one.
            val access = connectingWalk(origin, Place("board", "First stop", "", points.first()))
            val egress = connectingWalk(Place("alight", "Last stop", "", points.last()), destination)

            // Time the provider counts but no step explains is treated as waiting to board.
            val properties = source.getJSONObject("properties")
            val known = (access + steps + egress).sumOf { it.seconds }
            val extra = (properties.getDouble("totalTime") - known).coerceAtLeast(0.0)
            var waitingAdded = false
            val timed = steps.flatMap { step ->
                if (!waitingAdded && extra > 0 && (step.mode == LegMode.BUS || step.mode == LegMode.SUBWAY)) {
                    waitingAdded = true
                    val waitMode = if (step.mode == LegMode.BUS) LegMode.WAIT else LegMode.STATION_WAIT
                    listOf(RouteLeg("탑승 대기 (추정)", waitMode, extra, listOf(step.geometry.first())), step)
                } else {
                    listOf(step)
                }
            }
            val legs = access + timed + egress
            journey("transit-$index", transitTitle(legs), legs, properties, true)
        }
    }

    private fun connectingWalk(from: Place, to: Place): List<RouteLeg> {
        if (distance(from.point, to.point) <= 10) return emptyList()
        return walkingRoute(from, to).legs
    }

    private fun route(kind: String, origin: Place, destination: Place): JSONObject {
        val response = get(
            "routing/$kind",
            mapOf(
                "start_x" to origin.point.lon.toString(), "start_y" to origin.point.lat.toString(),
                "end_x" to destination.point.lon.toString(), "end_y" to destination.point.lat.toString(),
                "input_coord" to "WGS84", "output_coord" to "WGS84",
                "s_name" to origin.name, "e_name" to destination.name
            )
        )
        if (response.optString("status") != "OK") {
            throw RainRouteException("두 장소 사이의 경로를 찾지 못했습니다.")
        }
        return response
    }

    private fun transitTitle(legs: List<RouteLeg>): String {
        val rides = legs.filter { it.mode == LegMode.BUS || it.mode == LegMode.SUBWAY }
            .map { if (it.mode == LegMode.BUS) "버스" else "지하철" }
        return if (rides.isEmpty()) "대중교통" else rides.joinToString(" → ")
    }

    private fun journey(id: String, title: String, legs: List<RouteLeg>, p: JSONObject, paid: Boolean): Journey {
        if (legs.isEmpty() || legs.any { it.geometry.isEmpty() }) {
            throw RainRouteException("경로에 사용할 수 있는 좌표가 없습니다.")
        }
        val fare = if (!paid) 0 else p.optJSONObject("fare")?.let {
            if (it.isNull("value")) null else it.getInt("value")
        }
        return Journey(id, title, legs, p.getDouble("totalDistance"), fare, p.optInt("transfers", 0))
    }

    private fun parseSteps(array: JSONArray): List<RouteLeg> {
        return (0 until array.length()).mapNotNull {
            val step = array.getJSONObject(it)
            val p = step.getJSONObject("properties")
            val seconds = p.getDouble("time")
            if (seconds <= 0) return@mapNotNull null
            val label = p.optString("guidance", "이동")
            val mode = when (p.optString("type", "WALKING")) {
                "BUS" -> LegMode.BUS
                "SUBWAY" -> LegMode.SUBWAY
                "WALKING" -> {
                    // Walking inside a station is sheltered.
                    val indoor = listOf("역사 내", "역내").any { word -> label.contains(word) }
                    if (indoor) LegMode.INDOOR else LegMode.WALK
                }
                else -> throw RainRouteException("지원하지 않는 종류의 구간이 경로에 있습니다.")
            }
            val points = step.getJSONObject("path").getJSONArray("points")
            // Kakao says when a walk goes underground ("지하보도 이용"). That is covered,
            // and it cannot be found from the map, because a street often runs right above.
            val underground = mode == LegMode.WALK && isUndergroundWalk(label)
            RouteLeg(label, mode, seconds, (0 until points.length()).map { n ->
                val xy = points.getJSONArray(n)
                Point(xy.getDouble(1), xy.getDouble(0))
            }, covered = underground)
        }
    }
}
