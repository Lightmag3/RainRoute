package kr.rainroute.infrastructure.kakao

import kr.rainroute.common.config.ApiProperties
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.http.ProviderHttp
import kr.rainroute.route.domain.*
import kr.rainroute.route.validation.RoutePolicy
import kotlin.math.*
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

@Component
class KakaoGateway(
    private val http: ProviderHttp,
    private val json: ObjectMapper,
    private val properties: ApiProperties,
) {
    fun search(text: String): List<Place> {
        val query = text.trim()
        if (query.isBlank()) throw ApiException(422, "empty_query", "Enter a place name between 1 and 100 characters.")
        val addresses = addressPlaces(query, exact = true)
        val localAddresses = addresses.filter { RoutePolicy.contains(it.point) }
        if (localAddresses.isNotEmpty()) return localAddresses
        val localKeywords = keywordPlaces(query, exactName = true).filter { RoutePolicy.contains(it.point) }
        if (localKeywords.isNotEmpty()) return localKeywords
        return addresses.ifEmpty { keywordPlaces(query, areaOnly = false, exactName = true) }
    }

    fun suggest(query: String): List<Place> =
        (keywordPlaces(query) + addressPlaces(query, exact = false))
            .filter { RoutePolicy.contains(it.point) }
            .distinctBy(Place::id)
            .sortedBy { place ->
                when {
                    place.name.startsWith(query) -> 0
                    place.name.contains(query) -> 1
                    else -> 2
                }
            }
            .take(5)

    private fun addressPlaces(query: String, exact: Boolean): List<Place> {
        val params = if (exact) mapOf("query" to query, "size" to 8, "analyze_type" to "exact")
        else mapOf("query" to query, "size" to 5)
        return places(get("local/search/address.json", params), true)
    }

    private fun keywordPlaces(query: String, areaOnly: Boolean = true, exactName: Boolean = false): List<Place> {
        val params = mapOf("query" to query, "size" to 8)
        val search = if (areaOnly) params + ("rect" to RoutePolicy.kakaoSearchRectangle) else params
        return places(get("local/search/keyword.json", search), address = false, exactKeyword = query.takeIf { exactName })
    }

    private fun matchesKeyword(query: String, name: String, document: JsonNode): Boolean {
        if (name.equals(query, ignoreCase = true)) return true
        // Kakao appends a line name to some subway stations, such as "강남역 2호선".
        return query.endsWith("역") && document.path("category_group_code").asText() == "SW8" &&
            name.startsWith("$query ", ignoreCase = true)
    }

    fun journeys(request: JourneyRequest): List<JourneyBundle> {
        val a = request.origin; val b = request.destination
        val response = get("routing/${if (request.mode == "walking") "walk" else "publictraffic"}", mapOf(
            "start_x" to a.point.lon, "start_y" to a.point.lat, "end_x" to b.point.lon, "end_y" to b.point.lat,
            "input_coord" to "WGS84", "output_coord" to "WGS84", "s_name" to a.name, "e_name" to b.name,
        ))
        if (response.path("status").asText("") != "OK") throw ApiException(404, "routing_unavailable", "No route was found for this leg.")
        try {
            if (request.mode == "walking") {
                val source = response.required("route")
                val legs = source.required("legs").flatMap { steps(it.required("steps")) }
                return listOf(bundle("walk", request, legs, source.required("properties")))
            }
            val result = response.required("routes").take(3).mapIndexed { index, source -> transit(source, request, index) }
            if (result.isEmpty()) throw ApiException(404, "routing_unavailable", "No public transit route was found.")
            return result
        } catch (_: IllegalArgumentException) { throw format() }
    }

    private fun transit(source: JsonNode, request: JourneyRequest, index: Int): JourneyBundle {
        val ride = steps(source.required("steps"))
        if (ride.isEmpty()) throw format()
        val first = ride.first().geometry.first(); val last = ride.last().geometry.last()
        val access = connection(request.origin, Place("board", "First boarding point", "", first, "kakao"))
        val egress = connection(Place("alight", "Last alighting point", "", last, "kakao"), request.destination)
        val p = source.required("properties")
        val extra = (number(p, "totalTime") - (access + ride + egress).sumOf(Leg::seconds)).coerceAtLeast(0.0)
        val timed = access.toMutableList()
        var added = false
        for (leg in ride) {
            if (!added && extra > 0 && leg.mode in setOf("BUS", "SUBWAY")) {
                added = true
                val station = leg.mode == "SUBWAY"
                timed += Leg(
                    "Wait to board (estimated from the scheduled trip time)", if (station) "INDOOR" else "WAIT", extra,
                    listOf(leg.geometry.first()), stationWait = station,
                )
            }
            timed += leg
        }
        timed += egress
        return bundle("transit-$index", request, timed, p)
    }

    private fun connection(a: Place, b: Place): List<Leg> =
        if (distance(a.point, b.point) <= 10) emptyList() else journeys(JourneyRequest(a, b, "walking")).first().legs

    private fun steps(source: JsonNode): List<Leg> {
        if (!source.isArray) throw format()
        return source.mapNotNull { step ->
            val p = step.required("properties")
            val seconds = number(p, "time")
            if (seconds <= 0) return@mapNotNull null
            val label = p.path("guidance").asText("이동")
            val mode = when (p.path("type").asText("WALKING")) {
                "BUS" -> "BUS"
                "SUBWAY" -> "SUBWAY"
                "WALKING" -> if (listOf("역사 내", "역내", "지하통로").any(label::contains)) "INDOOR" else "WALK"
                else -> throw format()
            }
            val geometry = step.required("path").required("points").asSequence().map { xy ->
                if (!xy.isArray || xy.size() < 2 || !xy.get(0).isNumber || !xy.get(1).isNumber) throw format()
                val lon = xy.get(0).doubleValue(); val lat = xy.get(1).doubleValue()
                if (!lat.isFinite() || !lon.isFinite() || abs(lat) > 90 || abs(lon) > 180) throw format()
                Point(lat, lon)
            }.toList()
            if (geometry.isEmpty() || geometry.size > 10000 || seconds > 7200) throw format()
            Leg(label, mode, seconds, geometry)
        }
    }

    private fun bundle(id: String, query: JourneyRequest, legs: List<Leg>, p: JsonNode): JourneyBundle {
        if (legs.isEmpty() || legs.size > 200) throw format()
        val geometry = legs.flatMap(Leg::geometry)
        val segments = legs.map { Segment(shortName(it.label), it.kind(), it.seconds / 60, it.geometry, null) }
        val minutes = legs.sumOf(Leg::seconds) / 60
        if (minutes > 180 || geometry.size > 20000) throw ApiException(422, "route_duration", "This route exceeds the supported duration or size.")
        val route = Route(shortName("${query.origin.name} → ${query.destination.name}"), segments, (0..6).toList(), null, 30, 250.0, false)
        val fare = if (query.mode == "walking") 0 else p.path("fare").path("value").takeIf(JsonNode::isNumber)?.intValue()
        val notes = listOf("실제 카카오 경로와 예상 소요시간입니다.", "승차 대기는 제공자 시간 차이로 추정하며 누락될 수 있습니다.",
            "고정 예상시간이며 운행 지연·미래 배차를 보장하지 않습니다.")
        val journey = Journey(id, "kakao", query.mode, minutes, number(p, "totalDistance"), p.path("transfers").asInt(0), fare, route, geometry, notes)
        return JourneyBundle(journey, legs.toList())
    }

    private fun places(response: JsonNode, address: Boolean, exactKeyword: String? = null): List<Place> {
        try {
            val result = linkedMapOf<String, Place>()
            for (d in response.required("documents")) {
                val lat = d.required("y").asText().toDouble(); val lon = d.required("x").asText().toDouble()
                if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
                val label = (if (address) d.path("road_address").path("address_name").asText("") else d.path("road_address_name").asText(""))
                    .ifBlank { d.required("address_name").asText() }
                val name = (if (address) d.path("road_address").path("building_name").asText("") else d.required("place_name").asText()).ifBlank { label }
                if (exactKeyword != null && !matchesKeyword(exactKeyword, name.trim(), d)) continue
                val id = if (address) "address:$label" else d.required("id").asText()
                result.putIfAbsent(id, Place(id, name, label, Point(lat, lon), "kakao"))
            }
            return result.values.toList()
        } catch (_: IllegalArgumentException) { throw format() }
    }

    private fun get(path: String, params: Map<String, *>): JsonNode {
        if (properties.kakaoKey.isBlank()) throw ApiException(503, "missing_kakao_api_key", "The Kakao API key is not configured.")
        val payload = http.get("https://dapi.kakao.com/v2/$path", params, mapOf("Authorization" to "KakaoAK ${properties.kakaoKey}"), 8_000_000)
        return try { json.readTree(payload) ?: throw format() } catch (_: Exception) { throw format() }
    }

    private fun number(node: JsonNode, name: String): Double {
        val value = node.required(name)
        if (!value.isNumber || !value.doubleValue().isFinite() || value.doubleValue() < 0) throw format()
        return value.doubleValue()
    }

    private fun shortName(text: String): String = text.take(100)
    private fun distance(a: Point, b: Point): Double {
        val y = Math.toRadians(b.lat - a.lat); val x = Math.toRadians(b.lon - a.lon)
        val h = sin(y / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(x / 2).pow(2)
        return 6371008.8 * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    private fun format() = ApiException(502, "invalid_kakao_response", "Unrecognized Kakao route response.")
}
