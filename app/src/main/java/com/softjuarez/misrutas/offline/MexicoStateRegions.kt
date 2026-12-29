package com.softjuarez.misrutas.offline

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

data class MexicoStateRegion(
    val id: String,
    val name: String,
    val region: String,
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double
) {
    val centerLat: Double get() = (north + south) / 2.0
    val centerLon: Double get() = (east + west) / 2.0
}

data class StateDownloadEstimate(
    val minZoom: Int,
    val maxZoom: Int,
    val tileCount: Int,
    val estimatedBytes: Long
)

/**
 * Límites geográficos precisos de las 32 Entidades Federativas de México
 * para descargar mapas offline por estado en formato estándar .mbtiles.
 */
object MexicoStateRegions {

    val allStates: List<MexicoStateRegion> = listOf(
        MexicoStateRegion("aguascalientes", "Aguascalientes", "Centro", 22.46, 21.62, -101.83, -102.88),
        MexicoStateRegion("baja_california", "Baja California", "Norte", 32.72, 28.00, -112.76, -117.13),
        MexicoStateRegion("baja_california_sur", "Baja California Sur", "Norte", 28.00, 22.86, -109.41, -115.08),
        MexicoStateRegion("campeche", "Campeche", "Sureste", 20.85, 17.81, -89.12, -92.47),
        MexicoStateRegion("chiapas", "Chiapas", "Sur", 17.99, 14.53, -90.37, -94.14),
        MexicoStateRegion("chihuahua", "Chihuahua", "Norte", 31.78, 25.56, -103.31, -109.08),
        MexicoStateRegion("ciudad_de_mexico", "Ciudad de México", "Centro", 19.60, 19.04, -98.94, -99.37),
        MexicoStateRegion("coahuila", "Coahuila", "Norte", 29.88, 24.54, -99.84, -103.96),
        MexicoStateRegion("colima", "Colima", "Occidente", 19.51, 18.65, -103.48, -104.69),
        MexicoStateRegion("durango", "Durango", "Norte", 26.85, 22.34, -102.47, -107.21),
        MexicoStateRegion("estado_de_mexico", "Estado de México", "Centro", 20.29, 18.37, -98.59, -100.62),
        MexicoStateRegion("guanajuato", "Guanajuato", "Centro", 21.84, 19.91, -99.67, -102.10),
        MexicoStateRegion("guerrero", "Guerrero", "Sur", 18.89, 16.32, -98.00, -102.19),
        MexicoStateRegion("hidalgo", "Hidalgo", "Centro", 21.40, 19.60, -97.98, -99.86),
        MexicoStateRegion("jalisco", "Jalisco", "Occidente", 22.75, 18.92, -101.51, -105.70),
        MexicoStateRegion("michoacan", "Michoacán", "Occidente", 20.40, 17.91, -100.06, -103.74),
        MexicoStateRegion("morelos", "Morelos", "Centro", 19.13, 18.33, -98.63, -99.50),
        MexicoStateRegion("nayarit", "Nayarit", "Occidente", 23.09, 20.60, -103.72, -105.77),
        MexicoStateRegion("nuevo_leon", "Nuevo León", "Norte", 27.80, 23.16, -98.42, -101.21),
        MexicoStateRegion("oaxaca", "Oaxaca", "Sur", 18.67, 15.65, -93.86, -98.55),
        MexicoStateRegion("puebla", "Puebla", "Centro", 20.84, 17.86, -96.72, -99.07),
        MexicoStateRegion("queretaro", "Querétaro", "Centro", 21.67, 20.01, -99.04, -100.60),
        MexicoStateRegion("quintana_roo", "Quintana Roo", "Sureste", 21.61, 17.89, -86.71, -89.30),
        MexicoStateRegion("san_luis_potosi", "San Luis Potosí", "Centro", 24.49, 21.16, -98.33, -102.30),
        MexicoStateRegion("sinaloa", "Sinaloa", "Norte", 27.04, 22.47, -105.39, -109.45),
        MexicoStateRegion("sonora", "Sonora", "Norte", 32.49, 26.29, -108.42, -115.05),
        MexicoStateRegion("tabasco", "Tabasco", "Sureste", 18.65, 17.25, -90.99, -94.13),
        MexicoStateRegion("tamaulipas", "Tamaulipas", "Norte", 27.68, 22.21, -97.14, -100.14),
        MexicoStateRegion("tlaxcala", "Tlaxcala", "Centro", 19.73, 19.10, -97.62, -98.71),
        MexicoStateRegion("veracruz", "Veracruz", "Sur", 22.47, 17.13, -93.61, -98.68),
        MexicoStateRegion("yucatan", "Yucatán", "Sureste", 21.63, 19.55, -87.53, -90.41),
        MexicoStateRegion("zacatecas", "Zacatecas", "Norte", 25.13, 21.04, -100.74, -104.35)
    )

    fun lonToTileX(lon: Double, zoom: Int): Int {
        val n = 2.0.pow(zoom)
        return floor(((lon + 180.0) / 360.0) * n).toInt().coerceIn(0, (1 shl zoom) - 1)
    }

    fun latToTileY(lat: Double, zoom: Int): Int {
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val n = 2.0.pow(zoom)
        return floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n)
            .toInt()
            .coerceIn(0, (1 shl zoom) - 1)
    }

    fun countTilesForRange(state: MexicoStateRegion, minZoom: Int, maxZoom: Int): Int {
        var total = 0
        for (z in minZoom..maxZoom) {
            val minX = lonToTileX(state.west, z)
            val maxX = lonToTileX(state.east, z)
            val minY = latToTileY(state.north, z)
            val maxY = latToTileY(state.south, z)
            total += (maxX - minX + 1) * (maxY - minY + 1)
        }
        return total
    }

    /**
     * Calcula automáticamente el rango de zoom ideal por estado para que el paquete offline
     * sea rápido, ligero en almacenamiento y respetuoso con los servidores open-source.
     */
    fun estimateDownload(state: MexicoStateRegion, highDetail: Boolean): StateDownloadEstimate {
        val minZoom = 7
        val maxTileBudget = if (highDetail) 1_100 else 320
        val hardMaxZoom = if (highDetail) 14 else 12

        var bestMaxZ = minZoom
        for (z in (minZoom + 1)..hardMaxZoom) {
            val count = countTilesForRange(state, minZoom, z)
            if (count <= maxTileBudget) {
                bestMaxZ = z
            } else {
                break
            }
        }

        val tiles = countTilesForRange(state, minZoom, bestMaxZ)
        // Promedio real de ~22 KB por mosaico PNG/JPG
        val estBytes = tiles * 22L * 1024L
        return StateDownloadEstimate(
            minZoom = minZoom,
            maxZoom = bestMaxZ,
            tileCount = tiles,
            estimatedBytes = estBytes
        )
    }
}
