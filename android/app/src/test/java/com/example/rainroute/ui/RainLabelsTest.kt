package com.example.rainroute.ui

import com.example.rainroute.data.Route
import org.junit.Assert.assertEquals
import org.junit.Test

class RainLabelsTest {
    @Test
    fun intensityFollowsTheKmaWords() {
        assertEquals("빗방울", rainIntensityLabel(0.05))
        assertEquals("약한 비", rainIntensityLabel(0.1))
        assertEquals("약한 비", rainIntensityLabel(2.99))
        assertEquals("보통 비", rainIntensityLabel(3.0))
        assertEquals("보통 비", rainIntensityLabel(14.9))
        assertEquals("강한 비", rainIntensityLabel(15.0))
        assertEquals("강한 비", rainIntensityLabel(29.9))
        assertEquals("매우 강한 비", rainIntensityLabel(30.0))
        assertEquals("2.4mm/h", rainRateLabel(2.43))
        assertEquals("18mm/h", rainRateLabel(18.2))
    }

    @Test
    fun theSummarySaysHowHeavyOnlyWhenItRains() {
        fun route(rain: Int?, peak: Double?) = Route("r", "경로", 40, rain, 1500, 0, listOf(), peakRainRate = peak)
        assertEquals("40분 · 비 6분(약한 비) · 1,500원 · 환승 없음", routeSummary(route(6, 2.4)))
        assertEquals("40분 · 비 0분 · 1,500원 · 환승 없음", routeSummary(route(0, 0.0)))
        assertEquals("40분 · 비 정보 없음 · 1,500원 · 환승 없음", routeSummary(route(null, null)))
    }

    @Test
    fun theSummaryAttributesTheProbabilityToRainRoute() {
        val route = Route("r", "경로", 40, 6, 0, 0, listOf(), rainProbability = 0.7)
        assertEquals("40분 · 비 6분 · 비 맞을 확률 70% (RainRoute 추정) · 환승 없음", routeSummary(route))
        assertEquals("40분 · 비 정보 없음 · 환승 없음", routeSummary(route.copy(rainMinutes = null)))
    }
}
