package kr.rainroute

import kr.rainroute.common.config.ApiProperties
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication

@SpringBootApplication
@EnableConfigurationProperties(ApiProperties::class)
class RainRouteApplication

fun main(args: Array<String>) {
    runApplication<RainRouteApplication>(*args)
}
