package com.example.rainroute.ui

// English for Korean place names and addresses that are not in the station directory.
// Display only: searches and saved routes keep Kakao's original text.
//
// Common words at the end of a name are translated (센터 → Center, 대학교 → University),
// well-known universities use their own English names, and the rest is written in the
// Revised Romanization of Korean with its main sound rules (역 → yeok, 신림 → Sillim,
// 종로 → Jongno). Plain Kotlin, no Android classes, so it runs in JVM unit tests.
internal object Romanizer {

    // Whole names whose English is not a word-by-word translation.
    private val names = mapOf(
        "서울" to "Seoul", "서울특별시" to "Seoul", "서울시" to "Seoul",
        "인천광역시" to "Incheon", "경기도" to "Gyeonggi-do",
        "중앙대학교" to "Chung-Ang University", "중앙대" to "Chung-Ang University",
        "서울대학교" to "Seoul National University", "서울대" to "Seoul National University",
        "연세대학교" to "Yonsei University", "연세대" to "Yonsei University",
        "고려대학교" to "Korea University", "고려대" to "Korea University",
        "이화여자대학교" to "Ewha Womans University", "이화여대" to "Ewha Womans University",
        "성균관대학교" to "Sungkyunkwan University", "성균관대" to "Sungkyunkwan University",
        "한양대학교" to "Hanyang University", "한양대" to "Hanyang University",
        "서강대학교" to "Sogang University", "서강대" to "Sogang University",
        "경희대학교" to "Kyung Hee University", "경희대" to "Kyung Hee University",
        "숭실대학교" to "Soongsil University", "숭실대" to "Soongsil University",
        "동국대학교" to "Dongguk University", "동국대" to "Dongguk University",
        "건국대학교" to "Konkuk University", "건국대" to "Konkuk University",
        "홍익대학교" to "Hongik University", "홍익대" to "Hongik University",
        "무역" to "Trade", "한강" to "Hangang",
    )

    // Words at the end of a name. The longest one that fits is used first.
    private val endings = mapOf(
        "광역환승센터" to "Metropolitan Transfer Center", "환승센터" to "Transfer Center",
        "고속버스터미널" to "Express Bus Terminal", "버스터미널" to "Bus Terminal", "터미널" to "Terminal",
        "버스정류장" to "Bus Stop", "정류장" to "Bus Stop", "정류소" to "Bus Stop",
        "대학교병원" to "University Hospital", "대학병원" to "University Hospital",
        "대학교" to "University", "캠퍼스" to "Campus", "병원" to "Hospital",
        "초등학교" to "Elementary School", "중학교" to "Middle School", "고등학교" to "High School",
        "학교" to "School", "도서관" to "Library", "박물관" to "Museum", "미술관" to "Art Museum",
        "백화점" to "Department Store", "편의점" to "Convenience Store", "아파트" to "Apartments",
        "센터" to "Center", "타워" to "Tower", "빌딩" to "Building", "호텔" to "Hotel", "카페" to "Cafe",
        "공원" to "Park", "시장" to "Market", "공항" to "Airport", "시청" to "City Hall",
        "구청" to "Gu Office", "주민센터" to "Community Center", "경찰서" to "Police Station",
        "우체국" to "Post Office", "교회" to "Church", "성당" to "Cathedral", "대교" to "Bridge",
        "사거리" to "Intersection", "삼거리" to "Junction", "광장" to "Plaza", "출입구" to "Entrance", "출구" to "Exit",
        "후문" to "Back Gate", "정문" to "Main Gate",
        "역" to "Station", "점" to "Branch",
    )
    // A one-syllable ending only counts after at least this many syllables, so that a
    // name like 무역 (trade) is not read as "Mu Station".
    private const val SHORT_ENDING_AFTER = 2

    // Address parts that keep a hyphen and a fixed ending in English (동작구 → Dongjak-gu).
    private val addressUnits = listOf("특별시", "광역시", "시", "도", "군", "구", "읍", "면", "동", "리", "로", "길", "가")

    private val hangul = Regex("[가-힣]+")
    private val exit = Regex("""(\d+)\s*번\s*출구""")

    // A place name: "잠실광역환승센터" → "Jamsil Metropolitan Transfer Center".
    fun place(raw: String): String {
        if (!hangul.containsMatchIn(raw)) return raw
        val text = exit.replace(raw) { "Exit ${it.groupValues[1]}" }
        // A word of its own after the name ("중앙대학교 후문") is translated like an ending.
        return text.split(Regex("\\s+")).filter(String::isNotEmpty).withIndex().joinToString(" ") { (i, part) ->
            endings[part]?.takeIf { i > 0 && part.length > 1 } ?: word(part)
        }
    }

    // An address: "서울 동작구 흑석로 84" → "Seoul Dongjak-gu Heukseok-ro 84".
    fun address(raw: String): String {
        if (!hangul.containsMatchIn(raw)) return raw
        return raw.split(Regex("\\s+")).filter(String::isNotEmpty).joinToString(" ") { part ->
            names[part] ?: run {
                val unit = addressUnits.firstOrNull { part.endsWith(it) && part.length > it.length && hangul.matches(part) }
                if (unit == null) word(part) else capital(sounds(part.dropLast(unit.length))) + "-" + sounds(unit)
            }
        }
    }

    // One word of a name: a known name, a name with known endings, or its sound.
    private fun word(part: String): String {
        names[part]?.let { return it }
        // Letters or digits around the Korean (e.g. "B1층") are kept as they are.
        if (!hangul.matches(part)) return hangul.replace(part) { capital(sounds(it.value)) }
        val ending = endings.keys.filter { part.endsWith(it) && part.length > it.length }
            .filter { it.length > 1 || part.length - it.length >= SHORT_ENDING_AFTER }
            .maxByOrNull { it.length }
            ?: return capital(sounds(part))
        return word(part.dropLast(ending.length)) + " " + endings.getValue(ending)
    }

    private fun capital(text: String) = text.replaceFirstChar(Char::uppercaseChar)

    // Revised Romanization of a run of Hangul syllables.
    fun sounds(text: String): String {
        val syllables = text.map { c ->
            if (c in '가'..'힣') (c - '가').let { Triple(it / 588, (it % 588) / 28, it % 28) } else null
        }
        val out = StringBuilder()
        syllables.forEachIndexed { i, s ->
            if (s == null) { out.append(text[i]); return@forEachIndexed }
            val (lead, vowel, _) = s
            val previous = syllables.getOrNull(i - 1)
            out.append(initial(lead, previous?.third ?: 0, previous != null))
            out.append(VOWELS[vowel])
            out.append(final(s.third, syllables.getOrNull(i + 1)?.first))
        }
        return out.toString()
    }

    // The sound of a syllable's first consonant, after the previous syllable's last one.
    private fun initial(lead: Int, before: Int, afterSyllable: Boolean): String {
        if (!afterSyllable) return INITIALS[lead]
        return when {
            // A final consonant moves on to a following silent ㅇ (잠실역 → Jamsillyeok is
            // not used; 광역 → gwangyeok, 독일 → dogil).
            lead == SILENT -> CARRIED[before] ?: ""
            // ㄹ after ㄴ or ㄹ is l (신림 → sillim); after other consonants it is n (종로 → jongno).
            lead == RIEUL && before in setOf(NIEUN, RIEUL_FINAL) -> "l"
            lead == RIEUL && before != 0 -> "n"
            // ㅎ before or after ㄱ, ㄷ, ㅈ makes them aspirated (좋고 → joko).
            before == HIEUT_FINAL && lead in ASPIRATED -> ASPIRATED.getValue(lead)
            else -> INITIALS[lead]
        }
    }

    // The sound of a syllable's last consonant, before the next syllable's first one.
    private fun final(last: Int, next: Int?): String {
        if (last == 0) return ""
        return when {
            next == null -> FINALS[last]
            next == SILENT -> KEPT_BEFORE_VOWEL[last] ?: ""
            next == NIEUN_LEAD || next == MIEUM_LEAD || next == RIEUL -> when {
                last == NIEUN && next == RIEUL -> "l"
                last == RIEUL_FINAL && next == NIEUN_LEAD -> "l"
                FINALS[last] == "k" -> "ng"
                FINALS[last] == "t" -> "n"
                FINALS[last] == "p" -> "m"
                else -> FINALS[last]
            }
            last == HIEUT_FINAL && next in ASPIRATED -> ""
            else -> FINALS[last]
        }
    }

    private val INITIALS = listOf("g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h")
    private val VOWELS = listOf("a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i")
    private val FINALS = listOf("", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "l", "l", "l", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t")
    // Before a silent ㅇ: what stays at the end of the syllable (the rest moves on, see CARRIED).
    private val KEPT_BEFORE_VOWEL = mapOf(3 to "k", 5 to "n", 9 to "l", 10 to "l", 11 to "l", 12 to "l", 13 to "l", 14 to "l", 15 to "l", 18 to "p", 21 to "ng")
    // What moves on to the next syllable's silent ㅇ.
    private val CARRIED = mapOf(
        1 to "g", 2 to "kk", 3 to "s", 4 to "n", 5 to "j", 7 to "d", 8 to "r", 9 to "g", 10 to "m", 11 to "b",
        12 to "s", 13 to "t", 14 to "p", 16 to "m", 17 to "b", 18 to "s", 19 to "s", 20 to "ss", 22 to "j",
        23 to "ch", 24 to "k", 25 to "t", 26 to "p",
    )
    private val ASPIRATED = mapOf(0 to "k", 3 to "t", 12 to "ch")
    private const val SILENT = 11
    private const val RIEUL = 5
    private const val NIEUN_LEAD = 2
    private const val MIEUM_LEAD = 6
    private const val NIEUN = 4
    private const val RIEUL_FINAL = 8
    private const val HIEUT_FINAL = 27
}
