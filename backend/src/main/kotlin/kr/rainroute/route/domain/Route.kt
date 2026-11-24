package kr.rainroute.route.domain

import jakarta.validation.Valid
import jakarta.validation.constraints.*
import java.time.LocalTime

class Route(
    @field:NotBlank @field:Size(max = 100) val name: String,
    @field:Valid @field:Size(min = 1, max = 200) val segments: List<Segment>,
    weekdays: List<Int>? = null,
    val arrivalDeadline: LocalTime? = null,
    maxWaitMinutes: Int? = null,
    corridorRadiusM: Double? = null,
    watchEnabled: Boolean? = null,
) {
    @field:Size(min = 1, max = 7)
    val weekdays: List<@Min(0) @Max(6) Int> = weekdays ?: listOf(0, 1, 2, 3, 4)

    @field:Min(0) @field:Max(120)
    val maxWaitMinutes: Int = maxWaitMinutes ?: 30

    @field:DecimalMin("0") @field:DecimalMax("500")
    val corridorRadiusM: Double = corridorRadiusM ?: 250.0

    val watchEnabled: Boolean = watchEnabled ?: false

    fun minutes(): Double = segments.sumOf(Segment::durationMinutes)
    fun outdoorMinutes(): Double = segments.sumOf { it.durationMinutes * it.weight() }
}
