package com.softjuarez.misrutas.viewmodel

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.softjuarez.misrutas.data.AppPreferences
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.GpxHelper
import com.softjuarez.misrutas.data.MapLayerType
import com.softjuarez.misrutas.data.MexicoBounds
import com.softjuarez.misrutas.data.MexicoTrailCatalog
import com.softjuarez.misrutas.data.MilestoneMedia
import com.softjuarez.misrutas.data.RouteAvatar
import com.softjuarez.misrutas.data.RouteOrigin
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.data.TrailDifficulty
import com.softjuarez.misrutas.data.TrailRepository
import com.softjuarez.misrutas.data.TrailRoute
import com.softjuarez.misrutas.data.TrailWaypoint
import com.softjuarez.misrutas.data.WaypointType
import com.softjuarez.misrutas.location.LiveRecordingState
import com.softjuarez.misrutas.location.TrailRecordingManager
import com.softjuarez.misrutas.location.TrailRecordingService
import com.softjuarez.misrutas.network.MexicoNominatimSearch
import com.softjuarez.misrutas.network.MexicoPlaceResult
import com.softjuarez.misrutas.network.MountainWeatherService
import com.softjuarez.misrutas.network.SummitWeatherForecast
import com.softjuarez.misrutas.offline.LocalOfflineMap
import com.softjuarez.misrutas.offline.MexicoStateRegion
import com.softjuarez.misrutas.offline.OfflineCatalogPackage
import com.softjuarez.misrutas.offline.OfflineDownloadProgress
import com.softjuarez.misrutas.offline.OfflineMapManager
import com.softjuarez.misrutas.offline.RouteCorridorEstimate
import com.softjuarez.misrutas.safety.EmergencyWhistlePlayer
import com.softjuarez.misrutas.safety.MountainMath
import com.softjuarez.misrutas.safety.MountainSensorState
import com.softjuarez.misrutas.safety.MountainSensorsController
import com.softjuarez.misrutas.safety.SolarInfo
import com.softjuarez.misrutas.safety.SosActions
import com.softjuarez.misrutas.safety.SosTorchController
import com.softjuarez.misrutas.safety.StormAlertLevel
import com.softjuarez.misrutas.ui.theme.ThemeMode
import com.softjuarez.misrutas.ui.video.VideoStudioState
import com.softjuarez.misrutas.video.RouteVideoGenerator
import com.softjuarez.misrutas.video.VideoAspect
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class MainTab(val label: String) {
    MAP("Mapa"),
    MY_ROUTES("Mis Rutas"),
    MEXICO("México")
}

data class ManualDrawingState(
    val isActive: Boolean = false,
    val points: List<TrackPoint> = emptyList(),
    val waypoints: List<TrailWaypoint> = emptyList()
) {
    val distanceMeters: Double get() = GeoMath.totalDistanceMeters(points)
}

sealed interface MapCameraCommand {
    val id: Long

    data class MoveTo(
        val latitude: Double,
        val longitude: Double,
        val zoom: Double = 14.0,
        override val id: Long = System.nanoTime()
    ) : MapCameraCommand

    data class FitRoute(
        val route: TrailRoute,
        override val id: Long = System.nanoTime()
    ) : MapCameraCommand

    data class ResetMexico(
        override val id: Long = System.nanoTime()
    ) : MapCameraCommand
}

data class PendingRouteDraft(
    val points: List<TrackPoint>,
    val waypoints: List<TrailWaypoint>,
    val milestoneMedia: List<MilestoneMedia> = emptyList(),
    val durationMillis: Long,
    val origin: RouteOrigin,
    val defaultName: String
)

data class MountainSafetyUiState(
    val referenceLat: Double = MexicoBounds.CENTER_LAT,
    val referenceLon: Double = MexicoBounds.CENTER_LON,
    val referenceAltitudeMeters: Double? = null,
    val hasExactGpsFix: Boolean = false,
    val isBacktrackActive: Boolean = false,
    val backtrackTarget: TrackPoint? = null,
    val backtrackDistanceMeters: Double? = null,
    val backtrackBearingDegrees: Double? = null,
    val isOffTrack: Boolean = false,
    val offTrackDistanceMeters: Double? = null,
    val offTrackBearingDegrees: Double? = null,
    val offTrackNearestPoint: Pair<Double, Double>? = null,
    val solarInfo: SolarInfo = MountainMath.computeSolarInfo(MexicoBounds.CENTER_LAT, MexicoBounds.CENTER_LON),
    val sensorState: MountainSensorState = MountainSensorState(),
    val isSosTorchOn: Boolean = false,
    val isWhistleOn: Boolean = false
)

data class MisRutasUiState(
    val currentTab: MainTab = MainTab.MAP,
    val preferences: AppPreferences = AppPreferences(),
    val savedRoutes: List<TrailRoute> = emptyList(),
    val catalogRoutes: List<TrailRoute> = MexicoTrailCatalog.featuredTrails,
    val manualDrawing: ManualDrawingState = ManualDrawingState(),
    val viewedRoute: TrailRoute? = null,
    val guidedRoute: TrailRoute? = null,
    val detailRoute: TrailRoute? = null,
    val videoStudio: VideoStudioState? = null,
    val pendingDraft: PendingRouteDraft? = null,
    val pendingWaypointCoords: Pair<Double, Double>? = null,
    val cameraCommand: MapCameraCommand? = null,
    val searchQuery: String = "",
    val searchResults: List<MexicoPlaceResult> = emptyList(),
    val isSearching: Boolean = false,
    val isSearchActive: Boolean = false,
    val searchedPin: MexicoPlaceResult? = null,
    val tileCacheSizeBytes: Long = 0L,
    val localOfflineMaps: List<LocalOfflineMap> = emptyList(),
    val activeOfflineMap: LocalOfflineMap? = null,
    val offlineDownloadProgress: OfflineDownloadProgress? = null,
    val detailWeather: SummitWeatherForecast? = null,
    val isLoadingDetailWeather: Boolean = false,
    val detailWeatherError: String? = null,
    val detailChecklistCheckedIds: Set<String> = emptySet(),
    val snackbarMessage: String? = null
)

class MisRutasViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TrailRepository(application)
    private val offlineMapManager = OfflineMapManager(application)
    private val weatherService = MountainWeatherService(application)
    private val sensorsController = MountainSensorsController(application)
    private val sosTorchController = SosTorchController(application)
    private val whistlePlayer = EmergencyWhistlePlayer()
    private var videoGenerationJob: Job? = null
    private var offlineDownloadJob: Job? = null
    private var weatherJob: Job? = null

    val offlineCatalogPackages: List<OfflineCatalogPackage>
        get() = offlineMapManager.mexicoDownloadCatalog
    private var lastOffTrackAlertMillis: Long = 0L
    private var lastStormAlertLevel: StormAlertLevel = StormAlertLevel.CALIBRATING

    private val _uiState = MutableStateFlow(
        MisRutasUiState(preferences = repository.loadPreferences())
    )
    val uiState: StateFlow<MisRutasUiState> = _uiState.asStateFlow()

    val recordingState: StateFlow<LiveRecordingState> = TrailRecordingManager.state

    private val _safetyState = MutableStateFlow(MountainSafetyUiState())
    val safetyState: StateFlow<MountainSafetyUiState> = _safetyState.asStateFlow()

    init {
        sensorsController.start()
        refreshDeviceLocationForSafety(application)

        viewModelScope.launch {
            val routes = repository.loadSavedRoutes()
            val cacheBytes = repository.getTileCacheSizeBytes()
            val offlineMaps = offlineMapManager.listLocalMaps()
            val savedActiveName = _uiState.value.preferences.activeOfflineMapFileName
            val activeMap = offlineMaps.firstOrNull { it.fileName == savedActiveName }
            _uiState.update {
                it.copy(
                    savedRoutes = routes,
                    tileCacheSizeBytes = cacheBytes,
                    localOfflineMaps = offlineMaps,
                    activeOfflineMap = activeMap
                )
            }
        }

        // Observa brújula y barómetro de tormentas en vivo
        viewModelScope.launch {
            sensorsController.state.collect { sensor ->
                if (sensor.stormLevel == StormAlertLevel.STORM_WARNING &&
                    lastStormAlertLevel != StormAlertLevel.STORM_WARNING
                ) {
                    SosActions.vibrateAlert(getApplication(), urgent = true)
                    showMessage("⚠️ Alerta barométrica: caída brusca de presión, posible tormenta")
                }
                lastStormAlertLevel = sensor.stormLevel
                _safetyState.update { it.copy(sensorState = sensor) }
            }
        }

        viewModelScope.launch {
            sosTorchController.isActive.collect { on ->
                _safetyState.update { it.copy(isSosTorchOn = on) }
            }
        }

        viewModelScope.launch {
            whistlePlayer.isPlaying.collect { on ->
                _safetyState.update { it.copy(isWhistleOn = on) }
            }
        }

        // Observa GPS en vivo para actualizar Luz Solar, Backtrack y Alerta Fuera de Ruta (Off-Track)
        viewModelScope.launch {
            recordingState.collect { rec ->
                recomputeSafetyMetrics(rec)
            }
        }
    }

    override fun onCleared() {
        sensorsController.stop()
        sosTorchController.stop()
        whistlePlayer.stop()
        super.onCleared()
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeCameraCommand() {
        _uiState.update { it.copy(cameraCommand = null) }
    }

    // --- Preferencias y Material You ---

    fun setDynamicColor(enabled: Boolean) {
        val updated = _uiState.value.preferences.copy(dynamicColor = enabled)
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated) }
    }

    fun setThemeMode(mode: ThemeMode) {
        val updated = _uiState.value.preferences.copy(themeMode = mode)
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated) }
    }

    fun setMapLayer(layer: MapLayerType) {
        val updated = _uiState.value.preferences.copy(
            mapLayer = layer,
            activeOfflineMapFileName = null
        )
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated, activeOfflineMap = null) }
    }

    // --- Mapas Offline Locales (Mapsforge .map / .zip / .mbtiles) ---

    fun refreshOfflineMaps() {
        viewModelScope.launch {
            val maps = offlineMapManager.listLocalMaps()
            val activeName = _uiState.value.preferences.activeOfflineMapFileName
            _uiState.update {
                it.copy(
                    localOfflineMaps = maps,
                    activeOfflineMap = maps.firstOrNull { m -> m.fileName == activeName }
                )
            }
        }
    }

    fun activateOfflineMap(map: LocalOfflineMap?) {
        val updated = _uiState.value.preferences.copy(activeOfflineMapFileName = map?.fileName)
        repository.savePreferences(updated)
        _uiState.update {
            it.copy(
                preferences = updated,
                activeOfflineMap = map,
                snackbarMessage = if (map != null) {
                    "Modo Offline activo: ${map.displayName}"
                } else {
                    "Mapa en modo Online (${updated.mapLayer.title})"
                }
            )
        }
    }

    fun estimateRouteCorridor(route: TrailRoute): RouteCorridorEstimate =
        offlineMapManager.estimateRouteCorridor(route)

    fun downloadRouteCorridorOffline(route: TrailRoute, layer: MapLayerType) {
        if (offlineDownloadJob?.isActive == true) return
        offlineDownloadJob = viewModelScope.launch {
            val result = offlineMapManager.downloadRouteCorridorMbtiles(route, layer) { progress ->
                _uiState.update { it.copy(offlineDownloadProgress = progress) }
            }
            result.onSuccess { localMap ->
                val maps = offlineMapManager.listLocalMaps()
                val updatedPrefs = _uiState.value.preferences.copy(activeOfflineMapFileName = localMap.fileName)
                repository.savePreferences(updatedPrefs)
                _uiState.update {
                    it.copy(
                        preferences = updatedPrefs,
                        localOfflineMaps = maps,
                        activeOfflineMap = localMap,
                        offlineDownloadProgress = null,
                        snackbarMessage = "Mapa detallado de \"${route.name}\" guardado offline (${OfflineMapManager.formatBytes(localMap.sizeBytes)})"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        offlineDownloadProgress = null,
                        snackbarMessage = "No se pudo descargar el detalle offline: ${err.localizedMessage ?: "verifica tu conexión"}"
                    )
                }
            }
        }
    }

    fun downloadStateOfflineMap(
        state: MexicoStateRegion,
        layer: MapLayerType,
        highDetail: Boolean
    ) {
        if (offlineDownloadJob?.isActive == true) return
        offlineDownloadJob = viewModelScope.launch {
            val result = offlineMapManager.downloadMexicanStateMbtiles(
                state = state,
                mapLayer = layer,
                highDetail = highDetail
            ) { progress ->
                _uiState.update { it.copy(offlineDownloadProgress = progress) }
            }
            result.onSuccess { localMap ->
                val maps = offlineMapManager.listLocalMaps()
                val updatedPrefs = _uiState.value.preferences.copy(activeOfflineMapFileName = localMap.fileName)
                repository.savePreferences(updatedPrefs)
                _uiState.update {
                    it.copy(
                        preferences = updatedPrefs,
                        localOfflineMaps = maps,
                        activeOfflineMap = localMap,
                        offlineDownloadProgress = null,
                        snackbarMessage = "Mapa offline de ${state.name} guardado y activado (${OfflineMapManager.formatBytes(localMap.sizeBytes)})"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        offlineDownloadProgress = null,
                        snackbarMessage = "No se pudo descargar ${state.name}: ${err.localizedMessage ?: "verifica tu conexión"}"
                    )
                }
            }
        }
    }

    fun downloadOfflinePackage(pkg: OfflineCatalogPackage) {
        if (offlineDownloadJob?.isActive == true) return
        offlineDownloadJob = viewModelScope.launch {
            val result = offlineMapManager.downloadCatalogPackage(pkg) { progress ->
                _uiState.update { it.copy(offlineDownloadProgress = progress) }
            }
            result.onSuccess { localMap ->
                val maps = offlineMapManager.listLocalMaps()
                val updatedPrefs = _uiState.value.preferences.copy(activeOfflineMapFileName = localMap.fileName)
                repository.savePreferences(updatedPrefs)
                _uiState.update {
                    it.copy(
                        preferences = updatedPrefs,
                        localOfflineMaps = maps,
                        activeOfflineMap = localMap,
                        offlineDownloadProgress = null,
                        snackbarMessage = "Mapa offline \"${localMap.displayName}\" descargado y activado"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        offlineDownloadProgress = null,
                        snackbarMessage = "Error al descargar mapa: ${err.localizedMessage ?: "verifica tu conexión"}"
                    )
                }
            }
        }
    }

    fun importOfflineMapUri(uri: Uri) {
        if (offlineDownloadJob?.isActive == true) return
        offlineDownloadJob = viewModelScope.launch {
            val result = offlineMapManager.importOfflineMapFromUri(uri) { progress ->
                _uiState.update { it.copy(offlineDownloadProgress = progress) }
            }
            result.onSuccess { localMap ->
                val maps = offlineMapManager.listLocalMaps()
                val updatedPrefs = _uiState.value.preferences.copy(activeOfflineMapFileName = localMap.fileName)
                repository.savePreferences(updatedPrefs)
                _uiState.update {
                    it.copy(
                        preferences = updatedPrefs,
                        localOfflineMaps = maps,
                        activeOfflineMap = localMap,
                        offlineDownloadProgress = null,
                        snackbarMessage = "Mapa offline \"${localMap.displayName}\" listo para modo avión"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        offlineDownloadProgress = null,
                        snackbarMessage = err.localizedMessage ?: "No se pudo importar el mapa offline"
                    )
                }
            }
        }
    }

    fun cancelOfflineMapTransfer() {
        offlineDownloadJob?.cancel()
        offlineDownloadJob = null
        _uiState.update {
            it.copy(
                offlineDownloadProgress = null,
                snackbarMessage = "Descarga / importación cancelada"
            )
        }
    }

    fun deleteOfflineMap(map: LocalOfflineMap) {
        viewModelScope.launch {
            offlineMapManager.deleteLocalMap(map.fileName)
            val maps = offlineMapManager.listLocalMaps()
            val wasActive = _uiState.value.activeOfflineMap?.fileName == map.fileName
            val updatedPrefs = if (wasActive) {
                _uiState.value.preferences.copy(activeOfflineMapFileName = null).also {
                    repository.savePreferences(it)
                }
            } else {
                _uiState.value.preferences
            }
            _uiState.update {
                it.copy(
                    preferences = updatedPrefs,
                    localOfflineMaps = maps,
                    activeOfflineMap = if (wasActive) null else it.activeOfflineMap,
                    snackbarMessage = "Mapa offline eliminado"
                )
            }
        }
    }

    fun setRouteAvatar(avatar: RouteAvatar) {
        val updated = _uiState.value.preferences.copy(routeAvatar = avatar)
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated) }
    }

    fun acceptSafetyDisclaimer() {
        val updated = _uiState.value.preferences.copy(hasAcceptedSafetyDisclaimer = true)
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated) }
    }

    // --- Módulo de Seguridad y Modo Montaña ---

    fun updateEmergencyContact(name: String, phone: String) {
        val updated = _uiState.value.preferences.copy(
            emergencyContactName = name.trim(),
            emergencyContactPhone = phone.trim()
        )
        repository.savePreferences(updated)
        _uiState.update {
            it.copy(
                preferences = updated,
                snackbarMessage = "Contacto de emergencia guardado"
            )
        }
    }

    fun setOffTrackAlertEnabled(enabled: Boolean) {
        val updated = _uiState.value.preferences.copy(offTrackAlertEnabled = enabled)
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated) }
        recomputeSafetyMetrics(recordingState.value)
    }

    fun setOffTrackThresholdMeters(meters: Int) {
        val updated = _uiState.value.preferences.copy(offTrackThresholdMeters = meters)
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated) }
        recomputeSafetyMetrics(recordingState.value)
    }

    fun toggleSosTorch() {
        val ok = sosTorchController.toggle(viewModelScope)
        if (!ok) {
            showMessage("No se detectó linterna LED disponible en este dispositivo")
        }
    }

    fun toggleEmergencyWhistle() {
        whistlePlayer.toggle(viewModelScope)
    }

    fun toggleBacktrack(context: Context) {
        val current = _safetyState.value
        if (current.isBacktrackActive) {
            _safetyState.update {
                it.copy(
                    isBacktrackActive = false,
                    backtrackTarget = null,
                    backtrackDistanceMeters = null,
                    backtrackBearingDegrees = null
                )
            }
            showMessage("Backtrack desactivado")
            return
        }

        refreshDeviceLocationForSafety(context)
        val rec = recordingState.value
        val target = rec.points.firstOrNull()
            ?: _uiState.value.guidedRoute?.points?.firstOrNull()
            ?: _uiState.value.viewedRoute?.points?.firstOrNull()
            ?: rec.currentLocation
            ?: TrackPoint(_safetyState.value.referenceLat, _safetyState.value.referenceLon)

        _safetyState.update {
            it.copy(
                isBacktrackActive = true,
                backtrackTarget = target
            )
        }
        recomputeSafetyMetrics(rec)
        showMessage("Backtrack activo: guiándote de regreso al punto de inicio")
    }

    fun refreshDeviceLocationForSafety(context: Context) {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fine || coarse) {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val loc = runCatching {
                lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            }.getOrNull()
            if (loc != null) {
                val alt = if (loc.hasAltitude()) loc.altitude else _safetyState.value.referenceAltitudeMeters
                _safetyState.update {
                    it.copy(
                        referenceLat = loc.latitude,
                        referenceLon = loc.longitude,
                        referenceAltitudeMeters = alt,
                        hasExactGpsFix = true,
                        solarInfo = MountainMath.computeSolarInfo(loc.latitude, loc.longitude)
                    )
                }
                recomputeSafetyMetrics(recordingState.value)
                return
            }
        }
        recomputeSafetyMetrics(recordingState.value)
    }

    private fun recomputeSafetyMetrics(rec: LiveRecordingState) {
        val ui = _uiState.value
        val currentSafety = _safetyState.value

        val liveLoc = rec.currentLocation
        val fallbackPt = ui.guidedRoute?.points?.firstOrNull()
            ?: ui.viewedRoute?.points?.firstOrNull()

        val lat = liveLoc?.latitude ?: if (currentSafety.hasExactGpsFix) currentSafety.referenceLat else (fallbackPt?.latitude ?: MexicoBounds.CENTER_LAT)
        val lon = liveLoc?.longitude ?: if (currentSafety.hasExactGpsFix) currentSafety.referenceLon else (fallbackPt?.longitude ?: MexicoBounds.CENTER_LON)
        val alt = rec.currentAltitudeMeters ?: liveLoc?.altitudeMeters ?: currentSafety.referenceAltitudeMeters ?: fallbackPt?.altitudeMeters

        val solar = MountainMath.computeSolarInfo(lat, lon)

        // Backtrack: distancia y rumbo directo al inicio
        val btTarget = if (currentSafety.isBacktrackActive) {
            currentSafety.backtrackTarget ?: rec.points.firstOrNull()
        } else {
            null
        }
        val btDist = btTarget?.let { GeoMath.distanceMeters(lat, lon, it.latitude, it.longitude) }
        val btBearing = btTarget?.let { MountainMath.bearingDegrees(lat, lon, it.latitude, it.longitude) }

        // Alerta Fuera de Ruta (Off-Track) cuando hay ruta guía activa y GPS disponible
        val guided = ui.guidedRoute
        var isOffTrack = false
        var offDist: Double? = null
        var offBearing: Double? = null
        var offNearest: Pair<Double, Double>? = null

        if (guided != null && ui.preferences.offTrackAlertEnabled && (liveLoc != null || currentSafety.hasExactGpsFix)) {
            val prox = MountainMath.distanceToPolylineMeters(lat, lon, guided.points)
            if (prox != null) {
                offDist = prox.distanceMeters
                offBearing = prox.bearingToTrailDegrees
                offNearest = prox.nearestLat to prox.nearestLon
                if (prox.distanceMeters > ui.preferences.offTrackThresholdMeters) {
                    isOffTrack = true
                    val now = System.currentTimeMillis()
                    if (now - lastOffTrackAlertMillis >= 20_000L) {
                        lastOffTrackAlertMillis = now
                        SosActions.vibrateAlert(getApplication(), urgent = false)
                    }
                }
            }
        }

        _safetyState.update {
            it.copy(
                referenceLat = lat,
                referenceLon = lon,
                referenceAltitudeMeters = alt,
                hasExactGpsFix = liveLoc != null || it.hasExactGpsFix,
                backtrackTarget = btTarget,
                backtrackDistanceMeters = btDist,
                backtrackBearingDegrees = btBearing,
                isOffTrack = isOffTrack,
                offTrackDistanceMeters = offDist,
                offTrackBearingDegrees = offBearing,
                offTrackNearestPoint = offNearest,
                solarInfo = solar
            )
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val size = repository.getTileCacheSizeBytes()
            _uiState.update { it.copy(tileCacheSizeBytes = size) }
        }
    }

    fun clearMapCache() {
        viewModelScope.launch {
            repository.clearTileCache()
            val size = repository.getTileCacheSizeBytes()
            _uiState.update {
                it.copy(
                    tileCacheSizeBytes = size,
                    snackbarMessage = "Caché de mapas liberada correctamente"
                )
            }
        }
    }

    // --- Búsqueda en México (Nominatim OpenStreetMap) ---

    fun setSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchResults = if (active && it.searchQuery.isBlank()) {
                    MexicoNominatimSearch.quickMexicoSpots
                } else {
                    it.searchResults
                }
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = MexicoNominatimSearch.quickMexicoSpots, isSearching = false) }
        }
    }

    fun performMexicoSearch() {
        val q = _uiState.value.searchQuery.trim()
        if (q.isEmpty()) {
            _uiState.update { it.copy(searchResults = MexicoNominatimSearch.quickMexicoSpots) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            val results = MexicoNominatimSearch.searchInMexico(q)
            _uiState.update {
                it.copy(
                    searchResults = results,
                    isSearching = false
                )
            }
        }
    }

    fun selectMexicoPlace(place: MexicoPlaceResult) {
        _uiState.update {
            it.copy(
                isSearchActive = false,
                searchQuery = place.title,
                searchedPin = place,
                cameraCommand = MapCameraCommand.MoveTo(
                    latitude = place.latitude,
                    longitude = place.longitude,
                    zoom = place.suggestedZoom
                )
            )
        }
    }

    fun clearSearchedPin() {
        _uiState.update { it.copy(searchedPin = null, searchQuery = "") }
    }

    fun centerOnMexico() {
        _uiState.update {
            it.copy(cameraCommand = MapCameraCommand.ResetMexico())
        }
    }

    fun centerOnLocation(lat: Double, lon: Double, zoom: Double = 15.5) {
        _uiState.update {
            it.copy(cameraCommand = MapCameraCommand.MoveTo(lat, lon, zoom))
        }
    }

    // --- Modo 1: Grabación GPS en vivo ---

    fun startGpsRecording(context: Context) {
        if (_uiState.value.manualDrawing.isActive) {
            _uiState.update { it.copy(manualDrawing = ManualDrawingState()) }
        }
        TrailRecordingService.start(context)
        _uiState.update {
            it.copy(
                currentTab = MainTab.MAP,
                snackbarMessage = "Grabando ruta GPS · Puedes guardar el teléfono en el bolsillo"
            )
        }
    }

    fun togglePauseGpsRecording(context: Context) {
        if (recordingState.value.isPaused) {
            TrailRecordingService.resume(context)
        } else {
            TrailRecordingService.pause(context)
        }
    }

    fun toggleBatterySaverMode(context: Context) {
        val next = !recordingState.value.isBatterySaverMode
        TrailRecordingService.setBatterySaver(context, next)
        showMessage(
            if (next) "Modo Ahorro Montaña activo · Pantalla OLED y GPS cada 12s"
            else "Modo normal restaurado · GPS cada 2.5s"
        )
    }

    fun requestStopGpsRecording(context: Context) {
        val snapshot = TrailRecordingManager.stopAndReset()
        TrailRecordingService.stop(context)
        if (snapshot.points.size < 2) {
            _uiState.update {
                it.copy(snackbarMessage = "Grabación cancelada: se necesitan al menos 2 puntos GPS")
            }
            return
        }
        _uiState.update {
            it.copy(
                pendingDraft = PendingRouteDraft(
                    points = snapshot.points,
                    waypoints = snapshot.waypoints,
                    milestoneMedia = snapshot.milestoneMedia,
                    durationMillis = snapshot.elapsedMillis,
                    origin = RouteOrigin.GPS_RECORDED,
                    defaultName = "Mi sendero GPS"
                )
            )
        }
    }

    fun attachLiveRecordingMilestoneMedia(kmNumber: Int, sourceUri: Uri) {
        viewModelScope.launch {
            val result = repository.copyMilestoneMediaToInternal(
                routeId = "live_recording",
                kmNumber = kmNumber,
                sourceUri = sourceUri
            )
            result.onSuccess { (path, isVideo) ->
                TrailRecordingManager.attachMilestoneMedia(
                    MilestoneMedia(
                        kmNumber = kmNumber,
                        mediaPath = path,
                        isVideo = isVideo
                    )
                )
                val kind = if (isVideo) "Video" else "Foto"
                showMessage("$kind agregado al Km $kmNumber de tu grabación")
            }.onFailure { err ->
                showMessage("No se pudo adjuntar el archivo: ${err.localizedMessage}")
            }
        }
    }

    fun discardGpsRecording(context: Context) {
        TrailRecordingManager.stopAndReset()
        TrailRecordingService.stop(context)
        _uiState.update { it.copy(snackbarMessage = "Grabación descartada") }
    }

    // --- Modo 2: Trazado Manual en el Mapa ---

    fun startManualDrawing() {
        if (recordingState.value.isRecording) {
            showMessage("Detén la grabación GPS antes de trazar manualmente")
            return
        }
        _uiState.update {
            it.copy(
                currentTab = MainTab.MAP,
                viewedRoute = null,
                manualDrawing = ManualDrawingState(isActive = true)
            )
        }
    }

    fun onMapTapped(latitude: Double, longitude: Double) {
        val drawing = _uiState.value.manualDrawing
        if (!drawing.isActive) return
        val newPoint = TrackPoint(
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = null,
            timestampMillis = System.currentTimeMillis()
        )
        _uiState.update {
            it.copy(
                manualDrawing = drawing.copy(points = drawing.points + newPoint)
            )
        }
    }

    fun undoManualPoint() {
        val drawing = _uiState.value.manualDrawing
        if (drawing.points.isEmpty()) return
        _uiState.update {
            it.copy(manualDrawing = drawing.copy(points = drawing.points.dropLast(1)))
        }
    }

    fun clearManualDrawing() {
        _uiState.update {
            it.copy(manualDrawing = ManualDrawingState(isActive = true))
        }
    }

    fun cancelManualDrawing() {
        _uiState.update {
            it.copy(manualDrawing = ManualDrawingState(isActive = false))
        }
    }

    fun finishManualDrawing() {
        val drawing = _uiState.value.manualDrawing
        if (drawing.points.size < 2) {
            showMessage("Toca al menos 2 puntos en el mapa para trazar tu sendero")
            return
        }
        _uiState.update {
            it.copy(
                manualDrawing = ManualDrawingState(isActive = false),
                pendingDraft = PendingRouteDraft(
                    points = drawing.points,
                    waypoints = drawing.waypoints,
                    durationMillis = 0L,
                    origin = RouteOrigin.MANUAL_DRAWN,
                    defaultName = "Sendero trazado"
                )
            )
        }
    }

    // --- Puntos de interés (Waypoints) ---

    fun openAddWaypointDialog(latitude: Double? = null, longitude: Double? = null) {
        val coords = if (latitude != null && longitude != null) {
            latitude to longitude
        } else {
            val recLoc = recordingState.value.currentLocation
            val lastManual = _uiState.value.manualDrawing.points.lastOrNull()
            when {
                recLoc != null -> recLoc.latitude to recLoc.longitude
                lastManual != null -> lastManual.latitude to lastManual.longitude
                else -> MexicoBounds.CENTER_LAT to MexicoBounds.CENTER_LON
            }
        }
        _uiState.update { it.copy(pendingWaypointCoords = coords) }
    }

    fun dismissWaypointDialog() {
        _uiState.update { it.copy(pendingWaypointCoords = null) }
    }

    fun confirmAddWaypoint(name: String, description: String, type: WaypointType) {
        val coords = _uiState.value.pendingWaypointCoords ?: return
        val wp = TrailWaypoint(
            name = name.trim().ifBlank { type.label },
            description = description.trim(),
            latitude = coords.first,
            longitude = coords.second,
            type = type
        )
        if (recordingState.value.isRecording) {
            TrailRecordingManager.addWaypoint(wp)
        } else if (_uiState.value.manualDrawing.isActive) {
            _uiState.update {
                it.copy(
                    manualDrawing = it.manualDrawing.copy(
                        waypoints = it.manualDrawing.waypoints + wp
                    )
                )
            }
        }
        _uiState.update {
            it.copy(
                pendingWaypointCoords = null,
                snackbarMessage = "Punto \"${wp.name}\" marcado en la ruta"
            )
        }
    }

    // --- Guardar, Editar, Ver, Seguir y Eliminar Rutas ---

    fun dismissSaveDraft() {
        _uiState.update { it.copy(pendingDraft = null) }
    }

    fun confirmSaveDraft(
        name: String,
        stateMexico: String,
        difficulty: TrailDifficulty,
        notes: String
    ) {
        val draft = _uiState.value.pendingDraft ?: return
        val route = TrailRoute(
            name = name.trim().ifBlank { draft.defaultName },
            stateMexico = stateMexico.ifBlank { "México" },
            difficulty = difficulty,
            origin = draft.origin,
            notes = notes.trim(),
            points = draft.points,
            waypoints = draft.waypoints,
            milestoneMedia = draft.milestoneMedia,
            durationMillis = draft.durationMillis
        )
        saveRoute(route, openOnMap = true)
        _uiState.update { it.copy(pendingDraft = null) }
    }

    fun saveCatalogCopy(catalogRoute: TrailRoute) {
        val copy = catalogRoute.copy(
            id = UUID.randomUUID().toString(),
            createdAtMillis = System.currentTimeMillis()
        )
        saveRoute(copy, openOnMap = false)
    }

    private fun saveRoute(route: TrailRoute, openOnMap: Boolean) {
        val updated = listOf(route) + _uiState.value.savedRoutes.filterNot { it.id == route.id }
        _uiState.update {
            it.copy(
                savedRoutes = updated,
                viewedRoute = if (openOnMap) route else it.viewedRoute,
                cameraCommand = if (openOnMap) MapCameraCommand.FitRoute(route) else it.cameraCommand,
                snackbarMessage = "Ruta \"${route.name}\" guardada"
            )
        }
        viewModelScope.launch {
            repository.saveAllRoutes(updated)
        }
    }

    fun updateRouteMetadata(
        routeId: String,
        newName: String,
        newState: String,
        newDifficulty: TrailDifficulty,
        newNotes: String
    ) {
        val updated = _uiState.value.savedRoutes.map { route ->
            if (route.id == routeId) {
                route.copy(
                    name = newName.trim().ifBlank { route.name },
                    stateMexico = newState.ifBlank { route.stateMexico },
                    difficulty = newDifficulty,
                    notes = newNotes.trim()
                )
            } else {
                route
            }
        }
        val edited = updated.firstOrNull { it.id == routeId }
        _uiState.update {
            it.copy(
                savedRoutes = updated,
                detailRoute = if (it.detailRoute?.id == routeId) edited else it.detailRoute,
                viewedRoute = if (it.viewedRoute?.id == routeId) edited else it.viewedRoute,
                snackbarMessage = "Cambios guardados"
            )
        }
        viewModelScope.launch { repository.saveAllRoutes(updated) }
    }

    fun deleteRoute(routeId: String) {
        val updated = _uiState.value.savedRoutes.filterNot { it.id == routeId }
        _uiState.update {
            it.copy(
                savedRoutes = updated,
                detailRoute = if (it.detailRoute?.id == routeId) null else it.detailRoute,
                viewedRoute = if (it.viewedRoute?.id == routeId) null else it.viewedRoute,
                guidedRoute = if (it.guidedRoute?.id == routeId) null else it.guidedRoute,
                snackbarMessage = "Ruta eliminada"
            )
        }
        viewModelScope.launch {
            repository.saveAllRoutes(updated)
            repository.deleteRouteMediaFolder(routeId)
        }
    }

    // --- Estudio de Video de Ruta y Multimedia cada 1 km ---

    fun openVideoStudio(route: TrailRoute) {
        val activeRoute = _uiState.value.savedRoutes.firstOrNull { it.id == route.id } ?: route
        val prefs = _uiState.value.preferences
        _uiState.update {
            it.copy(
                detailRoute = null,
                videoStudio = VideoStudioState(
                    route = activeRoute,
                    mapLayer = prefs.mapLayer,
                    avatar = prefs.routeAvatar
                )
            )
        }
    }

    fun closeVideoStudio() {
        videoGenerationJob?.cancel()
        videoGenerationJob = null
        _uiState.update { it.copy(videoStudio = null) }
    }

    fun selectVideoAspect(aspect: VideoAspect) {
        _uiState.update { state ->
            state.copy(videoStudio = state.videoStudio?.copy(aspect = aspect))
        }
    }

    fun selectVideoMapLayer(layer: MapLayerType) {
        setMapLayer(layer)
        _uiState.update { state ->
            state.copy(videoStudio = state.videoStudio?.copy(mapLayer = layer))
        }
    }

    fun selectVideoAvatar(avatar: RouteAvatar) {
        setRouteAvatar(avatar)
        _uiState.update { state ->
            state.copy(videoStudio = state.videoStudio?.copy(avatar = avatar))
        }
    }

    fun attachMediaToStudioMilestone(kmNumber: Int, sourceUri: Uri) {
        val studio = _uiState.value.videoStudio ?: return
        viewModelScope.launch {
            val targetRoute = ensureSavedEditableRoute(studio.route)
            val copyResult = repository.copyMilestoneMediaToInternal(
                routeId = targetRoute.id,
                kmNumber = kmNumber,
                sourceUri = sourceUri
            )
            copyResult.onSuccess { (path, isVideo) ->
                val existingCaption = targetRoute.milestoneMedia
                    .firstOrNull { it.kmNumber == kmNumber }
                    ?.caption
                    .orEmpty()
                val newMedia = MilestoneMedia(
                    kmNumber = kmNumber,
                    mediaPath = path,
                    isVideo = isVideo,
                    caption = existingCaption
                )
                val updatedMedia = (targetRoute.milestoneMedia.filterNot { it.kmNumber == kmNumber } + newMedia)
                    .sortedBy { it.kmNumber }
                val updatedRoute = targetRoute.copy(milestoneMedia = updatedMedia)
                persistUpdatedRoute(updatedRoute)
                val kind = if (isVideo) "Video" else "Foto"
                val kmLabel = if (kmNumber > 0) "Km $kmNumber" else "la meta"
                showMessage("$kind agregado en $kmLabel")
            }.onFailure { err ->
                showMessage("Error al cargar archivo: ${err.localizedMessage}")
            }
        }
    }

    fun updateStudioMilestoneCaption(kmNumber: Int, caption: String) {
        val studio = _uiState.value.videoStudio ?: return
        viewModelScope.launch {
            val targetRoute = ensureSavedEditableRoute(studio.route)
            val updatedMedia = targetRoute.milestoneMedia.map { m ->
                if (m.kmNumber == kmNumber) m.copy(caption = caption.trim()) else m
            }
            persistUpdatedRoute(targetRoute.copy(milestoneMedia = updatedMedia))
        }
    }

    fun removeStudioMilestoneMedia(kmNumber: Int) {
        val studio = _uiState.value.videoStudio ?: return
        viewModelScope.launch {
            val targetRoute = studio.route
            val toDelete = targetRoute.milestoneMedia.firstOrNull { it.kmNumber == kmNumber }
            if (toDelete != null) {
                repository.deleteMediaFile(toDelete.mediaPath)
            }
            val updatedMedia = targetRoute.milestoneMedia.filterNot { it.kmNumber == kmNumber }
            persistUpdatedRoute(targetRoute.copy(milestoneMedia = updatedMedia))
        }
    }

    fun generateRouteVideo(context: Context, primaryArgb: Int, tertiaryArgb: Int) {
        val studio = _uiState.value.videoStudio ?: return
        if (studio.isGenerating) return

        videoGenerationJob?.cancel()
        videoGenerationJob = viewModelScope.launch {
            _uiState.update { st ->
                st.copy(
                    videoStudio = st.videoStudio?.copy(
                        isGenerating = true,
                        generatedVideoFile = null,
                        savedToGallery = false
                    )
                )
            }
            val result = RouteVideoGenerator.generateRouteVideo(
                context = context,
                route = studio.route,
                aspect = studio.aspect,
                mapLayer = studio.mapLayer,
                avatar = studio.avatar,
                accentPrimaryArgb = primaryArgb,
                accentTertiaryArgb = tertiaryArgb,
                onProgress = { progress ->
                    _uiState.update { st ->
                        st.copy(videoStudio = st.videoStudio?.copy(progress = progress))
                    }
                }
            )
            result.onSuccess { file ->
                _uiState.update { st ->
                    st.copy(
                        videoStudio = st.videoStudio?.copy(
                            isGenerating = false,
                            generatedVideoFile = file,
                            savedToGallery = false
                        ),
                        snackbarMessage = "Video MP4 creado con éxito"
                    )
                }
            }.onFailure { err ->
                _uiState.update { st ->
                    st.copy(
                        videoStudio = st.videoStudio?.copy(isGenerating = false, progress = null),
                        snackbarMessage = "No se pudo generar el video: ${err.localizedMessage ?: "error desconocido"}"
                    )
                }
            }
        }
    }

    fun cancelVideoGeneration() {
        videoGenerationJob?.cancel()
        videoGenerationJob = null
        _uiState.update { st ->
            st.copy(
                videoStudio = st.videoStudio?.copy(isGenerating = false, progress = null),
                snackbarMessage = "Generación de video cancelada"
            )
        }
    }

    fun clearGeneratedVideoPreview() {
        _uiState.update { st ->
            st.copy(
                videoStudio = st.videoStudio?.copy(
                    generatedVideoFile = null,
                    savedToGallery = false,
                    progress = null
                )
            )
        }
    }

    fun saveGeneratedVideoToGallery(context: Context) {
        val studio = _uiState.value.videoStudio ?: return
        val file = studio.generatedVideoFile ?: return
        viewModelScope.launch {
            RouteVideoGenerator.saveVideoToGallery(context, file, studio.route.name)
                .onSuccess {
                    _uiState.update { st ->
                        st.copy(
                            videoStudio = st.videoStudio?.copy(savedToGallery = true),
                            snackbarMessage = "Video guardado en Galería (Movies/MisRutas)"
                        )
                    }
                }
                .onFailure { err ->
                    showMessage("Error al guardar en galería: ${err.localizedMessage}")
                }
        }
    }

    fun shareGeneratedVideo(context: Context) {
        val studio = _uiState.value.videoStudio ?: return
        val file = studio.generatedVideoFile ?: return
        RouteVideoGenerator.shareVideo(context, file, studio.route).onFailure { err ->
            showMessage("No se pudo compartir el video: ${err.localizedMessage}")
        }
    }

    private suspend fun ensureSavedEditableRoute(route: TrailRoute): TrailRoute {
        val existing = _uiState.value.savedRoutes.firstOrNull { it.id == route.id }
        if (existing != null) return existing
        val copy = route.copy(
            id = UUID.randomUUID().toString(),
            createdAtMillis = System.currentTimeMillis()
        )
        val updated = listOf(copy) + _uiState.value.savedRoutes
        _uiState.update { st ->
            st.copy(
                savedRoutes = updated,
                videoStudio = st.videoStudio?.copy(route = copy),
                viewedRoute = if (st.viewedRoute?.id == route.id) copy else st.viewedRoute,
                snackbarMessage = "Se guardó una copia en Mis Rutas para tus fotos y videos"
            )
        }
        repository.saveAllRoutes(updated)
        return copy
    }

    private suspend fun persistUpdatedRoute(updatedRoute: TrailRoute) {
        val updatedList = _uiState.value.savedRoutes.map { r ->
            if (r.id == updatedRoute.id) updatedRoute else r
        }.let { list ->
            if (list.any { it.id == updatedRoute.id }) list else listOf(updatedRoute) + list
        }
        _uiState.update { st ->
            st.copy(
                savedRoutes = updatedList,
                videoStudio = if (st.videoStudio?.route?.id == updatedRoute.id) {
                    st.videoStudio.copy(route = updatedRoute, generatedVideoFile = null, savedToGallery = false)
                } else {
                    st.videoStudio
                },
                viewedRoute = if (st.viewedRoute?.id == updatedRoute.id) updatedRoute else st.viewedRoute,
                detailRoute = if (st.detailRoute?.id == updatedRoute.id) updatedRoute else st.detailRoute
            )
        }
        repository.saveAllRoutes(updatedList)
    }

    fun viewRouteOnMap(route: TrailRoute) {
        _uiState.update {
            it.copy(
                currentTab = MainTab.MAP,
                viewedRoute = route,
                detailRoute = null,
                cameraCommand = MapCameraCommand.FitRoute(route)
            )
        }
    }

    fun closeViewedRoute() {
        _uiState.update { it.copy(viewedRoute = null) }
    }

    fun setGuidedRoute(route: TrailRoute?) {
        _uiState.update {
            it.copy(
                guidedRoute = route,
                viewedRoute = if (route != null) null else it.viewedRoute,
                currentTab = if (route != null) MainTab.MAP else it.currentTab,
                cameraCommand = if (route != null) MapCameraCommand.FitRoute(route) else it.cameraCommand,
                snackbarMessage = if (route != null) {
                    "Siguiendo guía: ${route.name} · Alerta fuera de ruta activa"
                } else {
                    "Guía de ruta desactivada"
                }
            )
        }
        recomputeSafetyMetrics(recordingState.value)
    }

    fun openRouteDetail(route: TrailRoute) {
        val checked = repository.loadChecklistState(route.id)
        _uiState.update {
            it.copy(
                detailRoute = route,
                detailWeather = null,
                detailWeatherError = null,
                detailChecklistCheckedIds = checked
            )
        }
        loadRouteSummitWeather(route)
    }

    fun toggleRouteChecklistItem(routeId: String, itemId: String) {
        val current = _uiState.value.detailChecklistCheckedIds
        val updated = if (itemId in current) current - itemId else current + itemId
        repository.saveChecklistState(routeId, updated)
        _uiState.update { it.copy(detailChecklistCheckedIds = updated) }
    }

    fun loadRouteSummitWeather(route: TrailRoute) {
        weatherJob?.cancel()
        weatherJob = viewModelScope.launch {
            // Muestra inmediatamente el pronóstico guardado en caché offline si existe
            val cached = weatherService.loadCachedForecast(route.id)
            _uiState.update {
                it.copy(
                    detailWeather = cached ?: it.detailWeather,
                    isLoadingDetailWeather = true,
                    detailWeatherError = null
                )
            }
            val result = weatherService.fetchSummitForecast(route)
            result.onSuccess { forecast ->
                _uiState.update {
                    it.copy(
                        detailWeather = forecast,
                        isLoadingDetailWeather = false,
                        detailWeatherError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingDetailWeather = false,
                        detailWeatherError = if (it.detailWeather == null) {
                            "Sin conexión para consultar clima (${err.localizedMessage ?: "offline"})"
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    fun closeRouteDetail() {
        weatherJob?.cancel()
        _uiState.update { it.copy(detailRoute = null) }
    }

    // --- Importar / Exportar GPX ---

    fun importGpxUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val fileName = resolveFileName(context, uri)
                ?.removeSuffix(".gpx")
                ?.removeSuffix(".GPX")
                ?: "Sendero GPX"
            val result = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    GpxHelper.importGpx(stream, fallbackName = fileName).getOrThrow()
                } ?: error("No se pudo abrir el archivo seleccionado")
            }
            result.onSuccess { route ->
                saveRoute(route, openOnMap = true)
                _uiState.update {
                    it.copy(
                        currentTab = MainTab.MAP,
                        snackbarMessage = "GPX importado: ${route.name} (${GeoMath.formatDistance(route.distanceMeters)})"
                    )
                }
            }.onFailure { err ->
                showMessage("Error al importar GPX: ${err.localizedMessage ?: "formato inválido"}")
            }
        }
    }

    fun shareRouteAsGpx(context: Context, route: TrailRoute) {
        GpxHelper.exportAndShareGpx(context, route).onFailure { err ->
            showMessage("No se pudo compartir el archivo GPX: ${err.localizedMessage}")
        }
    }

    fun saveRouteAsGpxToUri(context: Context, destinationUri: Uri, route: TrailRoute) {
        viewModelScope.launch {
            GpxHelper.saveGpxToUri(context, destinationUri, route)
                .onSuccess {
                    showMessage("Archivo GPX de \"${route.name}\" guardado correctamente")
                }
                .onFailure { err ->
                    showMessage("No se pudo guardar el archivo GPX: ${err.localizedMessage}")
                }
        }
    }

    private fun resolveFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }
}
