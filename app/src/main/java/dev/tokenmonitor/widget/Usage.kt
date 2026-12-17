package dev.tokenmonitor.widget

import org.json.JSONObject
import org.json.JSONException

internal data class Usage(val today: Long, val month: Long) {
    companion object {
        fun parse(json: String): Usage {
            val periods = try {
                JSONObject(json).getJSONObject("periods")
            } catch (e: JSONException) {
                throw IllegalArgumentException("Missing periods", e)
            }
            return fromPeriods(periods)
        }

        fun fromPeriods(periods: JSONObject?): Usage {
            fun count(period: String) = requireNotNull(periods?.optJSONObject(period).count("totalTokens")) {
                "Invalid totalTokens for $period"
            }
            return Usage(count("today"), count("month"))
        }
    }
}
