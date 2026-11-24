package kr.rainroute.route.service

import kr.rainroute.infrastructure.kakao.KakaoGateway
import kr.rainroute.route.domain.JourneyBundle
import kr.rainroute.route.domain.JourneyRequest
import kr.rainroute.route.domain.Place
import kr.rainroute.route.validation.RoutePolicy
import org.springframework.stereotype.Service

@Service
class JourneyService(private val gateway: KakaoGateway, private val policy: RoutePolicy) {
    fun places(query: String): List<Place> = gateway.search(query)
    fun journeys(request: JourneyRequest): List<JourneyBundle> {
        policy.request(request)
        return gateway.journeys(request)
    }
}
