package kr.rainroute.common.config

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
)
