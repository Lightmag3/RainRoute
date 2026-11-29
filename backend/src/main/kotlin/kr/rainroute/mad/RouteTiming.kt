package kr.rainroute.mad

import jakarta.validation.Valid
import java.time.Instant
import java.time.LocalDateTime
import kr.rainroute.radar.domain.RadarForecast

data class TimingRequest(@field:Valid val search: SearchRequest, val arriveBy: LocalDateTime? = null)

data class WaitAdvice(val place: String, val minutes: Int)

data class TimedRoute(
    val departure: LocalDateTime,
    val arrival: LocalDateTime,
    val route: Route,
    val waits: List<WaitAdvice>,
)

data class TimingResult(val routes: List<Route>, val options: List<TimedRoute>, val note: String? = null)

internal object RouteTiming {
    const val stepMinutes = 5
    const val slots = 6

    data class Candidate(
        val departureSlot: Int,
        val elapsedSeconds: Double,
        val journey: Journey,
        val wetMinutes: Double,
        val rainScore: Double,
        val waits: List<WaitAdvice>,
    ) {
        fun cost(avoidance: RainAvoidance): Double = elapsedSeconds / 60 + avoidance.weight * rainScore
    }

    private data class State(
        val wet: Double,
        val score: Double,
        val waits: Map<Int, Int>,
    )

    fun evaluate(journey: Journey, forecast: RadarForecast, base: Instant): List<Candidate> {
        var travel = 0.0
        val legTimes = journey.legs.map { leg -> travel.also { travel += leg.seconds } }
        val exposure = journey.legs.mapIndexed { i, leg ->
            (0..slots).map { delay ->
                if (!leg.exposed) RainExposure(0.0, 0.0, emptyList())
                else forecastExposure(journey.copy(legs = listOf(leg)), forecast,
                    base.plusMillis((legTimes[i] * 1000).toLong()).plusSeconds(delay * stepMinutes * 60L))
            }
        }
        return buildList {
            for (departure in 0..slots) {
                var states = arrayOfNulls<State>(slots + 1)
                states[departure] = State(0.0, 0.0, emptyMap())
                for (i in journey.legs.indices) {
                    val leg = journey.legs[i]
                    val canWait = i < journey.legs.lastIndex && leg.geometry.isNotEmpty() &&
                        (leg.covered || leg.mode == LegMode.INDOOR || leg.mode == LegMode.STATION_WAIT)
                    val next = arrayOfNulls<State>(slots + 1)
                    for (used in departure..slots) {
                        val state = states[used] ?: continue
                        val value = exposure[i][used] ?: continue
                        for (total in used..(if (canWait) slots else used)) {
                            val score = state.score + value.exposureScore
                            val wet = state.wet + value.wetMinutes
                            val previous = next[total]
                            if (previous == null || score < previous.score || (score == previous.score && wet < previous.wet)) {
                                val waits = if (total == used) state.waits else state.waits + (i to (total - used) * stepMinutes)
                                next[total] = State(wet, score, waits)
                            }
                        }
                    }
                    states = next
                }
                for (total in departure..slots) {
                    val state = states[total] ?: continue
                    val elapsed = travel + total * stepMinutes * 60
                    if (base.plusMillis((elapsed * 1000).toLong()).isAfter(forecast.grid.time.plusSeconds(7200))) continue
                    val waits = state.waits.map { (index, minutes) -> WaitAdvice(journey.legs[index].label, minutes) }
                    val legs = journey.legs.flatMapIndexed { index, leg ->
                        val delay = state.waits[index]
                        if (delay == null) listOf(leg) else listOf(leg, RouteLeg(
                            "${leg.label} · Wait under cover", LegMode.STATION_WAIT,
                            delay * 60.0, listOf(leg.geometry.last()), covered = true,
                        ))
                    }
                    add(Candidate(departure, elapsed, journey.copy(legs = legs), state.wet, state.score, waits))
                }
            }
        }
    }
}
