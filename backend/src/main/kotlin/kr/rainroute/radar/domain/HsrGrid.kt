package kr.rainroute.radar.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import kr.rainroute.common.exception.ApiException
import kotlin.math.floor
import kotlin.math.pow

data class HsrGrid(
    val time: Instant, val width: Int, val height: Int, val values: ShortArray,
    val left: Int = 0, val bottom: Int = 0,
) {
    private fun contains(x: Int, y: Int) = x in left until left + width && y in bottom until bottom + height
    private fun raw(x: Int, y: Int) = values[(y - bottom) * width + x - left].toInt()

    fun rate(x: Int, y: Int): Double {
        if (!contains(x, y)) return Double.NaN
        val raw = raw(x, y)
        if (raw == -25000) return 0.0
        if (raw <= -20000) return Double.NaN
        val value = (10.0.pow(raw / 1000.0) / 200).pow(1 / 1.6)
        return if (value.isFinite() && value <= 1000) value else Double.NaN
    }

    private fun filledRate(x: Int, y: Int): Double {
        val known = rate(x, y)
        if (known.isFinite() || !contains(x, y)) return known
        // Only quality-masked echoes can be interpolated. Missing data stays unknown.
        if (raw(x, y) != -20100) return Double.NaN
        var total = 0.0
        var count = 0
        for (dy in -1..1) {
            for (dx in -1..1) {
                val neighbor = rate(x + dx, y + dy)
                if (neighbor.isFinite()) {
                    total += neighbor
                    count++
                }
            }
        }
        return if (count == 0) Double.NaN else total / count
    }

    @JvmOverloads
    fun sample(pixel: Pixel, fillMasked: Boolean = false): Double {
        val x = floor(pixel.x).toInt(); val y = floor(pixel.y).toInt()
        val read = if (fillMasked) ::filledRate else ::rate
        val a = read(x, y); val b = read(x + 1, y); val c = read(x, y + 1); val d = read(x + 1, y + 1)
        if (!(a + b + c + d).isFinite()) return Double.NaN
        val fx = pixel.x - x; val fy = pixel.y - y
        return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy
    }

    companion object {
        @JvmStatic
        fun parse(payload: ByteArray, time: Instant): HsrGrid {
            if (payload.size < 4 || payload.size % 2 != 0) throw invalid()
            val buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
            val nx = buffer.short.toInt(); val ny = buffer.short.toInt()
            if (nx != 2305 || ny != 2881 || payload.size != 4 + nx * ny * 2) throw invalid()
            val values = ShortArray(nx * ny)
            buffer.asShortBuffer().get(values)
            return HsrGrid(time, nx, ny, values)
        }

        private fun invalid() = ApiException(502, "invalid_radar_binary_length", "Unrecognized KMA radar grid size or data format.")
    }
}
