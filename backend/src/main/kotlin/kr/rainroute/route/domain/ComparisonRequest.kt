package kr.rainroute.route.domain

import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import java.time.LocalTime

data class ComparisonRequest(
    @field:Valid @field:Size(min = 1, max = 3) val journeys: List<Journey>,
    val arrivalDeadline: LocalTime? = null,
)
