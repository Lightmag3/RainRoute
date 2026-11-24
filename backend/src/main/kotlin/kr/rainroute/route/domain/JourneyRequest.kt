package kr.rainroute.route.domain

import jakarta.validation.Valid
import jakarta.validation.constraints.Pattern

class JourneyRequest(
    @field:Valid val origin: Place,
    @field:Valid val destination: Place,
    mode: String? = null,
) {
    @field:Pattern(regexp = "walking|transit")
    val mode: String = mode ?: "transit"
}
