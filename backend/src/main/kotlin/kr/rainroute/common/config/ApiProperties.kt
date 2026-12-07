package kr.rainroute.common.config

import java.time.Duration
import org.springframework.boot.context.properties.ConfigurationProperties

enum class RadarMotionModel { BASELINE, SUBPIXEL, ENSEMBLE }

@ConfigurationProperties("rainroute")
data class ApiProperties(
    val kakaoKey: String = "",
    val kmaKey: String = "",
    val corsOrigins: String = "",
    val requestTimeoutSeconds: Int = 30,
    val radarCacheDir: String = ".rainroute-radar",
    val radarReplayAt: String = "",
    val radarReplaySourceDir: String = "",
    val radarModel: RadarMotionModel = RadarMotionModel.BASELINE,
    val radarRouteCalibrationFile: String = "",
    // Access to /api/**. Empty key: no key is asked for (a server on your own computer).
    // 0 requests a minute: no limit. clientIpHeader: see ApiAccessFilter (empty: the
    // connection's own address).
    val apiKey: String = "",
    val rateLimitPerMinute: Int = 0,
    val clientIpHeader: String = "",
    val kmaRadarUrl: String = "https://apihub.kma.go.kr/api/typ01/cgi-bin/url/nph-rdr_cmp1_api",
    val kmaRadarFallbackUrl: String = "",
) {
    val providerTimeout: Duration = Duration.ofSeconds(requestTimeoutSeconds.coerceIn(1, 120).toLong())
}
