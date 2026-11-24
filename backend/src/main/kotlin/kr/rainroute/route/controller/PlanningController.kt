package kr.rainroute.route.controller

import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import kr.rainroute.common.config.ApiProperties
import kr.rainroute.route.domain.ComparisonRequest
import kr.rainroute.route.domain.JourneyComparison
import kr.rainroute.route.domain.JourneyRequest
import kr.rainroute.route.service.ComparisonService
import kr.rainroute.route.service.JourneyService
import org.springframework.web.bind.annotation.*

@RestController
class PlanningController(
    private val journeys: JourneyService, private val comparison: ComparisonService, private val properties: ApiProperties,
) {
    @GetMapping("/health")
    fun health(): Map<String, String> = mapOf("status" to "ok", "mode" to "spring-boot")

    @GetMapping("/api/status")
    fun status(): Map<String, Any> = mapOf(
        "weather_ready" to properties.kmaKey.isNotBlank(), "routing_ready" to properties.kakaoKey.isNotBlank(),
        "weather_label" to "레이더 실측 기반 5분 강수 이동 추정", "routing_label" to "카카오 대중교통·보행",
        "notes" to listOf("키 설정 여부입니다. 실제 자료 응답은 조회할 때 확인합니다."),
    )

    @GetMapping("/api/places")
    fun places(@RequestParam @Size(min = 1, max = 100) q: String): Map<String, Any> = mapOf("places" to journeys.places(q))

    @PostMapping("/api/journeys")
    fun journeys(@Valid @RequestBody body: JourneyRequest): Map<String, Any> = mapOf("journeys" to journeys.journeys(body).map { it.journey })

    @PostMapping("/api/journeys/compare")
    fun compare(@Valid @RequestBody body: ComparisonRequest): JourneyComparison = comparison.compare(body).comparison
}
