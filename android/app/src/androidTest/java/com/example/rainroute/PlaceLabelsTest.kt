package com.example.rainroute

import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.rain.Point
import com.example.rainroute.ui.PlaceLabels
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceLabelsTest {
    @Test fun usesOfficialNamesAndQualifiersRatherThanSoundingOutStations() {
        assertEquals("Hongik Univ. Station (Line 2)", PlaceLabels.name("홍대입구역 2호선"))
        assertEquals("Express Bus Terminal Station (Line 3), Exit 2", PlaceLabels.name("고속터미널역 3호선 2번 출구"))
        assertEquals("Gangnam Station (Shinbundang Line)", PlaceLabels.name("강남역 신분당선"))
        assertEquals("Gangnam Station (Line 2)", PlaceLabels.name("강남역(2호선)"))
        assertEquals("Seoul Station", PlaceLabels.name("서울역"))
    }

    @Test fun preservesOriginalBusinessesInsteadOfAssigningThemAStationOrBrandName() {
        assertEquals("ABC Eunhakape (ABC 은하카페)", PlaceLabels.name("ABC 은하카페"))
        assertEquals("Gangnam Stationery", PlaceLabels.name("Gangnam Stationery"))
        val branch = "은하카페 강남역점"
        val request = SearchRequest(branch, "집", null, RainAvoidance.MEDIUM, originPoint = Point(37.5, 127.0))
        assertEquals("${PlaceLabels.name(branch)} → 집", PlaceLabels.journey(request))
        assertEquals("Walk from ${PlaceLabels.name(branch)} to 집", PlaceLabels.guidance("Walk from $branch to 집", request))
        assertEquals("Walk to Heukseok Station, Exit 3", PlaceLabels.guidance("Walk to 흑석역 3번 출구", request))
        assertEquals("Walk to 강남역점", PlaceLabels.guidance("Walk to 강남역점", request))
        assertEquals("Line 9: Heukseok Station → Sinnonhyeon Station", PlaceLabels.guidance("9호선: 흑석역 → 신논현역", request))
    }
}
