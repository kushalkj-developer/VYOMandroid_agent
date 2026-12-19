package com.example.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

data class WeatherSnapshot(
    val cityDisplay: String,
    val temperatureC: Int,
    val feelsLikeC: Int,
    val highC: Int,
    val lowC: Int,
    val windKmh: Int,
    val conditionText: String,
    val fetchedAtMillis: Long,
) {
    fun toSpokenSummary(): String {
        return "Weather in $cityDisplay: $conditionText, $temperatureC degrees Celsius, " +
            "feels like $feelsLikeC, with a high of $highC and a low of $lowC. " +
            "Wind is $windKmh kilometers per hour."
    }
}

/**
 * Fetches live weather forecasts from Open-Meteo (no API key required)
 * and dispatches standard Android Maps / Share intents.
 */
object WeatherNavigationClient {

    suspend fun fetchWeather(cityQuery: String): Result<WeatherSnapshot> = withContext(Dispatchers.IO) {
        val cleanCity = cityQuery.trim()
        if (cleanCity.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("City name is empty"))
        }
        try {
            val encoded = URLEncoder.encode(cleanCity, "UTF-8")
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"
            val geoJson = JSONObject(httpGet(geoUrl))
            val results = geoJson.optJSONArray("results")
                ?: return@withContext Result.failure(NoSuchElementException("City '$cleanCity' not found"))
            if (results.length() == 0) {
                return@withContext Result.failure(NoSuchElementException("City '$cleanCity' not found"))
            }

            val top = results.getJSONObject(0)
            val lat = top.getDouble("latitude")
            val lon = top.getDouble("longitude")
            val name = top.optString("name", cleanCity)
            val country = top.optString("country_code", "")
            val cityLabel = if (country.isNotBlank()) "$name, $country" else name

            val forecastUrl =
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=auto"
            val weatherJson = JSONObject(httpGet(forecastUrl))
            val current = weatherJson.getJSONObject("current")
            val daily = weatherJson.getJSONObject("daily")

            val temp = current.getDouble("temperature_2m").roundToInt()
            val feels = current.optDouble("apparent_temperature", temp.toDouble()).roundToInt()
            val wind = current.optDouble("wind_speed_10m", 0.0).roundToInt()
            val code = current.optInt("weather_code", 0)
            val high = daily.getJSONArray("temperature_2m_max").optDouble(0, temp.toDouble()).roundToInt()
            val low = daily.getJSONArray("temperature_2m_min").optDouble(0, temp.toDouble()).roundToInt()

            Result.success(
                WeatherSnapshot(
                    cityDisplay = cityLabel,
                    temperatureC = temp,
                    feelsLikeC = feels,
                    highC = high,
                    lowC = low,
                    windKmh = wind,
                    conditionText = wmoCodeToCondition(code),
                    fetchedAtMillis = System.currentTimeMillis(),
                ),
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun launchMapsNavigation(context: Context, destination: String): Boolean {
        val clean = destination.trim()
        if (clean.isEmpty()) return false
        val encoded = Uri.encode(clean)
        val geoUri = Uri.parse("geo:0,0?q=$encoded")
        val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.applicationContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareText(context: Context, title: String, content: String): Boolean {
        val clean = content.trim()
        if (clean.isEmpty()) return false
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, clean)
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.applicationContext.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Weather service returned HTTP $code")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun wmoCodeToCondition(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Light drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Mixed conditions"
    }
}
