package kr.rainroute.route.domain

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class Place(
    @field:NotBlank @field:Size(max = 120) val id: String,
    @field:NotBlank @field:Size(max = 150) val name: String,
    @field:Size(max = 300) val address: String?,
    @field:Valid val point: Point,
    val provider: String?,
)
