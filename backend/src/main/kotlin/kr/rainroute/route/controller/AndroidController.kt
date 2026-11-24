package kr.rainroute.route.controller

import jakarta.validation.Valid
import kr.rainroute.route.domain.ComparisonRequest
import kr.rainroute.route.domain.JourneyRequest
import kr.rainroute.route.mapper.AndroidMapper
import kr.rainroute.route.service.ComparisonService
import kr.rainroute.route.service.JourneyService
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/android")
class AndroidController(
    private val journeys: JourneyService, private val comparison: ComparisonService, private val mapper: AndroidMapper,
) {
    @PostMapping("/journeys")
    fun journeys(@Valid @RequestBody body: JourneyRequest): Map<String, Any> =
        mapOf("journeys" to journeys.journeys(body).map(mapper::journey))

    @PostMapping("/compare")
    fun compare(@Valid @RequestBody body: JourneyRequest): Map<String, Any?> {
        val routes = journeys.journeys(body)
        val request = ComparisonRequest(routes.map { it.journey }, null)
        return mapper.comparison(comparison.compare(request), routes)
    }
}
