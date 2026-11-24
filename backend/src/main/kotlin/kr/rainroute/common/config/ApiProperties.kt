package kr.rainroute.common.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("rainroute")
data class ApiProperties(
    val kakaoKey: String = "",
    val kmaKey: String = "",
    val corsOrigins: String = "",
    val requestTimeoutSeconds: Int = 30,
    val radarCacheDir: String = ".rainroute-radar",
    val radarReplayAt: String = "",
    val radarReplaySourceDir: String = "",
)
