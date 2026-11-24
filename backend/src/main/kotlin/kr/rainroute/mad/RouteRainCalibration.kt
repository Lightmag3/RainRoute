package kr.rainroute.mad

import java.nio.file.Files
import java.nio.file.Path

/** An externally fitted mapping for the trip-level event, bound to this ensemble version. */
internal class RouteRainCalibration private constructor(
    private val maxLeadMinutes: Double,
    private val knots: List<Pair<Double, Double>>,
) {
    fun calibrate(rawProbability: Double, arrivalLeadMinutes: Double): Double? {
        if (arrivalLeadMinutes !in 0.0..maxLeadMinutes || rawProbability !in 0.0..1.0) return null
        val upper = knots.indexOfFirst { it.first >= rawProbability }
        val (x1, y1) = knots[upper]
        if (upper == 0) return y1
        val (x0, y0) = knots[upper - 1]
        return y0 + (y1 - y0) * (rawProbability - x0) / (x1 - x0)
    }

    companion object {
        fun load(path: Path): RouteRainCalibration = parse(Files.readAllLines(path))

        fun parse(lines: List<String>): RouteRainCalibration {
            val rows = lines.map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }
            require(rows.firstOrNull() == "rainroute-ensemble-v1") { "Unexpected route probability calibration version." }
            val lead = rows.getOrNull(1)?.toDoubleOrNull()
            require(lead != null && lead > 0 && lead <= 120) { "Invalid route probability calibration lead time." }
            val knots = rows.drop(2).map { row ->
                val pair = row.split(',').map { it.trim().toDoubleOrNull() }
                require(pair.size == 2 && pair.all { it != null && it in 0.0..1.0 }) {
                    "Calibration rows must contain two probabilities from 0 to 1."
                }
                checkNotNull(pair[0]) to checkNotNull(pair[1])
            }
            require(knots.firstOrNull()?.first == 0.0 && knots.last().first == 1.0 &&
                knots.zipWithNext().all { (a, b) -> a.first < b.first && a.second <= b.second }
            ) { "Calibration knots must span 0 to 1 and increase monotonically." }
            return RouteRainCalibration(lead, knots)
        }
    }
}
