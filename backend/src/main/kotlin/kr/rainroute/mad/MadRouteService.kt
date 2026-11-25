package kr.rainroute.mad

import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kr.rainroute.common.config.ApiProperties
import kr.rainroute.common.config.RadarMotionModel
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.kakao.KakaoGateway
import kr.rainroute.infrastructure.kma.KmaGateway
import kr.rainroute.route.domain.JourneyBundle
import kr.rainroute.route.domain.JourneyRequest
import kr.rainroute.route.domain.Place
import kr.rainroute.route.domain.Point
import kr.rainroute.route.service.JourneyService
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Service

@Service
class MadRouteService(
    private val kakao: KakaoGateway,
    private val journeys: JourneyService,
    private val kma: KmaGateway,
    private val clock: Clock,
    properties: ApiProperties,
) {
    private val calibration = properties.radarRouteCalibrationFile.trim()
        .takeIf { it.isNotEmpty() && properties.radarModel == RadarMotionModel.ENSEMBLE }
        ?.let { RouteRainCalibration.load(Path.of(it)) }

    private val cover by lazy {
        val ways = listOf("covered_paths_osm.txt", "covered_paths_manual.txt").flatMap { file ->
            ClassPathResource(file).inputStream.bufferedReader().useLines { parseCoveredWays(it) }
        }
        CoverMap(ways)
    }

    fun suggest(query: String): List<PlaceSuggestion> {
        val text = query.trim()
        if (text.length !in 1..100) return emptyList()
        return kakao.suggest(text).map { PlaceSuggestion(it.name, it.address.orEmpty(), it.point) }
    }

    fun routes(request: SearchRequest): List<Route> {
        val origin = place(request.origin.trim(), request.originPoint)
        val destination = place(request.destination.trim(), request.destinationPoint)
        val candidates = findJourneys(origin, destination).map { cover.mark(adapt(it)) }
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
        val replayAt = forecast.grid.time.takeIf { request.radarReplay }
        if (!forecast.canScoreRoutes) {
            return unranked(candidates, "The movement of the rain clouds could not be estimated.", replayAt)
        }

        val departure = replayAt?.plusSeconds(KmaGateway.OBSERVATION_DELAY_SECONDS)
            ?.plus(Duration.between(now, requestedDeparture)) ?: requestedDeparture
        val scored = candidates.map { it to forecastExposure(it, forecast, departure) }
        val allDry = scored.none { (_, rain) -> rain != null && rain.wetMinutes > 0 }
        return rankRoutes(scored.map { (journey, rain) ->
            val note = if (rain == null) "This trip falls outside the radar observation area or time window." else null
            val score = rain?.let { if (allDry) 0.0 else it.exposureScore }
            val lastLead = Duration.between(forecast.grid.time, departure).toMillis() / 60000.0 + journey.minutes
            val probability = rain?.rawRainProbability?.let { calibration?.calibrate(it, lastLead) }
            journeyToRoute(journey, rain, note, score).copy(radarReplayAt = replayAt, rainProbability = probability)
        }, request.rainAvoidance)
    }

    private fun place(query: String, point: Point?): Place {
        if (point != null) return Place("picked", query, "", point, "kakao")
        return journeys.places(query).firstOrNull()
            ?: throw ApiException(404, "place_not_found", "Could not find ‘$query’ in the Seoul area.")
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
