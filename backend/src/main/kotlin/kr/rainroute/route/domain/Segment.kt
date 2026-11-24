package kr.rainroute.route.domain

import jakarta.validation.Valid
import jakarta.validation.constraints.*

data class Segment(
    @field:NotBlank @field:Size(max = 100) val name: String,
    @field:Pattern(regexp = "walk|outdoor_wait|ride|indoor_transfer") val kind: String,
    @field:DecimalMin(value = "0", inclusive = false) @field:DecimalMax("120") val durationMinutes: Double,
    @field:Valid @field:Size(min = 1, max = 10000) val geometry: List<Point>,
    @field:DecimalMin("0") @field:DecimalMax("1") val outdoorWeight: Double? = null,
) {
    fun weight(): Double = outdoorWeight ?: if (kind == "walk" || kind == "outdoor_wait") 1.0 else 0.0
}
