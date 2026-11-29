package kr.rainroute.route.validation

import kr.rainroute.common.exception.ApiException
import kr.rainroute.route.domain.*
import kotlin.math.abs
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

    fun route(route: Route) {
        if (route.minutes() > 180) throw ApiException(422, "route_duration", "경로 시간은 180분 이하여야 합니다.")
        if (route.segments.sumOf { it.geometry.size } > 20000) throw ApiException(422, "route_size", "경로 좌표가 너무 많습니다.")
        if (route.segments.any { it.kind == "walk" && it.geometry.size < 2 }) {
            throw ApiException(422, "walking_geometry", "도보 경로에는 두 개 이상의 좌표가 필요합니다.")
        }
        if (route.weekdays.distinct().size != route.weekdays.size) throw ApiException(422, "route_weekdays", "요일은 중복할 수 없습니다.")
        if (route.watchEnabled && route.arrivalDeadline == null) throw ApiException(422, "watch_deadline_required", "자동 알림에는 도착 마감시각이 필요합니다.")
    }

    fun comparison(request: ComparisonRequest) {
        val ids = mutableSetOf<String>()
        for (journey in request.journeys) {
            route(journey.route)
            if (!ids.add(journey.id)) throw ApiException(422, "duplicate_journey_id", "경로 ID는 서로 달라야 합니다.")
            if (abs(journey.durationMinutes - journey.route.minutes()) > 0.05) {
                throw ApiException(422, "duration_mismatch", "경로 구간과 총 소요시간이 일치하지 않습니다.")
            }
        }
    }
}
