package kr.rainroute.common.config

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.security.MessageDigest
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import tools.jackson.databind.ObjectMapper

// Protects the paid-for quotas behind /api/** (Kakao and KMA) on a server that can be
// reached from the internet. Both checks are off unless they are configured:
//   RAINROUTE_API_KEY                the app must send the same value as X-RainRoute-Key
//   RAINROUTE_RATE_LIMIT_PER_MINUTE  requests a minute from one address (0: no limit)
// /health and everything outside /api/ are never checked. The limit counts the address the
// request comes from; behind a reverse proxy that is the proxy, so limit there instead.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class ApiAccessFilter(
    private val properties: ApiProperties,
    private val json: ObjectMapper,
    private val clock: Clock,
) : OncePerRequestFilter() {

    private class Window(val minute: Long, var count: Int)

    private val windows = ConcurrentHashMap<String, Window>()

    // A browser's CORS preflight (OPTIONS) carries no key, so it is let through.
    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        request.method == "OPTIONS" || !request.requestURI.removePrefix(request.contextPath.orEmpty()).startsWith("/api/")

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val key = properties.apiKey.trim()
        if (key.isNotEmpty() && !sameKey(key, request.getHeader(KEY_HEADER))) {
            refuse(response, 401, "missing_api_key", "This server needs an API key in the $KEY_HEADER header.")
            return
        }
        val limit = properties.rateLimitPerMinute
        if (limit > 0) {
            val minute = clock.millis() / 60_000
            val window = windows.compute(request.remoteAddr) { _, old ->
                if (old == null || old.minute != minute) Window(minute, 1) else old.also { it.count++ }
            }!!
            // Old windows are dropped now and then so the map does not grow without end.
            if (windows.size > 10_000) windows.entries.removeIf { it.value.minute != minute }
            if (window.count > limit) {
                response.setHeader("Retry-After", (60 - (clock.millis() / 1000) % 60).toString())
                refuse(response, 429, "rate_limited", "Too many requests. Try again in a minute.")
                return
            }
        }
        chain.doFilter(request, response)
    }

    // Compared in constant time, so the key cannot be guessed from how fast it is refused.
    private fun sameKey(expected: String, given: String?): Boolean =
        given != null && MessageDigest.isEqual(expected.toByteArray(), given.trim().toByteArray())

    private fun refuse(response: HttpServletResponse, status: Int, code: String, detail: String) {
        response.status = status
        response.contentType = "application/problem+json"
        response.characterEncoding = "UTF-8"
        response.setHeader("Cache-Control", "no-store")
        response.outputStream.write(json.writeValueAsBytes(mapOf("status" to status, "code" to code, "detail" to detail)))
    }

    companion object {
        const val KEY_HEADER = "X-RainRoute-Key"
    }
}
