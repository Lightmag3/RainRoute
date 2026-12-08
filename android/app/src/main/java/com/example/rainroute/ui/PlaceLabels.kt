package com.example.rainroute.ui

import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.RouteSegment
import com.example.rainroute.data.SegmentType
import com.example.rainroute.data.rain.Point

// Display only. The search form, repository and saved-route JSON keep Kakao's original strings.
internal object PlaceLabels {
    private val hangul = Regex("[가-힣]+")

    // Seoul Metro's station-by-line directory (OA-15442). A small number of interchanges
    // have different official spellings on different lines, so keep the line in the key.
    private val stations by lazy {
        val resource = checkNotNull(javaClass.getResourceAsStream("/seoul-stations.tsv")) {
            "Missing bundled Seoul Metro station directory"
        }
        resource.bufferedReader().useLines { rows ->
            rows.map { it.split('\t') }.groupBy({ it[0] }, { it[1] to it[2] })
                .mapValues { (_, entries) -> entries.toMap() }
        }
    }

    private val namedLines = mapOf(
        "경강선" to "Gyeonggang Line", "경의선" to "Gyeongui–Jungang Line",
        "경춘선" to "Gyeongchun Line", "공항철도" to "Airport Railroad",
        "김포도시철도" to "Gimpo Goldline", "서해선" to "Seohae Line",
        "수인분당선" to "Suin–Bundang Line", "신림선" to "Sillim Line",
        "신분당선" to "Shinbundang Line", "용인경전철" to "EverLine",
        "우이신설경전철" to "Ui–Sinseol Line", "의정부경전철" to "U Line",
        "인천2호선" to "Incheon Line 2", "인천선" to "Incheon Line 1", "GTX-A" to "GTX-A"
    )
    private val lineAliases = mapOf(
        "경의중앙선" to "경의선", "우이신설선" to "우이신설경전철",
        "인천1호선" to "인천선", "김포골드라인" to "김포도시철도", "에버라인" to "용인경전철"
    )
    private val line = "(?:[0-9]{1,2}호선|${(namedLines.keys + lineAliases.keys).joinToString("|", transform = Regex::escape)})"
    private val stationPattern = """([가-힣A-Za-z0-9·.]+역)(?:\s*($line)|\s*\(($line)\))?(?:\s*(\d+)번\s*출구)?"""
    private val station = Regex(stationPattern)
    private val transitLine = Regex(line)
    private val busNumber = Regex("""(?:(?:간선|지선|광역|순환|좌석|일반|Bus)\s+)?([A-Za-z]?\d+(?:-\d+)?)""")
    // A station may carry a second name in brackets, e.g. "잠실(송파구청)".
    private val busStops = Regex("""[^()]*\(([^()>]+)\s*>\s*([^()>]+)\)""")
    private val subwayStops = Regex("""($line)\s*\(([^()>]+(?:\([^()]*\))?)\s*>\s*([^()>]+(?:\([^()]*\))?)\)""")

    private fun lineKey(raw: String) = raw.removeSuffix("호선").toIntOrNull()
        ?.let { it.toString().padStart(2, '0') + "호선" } ?: lineAliases.getOrDefault(raw, raw)

    private fun lineName(key: String) = namedLines[key] ?: "Line ${key.removeSuffix("호선").toInt()}"

    private fun stationLabel(raw: String): String? {
        val match = station.matchEntire(raw) ?: return null
        val (stop, trailingLine, parenthesizedLine, exit) = match.destructured
        val key = lineKey(trailingLine.ifEmpty { parenthesizedLine })
        // "서울역" is itself the directory key; most others have no 역 suffix.
        val base = stop.removeSuffix("역")
        val options = stations[stop] ?: stations[base]
        val official = if (key.isEmpty()) options?.values?.firstOrNull() else options?.get(key)
        // A name ending in 역 is not necessarily a station (e.g. 무역, "trade").
        if (official == null && key.isEmpty() && exit.isEmpty()) return null
        val english = official ?: Romanizer.place(base)
        return buildString {
            append(english)
            if (!english.endsWith(" Station", ignoreCase = true)) append(" Station")
            if (key.isNotEmpty()) append(" (${lineName(key)})")
            if (exit.isNotEmpty()) append(", Exit $exit")
        }
    }

    fun name(raw: String): String {
        if (!hangul.containsMatchIn(raw)) return raw
        return stationLabel(raw.trim()) ?: Romanizer.place(raw)
    }

    // A Kakao address in English, e.g. "Seoul Dongjak-gu Heukseok-ro 84".
    fun address(raw: String): String = Romanizer.address(raw)

    fun stop(text: String, point: Point?): String = if (point == null) text else name(text)

    fun journey(request: SearchRequest): String =
        "${stop(request.origin, request.originPoint)} → ${stop(request.destination, request.destinationPoint)}"

    // Kakao's ride guidance often starts with the service, e.g. "4호선 (서울역 > 사당)".
    // Only use a recognized prefix; arbitrary provider guidance is not a service name.
    // The subway line a ride is on, as a key of subwayLineColors ("02호선", "경의선", ...).
    fun subwayLine(segment: RouteSegment): String? {
        if (segment.type != SegmentType.SUBWAY) return null
        return segment.description.substringBefore('(').trim().takeIf(transitLine::matches)?.let(::lineKey)
    }

    fun service(segment: RouteSegment): String? {
        val prefix = segment.description.substringBefore('(').trim()
        return when (segment.type) {
            SegmentType.SUBWAY -> prefix.takeIf(transitLine::matches)?.let { lineName(lineKey(it)) }
            SegmentType.BUS -> busNumber.matchEntire(prefix)?.let { "Bus ${it.groupValues[1]}" }
            else -> null
        }
    }

    fun stepGuidance(segment: RouteSegment, request: SearchRequest): String {
        if (segment.type == SegmentType.SUBWAY) subwayStops.matchEntire(segment.description.trim())?.let {
            val key = lineKey(it.groupValues[1])
            fun station(raw: String): String {
                val stop = raw.substringBefore('(').trim()
                return (stations[stop] ?: stations[stop.removeSuffix("역")])?.get(key) ?: Romanizer.place(stop)
            }
            return "${station(it.groupValues[2])} → ${station(it.groupValues[3])}"
        }
        if (segment.type == SegmentType.BUS) busStops.matchEntire(segment.description.trim())?.let {
            // Kakao joins two names of one stop with a dot ("봉천사거리.봉천중앙시장").
            fun stop(raw: String) = raw.split('.').filter(String::isNotBlank).joinToString(" / ") { Romanizer.place(it.trim()) }
            return "${stop(it.groupValues[1])} → ${stop(it.groupValues[2])}"
        }
        return guidance(segment.description, request)
    }

    // Match only identifiable place spans, not the provider's prose or a business whose
    // name merely begins with a station name. Korean postpositions are not part of a name.
    fun guidance(text: String, request: SearchRequest): String {
        if (!hangul.containsMatchIn(text)) return text
        val endpoints = listOf(request.origin to request.originPoint, request.destination to request.destinationPoint)
            .filter { it.first.isNotBlank() && hangul.containsMatchIn(it.first) }
            .sortedByDescending { it.first.length }.toMap()
        val choices = (endpoints.keys.filterNot(station::matches).map(Regex::escape) + stationPattern + line).joinToString("|")
        val spans = Regex("""(?<![\p{L}\p{N}])(?:$choices)(?=$|[^\p{L}\p{N}]|(?:에서|까지|으로|방면|행|로|에)(?![가-힣]))""")
        return spans.replace(text) { match ->
            val raw = match.value
            when {
                raw in endpoints -> if (endpoints[raw] == null) raw else name(raw)
                transitLine.matches(raw) -> lineName(lineKey(raw))
                else -> stationLabel(raw) ?: raw
            }
        }
    }
}
