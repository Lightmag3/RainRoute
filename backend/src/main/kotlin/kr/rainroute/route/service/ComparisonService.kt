package kr.rainroute.route.service

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.kma.KmaGateway
import kr.rainroute.radar.domain.RadarForecast
import kr.rainroute.route.domain.*
import kr.rainroute.route.validation.RoutePolicy
import org.springframework.stereotype.Service

@Service
class ComparisonService(
    private val radar: KmaGateway,
    private val exposure: ExposureService,
    private val policy: RoutePolicy,
    private val clock: Clock,
) {
    fun compare(request: ComparisonRequest): ComparisonEvaluation {
        policy.comparison(request)
        var reason: String? = null
        val notes = mutableListOf<String>()
        val forecast = try { radar.load() } catch (error: ApiException) {
            reason = error.code
            notes += "${error.message} 비가 없다는 뜻이 아닙니다."
            null
        }
        val departure = clock.instant()
        if (forecast != null && !forecast.fresh(departure)) reason = "stale_forecast"
        if (forecast != null && !forecast.measured && !forecast.clearlyDry) reason = "low_forecast_quality"
        val assessments = mutableListOf<Assessment>()
        val details = linkedMapOf<String, Exposure>()
        for (journey in request.journeys) {
            val route = journey.route
            val arrival = exposure.plus(departure, route.minutes())
            var failure = reason
            request.arrivalDeadline?.let { deadline ->
                val zone = ZoneId.of("Asia/Seoul")
                if (arrival.isAfter(departure.atZone(zone).toLocalDate().atTime(deadline).atZone(zone).toInstant())) {
                    failure = "arrival_after_deadline"
                }
            }
            val value = if (failure == null && forecast != null) exposure.score(route, forecast, departure)
                else Exposure(null, 0.0, null, 0.0, 0.0, emptyList())
            if (failure == null && value.score == null) failure = "weather_coverage_missing"
            details[journey.id] = value
            assessments += Assessment(journey.id, failure == null, failure, departure, arrival, value.score,
                if (failure == null) value.peak else null, if (failure == null) value.severe else null, route.outdoorMinutes(), null)
        }
        notes += "같은 시각에 즉시 출발하는 경로를 비교합니다. 점수는 실제 젖는 양이 아닙니다."
        notes += "HSR 관측 두 장·500m 격자의 실험적 외삽이며, 관측 이후 120분까지만 계산합니다. 강수 발생·소멸과 운행 지연을 보장하지 않습니다."
        return ComparisonEvaluation(rank(departure, assessments, weather(forecast, departure), notes), details)
    }

    private fun rank(departure: Instant, assessments: List<Assessment>, weather: Map<String, Any?>?, notes: MutableList<String>): JourneyComparison {
        val valid = assessments.filter(Assessment::feasible)
        if (assessments.size == 1) notes += "경로가 한 개라 대안 간 비교는 제공되지 않습니다."
        if (valid.size < assessments.size) notes += "자료가 부족한 경로는 순위에서 제외하며 비가 더 많은 경로를 뜻하지 않습니다. 전체 최적 경로는 확인할 수 없습니다."
        if (valid.isEmpty()) {
            notes += "비교 가능한 경로가 없어 추천을 보류했습니다."
            return JourneyComparison(departure, "withheld", null, null, null, assessments, weather, notes.toList())
        }
        val fastest = valid.minWith(compareBy<Assessment> { it.arrivalAt }.thenBy { it.journeyId })
        val dry = valid.all { it.maxIntensityMmH == 0.0 }
        val sorted = valid.sortedWith(compareBy<Assessment> { if (dry) 0.0 else checkNotNull(it.exposureScore) }
            .thenBy { it.arrivalAt }.thenBy { it.journeyId })
        val ranks = sorted.mapIndexed { index, assessment -> assessment.journeyId to index + 1 }.toMap()
        val result = assessments.map { it.copy(rank = ranks[it.journeyId]) }
        val best = sorted.first()
        val baseline = fastest.exposureScore
        val improvement = when {
            dry -> 0.0
            baseline != null && baseline > 0 -> 100 * (baseline - checkNotNull(best.exposureScore)) / baseline
            else -> null
        }
        if (dry) notes += "계산 가능한 경로에서 강수가 감지되지 않아 소요시간 순으로 표시합니다."
        return JourneyComparison(departure, if (dry) "no_rain_difference" else "recommended", best.journeyId,
            fastest.journeyId, improvement, result, weather, notes.toList())
    }

    private fun weather(forecast: RadarForecast?, available: Instant): Map<String, Any?>? {
        if (forecast == null) return null
        return linkedMapOf(
            "source" to "radar_nowcast", "label" to "기상청 HSR 관측 기반 이동 추정 · 공식 미래예보 아님",
            "issued_at" to forecast.grid.time, "available_at" to available,
            "quality" to if (forecast.measured) 0.6 else if (forecast.clearlyDry) 0.4 else 0.0,
            "motion" to if (forecast.measured) mapOf("east_m_per_minute" to forecast.vx * 500, "north_m_per_minute" to forecast.vy * 500) else null,
            "notes" to listOf("반사도에 Z=200R^1.6 환산식을 적용한 추정 강우강도입니다.",
                if (forecast.measured) "두 관측으로 강수 이동을 추정했습니다."
                else "이동 추정이 불확실해 현재장을 유지합니다. 관측이 충분한 무강수 때만 순위를 제공합니다."),
        )
    }
}
