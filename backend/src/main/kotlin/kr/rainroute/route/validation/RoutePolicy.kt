package kr.rainroute.route.validation

import kr.rainroute.common.exception.ApiException
import kr.rainroute.route.domain.JourneyRequest
import org.springframework.stereotype.Component

@Component
class RoutePolicy {
    fun request(query: JourneyRequest) {
        for (place in listOf(query.origin, query.destination)) {
            val p = place.point
            if (p.lat !in 37.3..37.8 || p.lon !in 126.7..127.3) {
                throw ApiException(422, "outside_seoul", "Only routes in the Seoul area are supported.")
            }
        }
        if (query.origin.point == query.destination.point) {
            throw ApiException(422, "same_location", "The origin and destination are the same.")
        }
    }
}
