package kr.rainroute.infrastructure.kma

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kr.rainroute.common.config.ApiProperties
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.http.ProviderHttp
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.radar.service.MotionEstimator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class KmaRadarReplayTest {
    @TempDir
    lateinit var cache: Path

    @Test
    fun cropDecodesFragmentedRowsInOriginalGridCoordinates() {
        val payload = radarBinary()
        val raw = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        raw.putShort(4 + (1539 * 2305 + 1240) * 2, 3000.toShort())
        val crop = HsrCrop()

        var offset = 0
        while (offset < payload.size) {
            val size = minOf(773, payload.size - offset)
            crop.write(payload, offset, size)
            offset += size
        }
        val grid = crop.grid(replayObservedAt)

        assertEquals(2.73, grid.rate(1240, 1539), 0.01)
        assertEquals(0.0, grid.rate(1241, 1539))
        assertTrue(grid.rate(SeoulHsr.LEFT - 1, 1539).isNaN())
    }

    @Test
    fun truncatedRadarIsRejected() {
        val payload = radarBinary()
        val crop = HsrCrop()
        crop.write(payload, 0, payload.size - 1)

        val error = assertThrows(ApiException::class.java) { crop.grid(replayObservedAt) }

        assertEquals("invalid_radar_binary_length", error.code)
    }

    @Test
    fun fiveMinuteRefreshFetchesOnlyTheNewObservation() {
        val clock = TestClock()
        val provider = RecordingProvider()
        val gateway = gateway(clock, provider)
        gateway.load()
        provider.requests.clear()
        clock.now = clock.now.plusSeconds(300)

        val updated = gateway.load()

        assertEquals(listOf("202611241330"), provider.requests)
        assertEquals(Instant.parse("2026-11-24T04:30:00Z"), updated.grid.time)
    }

    @Test
    fun backgroundRefreshDownloadsTheNewObservationOnlyWhileTheAppIsInUse() {
        val clock = TestClock()
        val provider = RecordingProvider()
        val gateway = gateway(clock, provider)
        gateway.load()
        provider.requests.clear()

        clock.now = clock.now.plusSeconds(300)
        gateway.keepLiveRadarReady()
        assertEquals(listOf("202611241330"), provider.requests)
        gateway.load()
        assertEquals(listOf("202611241330"), provider.requests)

        clock.now = clock.now.plusSeconds(3 * 3600 + 60)
        gateway.keepLiveRadarReady()
        assertEquals(listOf("202611241330"), provider.requests)
    }

    @Test
    fun liveCacheSurvivesAProcessRestartAndReusesTheOverlappingFrame() {
        val clock = TestClock()
        gateway(clock, RecordingProvider()).load()
        clock.now = clock.now.plusSeconds(300)
        val nextProvider = RecordingProvider()

        gateway(clock, nextProvider).load()

        assertEquals(listOf("202611241330"), nextProvider.requests)
        val savedFrames = Files.list(cache.resolve("live")).use { it.count() }
        assertEquals(2L, savedFrames)
    }

    @Test
    fun livePreviewUsesACachedObservationWhileTheNewestIsDelayed() {
        val clock = TestClock()
        val provider = RecordingProvider()
        val first = gateway(clock, provider).observation(replay = false)
        assertEquals(listOf("202611241325"), provider.requests)
        clock.now = clock.now.plusSeconds(300)
        val gateway = gateway(clock, ProviderHttp { _, _, _, _ ->
            throw ApiException(504, "provider_timeout", "Fixture timeout")
        })

        val shown = gateway.observation(replay = false)

        assertEquals(first.time, shown.time)
    }

    @Test
    fun replayPreviewNeedsOnlyTheDisplayedObservation() {
        val requested = mutableListOf<String>()
        val payload = radarBinary()
        var earlierAvailable = false
        val gateway = gateway(TestClock(), ProviderHttp { _, params, _, _ ->
            val observation = params.getValue("tm").toString()
            requested.add(observation)
            if (observation == "202611181135" && !earlierAvailable) {
                throw ApiException(504, "provider_timeout", "Earlier frame is temporarily unavailable.")
            }
            payload
        })

        assertEquals(replayObservedAt, gateway.observation(replay = true).time)
        assertEquals(listOf("202611181140"), requested)

        earlierAvailable = true
        assertEquals(replayObservedAt, gateway.load(replay = true).grid.time)
        assertEquals(listOf("202611181140", "202611181135"), requested)
    }

    @Test
    fun recordedFramesStayAvailableAfterRestartWithoutChangingLiveWeather() {
        val clock = TestClock()
        val provider = RecordingProvider()
        val gateway = gateway(clock, provider)
        val live = gateway.load()
        provider.requests.clear()

        val archived = gateway.load(replay = true)

        assertEquals(listOf("202611181135", "202611181140"), provider.requests)
        assertEquals(replayObservedAt, archived.grid.time)
        assertEquals(live.grid.time, gateway.load().grid.time)
        val restarted = gateway(clock, ProviderHttp { _, _, _, _ -> error("Expected disk cache") })
        assertEquals(replayObservedAt, restarted.load(replay = true).grid.time)
    }

    private fun gateway(clock: Clock, http: ProviderHttp) = KmaGateway(
        ApiProperties(kmaKey = "fixture", radarCacheDir = cache.toString(), radarReplayAt = "2026-11-18T11:40"),
        http, CoordinateLookup(), MotionEstimator(), clock,
    )

    private class RecordingProvider : ProviderHttp {
        val requests = mutableListOf<String>()
        private val payload = radarBinary()

        override fun get(base: String, params: Map<String, *>, headers: Map<String, String>, maxBytes: Int): ByteArray {
            requests.add(params.getValue("tm").toString())
            return payload
        }
    }

    private class TestClock : Clock() {
        var now: Instant = Instant.parse("2026-11-24T04:35:00Z")
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
    }

    companion object {
        private val replayObservedAt = Instant.parse("2026-11-18T02:40:00Z")

        private fun radarBinary(): ByteArray {
            val grid = ByteBuffer.allocate(HsrCrop.SOURCE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            grid.putShort(2305.toShort())
            grid.putShort(2881.toShort())
            val cells = grid.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            while (cells.hasRemaining()) cells.put((-25000).toShort())
            return grid.array()
        }
    }
}
