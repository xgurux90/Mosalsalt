package app.mosalsalat.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/** Current weather for the TV screensaver, from Open-Meteo (free, no key; only the city's coordinates are sent). */
object Weather {
    data class Now(val celsius: Int, val code: Int) {
        /** A symbol for the WMO weather code. */
        val symbol: String get() = when (code) {
            0 -> "☀"
            1, 2 -> "🌤"
            3 -> "☁"
            45, 48 -> "🌫"
            in 51..67, in 80..82 -> "🌧"
            in 71..77, 85, 86 -> "❄"
            in 95..99 -> "⛈"
            else -> "🌡"
        }
    }

    /** Null when there is no connection or the answer can't be read. */
    fun fetch(http: OkHttpClient, lat: Double, lon: Double): Now? = runCatching {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code"
        http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            parse(resp.body?.string().orEmpty())
        }
    }.getOrNull()

    fun parse(json: String): Now? = runCatching {
        val current = Json.parseToJsonElement(json).jsonObject["current"]!!.jsonObject
        Now(
            Math.round(current["temperature_2m"]!!.jsonPrimitive.double).toInt(),
            current["weather_code"]!!.jsonPrimitive.int,
        )
    }.getOrNull()
}
