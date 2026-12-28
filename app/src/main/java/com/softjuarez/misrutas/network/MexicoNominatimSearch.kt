package com.softjuarez.misrutas.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class MexicoPlaceResult(
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val suggestedZoom: Double = 13.5
)

/**
 * Buscador de lugares exclusivamente dentro de México usando Nominatim (OpenStreetMap),
 * 100% gratuito y open-source, con respaldo local de parques y montañas populares.
 */
object MexicoNominatimSearch {

    val quickMexicoSpots: List<MexicoPlaceResult> = listOf(
        MexicoPlaceResult("Pico de Orizaba (Citlaltépetl)", "Veracruz / Puebla · 5,636 m", 19.0303, -97.2683, 12.5),
        MexicoPlaceResult("Nevado de Toluca", "Estado de México · 4,680 m", 19.1083, -99.7611, 13.0),
        MexicoPlaceResult("Iztaccíhuatl – La Joya", "Edo. de México / Puebla", 19.1342, -98.6476, 13.2),
        MexicoPlaceResult("Parque Ecológico Chipinque", "San Pedro Garza García, Nuevo León", 25.6194, -100.3602, 14.0),
        MexicoPlaceResult("Cerro del Tepozteco", "Tepoztlán, Morelos", 18.9921, -99.1014, 14.5),
        MexicoPlaceResult("Sierra Gorda", "Querétaro · Reserva de la Biosfera", 21.2167, -99.4667, 11.5),
        MexicoPlaceResult("Barrancas del Cobre", "Sierra Tarahumara, Chihuahua", 27.5150, -107.7689, 11.5),
        MexicoPlaceResult("Ajusco – Pico del Águila", "Tlalpan, Ciudad de México", 19.2072, -99.2581, 13.5),
        MexicoPlaceResult("La Malinche (Matlalcuéyetl)", "Tlaxcala / Puebla", 19.2314, -98.0319, 12.8),
        MexicoPlaceResult("Sierra Norte (Pueblos Mancomunados)", "Oaxaca", 17.1318, -96.4846, 12.5)
    )

    suspend fun searchInMexico(query: String): List<MexicoPlaceResult> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext quickMexicoSpots.take(6)

        val localMatches = quickMexicoSpots.filter {
            it.title.contains(clean, ignoreCase = true) || it.subtitle.contains(clean, ignoreCase = true)
        }

        val remoteResults = runCatching {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val endpoint = "https://nominatim.openstreetmap.org/search" +
                "?q=$encoded&countrycodes=mx&format=jsonv2&limit=7&addressdetails=1"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("User-Agent", "com.softjuarez.misrutas/1.0 (Senderismo Mexico)")
                setRequestProperty("Accept-Language", "es-MX,es;q=0.9")
            }

            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching emptyList()
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                        val lon = obj.optString("lon").toDoubleOrNull() ?: continue
                        val displayName = obj.optString("display_name")
                        val parts = displayName.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                        val title = obj.optString("name").ifBlank { parts.firstOrNull() ?: clean }
                        val subtitle = parts.drop(1).take(3).joinToString(", ")
                        add(
                            MexicoPlaceResult(
                                title = title,
                                subtitle = subtitle.ifBlank { "México" },
                                latitude = lat,
                                longitude = lon,
                                suggestedZoom = 13.5
                            )
                        )
                    }
                }
            } finally {
                conn.disconnect()
            }
        }.getOrElse { emptyList() }

        (localMatches + remoteResults).distinctBy { "${it.title}_${it.latitude.toInt()}_${it.longitude.toInt()}" }
    }
}
