package kr.rainroute.radar.service

import kr.rainroute.radar.domain.HsrGrid
import kr.rainroute.radar.domain.LocalMotion
import kr.rainroute.radar.domain.MAX_FRAME_SHIFT
import kr.rainroute.radar.domain.MotionScenario
import kr.rainroute.radar.domain.Pixel
import kr.rainroute.radar.domain.RAIN_EVENT_RATE
import kotlin.math.exp
import kotlin.math.ln1p
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal object RefinedMotionEstimator {
    private const val GLOBAL_RADIUS = 140
    private const val LOCAL_RADIUS = 32
    private const val BLOCK_SPACING = 40
    private const val MIN_CORRELATION = 0.55
    private const val TIE_TOLERANCE = 1e-8
    private const val SCORE_TEMPERATURE = 0.02
    private val maxShift = MAX_FRAME_SHIFT.toInt()
    private val wetLevel = ln1p(RAIN_EVENT_RATE)

    fun estimate(before: HsrGrid, after: HsrGrid, center: Pixel, spatialEnsemble: Boolean): List<MotionScenario> {
        val cx = center.x.toInt()
        val cy = center.y.toInt()
        val padding = GLOBAL_RADIUS + maxShift
        val old = LogPatch(before, cx - padding, cy - padding, padding * 2 + 1)
        val current = LogPatch(after, cx - GLOBAL_RADIUS, cy - GLOBAL_RADIUS, GLOBAL_RADIUS * 2 + 1)
        val global = Correlation(old, current, cx, cy, GLOBAL_RADIUS, stride = 6, minimumWet = 16)
        val coarse = global.peak(-maxShift..maxShift, -maxShift..maxShift, step = 2, preferred = Pixel(0.0, 0.0))
            ?: return emptyList()
        val best = global.refineInteger(coarse)
        val motion = global.subpixel(best)
        if (!spatialEnsemble) return listOf(MotionScenario(motion, 1.0))

        val blocks = localMotion(old, current, cx, cy, best, motion)
        val candidates = buildList {
            add(motion to 1.0)
            for (dy in -2..2 step 2) for (dx in -2..2 step 2) {
                if (dx == 0 && dy == 0) continue
                val x = motion.x + dx
                val y = motion.y + dy
                if (x !in -MAX_FRAME_SHIFT..MAX_FRAME_SHIFT || y !in -MAX_FRAME_SHIFT..MAX_FRAME_SHIFT) continue
                val score = global.at(x.roundToInt(), y.roundToInt())
                if (score < MIN_CORRELATION) continue
                add(Pixel(x, y) to exp((score - best.score).coerceAtMost(0.0) / SCORE_TEMPERATURE))
            }
        }
        val totalWeight = candidates.sumOf { it.second }
        return candidates.map { (candidate, weight) ->
            val offsetX = candidate.x - motion.x
            val offsetY = candidate.y - motion.y
            val shiftedBlocks = blocks.map { block ->
                block.copy(shift = Pixel(block.shift.x + offsetX, block.shift.y + offsetY))
            }
            MotionScenario(candidate, weight / totalWeight, shiftedBlocks)
        }
    }

    private fun localMotion(
        before: LogPatch,
        after: LogPatch,
        cx: Int,
        cy: Int,
        global: Match,
        preferred: Pixel,
    ): List<LocalMotion> {
        val blocks = buildList {
            for (y in cy - BLOCK_SPACING..cy + BLOCK_SPACING step BLOCK_SPACING) {
                for (x in cx - BLOCK_SPACING..cx + BLOCK_SPACING step BLOCK_SPACING) {
                    val correlation = Correlation(before, after, x, y, LOCAL_RADIUS, stride = 4, minimumWet = 8)
                    val peak = correlation.peak(around(global.x, 5), around(global.y, 5), 1, preferred)
                        ?: continue
                    add(LocalMotion(Pixel(x.toDouble(), y.toDouble()), correlation.subpixel(peak)))
                }
            }
        }
        return blocks.map { block ->
            val neighbors = blocks.filter {
                val dx = it.center.x - block.center.x
                val dy = it.center.y - block.center.y
                dx * dx + dy * dy <= BLOCK_SPACING * BLOCK_SPACING
            }
            if (neighbors.size < 3) block else block.copy(shift = Pixel(
                median(neighbors.map { it.shift.x }),
                median(neighbors.map { it.shift.y }),
            ))
        }
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
    }

    private fun around(value: Int, radius: Int) = maxOf(-maxShift, value - radius)..minOf(maxShift, value + radius)

    private data class Match(val x: Int, val y: Int, val score: Double) {
        fun distanceSquared(point: Pixel): Double {
            val dx = x - point.x
            val dy = y - point.y
            return dx * dx + dy * dy
        }
    }

    private class LogPatch(grid: HsrGrid, private val left: Int, private val bottom: Int, private val width: Int) {
        private val levels = DoubleArray(width * width) { i -> ln1p(grid.rate(left + i % width, bottom + i / width)) }

        operator fun get(x: Int, y: Int): Double = levels[(y - bottom) * width + x - left]
    }

    private class Correlation(
        private val before: LogPatch,
        private val after: LogPatch,
        private val cx: Int,
        private val cy: Int,
        private val radius: Int,
        private val stride: Int,
        private val minimumWet: Int,
    ) {
        private val side = 2 * radius / stride + 1
        private val minimumKnown = side * side * 4 / 5

        fun at(dx: Int, dy: Int): Double {
            if (dx !in -maxShift..maxShift || dy !in -maxShift..maxShift) return -1.0
            var count = 0
            var wet = 0
            var sumA = 0.0
            var sumB = 0.0
            var sumAA = 0.0
            var sumBB = 0.0
            var sumAB = 0.0
            for (y in cy - radius..cy + radius step stride) for (x in cx - radius..cx + radius step stride) {
                val a = before[x - dx, y - dy]
                val b = after[x, y]
                if (!a.isFinite() || !b.isFinite()) continue
                if (a >= wetLevel && b >= wetLevel) wet++
                count++
                sumA += a
                sumB += b
                sumAA += a * a
                sumBB += b * b
                sumAB += a * b
            }
            if (count < minimumKnown || wet < minimumWet) return -1.0
            val varianceA = sumAA - sumA * sumA / count
            val varianceB = sumBB - sumB * sumB / count
            if (varianceA <= 0 || varianceB <= 0) return -1.0
            val denominator = sqrt(varianceA * varianceB)
            return if (denominator > 1e-9) ((sumAB - sumA * sumB / count) / denominator).coerceIn(-1.0, 1.0) else -1.0
        }

        fun peak(xs: IntRange, ys: IntRange, step: Int, preferred: Pixel): Match? {
            var best: Match? = null
            for (y in ys step step) for (x in xs step step) {
                val score = at(x, y)
                if (score < MIN_CORRELATION) continue
                val candidate = Match(x, y, score)
                val previous = best
                if (previous == null || score > previous.score + TIE_TOLERANCE ||
                    (score >= previous.score - TIE_TOLERANCE &&
                        candidate.distanceSquared(preferred) < previous.distanceSquared(preferred))
                ) {
                    best = candidate
                }
            }
            return best
        }

        fun refineInteger(coarse: Match): Match =
            peak(around(coarse.x, 2), around(coarse.y, 2), step = 1, preferred = Pixel(0.0, 0.0)) ?: coarse

        fun subpixel(peak: Match): Pixel = Pixel(
            peak.x + vertex(at(peak.x - 1, peak.y), peak.score, at(peak.x + 1, peak.y)),
            peak.y + vertex(at(peak.x, peak.y - 1), peak.score, at(peak.x, peak.y + 1)),
        )

        private fun vertex(left: Double, middle: Double, right: Double): Double {
            // A flat direction, missing neighbor, or search boundary cannot constrain a vertex.
            if (left < MIN_CORRELATION || right < MIN_CORRELATION || left > middle || right > middle) return 0.0
            val curvature = left - 2 * middle + right
            return if (curvature < -TIE_TOLERANCE) ((left - right) / (2 * curvature)).coerceIn(-0.5, 0.5) else 0.0
        }
    }
}
