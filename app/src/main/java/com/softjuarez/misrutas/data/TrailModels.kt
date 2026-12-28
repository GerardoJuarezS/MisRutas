package com.softjuarez.misrutas.data

import java.util.Locale
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class TrackPoint(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

enum class WaypointType(val label: String) {
    MIRADOR("Mirador"),
    AGUA("Agua"),
    CAMPAMENTO("Campamento"),
    PELIGRO("Precaución"),
    CUMBRE("Cumbre"),
    ESTACIONAMIENTO("Inicio / Parking"),
    NOTA("Referencia")
}

data class TrailWaypoint(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val latitude: Double,
    val longitude: Double,
    val type: WaypointType = WaypointType.NOTA
)

enum class TrailDifficulty(val label: String, val subtitle: String) {
    FACIL("Fácil", "Sendero accesible, poco desnivel"),
    MODERADA("Moderada", "Requiere condición física básica"),
    DIFICIL("Difícil", "Desnivel fuerte o terreno técnico"),
    EXPERTA("Experta", "Alta montaña o ruta muy exigente")
}

enum class RouteOrigin(val label: String) {
    GPS_RECORDED("Grabada GPS"),
    MANUAL_DRAWN("Trazada en mapa"),
    GPX_IMPORTED("Importada GPX"),
    MEXICO_CATALOG("Guía México")
}

/**
 * Marcador calculado exactamente cada 1 km (o punto meta si la ruta mide menos de 1 km).
 */
data class KilometerMilestone(
    val kmNumber: Int, // 1, 2, 3... (0 cuando es ruta < 1 km y se marca la meta)
    val distanceMeters: Double,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
    val progressFraction: Float, // 0f..1f sobre la distancia total
    val label: String = if (kmNumber > 0) "Km $kmNumber" else "Meta"
)

/**
 * Foto o video adjuntado por el usuario en un marcador de cada 1 km.
 */
data class MilestoneMedia(
    val kmNumber: Int,
    val mediaPath: String,
    val isVideo: Boolean,
    val caption: String = ""
)

data class TrailRoute(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val stateMexico: String,
    val difficulty: TrailDifficulty = TrailDifficulty.MODERADA,
    val origin: RouteOrigin = RouteOrigin.GPS_RECORDED,
    val notes: String = "",
    val points: List<TrackPoint> = emptyList(),
    val waypoints: List<TrailWaypoint> = emptyList(),
    val milestoneMedia: List<MilestoneMedia> = emptyList(),
    val distanceMeters: Double = GeoMath.totalDistanceMeters(points),
    val elevationGainMeters: Double = GeoMath.elevationGainMeters(points),
    val elevationLossMeters: Double = GeoMath.elevationLossMeters(points),
    val maxAltitudeMeters: Double? = points.mapNotNull { it.altitudeMeters }.maxOrNull(),
    val minAltitudeMeters: Double? = points.mapNotNull { it.altitudeMeters }.minOrNull(),
    val durationMillis: Long = 0L,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val bestSeason: String = "",
    val tips: String = ""
)

enum class RouteAvatar(
    val id: String,
    val label: String,
    val subtitle: String
) {
    HIKER("hiker", "Monito", "Senderista caminando"),
    CYCLIST("cyclist", "Bicicleta", "Ciclista de montaña");

    companion object {
        fun fromId(id: String?): RouteAvatar = entries.firstOrNull { it.id == id } ?: HIKER
    }
}

enum class MapLayerType(
    val id: String,
    val title: String,
    val subtitle: String,
    val attribution: String
) {
    SATELLITE(
        id = "satellite",
        title = "Vista Satelital",
        subtitle = "Imágenes reales de satélite · Esri World Imagery",
        attribution = "© Esri, Maxar, Earthstar Geographics"
    ),
    OPEN_TOPO_MAP(
        id = "opentopomap",
        title = "Topográfico (Montaña)",
        subtitle = "Curvas de nivel y relieve · OpenTopoMap",
        attribution = "© OpenStreetMap · OpenTopoMap (CC-BY-SA)"
    ),
    OSM_STANDARD(
        id = "osm_standard",
        title = "Estándar (OSM)",
        subtitle = "Caminos, pueblos y accesos · OpenStreetMap",
        attribution = "© Colaboradores de OpenStreetMap (ODbL)"
    ),
    CYCLOSM_TRAILS(
        id = "cyclosm",
        title = "Senderos y Brechas",
        subtitle = "Alto contraste en veredas · CyclOSM",
        attribution = "© OpenStreetMap · CyclOSM (CC-BY-SA)"
    );

    companion object {
        fun fromId(id: String?): MapLayerType = entries.firstOrNull { it.id == id } ?: OPEN_TOPO_MAP
    }
}

val MEXICAN_STATES: List<String> = listOf(
    "Aguascalientes",
    "Baja California",
    "Baja California Sur",
    "Campeche",
    "Chiapas",
    "Chihuahua",
    "Ciudad de México",
    "Coahuila",
    "Colima",
    "Durango",
    "Estado de México",
    "Guanajuato",
    "Guerrero",
    "Hidalgo",
    "Jalisco",
    "Michoacán",
    "Morelos",
    "Nayarit",
    "Nuevo León",
    "Oaxaca",
    "Puebla",
    "Querétaro",
    "Quintana Roo",
    "San Luis Potosí",
    "Sinaloa",
    "Sonora",
    "Tabasco",
    "Tamaulipas",
    "Tlaxcala",
    "Veracruz",
    "Yucatán",
    "Zacatecas"
)

object MexicoBounds {
    const val CENTER_LAT = 23.6345
    const val CENTER_LON = -102.5528
    const val DEFAULT_ZOOM = 5.6
    const val NORTH = 33.2
    const val SOUTH = 14.2
    const val WEST = -118.8
    const val EAST = -86.4
}

object GeoMath {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    fun totalDistanceMeters(points: List<TrackPoint>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 1 until points.size) {
            total += distanceMeters(
                points[i - 1].latitude,
                points[i - 1].longitude,
                points[i].latitude,
                points[i].longitude
            )
        }
        return total
    }

    fun elevationGainMeters(points: List<TrackPoint>): Double {
        val altitudes = points.mapNotNull { it.altitudeMeters }
        if (altitudes.size < 2) return 0.0
        var gain = 0.0
        for (i in 1 until altitudes.size) {
            val delta = altitudes[i] - altitudes[i - 1]
            // Umbral mínimo de 2 m para filtrar ruido del GPS vertical
            if (delta > 2.0) gain += delta
        }
        return gain
    }

    fun elevationLossMeters(points: List<TrackPoint>): Double {
        val altitudes = points.mapNotNull { it.altitudeMeters }
        if (altitudes.size < 2) return 0.0
        var loss = 0.0
        for (i in 1 until altitudes.size) {
            val delta = altitudes[i - 1] - altitudes[i]
            if (delta > 2.0) loss += delta
        }
        return loss
    }

    fun formatDistance(meters: Double): String {
        return if (meters < 1000.0) {
            "${meters.toInt()} m"
        } else {
            String.format(Locale.US, "%.2f km", meters / 1000.0)
        }
    }

    fun formatAltitude(meters: Double?): String {
        if (meters == null) return "—"
        return "${meters.toInt()} m"
    }

    fun formatElevationGain(meters: Double): String {
        return "+${meters.toInt()} m"
    }

    fun formatDuration(millis: Long): String {
        if (millis <= 0L) return "00:00"
        val totalSeconds = millis / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatSpeedKmh(distanceMeters: Double, durationMillis: Long): String {
        if (durationMillis < 5_000L || distanceMeters < 10.0) return "0.0 km/h"
        val hours = durationMillis / 3_600_000.0
        val kmh = (distanceMeters / 1000.0) / hours
        return String.format(Locale.US, "%.1f km/h", kmh.coerceAtMost(99.9))
    }

    /**
     * Calcula los puntos exactos cada 1 km (1,000 m) interpolando sobre el trazo del sendero.
     * Si el sendero mide menos de 1 km, devuelve un único marcador en el punto final para
     * permitir adjuntar foto/video igualmente.
     */
    fun computeKilometerMilestones(points: List<TrackPoint>): List<KilometerMilestone> {
        if (points.size < 2) return emptyList()
        val totalDistance = totalDistanceMeters(points)
        if (totalDistance <= 1.0) return emptyList()

        val result = mutableListOf<KilometerMilestone>()
        var accumulated = 0.0
        var nextKm = 1

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val segDist = distanceMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
            if (segDist <= 0.0) continue

            while (accumulated + segDist >= nextKm * 1000.0) {
                val targetDist = nextKm * 1000.0
                val ratio = ((targetDist - accumulated) / segDist).coerceIn(0.0, 1.0)
                val lat = prev.latitude + (curr.latitude - prev.latitude) * ratio
                val lon = prev.longitude + (curr.longitude - prev.longitude) * ratio
                val alt = if (prev.altitudeMeters != null && curr.altitudeMeters != null) {
                    prev.altitudeMeters + (curr.altitudeMeters - prev.altitudeMeters) * ratio
                } else {
                    curr.altitudeMeters ?: prev.altitudeMeters
                }
                result.add(
                    KilometerMilestone(
                        kmNumber = nextKm,
                        distanceMeters = targetDist,
                        latitude = lat,
                        longitude = lon,
                        altitudeMeters = alt,
                        progressFraction = (targetDist / totalDistance).toFloat().coerceIn(0f, 1f),
                        label = "Km $nextKm"
                    )
                )
                nextKm++
            }
            accumulated += segDist
        }

        if (result.isEmpty()) {
            val last = points.last()
            result.add(
                KilometerMilestone(
                    kmNumber = 0,
                    distanceMeters = totalDistance,
                    latitude = last.latitude,
                    longitude = last.longitude,
                    altitudeMeters = last.altitudeMeters,
                    progressFraction = 1f,
                    label = "Meta (${formatDistance(totalDistance)})"
                )
            )
        }
        return result
    }
}
