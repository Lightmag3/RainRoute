package kr.rainroute.mad

import jakarta.servlet.http.HttpServletRequest
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kr.rainroute.common.config.ApiProperties
import kr.rainroute.common.exception.ApiErrorHandler
import kr.rainroute.common.exception.ApiException
import kr.rainroute.infrastructure.http.ProviderHttp
import kr.rainroute.infrastructure.kakao.KakaoGateway
import kr.rainroute.infrastructure.kma.KmaGateway
import kr.rainroute.radar.service.CoordinateLookup
import kr.rainroute.radar.service.MotionEstimator
import kr.rainroute.route.domain.Point
import kr.rainroute.route.service.JourneyService
import kr.rainroute.route.validation.RoutePolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import tools.jackson.databind.json.JsonMapper

class PlaceResolutionTest {
    @TempDir
    private lateinit var cache: Path

    private val json = JsonMapper.builder().build()
    private val clock = Clock.fixed(Instant.parse("2026-12-07T08:00:00Z"), ZoneOffset.UTC)
    private val seoul = Point(37.5547, 126.9707)

    @Test
    fun typingBusanStationReturnsTheExistingOutsideSeoulProblem() {
        val provider = PlaceProvider(
            nearby = listOf(keyword("동천역환승정류장", Point(37.33879, 127.10313))),
            nationwide = listOf(keyword("부산역", Point(35.1152, 129.0412))),
        )
        val request = SearchRequest("부산역", "서울역", null, RainAvoidance.MEDIUM, destinationPoint = seoul)
        val service = routes(provider)

        val error = assertThrows<ApiException> { service.routes(request) }
        val problem = ApiErrorHandler().domain(error, servletRequest("/api/mad/routes"))
        assertEquals(422, problem.statusCode.value())
        assertEquals("application/problem+json", problem.headers.contentType.toString())
        assertEquals("outside_seoul", problem.body?.get("code"))
        assertEquals("Only routes in the Seoul area are supported.", problem.body?.get("detail"))

        val timingError = assertThrows<ApiException> { service.timing(TimingRequest(request)) }
        assertEquals(422, timingError.status)
        assertEquals("outside_seoul", timingError.code)
        assertEquals(listOf("address", "local", "national", "address", "local", "national"), provider.calls)
    }

    @Test
    fun aTypedSubwayStationCanMatchTheProvidersLineSuffix() {
        val provider = PlaceProvider(
            nearby = listOf(
                keyword("강남역 식당", seoul, "FD6"),
                keyword("강남역 2호선", Point(37.4982, 127.0276), "SW8"),
            ),
        )
        assertEquals("강남역 2호선", journeys(provider).place("강남역")?.name)
        assertEquals(listOf("address", "local"), provider.calls)
    }

    @Test
    fun similarNamesDoNotTurnAnUnresolvedInputIntoARoute() {
        val provider = PlaceProvider(
            nearby = listOf(keyword("남대문시장 주차장", seoul)),
            nationwide = listOf(keyword("남대문시장 관광안내소", seoul)),
        )
        val request = SearchRequest("남대문시장", "서울역", null, RainAvoidance.MEDIUM, destinationPoint = seoul)
        val error = assertThrows<ApiException> { routes(provider).routes(request) }
        assertEquals(404, error.status)
        assertEquals("place_not_found", error.code)
        assertEquals(listOf("address", "local", "national"), provider.calls)
    }

    @Test
    fun aLocalExactAddressDoesNotNeedTheKeywordSearch() {
        val address = "서울 중구 세종대로 110"
        val provider = PlaceProvider(addresses = listOf(mapOf("address_name" to address, "x" to "126.978", "y" to "37.566")))
        assertEquals(address, journeys(provider).place(address)?.address)
        assertEquals(listOf("address"), provider.calls)
    }

    @Test
    fun theSuggestionListStillUsesLocalFuzzyResults() {
        val provider = PlaceProvider(nearby = listOf(
            keyword("남대문시장 주차장", seoul),
            keyword("남대문시장", Point(35.1152, 129.0412)),
        ))
        assertEquals(listOf("남대문시장 주차장"), gateway(provider).suggest("남대문시장").map { it.name })
        assertEquals(listOf("local", "address"), provider.calls)
    }

    private fun properties() = ApiProperties(kakaoKey = "fixture", radarCacheDir = cache.toString())
    private fun gateway(provider: PlaceProvider) = KakaoGateway(provider, json, properties())
    private fun journeys(provider: PlaceProvider) = JourneyService(gateway(provider), RoutePolicy())

    private fun routes(provider: PlaceProvider): MadRouteService {
        val properties = properties()
        val kakao = KakaoGateway(provider, json, properties)
        val kma = KmaGateway(properties, provider, CoordinateLookup(), MotionEstimator(), clock)
        return MadRouteService(kakao, JourneyService(kakao, RoutePolicy()), kma, clock, properties)
    }

    private fun servletRequest(path: String): HttpServletRequest = Proxy.newProxyInstance(
        HttpServletRequest::class.java.classLoader, arrayOf(HttpServletRequest::class.java),
    ) { _, method, _ -> if (method.name == "getRequestURI") path else null } as HttpServletRequest

    private fun keyword(name: String, point: Point, group: String = "") = mapOf(
        "id" to name,
        "place_name" to name,
        "address_name" to name,
        "x" to point.lon.toString(),
        "y" to point.lat.toString(),
        "category_group_code" to group,
    )

    private inner class PlaceProvider(
        private val addresses: List<Map<String, String>> = emptyList(),
        private val nearby: List<Map<String, String>> = emptyList(),
        private val nationwide: List<Map<String, String>> = emptyList(),
    ) : ProviderHttp {
        val calls = mutableListOf<String>()

        override fun get(base: String, params: Map<String, *>, headers: Map<String, String>, maxBytes: Int): ByteArray {
            val kind = when (base.substringAfterLast('/')) {
                "address.json" -> "address"
                "keyword.json" -> if ("rect" in params) "local" else "national"
                else -> error("The test tried to request a route or radar frame before validating the place.")
            }
            calls += kind
            val places = when (kind) {
                "address" -> addresses
                "local" -> nearby
                else -> nationwide
            }
            return json.writeValueAsBytes(mapOf("documents" to places))
        }
    }
}
