package kr.rainroute.mad

import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/mad")
class MadController(private val service: MadRouteService) {
    @GetMapping("/places")
    fun places(@RequestParam q: String): Map<String, List<PlaceSuggestion>> =
        mapOf("places" to service.suggest(q))

    @PostMapping("/routes")
    fun routes(@Valid @RequestBody request: SearchRequest): Map<String, List<Route>> =
        mapOf("routes" to service.routes(request))

    @PostMapping("/timing")
    fun timing(@Valid @RequestBody request: TimingRequest): TimingResult = service.timing(request)

    @PostMapping("/exposure")
    fun exposure(@Valid @RequestBody request: SavedExposureRequest): SavedExposure = service.savedExposure(request)
}
