package kr.rainroute.route.domain

data class ComparisonEvaluation(val comparison: JourneyComparison, val exposure: Map<String, Exposure>)
