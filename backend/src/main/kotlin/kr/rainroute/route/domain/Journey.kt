package kr.rainroute.route.domain

import jakarta.validation.Valid
import jakarta.validation.constraints.*

data class Journey(
    @field:NotBlank @field:Size(max = 120) val id: String,
    val provider: String,
    @field:Pattern(regexp = "walking|transit") val mode: String,
    @field:DecimalMin(value = "0", inclusive = false) val durationMinutes: Double,
    @field:DecimalMin("0") val distanceM: Double,
    @field:Min(0) val transfers: Int,
    @field:Min(0) val fareWon: Int?,
    @field:Valid val route: Route,
    @field:Valid @field:Size(min = 1, max = 20000) val geometry: List<Point>,
    val notes: List<String>?,
)
