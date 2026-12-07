package kr.rainroute.infrastructure.kma

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kr.rainroute.common.config.ApiProperties
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.http.JdkProviderHttp
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.radar.service.MotionEstimator
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class KmaRadarFailoverTest {
    @TempDir
    lateinit var cache: Path

    private val servers = mutableListOf<HttpServer>()
    private val observedAt = Instant.parse("2026-12-03T02:00:00Z")

    @AfterEach
    fun closeServers() = servers.forEach { it.stop(0) }

    @Test
    fun retriesTheSameObservationOnTheFallbackAfterA504() {
        val requests = ConcurrentLinkedQueue<Pair<String, String>>()
        val primary = startServer {
            requests.add("primary" to it.requestURI.rawQuery)
            it.sendResponseHeaders(504, -1)
        }
        val fallback = startServer {
            requests.add("fallback" to it.requestURI.rawQuery)
            sendGrid(it)
        }

        val observation = gateway(primary, fallback).observation(replay = false)

        assertEquals(observedAt, observation.time)
        val attempts = requests.toList()
        assertEquals(listOf("primary", "fallback"), attempts.map { it.first })
        assertEquals(attempts[0].second, attempts[1].second)
        assertTrue(attempts[1].second.split('&').contains("tm=202612031100"))
    }

    @Test
    fun replacesAPartiallyReceivedBodyAfterATimeout() {
        val bodyStarted = CountDownLatch(1)
        val releaseBody = CountDownLatch(1)
        val primary = startServer {
            it.sendResponseHeaders(200, HsrCrop.SOURCE_BYTES.toLong())
            it.responseBody.write(ByteArray(512))
            it.responseBody.flush()
            bodyStarted.countDown()
            releaseBody.await(10, TimeUnit.SECONDS)
        }
        val fallback = startServer(::sendGrid)

        val observation = try {
            gateway(primary, fallback).observation(replay = false)
        } finally {
            releaseBody.countDown()
        }

        assertEquals(0L, bodyStarted.count)
        assertEquals(observedAt, observation.time)
    }

    @Test
    fun leavesAnAuthorizationFailureOnThePrimary() {
        val retries = AtomicInteger()
        val primary = startServer { it.sendResponseHeaders(403, -1) }
        val fallback = startServer {
            retries.incrementAndGet()
            it.sendResponseHeaders(404, -1)
        }

        val error = assertThrows(ApiException::class.java) {
            gateway(primary, fallback).observation(replay = false)
        }

        assertEquals("provider_auth_error", error.code)
        assertEquals(0, retries.get())
    }

    private fun startServer(handler: (HttpExchange) -> Unit): String {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/radar") { exchange ->
            exchange.use(handler)
        }
        servers.add(server)
        server.start()
        return "http://127.0.0.1:${server.address.port}/radar"
    }

    private fun sendGrid(exchange: HttpExchange) {
        val grid = ByteBuffer.allocate(HsrCrop.SOURCE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        grid.putShort(2305.toShort())
        grid.putShort(2881.toShort())
        exchange.sendResponseHeaders(200, grid.capacity().toLong())
        exchange.responseBody.write(grid.array())
    }

    private fun gateway(primary: String, fallback: String): KmaGateway {
        val properties = ApiProperties(
            kmaKey = "fixture",
            radarCacheDir = cache.toString(),
            requestTimeoutSeconds = 6,
            kmaRadarUrl = primary,
            kmaRadarFallbackUrl = fallback,
        )
        val clock = Clock.fixed(observedAt.plusSeconds(600), ZoneOffset.UTC)
        return KmaGateway(properties, JdkProviderHttp(properties), CoordinateLookup(), MotionEstimator(), clock)
    }
}
