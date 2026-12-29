package com.softjuarez.misrutas.network

import android.content.Context
import com.softjuarez.misrutas.data.TrailRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

enum class WeatherRiskLevel(val label: String) {
    FAVORABLE("Condiciones favorables"),
    CAUTION("Precaución en montaña"),
    HIGH_RISK("Riesgo alto en cumbre")
}

data class HourlyWeatherSlot(
    val hourLabel: String, // ej. "14:00"
    val tempC: Double,
    val rainProbPercent: Int,
    val windGustsKmh: Double,
    val uvIndex: Double,
    val weatherCode: Int
)

data class SummitWeatherForecast(
    val routeId: String,
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Int?,
    val fetchedAtMillis: Long,
    val isFromOfflineCache: Boolean,
    val currentTempC: Double,
    val feelsLikeC: Double,
    val humidityPercent: Int,
    val windSpeedKmh: Double,
    val windGustsKmh: Double,
    val weatherCode: Int,
    val maxRainProbNext12h: Int,
    val maxGustsNext12h: Double,
    val maxUvNext12h: Double,
    val upcomingHours: List<HourlyWeatherSlot>
) {
    val conditionLabel: String get() = weatherCodeToSpanish(weatherCode)

    val riskLevel: WeatherRiskLevel
        get() {
            val hasStorm = weatherCode in listOf(95, 96, 99) ||
                upcomingHours.any { it.weatherCode in listOf(95, 96, 99) }
            return when {
                hasStorm || maxGustsNext12h >= 60.0 || feelsLikeC <= -5.0 -> WeatherRiskLevel.HIGH_RISK
                maxRainProbNext12h >= 45 || maxGustsNext12h >= 38.0 || feelsLikeC <= 3.0 || maxUvNext12h >= 8.0 ->
                    WeatherRiskLevel.CAUTION
                else -> WeatherRiskLevel.FAVORABLE
            }
        }

    val mountaineerAdvice: String
        get() = when (riskLevel) {
            WeatherRiskLevel.HIGH_RISK ->
                "Viento fuerte, frío extremo o tormenta eléctrica prevista en altura. Evalúa posponer cumbre y evita crestas expuestas."
            WeatherRiskLevel.CAUTION ->
                "Lleva cortavientos/impermeable, capas térmicas y protector solar (UV máx. ${maxUvNext12h.roundToInt()})."
            WeatherRiskLevel.FAVORABLE ->
                "Buena ventana climática para senderismo. Mantén hidratación y revisa cambios locales en montaña."
        }

    companion object {
        fun weatherCodeToSpanish(code: Int): String = when (code) {
            0 -> "Despejado"
            1 -> "Mayormente despejado"
            2 -> "Parcialmente nublado"
            3 -> "Nublado"
            45, 48 -> "Neblina / Niebla"
            51, 53, 55 -> "Llovizna"
            56, 57 -> "Llovizna helada"
            61, 63 -> "Lluvia"
            65 -> "Lluvia fuerte"
            66, 67 -> "Lluvia helada"
            71, 73, 75, 77 -> "Nieve en cumbre"
            80, 81, 82 -> "Chubascos"
            85, 86 -> "Nevadas intensas"
            95 -> "Tormenta eléctrica"
            96, 99 -> "Tormenta con granizo"
            else -> "Clima variable"
        }
    }
}

/**
 * Servicio de Clima de Cumbre 100% gratuito y sin API key usando Open-Meteo,
 * ajustado a la altitud real del punto más alto del sendero y con caché offline local.
 */
class MountainWeatherService(private val context: Context) {

    private val cacheDir: File by lazy {
        File(context.filesDir, "weather_cache").apply { if (!exists()) mkdirs() }
    }

    suspend fun loadCachedForecast(routeId: String): SummitWeatherForecast? = withContext(Dispatchers.IO) {
        val file = File(cacheDir, "${sanitizeId(routeId)}.json")
        if (!file.exists()) return@withContext null
        runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            parseCachedJson(obj).copy(isFromOfflineCache = true)
        }.getOrNull()
    }

    suspend fun fetchSummitForecast(route: TrailRoute): Result<SummitWeatherForecast> = withContext(Dispatchers.IO) {
        val peakPoint = route.points.maxByOrNull { it.altitudeMeters ?: Double.NEGATIVE_INFINITY }
            ?: route.points.firstOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Ruta sin coordenadas"))

        val lat = peakPoint.latitude
        val lon = peakPoint.longitude
        val elev = peakPoint.altitudeMeters?.roundToInt()

        val remoteResult = runCatching {
            val elevParam = if (elev != null) "&elevation=$elev" else ""
            val urlStr = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=%.5f&longitude=%.5f%s" +
                    "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,wind_gusts_10m,weather_code" +
                    "&hourly=temperature_2m,precipitation_probability,wind_gusts_10m,uv_index,weather_code" +
                    "&forecast_days=2&timezone=auto",
                lat,
                lon,
                elevParam
            )

            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "com.softjuarez.misrutas/1.0 (Android; Senderismo Mexico)")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                    error("Open-Meteo respondió HTTP ${conn.responseCode}")
                }
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = JSONObject(raw)
                val forecast = parseOpenMeteoResponse(
                    routeId = route.id,
                    lat = lat,
                    lon = lon,
                    requestedElev = elev,
                    root = root
                )
                saveToCache(forecast)
                forecast
            } finally {
                conn.disconnect()
            }
        }

        if (remoteResult.isSuccess) {
            remoteResult
        } else {
            val cached = loadCachedForecast(route.id)
            if (cached != null) Result.success(cached) else remoteResult
        }
    }

    private fun parseOpenMeteoResponse(
        routeId: String,
        lat: Double,
        lon: Double,
        requestedElev: Int?,
        root: JSONObject
    ): SummitWeatherForecast {
        val current = root.getJSONObject("current")
        val currentTimeIso = current.optString("time", "")
        val resolvedElev = if (root.has("elevation") && !root.isNull("elevation")) {
            root.optDouble("elevation").roundToInt()
        } else {
            requestedElev
        }

        val hourly = root.optJSONObject("hourly")
        val times = hourly?.optJSONArray("time") ?: JSONArray()
        val temps = hourly?.optJSONArray("temperature_2m") ?: JSONArray()
        val rains = hourly?.optJSONArray("precipitation_probability") ?: JSONArray()
        val gusts = hourly?.optJSONArray("wind_gusts_10m") ?: JSONArray()
        val uvs = hourly?.optJSONArray("uv_index") ?: JSONArray()
        val codes = hourly?.optJSONArray("weather_code") ?: JSONArray()

        // Encuentra el índice horario actual para proyectar las próximas 12 horas
        val currentHourPrefix = currentTimeIso.take(13) // "YYYY-MM-DDTHH"
        var startIdx = 0
        for (i in 0 until times.length()) {
            if (times.optString(i).startsWith(currentHourPrefix)) {
                startIdx = i
                break
            }
        }

        var maxRain = 0
        var maxGust = current.optDouble("wind_gusts_10m", 0.0)
        var maxUv = 0.0
        val slots = mutableListOf<HourlyWeatherSlot>()

        val endIdx = (startIdx + 12).coerceAtMost(times.length() - 1)
        for (i in startIdx..endIdx) {
            val rain = rains.optInt(i, 0)
            val gust = gusts.optDouble(i, 0.0)
            val uv = uvs.optDouble(i, 0.0)
            if (rain > maxRain) maxRain = rain
            if (gust > maxGust) maxGust = gust
            if (uv > maxUv) maxUv = uv

            if ((i - startIdx) % 2 == 0 && slots.size < 6) {
                val timeStr = times.optString(i, "")
                val hhmm = timeStr.substringAfter('T', timeStr).take(5)
                slots.add(
                    HourlyWeatherSlot(
                        hourLabel = hhmm,
                        tempC = temps.optDouble(i, 0.0),
                        rainProbPercent = rain,
                        windGustsKmh = gust,
                        uvIndex = uv,
                        weatherCode = codes.optInt(i, 0)
                    )
                )
            }
        }

        return SummitWeatherForecast(
            routeId = routeId,
            latitude = lat,
            longitude = lon,
            elevationMeters = resolvedElev,
            fetchedAtMillis = System.currentTimeMillis(),
            isFromOfflineCache = false,
            currentTempC = current.optDouble("temperature_2m", 0.0),
            feelsLikeC = current.optDouble("apparent_temperature", 0.0),
            humidityPercent = current.optInt("relative_humidity_2m", 0),
            windSpeedKmh = current.optDouble("wind_speed_10m", 0.0),
            windGustsKmh = current.optDouble("wind_gusts_10m", 0.0),
            weatherCode = current.optInt("weather_code", 0),
            maxRainProbNext12h = maxRain,
            maxGustsNext12h = maxGust,
            maxUvNext12h = maxUv,
            upcomingHours = slots
        )
    }

    private fun saveToCache(forecast: SummitWeatherForecast) {
        val slotsArray = JSONArray()
        forecast.upcomingHours.forEach { s ->
            slotsArray.put(
                JSONObject().apply {
                    put("hour", s.hourLabel)
                    put("temp", s.tempC)
                    put("rain", s.rainProbPercent)
                    put("gust", s.windGustsKmh)
                    put("uv", s.uvIndex)
                    put("code", s.weatherCode)
                }
            )
        }
        val obj = JSONObject().apply {
            put("routeId", forecast.routeId)
            put("lat", forecast.latitude)
            put("lon", forecast.longitude)
            if (forecast.elevationMeters != null) put("elev", forecast.elevationMeters)
            put("fetchedAt", forecast.fetchedAtMillis)
            put("temp", forecast.currentTempC)
            put("feels", forecast.feelsLikeC)
            put("hum", forecast.humidityPercent)
            put("wind", forecast.windSpeedKmh)
            put("gust", forecast.windGustsKmh)
            put("code", forecast.weatherCode)
            put("maxRain", forecast.maxRainProbNext12h)
            put("maxGust", forecast.maxGustsNext12h)
            put("maxUv", forecast.maxUvNext12h)
            put("slots", slotsArray)
        }
        File(cacheDir, "${sanitizeId(forecast.routeId)}.json").writeText(obj.toString(), Charsets.UTF_8)
    }

    private fun parseCachedJson(obj: JSONObject): SummitWeatherForecast {
        val slotsJson = obj.optJSONArray("slots") ?: JSONArray()
        val slots = buildList {
            for (i in 0 until slotsJson.length()) {
                val s = slotsJson.getJSONObject(i)
                add(
                    HourlyWeatherSlot(
                        hourLabel = s.optString("hour", ""),
                        tempC = s.optDouble("temp", 0.0),
                        rainProbPercent = s.optInt("rain", 0),
                        windGustsKmh = s.optDouble("gust", 0.0),
                        uvIndex = s.optDouble("uv", 0.0),
                        weatherCode = s.optInt("code", 0)
                    )
                )
            }
        }
        return SummitWeatherForecast(
            routeId = obj.optString("routeId"),
            latitude = obj.optDouble("lat"),
            longitude = obj.optDouble("lon"),
            elevationMeters = if (obj.has("elev") && !obj.isNull("elev")) obj.optInt("elev") else null,
            fetchedAtMillis = obj.optLong("fetchedAt", System.currentTimeMillis()),
            isFromOfflineCache = true,
            currentTempC = obj.optDouble("temp"),
            feelsLikeC = obj.optDouble("feels"),
            humidityPercent = obj.optInt("hum"),
            windSpeedKmh = obj.optDouble("wind"),
            windGustsKmh = obj.optDouble("gust"),
            weatherCode = obj.optInt("code"),
            maxRainProbNext12h = obj.optInt("maxRain"),
            maxGustsNext12h = obj.optDouble("maxGust"),
            maxUvNext12h = obj.optDouble("maxUv"),
            upcomingHours = slots
        )
    }

    private fun sanitizeId(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9_-]+"), "_").ifBlank { "route" }
}
