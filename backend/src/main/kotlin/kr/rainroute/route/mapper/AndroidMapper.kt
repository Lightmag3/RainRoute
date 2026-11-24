package kr.rainroute.route.mapper

import kr.rainroute.route.domain.*
import kotlin.math.roundToLong
import org.springframework.stereotype.Component

@Component
class AndroidMapper {
    fun journey(bundle: JourneyBundle): Map<String, Any?> {
        val journey = bundle.journey
        return linkedMapOf(
            "id" to journey.id,
            "title" to if (journey.mode == "walking") "도보" else "대중교통 ${journey.id.removePrefix("transit-").toInt() + 1}",
            "mode" to if (journey.mode == "walking") "WALKING" else "TRANSIT",
            "legs" to bundle.legs, "distanceMeters" to journey.distanceM, "fareWon" to journey.fareWon, "transfers" to journey.transfers,
        )
    }

    fun comparison(evaluation: ComparisonEvaluation, journeys: List<JourneyBundle>): Map<String, Any?> {
        val comparison = evaluation.comparison
        val byId = journeys.associateBy { it.journey.id }
        val results = comparison.assessments.map { assessment ->
            val exposure = evaluation.exposure.getValue(assessment.journeyId)
            linkedMapOf<String, Any?>(
                "journey" to journey(byId.getValue(assessment.journeyId)), "exposureScore" to assessment.exposureScore,
                "coverage" to exposure.coverage, "wetMinutes" to if (assessment.feasible) exposure.wetMinutes else null,
                "rank" to assessment.rank,
                "note" to if (assessment.feasible) "상대 노출 점수 · 낮을수록 유리 · 야외 ${assessment.outdoorMinutes.roundToLong()}분"
                    else message(assessment.reason),
            )
        }.sortedBy { it["rank"] as Int? ?: Int.MAX_VALUE }
        return linkedMapOf("departure" to comparison.departureAt, "radarTime" to comparison.weather?.get("issued_at"),
            "results" to results, "notice" to comparison.notes.joinToString(" "))
    }

    private fun message(reason: String?): String = when (reason) {
        "low_forecast_quality" -> "강수 이동 추정이 불확실해 순위에서 제외했습니다."
        "stale_forecast" -> "관측 자료가 오래되어 순위에서 제외했습니다."
        "arrival_after_deadline" -> "도착 마감 이후에 도착합니다."
        else -> "강수 자료가 경로 전체를 덮지 않아 순위에서 제외했습니다. 비가 없다는 뜻이 아닙니다."
    }
}
