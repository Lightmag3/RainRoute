package kr.rainroute.infrastructure.kma

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import kr.rainroute.common.exception.ApiException
import kr.rainroute.radar.domain.HsrGrid

// Retain Seoul with room for the largest shift (+/- 480 cells over 120 min).
internal object SeoulHsr {
    const val LEFT = 740
    const val BOTTOM = 1040
    const val WIDTH = 1100
    const val HEIGHT = 1100
    const val CELLS = WIDTH * HEIGHT

    fun grid(time: Instant, values: ShortArray) = HsrGrid(time, WIDTH, HEIGHT, values, LEFT, BOTTOM)
}

/** Keeps only the relevant parts of each source row as the HTTP body arrives. */
internal class HsrCrop : OutputStream() {
    private val header = ByteArray(4)
    private val retained = ByteArray(SeoulHsr.CELLS * 2)
    private var offset = 0
    private var row = SeoulHsr.BOTTOM

    override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)

    override fun write(bytes: ByteArray, start: Int, length: Int) {
        if (length > SOURCE_BYTES - offset) throw invalidHsr()
        val end = offset + length
        if (offset < header.size) {
            bytes.copyInto(header, offset, start, start + minOf(length, header.size - offset))
        }
        while (row < SeoulHsr.BOTTOM + SeoulHsr.HEIGHT) {
            val rowStart = header.size + (row * SOURCE_WIDTH + SeoulHsr.LEFT) * 2
            if (rowStart >= end) break
            val rowEnd = rowStart + SeoulHsr.WIDTH * 2
            val from = maxOf(offset, rowStart)
            val to = minOf(end, rowEnd)
            bytes.copyInto(
                retained,
                (row - SeoulHsr.BOTTOM) * SeoulHsr.WIDTH * 2 + from - rowStart,
                start + from - offset,
                start + to - offset,
            )
            if (rowEnd > end) break
            row++
        }
        offset = end
    }

    fun grid(time: Instant): HsrGrid {
        val shape = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        if (offset != SOURCE_BYTES || shape.short.toInt() != SOURCE_WIDTH || shape.short.toInt() != SOURCE_HEIGHT) {
            throw invalidHsr()
        }
        val values = ShortArray(SeoulHsr.CELLS)
        ByteBuffer.wrap(retained).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(values)
        return SeoulHsr.grid(time, values)
    }

    companion object {
        private const val SOURCE_WIDTH = 2305
        private const val SOURCE_HEIGHT = 2881
        const val SOURCE_BYTES = 4 + SOURCE_WIDTH * SOURCE_HEIGHT * 2

        private fun invalidHsr() =
            ApiException(502, "invalid_radar_binary_length", "Unrecognized KMA radar grid size or data format.")
    }
}
