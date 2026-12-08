package kr.rainroute.route.validation

import kr.rainroute.common.exception.ApiException
import kr.rainroute.route.domain.JourneyRequest
import kr.rainroute.route.domain.Point
import org.springframework.stereotype.Component

@Component
class RoutePolicy {
    fun request(query: JourneyRequest) {
        requireInServiceArea(query.origin.point)
        requireInServiceArea(query.destination.point)
        if (query.origin.point == query.destination.point) {
            throw ApiException(422, "same_location", "The origin and destination are the same.")
        }
    }

    internal fun requireInServiceArea(point: Point) {
        if (!contains(point)) {
            throw ApiException(422, "outside_seoul", "Only routes in the Seoul area are supported.")
        }
    }

    companion object {
        private val latitude = 37.3..37.8
        private val longitude = 126.7..127.3
        internal val kakaoSearchRectangle =
            "${longitude.start},${latitude.start},${longitude.endInclusive},${latitude.endInclusive}"

        internal fun contains(point: Point): Boolean = point.lat in latitude && point.lon in longitude
    }
}
