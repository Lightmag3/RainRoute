package kr.rainroute

import kr.rainroute.common.config.ApiProperties
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

@SpringBootApplication
@EnableConfigurationProperties(ApiProperties::class)
@EnableScheduling
class RainRouteApplication

fun main(args: Array<String>) {
    runApplication<RainRouteApplication>(*args)
}
