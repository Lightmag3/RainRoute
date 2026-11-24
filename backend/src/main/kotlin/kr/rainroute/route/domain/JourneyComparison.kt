package kr.rainroute.route.domain

import java.time.Instant

data class JourneyComparison(
    val departureAt: Instant,
    val status: String,
    val recommendedJourneyId: String?,
    val fastestJourneyId: String?,
    val improvementPercent: Double?,
    val assessments: List<Assessment>,
    val weather: Map<String, Any?>?,
    val notes: List<String>,
)
