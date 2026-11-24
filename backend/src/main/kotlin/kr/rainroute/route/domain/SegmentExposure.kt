package kr.rainroute.route.domain

import java.time.Instant

data class SegmentExposure(
    val segmentIndex: Int, val name: String, val entryAt: Instant, val exitAt: Instant,
    val exposureScore: Double, val maxIntensityMmH: Double, val severeMinutes: Double,
)
