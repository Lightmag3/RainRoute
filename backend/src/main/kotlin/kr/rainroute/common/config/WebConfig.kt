package kr.rainroute.common.config

import java.time.Clock
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebConfig(private val properties: ApiProperties) : WebMvcConfigurer {
    @Bean
    fun clock(): Clock = Clock.systemUTC()

    override fun addCorsMappings(registry: CorsRegistry) {
        val origins = properties.corsOrigins.split(',').map(String::trim).filter(String::isNotBlank)
        if (origins.isEmpty()) return
        registry.addMapping("/api/**").allowedOrigins(*origins.toTypedArray())
            .allowedMethods("GET", "POST").allowedHeaders("Content-Type", ApiAccessFilter.KEY_HEADER)
    }
}
