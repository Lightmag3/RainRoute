package kr.rainroute.common.config

import jakarta.servlet.FilterChain
import jakarta.servlet.ServletOutputStream
import jakarta.servlet.WriteListener
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.io.ByteArrayOutputStream
import java.lang.reflect.Proxy
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper

class ApiAccessFilterTest {

    private val clock = Clock.fixed(Instant.parse("2026-12-02T08:00:10Z"), ZoneOffset.UTC)

    @Test
    fun noKeyAndNoLimitLetsEverythingThrough() {
        val filter = filter(ApiProperties())
        repeat(50) { assertEquals(PASSED, send(filter, "/api/mad/routes")) }
    }

    @Test
    fun keyIsCheckedOnTheApiOnly() {
        val filter = filter(ApiProperties(apiKey = "secret"))
        assertEquals(401, send(filter, "/api/mad/routes"))
        assertEquals(401, send(filter, "/api/mad/routes", key = "wrong"))
        assertEquals(PASSED, send(filter, "/api/mad/routes", key = "secret"))
        assertEquals(PASSED, send(filter, "/health"))
        assertEquals(PASSED, send(filter, "/api/mad/routes", method = "OPTIONS"))
    }

    @Test
    fun limitCountsEachAddressPerMinute() {
        val filter = filter(ApiProperties(rateLimitPerMinute = 3))
        repeat(3) { assertEquals(PASSED, send(filter, "/api/mad/places")) }
        assertEquals(429, send(filter, "/api/mad/places"))
        assertEquals(PASSED, send(filter, "/api/mad/places", address = "10.0.0.2"))
        assertEquals(PASSED, send(filter, "/health"))
    }

    @Test
    fun behindAProxyTheLimitCountsEachPhoneNotTheProxy() {
        val filter = filter(ApiProperties(rateLimitPerMinute = 2, clientIpHeader = "CF-Connecting-IP"))
        // Both phones reach the server through the same proxy address.
        repeat(2) { assertEquals(PASSED, send(filter, "/api/mad/places", headers = mapOf("CF-Connecting-IP" to "203.0.113.5"))) }
        assertEquals(429, send(filter, "/api/mad/places", headers = mapOf("CF-Connecting-IP" to "203.0.113.5")))
        assertEquals(PASSED, send(filter, "/api/mad/places", headers = mapOf("CF-Connecting-IP" to "198.51.100.7")))
        // Without the header the connection's own address is counted.
        repeat(2) { assertEquals(PASSED, send(filter, "/api/mad/places")) }
        assertEquals(429, send(filter, "/api/mad/places"))
    }

    @Test
    fun withoutAConfiguredHeaderAForwardedAddressIsIgnored() {
        val filter = filter(ApiProperties(rateLimitPerMinute = 1))
        assertEquals(PASSED, send(filter, "/api/mad/places", headers = mapOf("CF-Connecting-IP" to "203.0.113.5")))
        assertEquals(429, send(filter, "/api/mad/places", headers = mapOf("CF-Connecting-IP" to "198.51.100.7")))
    }

    private fun filter(properties: ApiProperties) = ApiAccessFilter(properties, JsonMapper.builder().build(), clock)

    // Runs one request through the filter. Returns PASSED when it reached the rest of the
    // chain, otherwise the status the filter answered with.
    private fun send(
        filter: ApiAccessFilter,
        path: String,
        key: String? = null,
        method: String = "POST",
        address: String = "10.0.0.1",
        headers: Map<String, String> = emptyMap(),
    ): Int {
        val attributes = mutableMapOf<String, Any?>()
        val request = stub(HttpServletRequest::class.java) { name, args ->
            when (name) {
                "getRequestURI" -> path
                "getContextPath" -> ""
                "getMethod" -> method
                "getRemoteAddr" -> address
                "getHeader" -> if (args[0] == ApiAccessFilter.KEY_HEADER) key
                    else headers.entries.firstOrNull { it.key.equals(args[0] as String, ignoreCase = true) }?.value
                "getAttribute" -> attributes[args[0]]
                "setAttribute" -> { attributes[args[0] as String] = args[1]; null }
                "removeAttribute" -> { attributes.remove(args[0]); null }
                else -> null
            }
        }
        var status = 200
        val body = ByteArrayOutputStream()
        val out = object : ServletOutputStream() {
            override fun write(b: Int) = body.write(b)
            override fun isReady() = true
            override fun setWriteListener(listener: WriteListener) {}
        }
        val response = stub(HttpServletResponse::class.java) { name, args ->
            when (name) {
                "setStatus" -> { status = args[0] as Int; null }
                "getOutputStream" -> out
                else -> null
            }
        }
        var passed = false
        filter.doFilter(request, response, FilterChain { _, _ -> passed = true })
        if (!passed) assertTrue(body.toString(Charsets.UTF_8).contains("\"status\":$status"))
        return if (passed) PASSED else status
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> stub(type: Class<T>, answer: (String, Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            val result = answer(method.name, args ?: arrayOf())
            result ?: when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                else -> null
            }
        } as T

    private companion object {
        const val PASSED = -1
    }
}
