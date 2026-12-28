package com.softjuarez.misrutas.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
    val snackbarMessage: String? = null
)

class MisRutasViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TrailRepository(application)
    private var videoGenerationJob: Job? = null

    private val _uiState = MutableStateFlow(
        MisRutasUiState(preferences = repository.loadPreferences())
    )
    val uiState: StateFlow<MisRutasUiState> = _uiState.asStateFlow()

    val recordingState: StateFlow<LiveRecordingState> = TrailRecordingManager.state

    init {
        viewModelScope.launch {
            val routes = repository.loadSavedRoutes()
            val cacheBytes = repository.getTileCacheSizeBytes()
            _uiState.update { it.copy(savedRoutes = routes, tileCacheSizeBytes = cacheBytes) }
        }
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
        val updated = _uiState.value.preferences.copy(mapLayer = layer)
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated) }
    }

    fun setRouteAvatar(avatar: RouteAvatar) {
        val updated = _uiState.value.preferences.copy(routeAvatar = avatar)
        repository.savePreferences(updated)
        _uiState.update { it.copy(preferences = updated) }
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
                    "Siguiendo guía: ${route.name}"
                } else {
                    "Guía de ruta desactivada"
                }
            )
        }
    }

    fun openRouteDetail(route: TrailRoute) {
        _uiState.update { it.copy(detailRoute = route) }
    }

    fun closeRouteDetail() {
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

    private fun resolveFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }
}
