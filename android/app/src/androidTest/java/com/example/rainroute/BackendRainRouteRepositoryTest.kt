package com.example.rainroute

import androidx.test.platform.app.InstrumentationRegistry
import com.example.rainroute.data.BackendRainRouteRepository
import com.example.rainroute.data.LocalRainRouteStore
import com.example.rainroute.data.PlaceSuggestion
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.rain.Point
import com.example.rainroute.data.rain.RainRouteException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import java.time.Instant
import java.time.LocalDateTime
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

// The app's side of the route server (/api/mad/*): what it sends, and what it makes of the
// answers. A small HTTP server inside the test stands in for the real one.
class BackendRainRouteRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = TestServer()

    private fun repository(url: String = server.url) =
        BackendRainRouteRepository(context, url, LocalRainRouteStore(context, databaseName = null))

    @After
    fun stop() = server.close()

    @Test
    fun theLoginIsRestoredAndLoggingOutIsForgottenInOrder() = runBlocking {
        val name = "repository-session-test.db"
        context.deleteDatabase(name)
        try {
            LocalRainRouteStore(context, name).use { store ->
                val first = BackendRainRouteRepository(context, server.url, store)
                assertNull(first.restoreSession())
                assertTrue(first.register("mina", "pw"))
                assertTrue(first.register("jun", "pw"))
                first.logout()
                // Logged out at once for whatever is asked next, and forgotten on disk before
                // the login that follows is remembered there.
                assertEquals(RainAvoidance.MEDIUM, first.getPreferences("jun").rainAvoidance)
                assertTrue(first.login("mina", "pw"))
            }
            // The app is opened again.
            LocalRainRouteStore(context, name).use { store ->
                val second = BackendRainRouteRepository(context, server.url, store)
                assertEquals("mina", second.restoreSession())
                second.logout()
                second.getPreferences("mina")   // waits for the storage work before the app closes
            }
            LocalRainRouteStore(context, name).use { store ->
                assertNull(BackendRainRouteRepository(context, server.url, store).restoreSession())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun radarUsesRequestedLeadAndTheServersValidTime() = runBlocking {
        server.respond(200, """{"observed_at":"2026-11-18T02:40:00Z","valid_at":"2026-11-18T03:10:00Z",
            "lead_minutes":30,"replay":true,"replay_available":true,"width":2,"height":1,"cells":"14","rain_source":"KMA"}""")
        val frame = repository().radarPreview(true, 30)
        assertEquals("GET /api/mad/radar?lead_minutes=30&replay=true HTTP/1.1", server.requests.single().line)
        assertEquals(Instant.parse("2026-11-18T03:10:00Z"), frame.validAt)
    }

    @Test
    fun timingReturnsTheOptionRouteAndItsTimeline() = runBlocking {
        server.respond(200, """{"routes":[],"options":[{"departure":"2026-11-27T17:10","arrival":"2026-11-27T17:23",
            "waits":[{"place":"Station","minutes":5}],"route":{"id":"with-wait","name":"Subway","total_minutes":13,
            "rain_minutes":1,"fare":1500,"transfers":0,"segments":[],"rain_timeline":[{"minute":2.5,"rate":1.7,
            "radar_x":22,"radar_y":19}],"radar_departure_at":"2026-11-27T08:10:00Z"}}]}""")
        val search = SearchRequest("A", "B", null, RainAvoidance.HIGH, originPoint = Point(37.5, 127.0), radarReplay = true)
        val deadline = LocalDateTime.parse("2026-11-27T17:30")
        val option = repository().timing(search, deadline).options.single()
        val sent = server.requests.single()
        assertEquals("POST /api/mad/timing HTTP/1.1", sent.line)
        val body = JSONObject(sent.body)
        assertEquals(deadline.toString(), body.getString("arrive_by"))
        assertTrue(body.getJSONObject("search").getBoolean("radar_replay"))
        assertEquals("with-wait", option.route.id)
        assertEquals(2.5, option.route.rainTimeline.single().minute, 0.0)
        assertEquals(1.7, option.route.rainTimeline.single().rate, 0.0)
        assertEquals(5, option.waits.single().minutes)
    }

    @Test
    fun remainingAndScheduledExposureUseSnapshotsWithoutRouting() = runBlocking {
        val repo = repository()
        val segments = listOf(RouteSegment(SegmentType.WAIT, "Platform", 2, 0, listOf(Point(37.51, 127.01)),
            covered = true, exposed = false, durationSeconds = 91.5))
        val unknown = """{"rain_minutes":null,"peak_rain_rate":null,"note":"Outside horizon","sections":[]}"""
        server.respond(200, unknown)
        assertNull(repo.exposure(segments, elapsedMinutes = 1.25).rainMinutes)
        server.respond(200, """{"rain_minutes":0,"sections":[]}""")
        val departure = LocalDateTime.parse("2026-11-30T08:30")
        assertEquals(0, repo.exposure(segments, departure = departure).rainMinutes)
        assertEquals(List(2) { "POST /api/mad/exposure HTTP/1.1" }, server.requests.map { it.line })
        val travel = JSONObject(server.requests[0].body)
        assertEquals(1.25, travel.getDouble("elapsed_minutes"), 0.0)
        assertTrue(!travel.has("departure"))
        val step = travel.getJSONArray("segments").getJSONObject(0)
        assertTrue(step.getBoolean("covered") && !step.getBoolean("exposed"))
        assertEquals(91.5, step.getDouble("duration_seconds"), 0.0)
        assertEquals(127.01, step.getJSONArray("path").getJSONObject(0).getDouble("lon"), 0.0)
        assertEquals(departure.toString(), JSONObject(server.requests[1].body).getString("departure"))
    }

    @Test
    fun placeSuggestionsComeFromTheServer() = runBlocking {
        server.respond(200, """{"places": [{"name": "서울역", "address": "서울 용산구 한강대로 405", "point": {"lat": 37.5547, "lon": 126.9707}}]}""")
        val places = repository().suggestPlaces("서울역")

        assertEquals(listOf(PlaceSuggestion("서울역", "서울 용산구 한강대로 405", Point(37.5547, 126.9707))), places)
        assertEquals("GET /api/mad/places?q=%EC%84%9C%EC%9A%B8%EC%97%AD HTTP/1.1", server.requests.single().line)
    }

    @Test
    fun aSearchIsSentToTheServerAndItsRoutesComeBack() = runBlocking {
        server.respond(200, """
            {"routes": [{"id": "transit-0", "name": "버스", "total_minutes": 24, "rain_minutes": 8, "fare": 1200,
              "transfers": 0, "note": null, "peak_rain_rate": 0.4, "rain_score": 5.0,
              "segments": [{"type": "BUS", "description": "마을 동작08", "minutes": 11, "rain_minutes": 0,
                            "covered": false, "peak_rain_rate": 0.0, "path": []}]}]}
        """.trimIndent())
        val routes = repository().findRoutes(
            SearchRequest("상도역", "흑석역", null, RainAvoidance.HIGH, originPoint = Point(37.5029, 126.9479))
        )

        val route = routes.single()
        assertEquals(24, route.totalMinutes)
        assertEquals(8, route.rainMinutes)
        assertEquals(5.0, route.rainScore!!, 0.0)
        assertEquals("KMA radar rainfall (HSR), processed by RainRoute", route.rainSource)

        val sent = server.requests.single()
        assertEquals("POST /api/mad/routes HTTP/1.1", sent.line)
        assertTrue(sent.headers["content-type"]!!.startsWith("application/json"))
        val body = JSONObject(sent.body)
        assertEquals("HIGH", body.getString("rain_avoidance"))
        assertEquals("상도역", body.getString("origin"))
        assertEquals(126.9479, body.getJSONObject("origin_point").getDouble("lon"), 0.0)
    }

    @Test
    fun theServersOwnErrorMessageIsShown() = runBlocking {
        server.respond(404, """{"type": "urn:rainroute:problem:place_not_found", "status": 404, "code": "place_not_found",
            "detail": "서울 지역에서 ‘없는곳’ 장소를 찾을 수 없습니다."}""", contentType = "application/problem+json")
        try {
            repository().findRoutes(SearchRequest("없는곳", "시청", null, RainAvoidance.MEDIUM))
            fail("expected an error")
        } catch (e: RainRouteException) {
            assertEquals("서울 지역에서 ‘없는곳’ 장소를 찾을 수 없습니다.", e.message)
        }
    }

    @Test
    fun aServerThatCannotBeReachedIsReportedPlainly() = runBlocking {
        try {
            repository("http://127.0.0.1:1").findRoutes(SearchRequest("집", "학교", null, RainAvoidance.MEDIUM))
            fail("expected an error")
        } catch (e: RainRouteException) {
            assertEquals("Could not connect to the route server. Check the address and that the server is running.", e.message)
        }
    }

    @Test
    fun suggestionsFailQuietlyBecauseTheyAreOnlyAHelp() = runBlocking {
        server.respond(500, "{}")
        assertEquals(emptyList<PlaceSuggestion>(), repository().suggestPlaces("서울"))
    }

    // A one-thread HTTP/1.1 server on 127.0.0.1. Every request gets the next canned answer.
    private class TestServer : Closeable {
        class Request(val line: String, val headers: Map<String, String>, val body: String)

        // IPv4 on purpose: Android's getLoopbackAddress() is ::1, and the URL says 127.0.0.1.
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val answers = LinkedBlockingQueue<Triple<Int, String, String>>()
        val url = "http://127.0.0.1:${socket.localPort}"
        val requests = CopyOnWriteArrayList<Request>()

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (e: IOException) {
                        break
                    }
                    client.use { answer(it) }
                }
            }
        }

        fun respond(status: Int, body: String, contentType: String = "application/json") {
            answers.add(Triple(status, body, contentType))
        }

        private fun answer(client: Socket) {
            val input = client.getInputStream()
            val head = ByteArrayOutputStream()
            while (!head.toString(Charsets.UTF_8.name()).endsWith("\r\n\r\n")) {
                val b = input.read()
                if (b < 0) return
                head.write(b)
            }
            val lines = head.toString(Charsets.UTF_8.name()).trimEnd().split("\r\n")
            val headers = lines.drop(1).filter { ':' in it }
                .associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
            val body = ByteArray(headers["content-length"]?.toInt() ?: 0)
            var read = 0
            while (read < body.size) {
                val n = input.read(body, read, body.size - read)
                if (n < 0) break
                read += n
            }
            requests.add(Request(lines.first(), headers, String(body, Charsets.UTF_8)))

            val (status, text, type) = answers.poll(5, TimeUnit.SECONDS) ?: Triple(500, "{}", "application/json")
            val bytes = text.toByteArray(Charsets.UTF_8)
            val reason = if (status in 200..299) "OK" else "Error"
            client.getOutputStream().apply {
                write("HTTP/1.1 $status $reason\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                write(bytes)
                flush()
            }
        }

        override fun close() = socket.close()
    }
}
