package kr.rainroute.infrastructure.kma

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kr.rainroute.common.config.ApiProperties
import kr.rainroute.common.config.RadarMotionModel
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.http.ProviderHttp
import kr.rainroute.radar.domain.HsrGrid
import kr.rainroute.radar.domain.RadarForecast
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.radar.service.MotionEstimator
import kr.rainroute.radar.service.RefinedMotionEstimator
import kr.rainroute.route.domain.Point
import org.springframework.stereotype.Component

@Component
class KmaGateway(
    private val properties: ApiProperties,
    private val http: ProviderHttp,
    private val coordinates: CoordinateLookup,
    private val estimator: MotionEstimator,
    private val clock: Clock,
) {
    private val disk = HsrDiskCache(Path.of(properties.radarCacheDir))
    private val replaySource = properties.radarReplaySourceDir.trim().takeIf(String::isNotEmpty)?.let { Path.of(it) }
    private val replayAt = properties.radarReplayAt.trim().takeIf(String::isNotEmpty)?.let {
        val local = LocalDateTime.parse(it)
        require(local.minute % 5 == 0 && local.second == 0 && local.nano == 0) {
            "RAINROUTE_RADAR_REPLAY_AT must be a Seoul observation time on a five-minute boundary."
        }
        local.atZone(SEOUL).toInstant()
    }
    val replayAvailable get() = replayAt != null
    private val liveLock = Any()
    private val replayLock = Any()
    private var liveObservation: HsrGrid? = null
    private var liveBefore: HsrGrid? = null
    private var liveForecast: RadarForecast? = null
    private var replayObservation: HsrGrid? = null
    private var replayForecast: RadarForecast? = null

    @JvmOverloads
    fun load(replay: Boolean = false): RadarForecast {
        return if (replay) {
            synchronized(replayLock) { replayForecast ?: loadReplay().also { replayForecast = it } }
        } else {
            synchronized(liveLock) { loadLive() }
        }
    }

    private fun loadLive(): RadarForecast {
        val now = clock.instant()
        val latest = latestObservation(now)
        liveForecast?.let { if (it.grid.time == latest && it.fresh(now)) return it }
        val before = liveFrame(latest.minusSeconds(300))
        val after = liveFrame(latest)
        val forecast = forecast(before, after)
        if (!forecast.fresh(clock.instant())) {
            throw ApiException(503, "stale_forecast", "The latest rainfall observation is more than 30 minutes old.")
        }
        liveBefore = before
        liveForecast = forecast
        disk.keepPair(RadarCacheKind.LIVE, before.time, after.time)
        return forecast
    }

    fun observation(replay: Boolean): HsrGrid {
        if (replay) return synchronized(replayLock) {
            replayForecast?.grid ?: replayObservation ?: run {
                val at = replayObservationTime()
                replayFrame(at).also {
                    replayObservation = it
                    disk.keepPair(RadarCacheKind.REPLAY, at.minusSeconds(300), at)
                }
            }
        }
        return synchronized(liveLock) {
            val latest = latestObservation(clock.instant())
            try {
                liveFrame(latest).also {
                    liveObservation = it
                    disk.keepPair(RadarCacheKind.LIVE, latest.minusSeconds(300), latest)
                }
            } catch (error: ApiException) {
                // An observation can still be displayed while the newest frame is delayed.
                (1L..3L).firstNotNullOfOrNull { cachedLiveFrame(latest.minusSeconds(it * 300)) }
                    ?: throw error
            }
        }
    }

    private fun loadReplay(): RadarForecast {
        val latest = replayObservationTime()
        val before = replayFrame(latest.minusSeconds(300))
        val after = replayObservation ?: replayFrame(latest)
        val forecast = forecast(before, after)
        disk.keepPair(RadarCacheKind.REPLAY, before.time, after.time)
        return forecast
    }

    private fun replayObservationTime(): Instant {
        val latest = replayAt ?: throw ApiException(404, "radar_replay_unavailable", "No recorded radar is configured on the server.")
        if (latest.isAfter(clock.instant())) {
            throw ApiException(409, "radar_replay_in_future", "The replay observation is dated in the future.")
        }
        return latest
    }

    private fun liveFrame(at: Instant): HsrGrid =
        cachedLiveFrame(at) ?: fetch(at).also { disk.write(RadarCacheKind.LIVE, it) }

    private fun cachedLiveFrame(at: Instant): HsrGrid? =
        liveForecast?.grid?.takeIf { it.time == at }
            ?: liveObservation?.takeIf { it.time == at }
            ?: liveBefore?.takeIf { it.time == at }
            ?: disk.read(RadarCacheKind.LIVE, at)

    private fun replayFrame(at: Instant): HsrGrid =
        disk.read(RadarCacheKind.REPLAY, at)
            ?: (readReplayFile(at) ?: fetch(at)).also { disk.write(RadarCacheKind.REPLAY, it) }

    private fun readReplayFile(at: Instant): HsrGrid? {
        val path = replaySource?.resolve("hsr-${KMA_TIME.format(at)}.bin") ?: return null
        if (!Files.isRegularFile(path)) return null
        val crop = HsrCrop()
        try {
            Files.newInputStream(path).use { it.transferTo(crop) }
        } catch (_: IOException) {
            throw ApiException(503, "radar_replay_file", "Could not read the recorded radar file.")
        }
        return crop.grid(at)
    }

    private fun latestObservation(now: Instant): Instant =
        Instant.ofEpochSecond(Math.floorDiv(now.epochSecond - OBSERVATION_DELAY_SECONDS, 300) * 300)

    private fun forecast(before: HsrGrid, after: HsrGrid): RadarForecast {
        val center = coordinates.locate(Point(37.55, 126.975))
            ?: throw ApiException(503, "radar_coordinate_missing", "The Seoul coordinate grid is unavailable.")
        val motion = estimator.estimate(before, after, center)
        val dry = estimator.clearlyDry(before, after, center)
        val scenarios = if (!dry && properties.radarModel != RadarMotionModel.BASELINE) {
            RefinedMotionEstimator.estimate(before, after, center, properties.radarModel == RadarMotionModel.ENSEMBLE)
        } else {
            emptyList()
        }
        return RadarForecast(after, coordinates, motion.dx / 5, motion.dy / 5, motion.measured, dry, scenarios)
    }

    private fun fetch(at: Instant): HsrGrid {
        if (properties.kmaKey.isBlank()) throw ApiException(503, "missing_kma_api_key", "The KMA API key is not configured.")
        val params = mapOf("tm" to KMA_TIME.format(at), "cmp" to "HSR", "qcd" to "MSK", "obs" to "ECHO",
            "map" to "HB", "disp" to "B", "authKey" to properties.kmaKey)
        val crop = HsrCrop()
        http.getTo("https://apihub.kma.go.kr/api/typ01/cgi-bin/url/nph-rdr_cmp1_api", params, HsrCrop.SOURCE_BYTES, crop)
        return crop.grid(at)
    }

    companion object {
        const val OBSERVATION_DELAY_SECONDS = 600L
        private val SEOUL = ZoneId.of("Asia/Seoul")
        private val KMA_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmm").withZone(SEOUL)
    }
}
