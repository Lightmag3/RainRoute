package com.example.rainroute.data

import com.example.rainroute.data.rain.Point
import com.example.rainroute.data.rain.pointAlong
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

// Mock backend that keeps everything in memory.
// Demo account: demo / 1234
class FakeRainRouteRepository(
    // The time in Seoul, for "leave now". Tests pass a fixed time.
    private val now: () -> LocalDateTime = { LocalDateTime.now(ZoneId.of("Asia/Seoul")) }
) : RainRouteRepository {

    private val users = mutableMapOf("demo" to "1234")
    private val preferences = mutableMapOf<String, Preferences>()
    private val savedRoutes = mutableListOf<SavedRoute>()
    private val savedRouteOwners = mutableMapOf<Int, String>()
    private var nextSavedId = 1

    private fun demoPlace(nativeName: String, nativeAddress: String, name: String, address: String, point: Point) =
        PlaceSuggestion(nativeName, nativeAddress, point) to PlaceSuggestion(name, address, point)

    // A few well-known places, so that the suggestions also work without the Kakao API.
    // The coordinates are approximate.
    private val places = listOf(
        demoPlace("흑석역 9호선", "서울 동작구 현충로 지하 90", "Heukseok Station (Line 9)", "90 Hyeonchung-ro, Dongjak-gu, Seoul", Point(37.5089, 126.9636)),
        demoPlace("중앙대학교 서울캠퍼스", "서울 동작구 흑석로 84", "Chung-Ang University, Seoul Campus", "84 Heukseok-ro, Dongjak-gu, Seoul", Point(37.5051, 126.9571)),
        demoPlace("노량진역 1호선", "서울 동작구 노량진로 지하 151", "Noryangjin Station (Line 1)", "151 Noryangjin-ro, Dongjak-gu, Seoul", Point(37.5142, 126.9424)),
        demoPlace("강남역 2호선", "서울 강남구 강남대로 지하 396", "Gangnam Station (Line 2)", "396 Gangnam-daero, Gangnam-gu, Seoul", Point(37.4979, 127.0276)),
        demoPlace("강남구청", "서울 강남구 학동로 426", "Gangnam-gu Office", "426 Hakdong-ro, Gangnam-gu, Seoul", Point(37.5172, 127.0473)),
        demoPlace("고속터미널역 3호선", "서울 서초구 신반포로 지하 188", "Express Bus Terminal Station (Line 3)", "188 Sinbanpo-ro, Seocho-gu, Seoul", Point(37.5049, 127.0049)),
        demoPlace("서울역", "서울 용산구 한강대로 405", "Seoul Station", "405 Hangang-daero, Yongsan-gu, Seoul", Point(37.5547, 126.9707)),
        demoPlace("서울시청", "서울 중구 세종대로 110", "Seoul City Hall", "110 Sejong-daero, Jung-gu, Seoul", Point(37.5663, 126.9779)),
        demoPlace("홍대입구역 2호선", "서울 마포구 양화로 지하 160", "Hongik Univ. Station (Line 2)", "160 Yanghwa-ro, Mapo-gu, Seoul", Point(37.5572, 126.9245)),
        demoPlace("여의도역 5호선", "서울 영등포구 의사당대로 지하 40", "Yeouido Station (Line 5)", "40 Uisadang-daero, Yeongdeungpo-gu, Seoul", Point(37.5216, 126.9242)),
        demoPlace("잠실역 2호선", "서울 송파구 올림픽로 지하 265", "Jamsil Station (Line 2)", "265 Olympic-ro, Songpa-gu, Seoul", Point(37.5133, 127.1001))
    )

    override suspend fun login(username: String, password: String): Boolean {
        delay(300)
        return users[username] == password
    }

    override suspend fun register(username: String, password: String): Boolean {
        delay(300)
        if (username.isBlank() || password.isBlank() || users.containsKey(username)) {
            return false
        }
        users[username] = password
        return true
    }

    override suspend fun suggestPlaces(query: String): List<PlaceSuggestion> {
        delay(150)
        val text = query.trim()
        if (text.isEmpty()) return listOf()
        val korean = text.any { it in '가'..'힣' }
        return places.map { (native, english) -> if (korean) native else english }
            .filter { it.name.contains(text, ignoreCase = true) || it.address.contains(text, ignoreCase = true) }
            // Places whose name matches come before places whose address matches.
            .sortedByDescending { it.name.contains(text, ignoreCase = true) }
            .take(5)
    }

    override suspend fun findRoutes(request: SearchRequest): List<Route> {
        delay(800) // pretend to call the APIs

        val routes = listOf(
            Route(
                id = "walk-first",
                name = "Walk + Bus 7016",
                totalMinutes = 40,
                rainMinutes = 6,
                fare = 1500,
                transfers = 0,
                peakRainRate = 2.4,
                segments = listOf(
                    RouteSegment(SegmentType.WALK, "Covered shopping arcade, 200 m", 4, 0, covered = true),
                    RouteSegment(SegmentType.WALK, "Walk to the bus stop at ${request.origin}", 6, 6, peakRainRate = 2.4),
                    RouteSegment(SegmentType.BUS, "Take Bus 7016 to ${request.destination}", 30, 0)
                )
            ),
            Route(
                id = "bus-first",
                name = "Bus 7016 + walk",
                totalMinutes = 40,
                rainMinutes = 0,
                fare = 1500,
                transfers = 0,
                peakRainRate = 0.0,
                segments = listOf(
                    RouteSegment(SegmentType.BUS, "Take Bus 7016 from ${request.origin}", 30, 0),
                    RouteSegment(SegmentType.WALK, "Walk to ${request.destination} after the rain clears", 10, 0)
                )
            ),
            Route(
                id = "subway-indoor",
                name = "Line 9 → Line 2",
                totalMinutes = 44,
                rainMinutes = 3,
                fare = 1550,
                transfers = 1,
                peakRainRate = 0.8,
                segments = listOf(
                    RouteSegment(SegmentType.WALK, "Walk to the subway entrance", 3, 3, peakRainRate = 0.8),
                    RouteSegment(SegmentType.SUBWAY, "Line 9 toward ${request.destination}", 23, 0),
                    RouteSegment(SegmentType.WAIT, "Wait indoors for the connection", 4, 0),
                    RouteSegment(SegmentType.SUBWAY, "Ride Line 2 for three stops", 8, 0),
                    RouteSegment(SegmentType.INDOOR_WALK, "Take the underground passage to the exit", 6, 0)
                )
            ),
            // Cuts through a building that is open 07:00-23:00.
            Route(
                id = "indoor-shortcut",
                name = "Building shortcut",
                totalMinutes = 37,
                rainMinutes = 3,
                fare = 1500,
                transfers = 0,
                peakRainRate = 1.5,
                segments = listOf(
                    RouteSegment(SegmentType.WALK, "Walk to the building entrance", 3, 3, peakRainRate = 1.5),
                    RouteSegment(
                        SegmentType.INDOOR_WALK, "Use the ground-floor passage in Central Building", 4, 0,
                        covered = true,
                        indoorShortcut = true,
                        openingHours = OpeningHours(LocalTime.of(7, 0), LocalTime.of(23, 0))
                    ),
                    RouteSegment(SegmentType.SUBWAY, "Line 9 toward ${request.destination}", 25, 0),
                    RouteSegment(SegmentType.WALK, "Walk to ${request.destination}", 5, 0)
                )
            ),
            // Cuts through a building whose opening hours are not known: never offered.
            Route(
                id = "unknown-shortcut",
                name = "Shopping arcade shortcut",
                totalMinutes = 33,
                rainMinutes = 2,
                fare = 1500,
                transfers = 0,
                peakRainRate = 1.0,
                segments = listOf(
                    RouteSegment(SegmentType.WALK, "Walk to the arcade entrance", 2, 2, peakRainRate = 1.0),
                    RouteSegment(
                        SegmentType.INDOOR_WALK, "Use the ground-floor passage in Central Arcade", 3, 0,
                        covered = true,
                        indoorShortcut = true,
                        openingHours = null
                    ),
                    RouteSegment(SegmentType.BUS, "Take Bus 7016 to ${request.destination}", 28, 0)
                )
            ),
            Route(
                id = "fast-walk",
                name = "Walk all the way",
                totalMinutes = 35,
                rainMinutes = 35,
                fare = 0,
                transfers = 0,
                peakRainRate = 8.5,
                segments = listOf(
                    RouteSegment(SegmentType.WALK, "Walk from ${request.origin} to ${request.destination}", 35, 35, peakRainRate = 8.5)
                )
            )
        )

        // Simple placeholder rain score. The real one comes from the rain analysis part;
        // like it, heavier rain counts more than light rain.
        // The credit under the rain numbers says they are made up.
        val scored = routes.map { route ->
            route.copy(
                rainScore = route.rainMinutes?.let { it * (1 + (route.peakRainRate ?: 0.0) / 10) },
                rainSource = route.rainMinutes?.let { "Sample data" }
            )
        }
        // The mock routes have no real coordinates. So that they can still be drawn on
        // the map, each one gets a made-up line between the two places (Heukseok station
        // and Gangnam station unless the user picked places from the suggestions).
        val start = request.originPoint ?: Point(37.5089, 126.9636)
        val end = request.destinationPoint ?: Point(37.4979, 127.0276)
        val ranked = rankRoutes(scored, request.rainAvoidance).map { withDemoPath(it, start, end) }
        return withOpenShortcutsOnly(ranked, request.departure ?: now())
    }

    // A line from start to end with one corner in the middle. The corner is in a
    // different spot for every route, so the routes do not lie on top of each other.
    private fun withDemoPath(route: Route, start: Point, end: Point): Route {
        val bend = when (route.id) {
            "walk-first" -> 0.006
            "indoor-shortcut" -> -0.004
            "unknown-shortcut" -> 0.009
            "subway-indoor" -> -0.008
            "fast-walk" -> 0.003
            else -> 0.0
        }
        val corner = Point((start.lat + end.lat) / 2 + bend, (start.lon + end.lon) / 2)
        val line = (0..DEMO_STEPS).map { step ->
            pointAlong(listOf(start, corner, end), step.toDouble() / DEMO_STEPS) ?: start
        }
        // Every segment gets the part of the line that matches its share of the travel time.
        val total = route.segments.sumOf { it.minutes }.coerceAtLeast(1)
        var done = 0
        val segments = route.segments.map { segment ->
            val from = done * DEMO_STEPS / total
            done += segment.minutes
            val to = maxOf(done * DEMO_STEPS / total, from + 1).coerceAtMost(DEMO_STEPS)
            segment.copy(path = line.subList(from, to + 1))
        }
        return route.copy(segments = segments)
    }

    override suspend fun getPreferences(username: String): Preferences {
        return preferences[username] ?: Preferences()
    }

    override suspend fun timing(search: SearchRequest, arriveBy: LocalDateTime?): TimingResult {
        val leave = search.departure ?: now()
        val baseline = findRoutes(search).filter { arriveBy == null || !leave.plusMinutes(it.totalMinutes.toLong()).isAfter(arriveBy) }
        val note = if (baseline.isEmpty() && arriveBy != null) "No route meets the arrival deadline."
            else "Departure recommendations need live radar data."
        return TimingResult(baseline, emptyList(), note)
    }

    override suspend fun exposure(segments: List<RouteSegment>, departure: LocalDateTime?, elapsedMinutes: Double): Exposure =
        Exposure(null, null, null, null, "Live radar is unavailable in sample mode.", emptyList())

    override suspend fun savePreferences(username: String, preferences: Preferences) {
        this.preferences[username] = preferences
    }

    override suspend fun getSavedRoutes(username: String): List<SavedRoute> {
        return savedRoutes.filter { savedRouteOwners[it.id] == username }
    }

    override suspend fun saveRoute(username: String, name: String, request: SearchRequest, route: Route) {
        val id = nextSavedId
        nextSavedId++
        savedRoutes.add(SavedRoute(id, name, request, route, now().toLocalDate()))
        savedRouteOwners[id] = username
    }

    // Only the owner's routes can be renamed or deleted, as in LocalRainRouteStore.
    override suspend fun renameSavedRoute(username: String, id: Int, newName: String) {
        val index = savedRoutes.indexOfFirst { it.id == id && savedRouteOwners[id] == username }
        if (index != -1) {
            savedRoutes[index] = savedRoutes[index].copy(name = newName)
        }
    }

    override suspend fun deleteSavedRoute(username: String, id: Int) {
        if (savedRouteOwners[id] != username) return
        savedRoutes.removeAll { it.id == id }
        savedRouteOwners.remove(id)
    }

    private companion object {
        const val DEMO_STEPS = 20
    }
}
