package kr.rainroute.route.domain

data class Exposure(
    val score: Double?, val coverage: Double, val wetMinutes: Double?,
    val peak: Double, val severe: Double, val segments: List<SegmentExposure>,
)
