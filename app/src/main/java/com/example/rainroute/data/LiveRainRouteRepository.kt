package com.example.rainroute.data

import android.content.Context
import com.example.rainroute.data.rain.CoordinateLookup
import com.example.rainroute.data.rain.CoverMap
import com.example.rainroute.data.rain.Journey
import com.example.rainroute.data.rain.KakaoClient
import com.example.rainroute.data.rain.LegMode
import com.example.rainroute.data.rain.Place
import com.example.rainroute.data.rain.Point
import com.example.rainroute.data.rain.RadarClient
import com.example.rainroute.data.rain.RadarForecast
import com.example.rainroute.data.rain.RainExposure
import com.example.rainroute.data.rain.RainRouteException
import com.example.rainroute.data.rain.RouteLeg
import com.example.rainroute.data.rain.distance
import com.example.rainroute.data.rain.isRadarFresh
import com.example.rainroute.data.rain.parseCoveredWays
import com.example.rainroute.data.rain.scoreJourney
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.roundToInt

// The real rain analysis: Kakao routes + KMA radar, ranked by rain exposure.
// Accounts, preferences and saved routes are passed on to `local` (still the
// in-memory mock until the SQLite part is ready).
class LiveRainRouteRepository(
    context: Context,
    kakaoKey: String,
    kmaKey: String,
    private val local: RainRouteRepository = FakeRainRouteRepository()
) : RainRouteRepository by local {

    private val assets = context.applicationContext.assets
    private val kakao = KakaoClient(kakaoKey)

    // The coordinate grid is a 400 KB file, so it is only read on the first search.
    private val radar by lazy {
        val lookup = assets.open("seoul_grid.csv").bufferedReader().useLines { CoordinateLookup(it) }
        RadarClient(lookup, kmaKey)
    }

    // Covered walkways from OpenStreetMap plus the ones checked by hand, read on the
    // first search. Without them the routes are scored as if nothing were covered.
    private val cover by lazy {
        val ways = listOf("covered_paths_osm.txt", "covered_paths_manual.txt").flatMap { file ->
            try {
                assets.open(file).bufferedReader().useLines { parseCoveredWays(it) }
            } catch (e: java.io.IOException) {
                emptyList()
            }
        }
        CoverMap(ways)
    }

    override suspend fun suggestPlaces(query: String): List<PlaceSuggestion> = withContext(Dispatchers.IO) {
        // Suggestions are only a help while typing, so a failed lookup just gives none.
        // The real error is shown when the user actually searches for a route.
        try {
            kakao.suggest(query).take(MAX_SUGGESTIONS).map { PlaceSuggestion(it.name, it.address, it.point) }
        } catch (e: RainRouteException) {
            emptyList()
        } catch (e: JSONException) {
            emptyList()
        } catch (e: NumberFormatException) {
            emptyList()
        }
    }

    override suspend fun findRoutes(request: SearchRequest): List<Route> {
        val routes = findRainRankedRoutes(request)
        val departure = request.departure ?: LocalDateTime.now(ZoneId.of("Asia/Seoul"))
        return withOpenShortcutsOnly(routes, departure)
    }

    private suspend fun findRainRankedRoutes(request: SearchRequest): List<Route> = withContext(Dispatchers.IO) {
        try {
            val now = Instant.now()
            val departure = departureInstant(request.departure, now)
            val origin = findPlace(request.origin, request.originPoint)
            val destination = findPlace(request.destination, request.destinationPoint)
            // Walks along a covered walkway are marked, so no rain is counted there.
            val journeys = loadJourneys(origin, destination).map { cover.mark(it) }

            // The radar can only say where the rain will be for about two hours.
            if (departure.isAfter(now.plusSeconds(RADAR_REACH_SECONDS))) {
                return@withContext unranked(journeys, "레이더로는 앞으로 약 2시간 안의 비만 추정할 수 있습니다.")
            }
            val forecast = try {
                radar.load()
            } catch (e: RainRouteException) {
                return@withContext unranked(journeys, e.message ?: "레이더 자료가 없습니다.")
            }
            if (!isRadarFresh(forecast.grid.time, now)) {
                return@withContext unranked(journeys, "최신 레이더 관측이 30분 넘게 지났습니다.")
            }
            if (!forecast.measured && !forecast.clearlyDry) {
                return@withContext unranked(journeys, "비구름의 이동을 믿을 만하게 추정하지 못했습니다.")
            }
            rank(journeys, forecast, departure, request.rainAvoidance)
        } catch (e: JSONException) {
            throw RainRouteException("카카오 경로 응답을 읽을 수 없습니다.")
        } catch (e: NumberFormatException) {
            throw RainRouteException("카카오 좌표를 읽을 수 없습니다.")
        }
    }

    // A place the user picked from the suggestions is used as it is.
    // Otherwise the name is looked up and the best match is taken.
    private fun findPlace(query: String, picked: Point?): Place {
        if (picked != null) return Place("picked", query, "", picked)
        return kakao.search(query).firstOrNull()
            ?: throw RainRouteException("서울 지역에서 \"$query\" 장소를 찾을 수 없습니다.")
    }

    // Up to 3 transit alternatives plus the walking route. One of the two may be missing.
    private fun loadJourneys(origin: Place, destination: Place): List<Journey> {
        var transitError: RainRouteException? = null
        val transit = try {
            kakao.transitRoutes(origin, destination)
        } catch (e: RainRouteException) {
            transitError = e
            emptyList()
        }
        val walk = try {
            listOf(kakao.walkingRoute(origin, destination))
        } catch (e: RainRouteException) {
            if (transitError != null) throw transitError
            emptyList()
        }
        return transit + walk
    }

    private fun rank(
        journeys: List<Journey>,
        forecast: RadarForecast,
        departure: Instant,
        rainAvoidance: RainAvoidance
    ): List<Route> {
        val scored = journeys.map { it to scoreJourney(it, forecast, departure) }

        // With no rain on any route the exposure scores only differ by uncertainty,
        // so they count as 0 and the fastest route wins.
        val allDry = scored.all { (_, rain) -> rain == null || rain.wetMinutes == 0.0 }
        val routes = scored.map { (journey, rain) ->
            if (rain == null) {
                journeyToRoute(journey, null, "비를 추정할 수 있는 범위(서울 주변, 앞으로 약 2시간)를 벗어나 순위에서 뺐습니다. $NOT_DRY")
            } else {
                journeyToRoute(journey, rain, note = null, rainScore = if (allDry) 0.0 else rain.exposureScore)
            }
        }
        return rankRoutes(routes, rainAvoidance)
    }

    private fun unranked(journeys: List<Journey>, reason: String): List<Route> {
        return journeys.sortedBy { it.minutes }.map {
            journeyToRoute(it, null, "소요 시간순으로만 정렬했습니다. $reason $NOT_DRY")
        }
    }

    companion object {
        private const val MAX_SUGGESTIONS = 5
        // Radar frames are about 15 minutes old and reach 120 minutes ahead of the frame.
        private const val RADAR_REACH_SECONDS = 100L * 60
        private const val NOT_DRY = "비가 오지 않는다는 뜻은 아닙니다."
    }
}

// The moment the trip starts. Null means leaving now. The chosen time is Seoul time,
// whatever the phone's own time zone is. A time that has already passed also means now.
internal fun departureInstant(
    departure: LocalDateTime?,
    now: Instant,
    zone: ZoneId = ZoneId.of("Asia/Seoul")
): Instant {
    val chosen = departure?.atZone(zone)?.toInstant() ?: return now
    return if (chosen.isBefore(now)) now else chosen
}

// Turns a journey from the route provider into what the screens show.
// The provider describes a walk turn by turn ("50m 직진", "우회전", ...). Following a
// map app, the steps of one walk are shown as a single step with the total distance.
// note: why the rain is unknown, when it is. rainScore: what the rain counts for in the
// ranking, normally the exposure score.
internal fun journeyToRoute(
    journey: Journey,
    rain: RainExposure?,
    note: String?,
    rainScore: Double? = rain?.exposureScore
): Route {
    // Neighbouring legs of the same kind of walking belong to one step. A covered part
    // of a walk stays a step of its own, so the user can see where they stay dry.
    val groups = mutableListOf<MutableList<Int>>()
    journey.legs.forEachIndexed { index, leg ->
        val previous = groups.lastOrNull()
        val walking = leg.mode == LegMode.WALK || leg.mode == LegMode.INDOOR
        val before = previous?.let { journey.legs[it.last()] }
        if (before != null && walking && before.mode == leg.mode && before.covered == leg.covered) {
            previous.add(index)
        } else {
            groups.add(mutableListOf(index))
        }
    }

    val segments = groups.map { indices ->
        val legs = indices.map { journey.legs[it] }
        val mode = legs.first().mode
        val covered = legs.first().covered
        val seconds = legs.sumOf { it.seconds }
        val meters = legs.sumOf { pathLength(it) }
        RouteSegment(
            type = when (mode) {
                LegMode.WALK -> SegmentType.WALK
                LegMode.BUS -> SegmentType.BUS
                LegMode.SUBWAY -> SegmentType.SUBWAY
                LegMode.INDOOR -> SegmentType.INDOOR_WALK
                LegMode.WAIT, LegMode.STATION_WAIT -> SegmentType.WAIT
            },
            description = when {
                mode == LegMode.WALK && covered -> {
                    val name = legs.map { it.label }.firstOrNull { it.isNotBlank() }
                    when {
                        // Kakao's own words for a walk underground, such as "지하보도 이용".
                        name != null && name.contains("지하") -> "${distanceLabel(meters)} 지하로 걷기"
                        // Named after the walkway when it has a name ("피마길 120m").
                        name != null -> "$name ${distanceLabel(meters)}"
                        else -> "지붕 있는 길 ${distanceLabel(meters)}"
                    }
                }
                mode == LegMode.WALK -> "${distanceLabel(meters)} 걷기"
                // A single step inside a station says where it goes ("5번 출구까지 ...").
                mode == LegMode.INDOOR && legs.size > 1 -> "${distanceLabel(meters)} 실내 이동"
                else -> legs.first().label
            },
            // A real step is never shown as 0 minutes, and never with more rain than time.
            minutes = shownMinutes(seconds),
            rainMinutes = if (!mode.outdoor || covered) 0 else rain?.let { exposure ->
                ceil(indices.sumOf { exposure.legWetMinutes[it] }).toInt().coerceAtMost(shownMinutes(seconds))
            },
            peakRainRate = if (!mode.outdoor || covered) 0.0 else rain?.let { exposure ->
                indices.maxOf { exposure.legPeakRates[it] }
            },
            // One line on the map; a point shared by two legs is kept once.
            path = legs.flatMap { it.geometry }.fold(mutableListOf()) { points, point ->
                if (points.lastOrNull() != point) points.add(point)
                points
            },
            covered = covered
        )
    }
    return Route(
        id = journey.id,
        name = journey.title,
        totalMinutes = journey.minutes.roundToInt(),
        rainMinutes = rain?.let { ceil(it.wetMinutes).toInt().coerceAtMost(journey.minutes.roundToInt()) },
        // The provider does not always give a fare.
        fare = journey.fareWon ?: 0,
        transfers = journey.transfers,
        segments = segments,
        note = note,
        peakRainRate = rain?.legPeakRates?.maxOrNull() ?: rain?.let { 0.0 },
        rainScore = if (rain == null) null else rainScore
    )
}

private fun shownMinutes(seconds: Double) = (seconds / 60).roundToInt().coerceAtLeast(1)

private fun pathLength(leg: RouteLeg): Double = leg.geometry.zipWithNext { a, b -> distance(a, b) }.sum()

// "850m", "1.2km".
internal fun distanceLabel(meters: Double): String {
    if (meters < 1000) return "${((meters / 10).roundToInt() * 10).coerceAtLeast(10)}m"
    return "%.1fkm".format(java.util.Locale.KOREA, meters / 1000)
}
