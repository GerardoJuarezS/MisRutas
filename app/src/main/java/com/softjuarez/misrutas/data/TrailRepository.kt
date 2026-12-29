package com.softjuarez.misrutas.data

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import com.softjuarez.misrutas.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AppPreferences(
    val dynamicColor: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val mapLayer: MapLayerType = MapLayerType.OPEN_TOPO_MAP,
    val routeAvatar: RouteAvatar = RouteAvatar.HIKER,
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = "",
    val offTrackAlertEnabled: Boolean = true,
    val offTrackThresholdMeters: Int = 50,
    val activeOfflineMapFileName: String? = null,
    val hasAcceptedSafetyDisclaimer: Boolean = false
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
        val avatar = RouteAvatar.fromId(prefs.getString("route_avatar", RouteAvatar.HIKER.id))
        val contactName = prefs.getString("emergency_contact_name", "").orEmpty()
        val contactPhone = prefs.getString("emergency_contact_phone", "").orEmpty()
        val offTrackEnabled = prefs.getBoolean("off_track_alert_enabled", true)
        val offTrackThreshold = prefs.getInt("off_track_threshold_m", 50)
        val activeOfflineMap = prefs.getString("active_offline_map_file", null)
        val acceptedDisclaimer = prefs.getBoolean("accepted_safety_disclaimer_v1", false)
        return AppPreferences(
            dynamicColor = dynamic,
            themeMode = themeMode,
            mapLayer = mapLayer,
            routeAvatar = avatar,
            emergencyContactName = contactName,
            emergencyContactPhone = contactPhone,
            offTrackAlertEnabled = offTrackEnabled,
            offTrackThresholdMeters = offTrackThreshold,
            activeOfflineMapFileName = activeOfflineMap,
            hasAcceptedSafetyDisclaimer = acceptedDisclaimer
        )
    }

    fun savePreferences(appPrefs: AppPreferences) {
        prefs.edit()
            .putBoolean("dynamic_color", appPrefs.dynamicColor)
            .putString("theme_mode", appPrefs.themeMode.name)
            .putString("map_layer", appPrefs.mapLayer.id)
            .putString("route_avatar", appPrefs.routeAvatar.id)
            .putString("emergency_contact_name", appPrefs.emergencyContactName)
            .putString("emergency_contact_phone", appPrefs.emergencyContactPhone)
            .putBoolean("off_track_alert_enabled", appPrefs.offTrackAlertEnabled)
            .putInt("off_track_threshold_m", appPrefs.offTrackThresholdMeters)
            .putString("active_offline_map_file", appPrefs.activeOfflineMapFileName)
            .putBoolean("accepted_safety_disclaimer_v1", appPrefs.hasAcceptedSafetyDisclaimer)
            .apply()
    }

    fun loadChecklistState(routeId: String): Set<String> {
        return prefs.getStringSet("checklist_$routeId", emptySet())?.toSet() ?: emptySet()
    }

    fun saveChecklistState(routeId: String, checkedIds: Set<String>) {
        prefs.edit().putStringSet("checklist_$routeId", checkedIds).apply()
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

    /**
     * Copia una foto o video seleccionado por el usuario a almacenamiento interno de la app
     * para asociarlo permanentemente al marcador de kilómetro de una ruta.
     */
    suspend fun copyMilestoneMediaToInternal(
        routeId: String,
        kmNumber: Int,
        sourceUri: Uri
    ): Result<Pair<String, Boolean>> = withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(sourceUri) ?: "image/jpeg"
            val isVideo = mime.startsWith("video/")
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?: if (isVideo) "mp4" else "jpg"

            val mediaDir = File(context.filesDir, "route_media/$routeId").apply {
                if (!exists()) mkdirs()
            }
            // Limpia archivos previos del mismo kilómetro si existían
            mediaDir.listFiles()?.filter { it.name.startsWith("km_${kmNumber}_") }?.forEach { it.delete() }

            val destFile = File(mediaDir, "km_${kmNumber}_${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("No se pudo leer el archivo multimedia seleccionado")

            destFile.absolutePath to isVideo
        }
    }

    suspend fun deleteMediaFile(path: String) = withContext(Dispatchers.IO) {
        runCatching { File(path).delete() }
    }

    suspend fun deleteRouteMediaFolder(routeId: String) = withContext(Dispatchers.IO) {
        runCatching { File(context.filesDir, "route_media/$routeId").deleteRecursively() }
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

        val mediaArray = JSONArray()
        route.milestoneMedia.forEach { m ->
            mediaArray.put(
                JSONObject().apply {
                    put("kmNumber", m.kmNumber)
                    put("mediaPath", m.mediaPath)
                    put("isVideo", m.isVideo)
                    put("caption", m.caption)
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
            put("milestoneMedia", mediaArray)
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

        val mediaJson = obj.optJSONArray("milestoneMedia") ?: JSONArray()
        val milestoneMedia = mutableListOf<MilestoneMedia>()
        for (i in 0 until mediaJson.length()) {
            val m = mediaJson.getJSONObject(i)
            val path = m.optString("mediaPath", "")
            if (path.isNotBlank() && File(path).exists()) {
                milestoneMedia.add(
                    MilestoneMedia(
                        kmNumber = m.optInt("kmNumber", 1),
                        mediaPath = path,
                        isVideo = m.optBoolean("isVideo", false),
                        caption = m.optString("caption", "")
                    )
                )
            }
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
            milestoneMedia = milestoneMedia,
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
