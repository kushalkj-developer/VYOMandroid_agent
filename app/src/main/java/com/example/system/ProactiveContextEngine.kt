package com.example.system

import android.content.Context
import org.json.JSONObject
import java.util.Locale

data class ProactiveContextSnapshot(
    val weather: WeatherSnapshot? = null,
    val cachedBriefing: String = "",
    val commuteDestination: String = "",
    val commuteStatus: String = "",
    val lastSyncMillis: Long = 0L,
)

object ProactiveCommuteHelper {
    fun buildCommuteStatus(
        destination: String,
        weather: WeatherSnapshot?,
    ): String {
        val cleanDest = destination.trim()
        if (cleanDest.isEmpty()) {
            return if (weather != null) {
                "Local conditions in ${weather.cityDisplay}: ${weather.conditionText}, ${weather.temperatureC}°C. Set a commute target for route readiness."
            } else {
                "No commute destination set. Add a daily target for instant travel readiness."
            }
        }
        val condLower = weather?.conditionText?.lowercase(Locale.US).orEmpty()
        val advisory = when {
            weather == null -> "Maps handoff armed"
            "thunder" in condLower || "storm" in condLower -> "Storm alert — allow extra travel buffer"
            "snow" in condLower || "sleet" in condLower || "hail" in condLower -> "Snow/ice possible — allow extra time"
            "rain" in condLower || "drizzle" in condLower || "shower" in condLower -> "Wet roads (${weather.conditionText})"
            "fog" in condLower || "mist" in condLower -> "Reduced visibility (${weather.conditionText})"
            weather.windKmh >= 40 -> "Gusty crosswinds (${weather.windKmh} km/h)"
            else -> "Clear conditions (${weather.conditionText}, ${weather.temperatureC}°C)"
        }
        return "Route ready to $cleanDest · $advisory"
    }

    fun isSnapshotFresh(lastSyncMillis: Long, nowMillis: Long = System.currentTimeMillis(), maxAgeMillis: Long = 30 * 60 * 1000L): Boolean {
        if (lastSyncMillis <= 0L) return false
        return (nowMillis - lastSyncMillis) in 0L..maxAgeMillis
    }
}

object ProactiveContextCodec {
    fun encode(snapshot: ProactiveContextSnapshot): String {
        val obj = JSONObject().apply {
            put("cachedBriefing", snapshot.cachedBriefing)
            put("commuteDestination", snapshot.commuteDestination)
            put("commuteStatus", snapshot.commuteStatus)
            put("lastSyncMillis", snapshot.lastSyncMillis)
            snapshot.weather?.let { w ->
                put(
                    "weather",
                    JSONObject().apply {
                        put("cityDisplay", w.cityDisplay)
                        put("temperatureC", w.temperatureC)
                        put("feelsLikeC", w.feelsLikeC)
                        put("highC", w.highC)
                        put("lowC", w.lowC)
                        put("windKmh", w.windKmh)
                        put("conditionText", w.conditionText)
                        put("fetchedAtMillis", w.fetchedAtMillis)
                    },
                )
            }
        }
        return obj.toString()
    }

    fun decode(raw: String): ProactiveContextSnapshot? {
        if (raw.isBlank()) return null
        return try {
            val obj = JSONObject(raw)
            val wObj = obj.optJSONObject("weather")
            val weather = if (wObj != null) {
                WeatherSnapshot(
                    cityDisplay = wObj.optString("cityDisplay", ""),
                    temperatureC = wObj.optInt("temperatureC", 0),
                    feelsLikeC = wObj.optInt("feelsLikeC", 0),
                    highC = wObj.optInt("highC", 0),
                    lowC = wObj.optInt("lowC", 0),
                    windKmh = wObj.optInt("windKmh", 0),
                    conditionText = wObj.optString("conditionText", "Clear"),
                    fetchedAtMillis = wObj.optLong("fetchedAtMillis", 0L),
                ).takeIf { it.cityDisplay.isNotBlank() }
            } else {
                null
            }
            ProactiveContextSnapshot(
                weather = weather,
                cachedBriefing = obj.optString("cachedBriefing", ""),
                commuteDestination = obj.optString("commuteDestination", ""),
                commuteStatus = obj.optString("commuteStatus", ""),
                lastSyncMillis = obj.optLong("lastSyncMillis", 0L),
            )
        } catch (_: Exception) {
            null
        }
    }
}

class ProactiveContextStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ProactiveContextSnapshot {
        val raw = prefs.getString(KEY_SNAPSHOT, null).orEmpty()
        return ProactiveContextCodec.decode(raw) ?: ProactiveContextSnapshot()
    }

    fun save(snapshot: ProactiveContextSnapshot) {
        prefs.edit().putString(KEY_SNAPSHOT, ProactiveContextCodec.encode(snapshot)).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_SNAPSHOT).apply()
    }

    companion object {
        private const val PREFS_NAME = "zio_proactive_context"
        private const val KEY_SNAPSHOT = "snapshot_json"
    }
}
