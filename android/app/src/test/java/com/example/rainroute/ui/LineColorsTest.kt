package com.example.rainroute.ui

import androidx.compose.ui.graphics.Color
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.SegmentType
import org.junit.Assert.assertEquals
import org.junit.Test

class LineColorsTest {
    private fun ride(description: String, type: SegmentType = SegmentType.SUBWAY) = RouteSegment(type, description, 10, 0)

    @Test
    fun aSubwayRideHasItsLinesColour() {
        assertEquals(Color(0xFF00A84D), segmentColor(ride("2호선 (잠실(송파구청) > 서울대입구(관악구청))")))
        assertEquals(Color(0xFF747F00), segmentColor(ride("7호선 (건대입구 > 상도)")))
        assertEquals(Color(0xFFBDB092), segmentColor(ride("9호선 (흑석 > 노량진)")))
        assertEquals(Color(0xFF77C4A3), segmentColor(ride("경의중앙선 (용산 > 옥수)")))
        assertEquals(Color(0xFFF5A200), segmentColor(ride("수인분당선 (선릉 > 왕십리)")))
        assertEquals(Color(0xFF7CA8D5), segmentColor(ride("인천1호선 (부평 > 인천터미널)")))
    }

    @Test
    fun anUnknownLineOrABusKeepsTheUsualColour() {
        assertEquals(SUBWAY_COLOR, segmentColor(ride("Subway")))
        assertEquals(BUS_COLOR, segmentColor(ride("지선 5511 (봉천사거리 > 중앙대후문)", SegmentType.BUS)))
    }

    @Test
    fun rideStepsNameTheirStopsInEnglish() {
        val request = SearchRequest("잠실광역환승센터", "중앙대학교 서울캠퍼스 후문", null, RainAvoidance.MEDIUM)
        assertEquals("Jamsil → Seoul Nat'l Univ.",
            PlaceLabels.stepGuidance(ride("2호선 (잠실(송파구청) > 서울대입구(관악구청))"), request))
        assertEquals("Bongcheon Intersection / Bongcheonjungang Market → Chung-Ang University Back Gate",
            PlaceLabels.stepGuidance(ride("지선 5511 (봉천사거리.봉천중앙시장 > 중앙대후문)", SegmentType.BUS), request))
        assertEquals("Chung-Ang University Seoul Campus Back Gate", Romanizer.place("중앙대학교 서울캠퍼스 후문"))
    }
}
