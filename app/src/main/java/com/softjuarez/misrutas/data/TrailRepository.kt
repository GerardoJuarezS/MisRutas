package com.softjuarez.misrutas.data

import android.content.Context
import com.softjuarez.misrutas.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AppPreferences(
    val dynamicColor: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val mapLayer: MapLayerType = MapLayerType.OPEN_TOPO_MAP
)

class TrailRepository(private val context: Context) {

    private val routesDir: File by lazy {
        File(context.filesDir, "routes").apply { if (!exists()) mkdirs() }
    }
    private val routesFile: File by lazy { File(routesDir, "routes_v1.json") }
    private val prefs by lazy { context.getSharedPreferences("mis_rutas_prefs", Context.MODE_PRIVATE) }

    fun loadPreferences(): AppPreferences {
        val dynamic = prefs.getBoolean("dynamic_color", true)
        val modeName = prefs.getString("theme_mode", ThemeMode.SYSTEM.name)
        val themeMode = ThemeMode.entries.firstOrNull { it.name == modeName } ?: ThemeMode.SYSTEM
        val mapLayer = MapLayerType.fromId(prefs.getString("map_layer", MapLayerType.OPEN_TOPO_MAP.id))
        return AppPreferences(dynamic, themeMode, mapLayer)
    }

    fun savePreferences(appPrefs: AppPreferences) {
        prefs.edit()
            .putBoolean("dynamic_color", appPrefs.dynamicColor)
            .putString("theme_mode", appPrefs.themeMode.name)
            .putString("map_layer", appPrefs.mapLayer.id)
            .apply()
    }

    suspend fun loadSavedRoutes(): List<TrailRoute> = withContext(Dispatchers.IO) {
        if (!routesFile.exists()) return@withContext emptyList()
        runCatching {
            val content = routesFile.readText(Charsets.UTF_8)
            if (content.isBlank()) return@withContext emptyList()
            val array = JSONArray(content)
            val result = mutableListOf<TrailRoute>()
            for (i in 0 until array.length()) {
                result.add(parseRoute(array.getJSONObject(i)))
            }
            result.sortedByDescending { it.createdAtMillis }
        }.getOrElse { emptyList() }
    }

    suspend fun saveAllRoutes(routes: List<TrailRoute>) = withContext(Dispatchers.IO) {
        val jsonArray = JSONArray()
        routes.forEach { jsonArray.put(serializeRoute(it)) }
        val tmpFile = File(routesDir, "routes_v1.tmp")
        tmpFile.writeText(jsonArray.toString(), Charsets.UTF_8)
        if (routesFile.exists()) {
            routesFile.delete()
        }
        tmpFile.renameTo(routesFile)
    }

    suspend fun getTileCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        val cacheFolder = File(context.cacheDir, "osmdroid")
        if (!cacheFolder.exists()) return@withContext 0L
        cacheFolder.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun clearTileCache() = withContext(Dispatchers.IO) {
        val tileFolder = File(context.cacheDir, "osmdroid/tiles")
        if (tileFolder.exists()) {
            tileFolder.deleteRecursively()
            tileFolder.mkdirs()
        }
    }

    private fun serializeRoute(route: TrailRoute): JSONObject {
        val pointsArray = JSONArray()
        route.points.forEach { pt ->
            pointsArray.put(
                JSONObject().apply {
                    put("lat", pt.latitude)
                    put("lon", pt.longitude)
                    if (pt.altitudeMeters != null) put("alt", pt.altitudeMeters)
                    put("ts", pt.timestampMillis)
                }
            )
        }

        val waypointsArray = JSONArray()
        route.waypoints.forEach { wp ->
            waypointsArray.put(
                JSONObject().apply {
                    put("id", wp.id)
                    put("name", wp.name)
                    put("desc", wp.description)
                    put("lat", wp.latitude)
                    put("lon", wp.longitude)
                    put("type", wp.type.name)
                }
            )
        }

        return JSONObject().apply {
            put("id", route.id)
            put("name", route.name)
            put("stateMexico", route.stateMexico)
            put("difficulty", route.difficulty.name)
            put("origin", route.origin.name)
            put("notes", route.notes)
            put("points", pointsArray)
            put("waypoints", waypointsArray)
            put("distanceMeters", route.distanceMeters)
            put("elevationGainMeters", route.elevationGainMeters)
            put("elevationLossMeters", route.elevationLossMeters)
            if (route.maxAltitudeMeters != null) put("maxAltitudeMeters", route.maxAltitudeMeters)
            if (route.minAltitudeMeters != null) put("minAltitudeMeters", route.minAltitudeMeters)
            put("durationMillis", route.durationMillis)
            put("createdAtMillis", route.createdAtMillis)
            put("bestSeason", route.bestSeason)
            put("tips", route.tips)
        }
    }

    private fun parseRoute(obj: JSONObject): TrailRoute {
        val pointsJson = obj.optJSONArray("points") ?: JSONArray()
        val points = mutableListOf<TrackPoint>()
        for (i in 0 until pointsJson.length()) {
            val p = pointsJson.getJSONObject(i)
            points.add(
                TrackPoint(
                    latitude = p.getDouble("lat"),
                    longitude = p.getDouble("lon"),
                    altitudeMeters = if (p.has("alt") && !p.isNull("alt")) p.getDouble("alt") else null,
                    timestampMillis = p.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        val wpJson = obj.optJSONArray("waypoints") ?: JSONArray()
        val waypoints = mutableListOf<TrailWaypoint>()
        for (i in 0 until wpJson.length()) {
            val w = wpJson.getJSONObject(i)
            val wpType = WaypointType.entries.firstOrNull { it.name == w.optString("type") }
                ?: WaypointType.NOTA
            waypoints.add(
                TrailWaypoint(
                    id = w.optString("id"),
                    name = w.optString("name", "Punto"),
                    description = w.optString("desc", ""),
                    latitude = w.getDouble("lat"),
                    longitude = w.getDouble("lon"),
                    type = wpType
                )
            )
        }

        val difficulty = TrailDifficulty.entries.firstOrNull { it.name == obj.optString("difficulty") }
            ?: TrailDifficulty.MODERADA
        val origin = RouteOrigin.entries.firstOrNull { it.name == obj.optString("origin") }
            ?: RouteOrigin.GPS_RECORDED

        return TrailRoute(
            id = obj.getString("id"),
            name = obj.optString("name", "Ruta sin nombre"),
            stateMexico = obj.optString("stateMexico", "México"),
            difficulty = difficulty,
            origin = origin,
            notes = obj.optString("notes", ""),
            points = points,
            waypoints = waypoints,
            distanceMeters = obj.optDouble("distanceMeters", GeoMath.totalDistanceMeters(points)),
            elevationGainMeters = obj.optDouble("elevationGainMeters", GeoMath.elevationGainMeters(points)),
            elevationLossMeters = obj.optDouble("elevationLossMeters", GeoMath.elevationLossMeters(points)),
            maxAltitudeMeters = if (obj.has("maxAltitudeMeters") && !obj.isNull("maxAltitudeMeters")) {
                obj.getDouble("maxAltitudeMeters")
            } else {
                points.mapNotNull { it.altitudeMeters }.maxOrNull()
            },
            minAltitudeMeters = if (obj.has("minAltitudeMeters") && !obj.isNull("minAltitudeMeters")) {
                obj.getDouble("minAltitudeMeters")
            } else {
                points.mapNotNull { it.altitudeMeters }.minOrNull()
            },
            durationMillis = obj.optLong("durationMillis", 0L),
            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
            bestSeason = obj.optString("bestSeason", ""),
            tips = obj.optString("tips", "")
        )
    }
}
