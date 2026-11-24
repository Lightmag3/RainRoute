package kr.rainroute.radar.service

import kr.rainroute.radar.domain.HsrGrid
import kr.rainroute.radar.domain.Pixel
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.sqrt
import org.springframework.stereotype.Service

@Service
class MotionEstimator {
    data class Motion(val dx: Double, val dy: Double, val measured: Boolean)

    fun estimate(before: HsrGrid, after: HsrGrid, center: Pixel): Motion {
        var best = -1.0; var bx = 0; var by = 0
        for (dy in -20..20 step 2) for (dx in -20..20 step 2) {
            val correlation = correlate(before, after, center, dx, dy)
            if (correlation > best) { best = correlation; bx = dx; by = dy }
        }
        return if (best >= 0.55) Motion(bx.toDouble(), by.toDouble(), true) else Motion(0.0, 0.0, false)
    }

    private fun correlate(before: HsrGrid, after: HsrGrid, center: Pixel, dx: Int, dy: Int): Double {
        var n = 0; var wet = 0
        var sa = 0.0; var sb = 0.0; var saa = 0.0; var sbb = 0.0; var sab = 0.0
        val cx = center.x.toInt(); val cy = center.y.toInt()
        for (y in cy - 140..cy + 140 step 6) for (x in cx - 140..cx + 140 step 6) {
            val a = before.rate(x - dx, y - dy); val b = after.rate(x, y)
            if (!a.isFinite() || !b.isFinite()) continue
            if (a >= 0.1 && b >= 0.1) wet++
            val la = ln1p(a); val lb = ln1p(b)
            n++; sa += la; sb += lb; saa += la * la; sbb += lb * lb; sab += la * lb
        }
        if (n < 1760 || wet < 16) return -1.0
        val denominator = sqrt(max(0.0, (saa - sa * sa / n) * (sbb - sb * sb / n)))
        return if (denominator > 1e-9) (sab - sa * sb / n) / denominator else -1.0
    }

    fun clearlyDry(before: HsrGrid, after: HsrGrid, center: Pixel): Boolean {
        var valid = 0; var total = 0
        val cx = center.x.toInt(); val cy = center.y.toInt()
        for (y in cy - 140..cy + 140) for (x in cx - 140..cx + 140) {
            total++
            val a = before.rate(x, y); val b = after.rate(x, y)
            if (!a.isFinite() || !b.isFinite()) continue
            valid++
            if (a > 0 || b > 0) return false
        }
        return total > 0 && valid.toDouble() / total >= 0.8
    }
}
