package kr.rainroute.radar

import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kr.rainroute.infrastructure.kma.HsrCrop
import kr.rainroute.radar.domain.HsrGrid
import kr.rainroute.radar.domain.MotionScenario
import kr.rainroute.radar.domain.Pixel
import kr.rainroute.radar.domain.RAIN_EVENT_RATE
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.radar.service.MotionEstimator
import kr.rainroute.radar.service.RefinedMotionEstimator
import kr.rainroute.route.domain.Point

object RadarBacktest {
    private val seoul = ZoneId.of("Asia/Seoul")
    private val timestamp = DateTimeFormatter.ofPattern("uuuuMMddHHmm").withZone(seoul)
    private val leads = listOf(15, 30, 60)
    private val models = listOf("baseline", "subpixel", "ensemble")
    private const val RADIUS = 56

    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size >= 2) { "Usage: <HSR directory> <observation time in KST yyyyMMddHHmm> [...]" }
        val directory = Path.of(args.first())
        val center = checkNotNull(CoordinateLookup().locate(Point(37.55, 126.975)))
        val legacy = MotionEstimator()
        val totals = leads.associateWith { models.map { Metrics() } }
        println("issue_kst,lead_min,model,valid_cells,observed_wet_cells,csi,brier")
        for (text in args.drop(1).distinct()) {
            val issue = LocalDateTime.parse(text, timestamp).atZone(seoul).toInstant()
            require(issue.epochSecond % 300 == 0L) { "Use a five-minute boundary for the observation time." }
            val previous = requireNotNull(read(directory, issue.minusSeconds(300))) { "Missing five-minute input for $text." }
            val latest = requireNotNull(read(directory, issue)) { "Missing input for $text." }
            val motion = legacy.estimate(previous, latest, center)
            val baseline = listOf(MotionScenario(Pixel(motion.dx, motion.dy), 1.0))
            val subpixel = RefinedMotionEstimator.estimate(previous, latest, center, spatialEnsemble = false)
            val ensemble = RefinedMotionEstimator.estimate(previous, latest, center, spatialEnsemble = true)
            if (!motion.measured && !legacy.clearlyDry(previous, latest, center)) {
                System.err.println("$text skipped: no usable baseline for a paired comparison.")
                continue
            }
            if (subpixel.isEmpty() || ensemble.isEmpty()) {
                System.err.println("$text: report uses baseline for any unavailable refined mode.")
            } else {
                val shift = subpixel.single().shiftAt(center)
                val local = ensemble.first().shiftAt(center)
                System.err.printf(Locale.ROOT, "%s: baseline (%.2f, %.2f), refined (%.2f, %.2f), local (%.2f, %.2f), %d members%n",
                    text, motion.dx, motion.dy, shift.x, shift.y, local.x, local.y, ensemble.size)
            }
            val scenarios = listOf(baseline, subpixel.ifEmpty { baseline }, ensemble.ifEmpty { baseline })

            for (lead in leads) {
                val truth = read(directory, issue.plusSeconds(lead * 60L))
                if (truth == null) {
                    System.err.println("$text +${lead}m skipped: missing verifying observation.")
                    continue
                }
                val metrics = evaluate(center, latest, truth, lead.toDouble(), scenarios)
                metrics.forEachIndexed { index, result ->
                    totals.getValue(lead)[index].add(result)
                    result.print(text, lead, models[index])
                }
            }
        }
        totals.forEach { (lead, metrics) -> metrics.forEachIndexed { index, result -> result.print("all", lead, models[index]) } }
        check(totals.values.any { it[0].count > 0 }) { "No verifying radar cells were available." }
    }

    private fun evaluate(
        center: Pixel,
        latest: HsrGrid,
        truth: HsrGrid,
        lead: Double,
        scenarios: List<List<MotionScenario>>,
    ): List<Metrics> {
        val metrics = scenarios.map { Metrics() }
        val cx = center.x.toInt()
        val cy = center.y.toInt()
        for (y in cy - RADIUS..cy + RADIUS) for (x in cx - RADIUS..cx + RADIUS) {
            val observed = truth.rate(x, y)
            if (!observed.isFinite()) continue
            val point = Pixel(x.toDouble(), y.toDouble())
            val probabilities = scenarios.map { prediction(it, latest, point, lead) }
            // Every model must be evaluated on the same radar cells.
            if (probabilities.any { !it.isFinite() }) continue
            metrics.forEachIndexed { index, result -> result.observe(probabilities[index], observed >= RAIN_EVENT_RATE) }
        }
        return metrics
    }

    private fun prediction(motions: List<MotionScenario>, grid: HsrGrid, point: Pixel, lead: Double): Double {
        var probability = 0.0
        for (motion in motions) {
            val rate = motion.sample(grid, point, lead, fillMasked = true)
            if (!rate.isFinite()) return Double.NaN
            if (rate >= RAIN_EVENT_RATE) probability += motion.weight
        }
        return probability.coerceIn(0.0, 1.0)
    }

    private fun read(directory: Path, time: Instant): HsrGrid? {
        val file = directory.resolve("hsr-${timestamp.format(time)}.bin")
        if (!Files.isRegularFile(file)) return null
        val crop = HsrCrop()
        Files.newInputStream(file).use { it.transferTo(crop) }
        return crop.grid(time)
    }

    private class Metrics {
        var count = 0
            private set
        private var wet = 0
        private var hits = 0
        private var missesAndFalseAlarms = 0
        private var squaredError = 0.0

        fun observe(probability: Double, observed: Boolean) {
            count++
            if (observed) wet++
            val predicted = probability >= 0.5
            if (observed && predicted) hits++
            if (observed != predicted) missesAndFalseAlarms++
            val error = probability - if (observed) 1 else 0
            squaredError += error * error
        }

        fun add(other: Metrics) {
            count += other.count
            wet += other.wet
            hits += other.hits
            missesAndFalseAlarms += other.missesAndFalseAlarms
            squaredError += other.squaredError
        }

        fun print(issue: String, lead: Int, model: String) {
            val csi = if (hits + missesAndFalseAlarms == 0) "NA" else "%.4f".format(Locale.ROOT, hits.toDouble() / (hits + missesAndFalseAlarms))
            val brier = if (count == 0) "NA" else "%.4f".format(Locale.ROOT, squaredError / count)
            println("$issue,$lead,$model,$count,$wet,$csi,$brier")
        }
    }
}
