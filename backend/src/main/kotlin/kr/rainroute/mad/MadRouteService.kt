package kr.rainroute.mad

import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kr.rainroute.common.config.ApiProperties
import kr.rainroute.common.config.RadarMotionModel
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.kakao.KakaoGateway
import kr.rainroute.infrastructure.kma.KmaGateway
import kr.rainroute.radar.domain.RadarForecast
import kr.rainroute.route.domain.JourneyBundle
import kr.rainroute.route.domain.JourneyRequest
import kr.rainroute.route.domain.Place
import kr.rainroute.route.domain.Point
import kr.rainroute.route.service.JourneyService
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Service
import kotlin.math.ceil

@Service
class MadRouteService(
    private val kakao: KakaoGateway,
    private val journeys: JourneyService,
    private val kma: KmaGateway,
    private val clock: Clock,
    properties: ApiProperties,
) {
    private val seoul = ZoneId.of("Asia/Seoul")
    private data class CachedRoutes(val expires: Instant, val routes: List<Journey>)
    private val candidatesCache = LinkedHashMap<Pair<Place, Place>, CachedRoutes>(16, 0.75f, true)

    private val calibration = properties.radarRouteCalibrationFile.trim()
        .takeIf { it.isNotEmpty() && properties.radarModel == RadarMotionModel.ENSEMBLE }
        ?.let { RouteRainCalibration.load(Path.of(it)) }

    private val cover by lazy {
        // Upper-floor walkways are dropped from the OpenStreetMap data, also when it was
        // downloaded before the tool learned to leave them out. The hand-made list is
        // checked by people and kept as it is.
        val mapped = ClassPathResource("covered_paths_osm.txt").inputStream.bufferedReader()
            .useLines { parseCoveredWays(it) }.filterNot { isUpperFloorName(it.name) }
        val manual = ClassPathResource("covered_paths_manual.txt").inputStream.bufferedReader()
            .useLines { parseCoveredWays(it) }
        val ways = mapped + manual
        CoverMap(ways)
    }

    fun suggest(query: String): List<PlaceSuggestion> {
        val text = query.trim()
        if (text.length !in 1..100) return emptyList()
        return kakao.suggest(text).map { PlaceSuggestion(it.name, it.address.orEmpty(), it.point) }
    }

    fun routes(request: SearchRequest): List<Route> {
        val candidates = candidates(request)
        val now = clock.instant()
        val requestedDeparture = departureInstant(request.departure, now)
        if (requestedDeparture.isAfter(now.plusSeconds(6000))) {
            return unranked(candidates, "Radar estimates cover only the next two hours.")
        }
        val forecast = try {
            kma.load(request.radarReplay)
        } catch (error: ApiException) {
            return unranked(candidates, error.message ?: "Radar data is currently unavailable.")
        }
        return rank(request, candidates, now, requestedDeparture, forecast)
    }

    private fun rank(
        request: SearchRequest,
        candidates: List<Journey>,
        now: Instant,
        requestedDeparture: Instant,
        forecast: RadarForecast,
    ): List<Route> {
        val replayAt = forecast.grid.time.takeIf { request.radarReplay }
        val basis = forecast.routeEstimateBasis
        val departure = replayAt?.plusSeconds(KmaGateway.OBSERVATION_DELAY_SECONDS)
            ?.plus(Duration.between(now, requestedDeparture)) ?: requestedDeparture
        val scored = candidates.map { it to forecastExposure(it, forecast, departure, includeTimeline = forecast.canForecastRain) }
        val allDry = scored.none { (_, rain) -> rain != null && rain.wetMinutes > 0 }
        return rankRoutes(scored.map { (journey, rain) ->
            val note = if (rain == null) "This trip falls outside the radar observation area or time window." else null
            val score = rain?.takeIf { forecast.canForecastRain }?.let { if (allDry) 0.0 else it.exposureScore }
            val lastLead = Duration.between(forecast.grid.time, departure).toMillis() / 60000.0 + journey.minutes
            val probability = rain?.rawRainProbability?.let { calibration?.calibrate(it, lastLead) }
            journeyToRoute(journey, rain, note, score, estimateBasis = basis).copy(
                radarReplayAt = replayAt, rainProbability = probability,
                radarDepartureAt = departure.takeIf { rain != null && forecast.canForecastRain },
            )
        }, request.rainAvoidance)
    }

    fun timing(request: TimingRequest): TimingResult {
        val search = request.search
        val deadline = request.arriveBy?.atZone(seoul)?.toInstant()
        if (deadline != null && !deadline.isAfter(clock.instant())) {
            return TimingResult(emptyList(), emptyList(), "The arrival deadline has already passed.")
        }
        val candidates = candidates(search)
        val now = clock.instant()
        val start = departureInstant(search.departure, now)
        val meetingDeadline = candidates.filter { deadline == null || !start.plusMillis((it.minutes * 60000).toLong()).isAfter(deadline) }
        if (meetingDeadline.isEmpty()) return TimingResult(emptyList(), emptyList(), "No route meets the arrival deadline.")
        if (start.isAfter(now.plusSeconds(6000))) {
            val note = "Radar estimates cover only the next two hours."
            return TimingResult(unranked(meetingDeadline, note), emptyList(), note)
        }
        val forecast = try { kma.load(search.radarReplay) } catch (error: ApiException) {
            val note = error.message ?: "Radar data is currently unavailable."
            return TimingResult(unranked(meetingDeadline, note), emptyList(), note)
        }
        val reference = rank(search, meetingDeadline, now, start, forecast)
        if (!forecast.canForecastRain) {
            return TimingResult(reference, emptyList(), "Departure comparisons need a rain forecast. Route estimates use the latest observation.")
        }
        val replayAt = forecast.grid.time.takeIf { search.radarReplay }
        val scoreStart = replayAt?.plusSeconds(KmaGateway.OBSERVATION_DELAY_SECONDS)?.plus(Duration.between(now, start)) ?: start
        val options = meetingDeadline.flatMap { RouteTiming.evaluate(it, forecast, scoreStart) }
            .filter { deadline == null || !start.plusMillis((it.elapsedSeconds * 1000).toLong()).isAfter(deadline) }
        val baseline = options.filter { it.departureSlot == 0 && it.waits.isEmpty() }.minByOrNull { it.cost(search.rainAvoidance) }
        val best = options.filter { candidate ->
            (candidate.departureSlot > 0 || candidate.waits.isNotEmpty()) &&
                (baseline == null || (candidate.wetMinutes + 0.01 < baseline.wetMinutes && candidate.cost(search.rainAvoidance) < baseline.cost(search.rainAvoidance))) &&
                options.none { other ->
                    other.elapsedSeconds <= candidate.elapsedSeconds && other.wetMinutes <= candidate.wetMinutes &&
                        (other.elapsedSeconds < candidate.elapsedSeconds || other.wetMinutes < candidate.wetMinutes)
                }
        }.groupBy { it.departureSlot }.values.map { slot -> slot.minBy { it.cost(search.rainAvoidance) } }
            .sortedBy { it.departureSlot }.mapNotNull { choice ->
                val shift = choice.departureSlot * RouteTiming.stepMinutes * 60L
                val rain = forecastExposure(choice.journey, forecast, scoreStart.plusSeconds(shift), includeTimeline = true)
                    ?: return@mapNotNull null
                val lead = Duration.between(forecast.grid.time, scoreStart.plusSeconds(shift)).toMillis() / 60000.0 + choice.journey.minutes
                val route = journeyToRoute(choice.journey, rain, null).copy(
                    radarReplayAt = replayAt, rainProbability = rain.rawRainProbability?.let { calibration?.calibrate(it, lead) },
                    radarDepartureAt = scoreStart.plusSeconds(shift),
                )
                TimedRoute(localTime(start.plusSeconds(shift)), localTime(start.plusMillis((choice.elapsedSeconds * 1000).toLong())),
                    route, choice.waits)
            }
        val note = "No departure within the next 30 minutes reduces your time in rain.".takeIf { best.isEmpty() }
        return TimingResult(reference, best, note)
    }

    fun savedExposure(request: SavedExposureRequest): SavedExposure {
        val remaining = remainingExposureLegs(request)
        if (remaining.isEmpty()) return SavedExposure(0, 0.0, null)
        val forecast = try { kma.load() } catch (error: ApiException) {
            return SavedExposure(null, null, null, error.message)
        }
        val departure = departureInstant(request.departure, clock.instant())
        val journey = Journey("saved", "", remaining.map { it.leg }, null, 0)
        val withinHorizon = !departure.plusMillis((journey.minutes * 60000).toLong()).isAfter(forecast.grid.time.plusSeconds(7200))
        val rain = if (withinHorizon) forecastExposure(journey, forecast, departure) else null
        val basis = forecast.routeEstimateBasis.takeIf { rain != null }
        var startsIn = 0.0
        val sections = remaining.mapIndexed { index, entry ->
            val duration = entry.leg.seconds / 60.0
            val section = ExposureSection(entry.index, startsIn, duration,
                rain?.legWetMinutes?.get(index), rain?.legPeakRates?.get(index))
            startsIn += duration
            section
        }
        return SavedExposure(
            rain?.let { ceil(it.wetMinutes).toInt() }, rain?.peakRainRate, basis?.source,
            basis?.note ?: "Rain exposure could not be estimated for the remaining route.".takeIf { rain == null },
            forecast.grid.time, sections, rainEstimateBasis = basis,
        )
    }

    private fun localTime(instant: Instant): LocalDateTime = LocalDateTime.ofInstant(instant, seoul)

    private fun candidates(request: SearchRequest): List<Journey> {
        val origin = place(request.origin.trim(), request.originPoint)
        val destination = place(request.destination.trim(), request.destinationPoint)
        val key = origin to destination
        synchronized(candidatesCache) {
            candidatesCache[key]?.takeIf { it.expires.isAfter(clock.instant()) }?.let { return it.routes }
        }
        val found = findJourneys(origin, destination).map { cover.mark(adapt(it)) }
        synchronized(candidatesCache) {
            candidatesCache[key] = CachedRoutes(clock.instant().plusSeconds(600), found)
            if (candidatesCache.size > 64) candidatesCache.remove(candidatesCache.keys.first())
        }
        return found
    }

    private fun place(query: String, point: Point?): Place {
        if (point != null) return Place("picked", query, "", point, "kakao")
        return journeys.place(query)
            ?: throw ApiException(404, "place_not_found", "Could not find ‘$query’ in the Seoul area. Select a place from the suggestions.")
    }

    private fun findJourneys(origin: Place, destination: Place): List<JourneyBundle> {
        val options = mutableListOf<JourneyBundle>()
        var failure: ApiException? = null
        for (mode in listOf("transit", "walking")) {
            try {
                options += journeys.journeys(JourneyRequest(origin, destination, mode))
            } catch (error: ApiException) {
                if (error.status == 422 && error.code != "route_duration") throw error
                if (failure == null || failure.status == 404) failure = error
            }
        }
        return options.ifEmpty {
            throw failure ?: ApiException(404, "routing_unavailable", "No route was found between these places.")
        }
    }

    private fun adapt(bundle: JourneyBundle): Journey {
        val legs = bundle.legs.map { leg ->
            val mode = when {
                leg.stationWait -> LegMode.STATION_WAIT
                leg.mode == "BUS" -> LegMode.BUS
                leg.mode == "SUBWAY" -> LegMode.SUBWAY
                leg.mode == "WAIT" -> LegMode.WAIT
                leg.mode == "INDOOR" && ("역사 내" in leg.label || "역내" in leg.label) -> LegMode.INDOOR
                else -> LegMode.WALK
            }
            RouteLeg(leg.label, mode, leg.seconds, leg.geometry, mode == LegMode.WALK && isUndergroundWalk(leg.label))
        }
        val route = bundle.journey
        val rides = legs.mapNotNull {
            when (it.mode) {
                LegMode.BUS -> "Bus"
                LegMode.SUBWAY -> "Subway"
                else -> null
            }
        }
        val name = if (route.mode == "walking") "Walk all the way"
        else rides.joinToString(" → ").ifEmpty { "Public transit" }
        return Journey(route.id, name, legs, route.fareWon, route.transfers)
    }

    private fun unranked(options: List<Journey>, reason: String, replayAt: Instant? = null): List<Route> =
        options.sortedBy(Journey::minutes).map { journeyToRoute(it, null, reason).copy(radarReplayAt = replayAt) }
}

private val RadarForecast.routeEstimateBasis: RainEstimateBasis
    get() = if (canForecastRain) RainEstimateBasis.FORECAST else RainEstimateBasis.OBSERVATION
