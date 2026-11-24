package kr.rainroute.route.domain

import java.time.Instant

data class Assessment(
    val journeyId: String,
    val feasible: Boolean,
    val reason: String?,
    val departureAt: Instant,
    val arrivalAt: Instant,
    val exposureScore: Double?,
    val maxIntensityMmH: Double?,
    val severeMinutes: Double?,
    val outdoorMinutes: Double,
    val rank: Int?,
)
