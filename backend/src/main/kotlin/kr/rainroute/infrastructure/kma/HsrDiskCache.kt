package kr.rainroute.infrastructure.kma

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Instant
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kr.rainroute.radar.domain.HsrGrid
import kotlin.io.path.name

internal enum class RadarCacheKind { LIVE, REPLAY }

/** Frame files are replaceable acceleration data, so an I/O failure leaves the provider available. */
internal class HsrDiskCache(private val root: Path) {
    fun read(kind: RadarCacheKind, time: Instant): HsrGrid? {
        return try {
            Files.newInputStream(path(kind, time)).use { file ->
                DataInputStream(BufferedInputStream(GZIPInputStream(file))).use { input ->
                    if (input.readInt() != FORMAT_V1 || input.readLong() != time.epochSecond) return null
                    val values = ShortArray(SeoulHsr.CELLS) { input.readShort() }
                    if (input.read() != -1) return null
                    SeoulHsr.grid(time, values)
                }
            }
        } catch (_: IOException) {
            null
        }
    }

    fun write(kind: RadarCacheKind, grid: HsrGrid) {
        val target = path(kind, grid.time)
        try {
            Files.createDirectories(target.parent)
            val temporary = Files.createTempFile(target.parent, "hsr-", ".tmp")
            try {
                DataOutputStream(BufferedOutputStream(GZIPOutputStream(Files.newOutputStream(temporary)))).use { output ->
                    output.writeInt(FORMAT_V1)
                    output.writeLong(grid.time.epochSecond)
                    grid.values.forEach { output.writeShort(it.toInt()) }
                }
                Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temporary)
            }
        } catch (_: IOException) {
            // The in-memory frame is still usable for this search and the next refresh.
        }
    }

    fun keepPair(kind: RadarCacheKind, before: Instant, after: Instant) {
        val directory = directory(kind)
        if (!Files.isDirectory(directory)) return
        val keep = setOf(path(kind, before), path(kind, after))
        try {
            Files.newDirectoryStream(directory, "hsr-*.gz").use { entries ->
                for (entry in entries) {
                    if (entry !in keep && FRAME_FILE.matches(entry.name)) Files.deleteIfExists(entry)
                }
            }
        } catch (_: IOException) {
            // A failed cleanup can be retried at the next successful refresh.
        }
    }

    private fun directory(kind: RadarCacheKind) = root.resolve(kind.name.lowercase())
    private fun path(kind: RadarCacheKind, time: Instant) = directory(kind).resolve("hsr-${time.epochSecond}.gz")

    companion object {
        // The crop geometry and binary layout form part of this version.
        private const val FORMAT_V1 = 0x48535231 // HSR1
        private val FRAME_FILE = Regex("hsr-[0-9]+[.]gz")
    }
}
