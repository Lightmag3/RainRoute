package kr.rainroute.route.domain

import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin

data class Point(
    @field:DecimalMin("-90") @field:DecimalMax("90") val lat: Double,
    @field:DecimalMin("-180") @field:DecimalMax("180") val lon: Double,
)
