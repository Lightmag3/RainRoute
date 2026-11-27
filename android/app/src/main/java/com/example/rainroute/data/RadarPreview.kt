package com.example.rainroute.data

import java.time.Instant
import org.json.JSONException
import org.json.JSONObject

internal data class RadarPreview(
    val observedAt: Instant,
    val replay: Boolean,
    val replayAvailable: Boolean,
    val width: Int,
    val height: Int,
    val cells: String,
    val validAt: Instant,
    val leadMinutes: Int,
    val rainSource: String,
) {
    companion object {
        fun parse(json: JSONObject): RadarPreview {
            val width = json.getInt("width")
            val height = json.getInt("height")
            val cells = json.getString("cells")
            if (width !in 1..160 || height !in 1..160 ||
                cells.length != width * height || cells.any { it !in '0'..'4' }
            ) {
                throw JSONException("Invalid radar grid")
            }
            return RadarPreview(
                Instant.parse(json.getString("observed_at")),
                json.getBoolean("replay"),
                json.getBoolean("replay_available"),
                width,
                height,
                cells,
                Instant.parse(json.getString("valid_at")),
                json.getInt("lead_minutes"),
                json.getString("rain_source")
            )
        }
    }
}
