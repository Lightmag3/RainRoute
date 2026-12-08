package kr.rainroute.route.service

import kr.rainroute.infrastructure.kakao.KakaoGateway
import kr.rainroute.route.domain.JourneyBundle
import kr.rainroute.route.domain.JourneyRequest
import kr.rainroute.route.domain.Place
import kr.rainroute.route.validation.RoutePolicy
import org.springframework.stereotype.Service

@Service
class JourneyService(private val gateway: KakaoGateway, private val policy: RoutePolicy) {
    fun place(query: String): Place? {
        val matches = gateway.search(query)
        val found = matches.firstOrNull { RoutePolicy.contains(it.point) } ?: matches.firstOrNull()
        found?.let { policy.requireInServiceArea(it.point) }
        return found
    }

    fun journeys(request: JourneyRequest): List<JourneyBundle> {
        policy.request(request)
        return gateway.journeys(request)
    }
}
