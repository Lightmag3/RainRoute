package com.example.rainroute.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RomanizerTest {
    @Test fun translatesCommonEndingsAndKnownNames() {
        assertEquals("Jamsil Metropolitan Transfer Center", Romanizer.place("잠실광역환승센터"))
        assertEquals("Chung-Ang University Seoul Campus", Romanizer.place("중앙대학교 서울캠퍼스"))
        assertEquals("ABC Eunha Cafe", Romanizer.place("ABC 은하카페"))
        assertEquals("Trade", Romanizer.place("무역"))
        assertEquals("Heukseok Station Exit 3", Romanizer.place("흑석역 3번 출구"))
        assertEquals("Gangnam Stationery", Romanizer.place("Gangnam Stationery"))
    }

    @Test fun followsRevisedRomanizationSoundRules() {
        assertEquals("sillim", Romanizer.sounds("신림"))
        assertEquals("jongno", Romanizer.sounds("종로"))
        assertEquals("dongnip", Romanizer.sounds("독립"))
        assertEquals("gwangyeok", Romanizer.sounds("광역"))
        assertEquals("jungang", Romanizer.sounds("중앙"))
        assertEquals("heukseok", Romanizer.sounds("흑석"))
        assertEquals("dongjak", Romanizer.sounds("동작"))
        assertEquals("joko", Romanizer.sounds("좋고"))
        assertEquals("hangugeo", Romanizer.sounds("한국어"))
        assertEquals("baengma", Romanizer.sounds("백마"))
    }

    @Test fun writesAddressUnitsWithHyphens() {
        assertEquals("Seoul Dongjak-gu Heukseok-ro 84", Romanizer.address("서울 동작구 흑석로 84"))
        assertEquals("Seoul Songpa-gu Jamsil-dong 40-1", Romanizer.address("서울특별시 송파구 잠실동 40-1"))
    }
}
