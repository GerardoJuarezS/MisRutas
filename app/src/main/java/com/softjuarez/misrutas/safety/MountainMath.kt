package com.softjuarez.misrutas.safety

import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.data.TrailDifficulty
import com.softjuarez.misrutas.data.TrailRoute
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class UtmCoordinate(
    val zoneNumber: Int,
    val zoneLetter: Char,
    val easting: Double,
    val northing: Double
) {
    fun format(): String = String.format(
        Locale.US,
        "%d%c %dE %dN",
        zoneNumber,
        zoneLetter,
        easting.roundToInt(),
        northing.roundToInt()
    )
}

data class SolarInfo(
    val sunriseMinutesOfDay: Int,
    val sunsetMinutesOfDay: Int,
    val civilTwilightEndMinutesOfDay: Int,
    val currentMinutesOfDay: Int
) {
    val minutesUntilSunset: Int get() = sunsetMinutesOfDay - currentMinutesOfDay
    val minutesUntilDarkness: Int get() = civilTwilightEndMinutesOfDay - currentMinutesOfDay
    val isDaylight: Boolean get() = currentMinutesOfDay in sunriseMinutesOfDay..sunsetMinutesOfDay
    val isTwilight: Boolean get() = currentMinutesOfDay in (sunsetMinutesOfDay + 1)..civilTwilightEndMinutesOfDay
    val isNight: Boolean get() = !isDaylight && !isTwilight
    val daylightProgress: Float
        get() {
            val total = (sunsetMinutesOfDay - sunriseMinutesOfDay).coerceAtLeast(1)
            return ((currentMinutesOfDay - sunriseMinutesOfDay).toFloat() / total).coerceIn(0f, 1f)
        }

    fun formatMinutes(minutesOfDay: Int): String {
        val norm = ((minutesOfDay % 1440) + 1440) % 1440
        val h = norm / 60
        val m = norm % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    fun remainingLightSummary(): String {
        return when {
            currentMinutesOfDay < sunriseMinutesOfDay -> {
                val mins = sunriseMinutesOfDay - currentMinutesOfDay
                "Amanece en ${formatHm(mins)}"
            }
            minutesUntilSunset > 0 -> {
                "Quedan ${formatHm(minutesUntilSunset)} de sol (oscuridad en ${formatHm(minutesUntilDarkness)})"
            }
            minutesUntilDarkness > 0 -> {
                "Crepúsculo · Oscuridad total en ${minutesUntilDarkness} min"
            }
            else -> "Es de noche · Usa linterna frontal"
        }
    }

    private fun formatHm(totalMinutes: Int): String {
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return if (h > 0) "${h}h ${m}m" else "${m} min"
    }
}

data class PolylineProximity(
    val distanceMeters: Double,
    val nearestLat: Double,
    val nearestLon: Double,
    val bearingToTrailDegrees: Double
)

enum class DaylightSafetyStatus {
    SAFE_DAYLIGHT,
    TIGHT_LIGHT,
    NIGHT_RISK
}

data class MountainTimePlan(
    val estimatedMinutes: Int,
    val recommendedWaterLiters: Double,
    val solarInfo: SolarInfo,
    val estimatedFinishMinutesOfDay: Int,
    val latestSafeStartMinutesOfDay: Int,
    val safetyStatus: DaylightSafetyStatus,
    val summaryText: String
) {
    fun formatEstimatedDuration(): String {
        val h = estimatedMinutes / 60
        val m = estimatedMinutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m} min"
        }
    }
}

/**
 * Cálculos matemáticos 100% offline para seguridad en montaña en México:
 * - Conversión WGS84 a UTM (usada por rescate alpino, Protección Civil y Cruz Roja).
 * - Cálculo astronómico solar NOAA (amanecer, atardecer y crepúsculo civil).
 * - Detección exacta de desvío fuera de ruta (distancia punto a segmento) y rumbo de retorno.
 */
object MountainMath {

    fun latLonToUtm(latitude: Double, longitude: Double): UtmCoordinate {
        val lat = latitude.coerceIn(-80.0, 84.0)
        val lon = ((longitude + 180.0) % 360.0 + 360.0) % 360.0 - 180.0

        val a = 6378137.0 // Semi-eje mayor WGS84
        val f = 1.0 / 298.257223563
        val k0 = 0.9996
        val e2 = f * (2.0 - f)
        val ep2 = e2 / (1.0 - e2)

        val zoneNumber = floor((lon + 180.0) / 6.0).toInt() + 1
        val lonOrigin = (zoneNumber - 1) * 6.0 - 180.0 + 3.0

        val latRad = Math.toRadians(lat)
        val lonRad = Math.toRadians(lon)
        val lonOriginRad = Math.toRadians(lonOrigin)

        val sinLat = sin(latRad)
        val cosLat = cos(latRad)
        val tanLat = tan(latRad)

        val n = a / sqrt(1.0 - e2 * sinLat * sinLat)
        val t = tanLat * tanLat
        val c = ep2 * cosLat * cosLat
        val aCoeff = cosLat * (lonRad - lonOriginRad)

        val m = a * (
            (1.0 - e2 / 4.0 - 3.0 * e2 * e2 / 64.0 - 5.0 * e2 * e2 * e2 / 256.0) * latRad -
                (3.0 * e2 / 8.0 + 3.0 * e2 * e2 / 32.0 + 45.0 * e2 * e2 * e2 / 1024.0) * sin(2.0 * latRad) +
                (15.0 * e2 * e2 / 256.0 + 45.0 * e2 * e2 * e2 / 1024.0) * sin(4.0 * latRad) -
                (35.0 * e2 * e2 * e2 / 3072.0) * sin(6.0 * latRad)
            )

        val easting = k0 * n * (
            aCoeff +
                (1.0 - t + c) * aCoeff.pow(3) / 6.0 +
                (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * ep2) * aCoeff.pow(5) / 120.0
            ) + 500000.0

        var northing = k0 * (
            m + n * tanLat * (
                aCoeff * aCoeff / 2.0 +
                    (5.0 - t + 9.0 * c + 4.0 * c * c) * aCoeff.pow(4) / 24.0 +
                    (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * ep2) * aCoeff.pow(6) / 720.0
                )
            )
        if (lat < 0.0) northing += 10000000.0

        return UtmCoordinate(
            zoneNumber = zoneNumber,
            zoneLetter = utmLatitudeBand(lat),
            easting = easting,
            northing = northing
        )
    }

    private fun utmLatitudeBand(lat: Double): Char {
        val letters = "CDEFGHJKLMNPQRSTUVWX"
        val idx = floor((lat + 80.0) / 8.0).toInt().coerceIn(0, letters.lastIndex)
        return letters[idx]
    }

    /**
     * Cálculo solar astronómico NOAA (100% offline) para calcular amanecer,
     * atardecer y crepúsculo civil (última luz natural sin lámpara).
     */
    fun computeSolarInfo(
        latitude: Double,
        longitude: Double,
        timeMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): SolarInfo {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = timeMillis }
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val currentMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val tzOffsetHours = timeZone.getOffset(timeMillis) / 3_600_000.0

        // Ángulo fraccional del año (radianes)
        val gamma = (2.0 * PI / 365.0) * (dayOfYear - 1)

        // Ecuación del tiempo (minutos)
        val eqTime = 229.18 * (
            0.000075 +
                0.001868 * cos(gamma) -
                0.032077 * sin(gamma) -
                0.014615 * cos(2.0 * gamma) -
                0.040849 * sin(2.0 * gamma)
            )

        // Declinación solar (radianes)
        val decl = 0.006918 -
            0.399912 * cos(gamma) +
            0.070257 * sin(gamma) -
            0.006758 * cos(2.0 * gamma) +
            0.000907 * sin(2.0 * gamma) -
            0.002697 * cos(3.0 * gamma) +
            0.00148 * sin(3.0 * gamma)

        val latRad = Math.toRadians(latitude)

        fun hourAngleDeg(zenithDeg: Double): Double {
            val cosHa = (cos(Math.toRadians(zenithDeg)) / (cos(latRad) * cos(decl))) - tan(latRad) * tan(decl)
            return Math.toDegrees(acos(cosHa.coerceIn(-1.0, 1.0)))
        }

        val haSun = hourAngleDeg(90.833) // Amanecer/atardecer oficial
        val haCivil = hourAngleDeg(96.0) // Crepúsculo civil (6° bajo el horizonte)

        val solarNoonMin = 720.0 - 4.0 * longitude - eqTime + tzOffsetHours * 60.0
        val sunriseMin = (solarNoonMin - 4.0 * haSun).roundToInt().coerceIn(0, 1439)
        val sunsetMin = (solarNoonMin + 4.0 * haSun).roundToInt().coerceIn(0, 1439)
        val civilEndMin = (solarNoonMin + 4.0 * haCivil).roundToInt().coerceIn(sunsetMin, 1439)

        return SolarInfo(
            sunriseMinutesOfDay = sunriseMin,
            sunsetMinutesOfDay = sunsetMin,
            civilTwilightEndMinutesOfDay = civilEndMin,
            currentMinutesOfDay = currentMinutes
        )
    }

    /**
     * Rumbo geográfico inicial (azimut 0..360°, 0° = Norte, 90° = Este).
     */
    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun cardinalDirectionEs(degrees: Double): String {
        val norm = ((degrees % 360.0) + 360.0) % 360.0
        val dirs = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
        val idx = ((norm + 22.5) / 45.0).toInt() % 8
        return dirs[idx]
    }

    /**
     * Calcula la distancia exacta (en metros) desde un punto GPS al segmento más cercano
     * de una polilínea de ruta, y el rumbo para regresar al sendero.
     */
    fun distanceToPolylineMeters(
        lat: Double,
        lon: Double,
        points: List<TrackPoint>
    ): PolylineProximity? {
        if (points.isEmpty()) return null
        if (points.size == 1) {
            val p = points.first()
            return PolylineProximity(
                distanceMeters = GeoMath.distanceMeters(lat, lon, p.latitude, p.longitude),
                nearestLat = p.latitude,
                nearestLon = p.longitude,
                bearingToTrailDegrees = bearingDegrees(lat, lon, p.latitude, p.longitude)
            )
        }

        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.1)
        var bestDist = Double.MAX_VALUE
        var bestLat = points.first().latitude
        var bestLon = points.first().longitude

        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]

            // Proyección local equirectangular para encontrar el punto más cercano en el segmento AB
            val ax = (a.longitude - lon) * cosLat
            val ay = a.latitude - lat
            val bx = (b.longitude - lon) * cosLat
            val by = b.latitude - lat

            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq < 1e-15) {
                0.0
            } else {
                ((-ax * dx - ay * dy) / lenSq).coerceIn(0.0, 1.0)
            }

            val projLat = a.latitude + (b.latitude - a.latitude) * t
            val projLon = a.longitude + (b.longitude - a.longitude) * t
            val d = GeoMath.distanceMeters(lat, lon, projLat, projLon)
            if (d < bestDist) {
                bestDist = d
                bestLat = projLat
                bestLon = projLon
            }
        }

        return PolylineProximity(
            distanceMeters = bestDist,
            nearestLat = bestLat,
            nearestLon = bestLon,
            bearingToTrailDegrees = bearingDegrees(lat, lon, bestLat, bestLon)
        )
    }

    /**
     * Calcula el tiempo realista de montaña (fórmula alpina Naismith / MIDE considerando distancia,
     * desnivel positivo/negativo, dificultad y altitud en México) y lo cruza contra la luz solar offline.
     */
    fun estimateMountainPlan(
        route: TrailRoute,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): MountainTimePlan {
        val distanceKm = (route.distanceMeters / 1000.0).coerceAtLeast(0.1)
        val baseSpeedKmh = when (route.difficulty) {
            TrailDifficulty.FACIL -> 4.2
            TrailDifficulty.MODERADA -> 3.8
            TrailDifficulty.DIFICIL -> 3.3
            TrailDifficulty.EXPERTA -> 2.8
        }
        val horizontalHours = distanceKm / baseSpeedKmh
        val climbHours = route.elevationGainMeters / 450.0
        val steepDescentHours = (route.elevationLossMeters / 800.0) * 0.35

        val maxAlt = route.maxAltitudeMeters ?: 0.0
        val altitudeFactor = when {
            maxAlt >= 4000.0 -> 1.28
            maxAlt >= 3000.0 -> 1.14
            else -> 1.0
        }
        // Incluye ~15% de margen realista para hidratación, fotos y descansos
        val totalHours = ((horizontalHours + climbHours + steepDescentHours) * altitudeFactor * 1.15)
            .coerceAtLeast(0.25)
        val estimatedMinutes = (totalHours * 60.0).roundToInt().coerceAtLeast(15)

        // Hidratación recomendada: ~0.55 L/hora + ajuste ligero por altitud
        val rawWater = totalHours * (if (maxAlt >= 3000.0) 0.65 else 0.55)
        val waterLiters = (kotlin.math.ceil(rawWater * 2.0) / 2.0).coerceIn(1.0, 6.0)

        val anchor = route.points.firstOrNull()
        val solar = computeSolarInfo(
            latitude = anchor?.latitude ?: 19.4326,
            longitude = anchor?.longitude ?: -99.1332,
            timeMillis = nowMillis,
            timeZone = timeZone
        )

        val finishMin = solar.currentMinutesOfDay + estimatedMinutes
        val latestSafeStart = (solar.sunsetMinutesOfDay - estimatedMinutes - 20).coerceIn(300, 1140)
        val marginBeforeSunset = solar.sunsetMinutesOfDay - finishMin

        val (status, summary) = when {
            solar.isNight -> DaylightSafetyStatus.NIGHT_RISK to
                "Ahora es de noche. Mañana la hora límite recomendada para salir y terminar con sol es ${solar.formatMinutes(latestSafeStart)}."
            marginBeforeSunset >= 45 -> DaylightSafetyStatus.SAFE_DAYLIGHT to
                "Si sales ahora terminarías aprox. a las ${solar.formatMinutes(finishMin)} (con ${formatShortHm(marginBeforeSunset)} de luz solar de margen)."
            marginBeforeSunset >= -15 -> DaylightSafetyStatus.TIGHT_LIGHT to
                "Terminarías justo al atardecer (${solar.formatMinutes(finishMin)}). Lleva linterna frontal obligatoria."
            else -> DaylightSafetyStatus.NIGHT_RISK to
                "⚠️ Anochecería en ruta (terminarías aprox. ${solar.formatMinutes(finishMin)}, atardecer ${solar.formatMinutes(solar.sunsetMinutesOfDay)}). Sal antes de las ${solar.formatMinutes(latestSafeStart)} o lleva equipo nocturno."
        }

        return MountainTimePlan(
            estimatedMinutes = estimatedMinutes,
            recommendedWaterLiters = waterLiters,
            solarInfo = solar,
            estimatedFinishMinutesOfDay = finishMin,
            latestSafeStartMinutesOfDay = latestSafeStart,
            safetyStatus = status,
            summaryText = summary
        )
    }

    private fun formatShortHm(totalMinutes: Int): String {
        val m = totalMinutes.coerceAtLeast(0)
        val h = m / 60
        val rem = m % 60
        return if (h > 0) "${h}h ${rem}m" else "${rem} min"
    }
}
