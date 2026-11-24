package kr.rainroute.route.domain

import com.fasterxml.jackson.annotation.JsonIgnore

data class Leg(
    val label: String,
    val mode: String,
    val seconds: Double,
    val geometry: List<Point>,
    @get:JsonIgnore val stationWait: Boolean = false,
) {
    fun kind(): String = when (mode) {
        "WALK" -> "walk"
        "WAIT" -> "outdoor_wait"
        "INDOOR" -> "indoor_transfer"
        else -> "ride"
    }
}
