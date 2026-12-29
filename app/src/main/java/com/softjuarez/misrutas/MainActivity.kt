package com.softjuarez.misrutas

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.softjuarez.misrutas.data.GpxHelper
import com.softjuarez.misrutas.data.TrailRoute
import com.softjuarez.misrutas.ui.dialogs.AboutAndCreditsSheet
import com.softjuarez.misrutas.ui.dialogs.AddWaypointDialog
import com.softjuarez.misrutas.ui.dialogs.FirstLaunchSafetyDisclaimerDialog
import com.softjuarez.misrutas.ui.dialogs.MapLayerAndSettingsSheet
import com.softjuarez.misrutas.ui.dialogs.RouteDetailSheet
import com.softjuarez.misrutas.ui.dialogs.SaveDraftDialog
import com.softjuarez.misrutas.ui.explore.MexicoExploreScreen
import com.softjuarez.misrutas.ui.map.MapScreen
import com.softjuarez.misrutas.ui.offline.OfflineMapsSheet
import com.softjuarez.misrutas.ui.routes.MyRoutesScreen
import com.softjuarez.misrutas.ui.safety.MountainSafetySheet
import com.softjuarez.misrutas.ui.theme.MisRutasTheme
import com.softjuarez.misrutas.ui.video.RouteVideoStudioSheet
import com.softjuarez.misrutas.viewmodel.MainTab
import com.softjuarez.misrutas.viewmodel.MisRutasViewModel

class MainActivity : ComponentActivity() {

    private var incomingGpxUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incomingGpxUri = extractIncomingGpxUri(intent)
        setContent {
            MisRutasApp(
                incomingGpxUri = incomingGpxUri,
                onIncomingGpxConsumed = { incomingGpxUri = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingGpxUri(intent)?.let { uri ->
            incomingGpxUri = uri
        }
    }

    private fun extractIncomingGpxUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                }
                streamUri ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        }
    }
}

@Composable
fun MisRutasApp(
    incomingGpxUri: Uri? = null,
    onIncomingGpxConsumed: () -> Unit = {},
    viewModel: MisRutasViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
    val safetyState by viewModel.safetyState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showLayersAndSettings by remember { mutableStateOf(false) }
    var showOfflineMapsSheet by remember { mutableStateOf(false) }
    var showSafetySheet by remember { mutableStateOf(false) }
    var showAboutCreditsSheet by remember { mutableStateOf(false) }

    var hasLocationPermission by remember {
        mutableStateOf(checkLocationPermission(context))
    }
    var pendingActionAfterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
            (result[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        hasLocationPermission = granted || checkLocationPermission(context)
        if (hasLocationPermission) {
            pendingActionAfterPermission?.invoke()
        } else {
            viewModel.showMessage("Se requiere permiso de ubicación para usar el GPS en senderos")
        }
        pendingActionAfterPermission = null
    }

    val gpxImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importGpxUri(context, uri)
        }
    }

    var pendingRouteToSaveGpx by remember { mutableStateOf<TrailRoute?>(null) }
    val gpxExportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        val route = pendingRouteToSaveGpx
        pendingRouteToSaveGpx = null
        if (uri != null && route != null) {
            viewModel.saveRouteAsGpxToUri(context, uri, route)
        }
    }

    LaunchedEffect(incomingGpxUri) {
        val uri = incomingGpxUri ?: return@LaunchedEffect
        viewModel.importGpxUri(context, uri)
        onIncomingGpxConsumed()
    }

    var pendingLiveKmForMedia by remember { mutableStateOf<Int?>(null) }
    val liveKmMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val km = pendingLiveKmForMedia
        pendingLiveKmForMedia = null
        if (uri != null && km != null) {
            viewModel.attachLiveRecordingMilestoneMedia(km, uri)
        }
    }

    fun runWithLocationPermission(requestNotificationToo: Boolean = false, action: () -> Unit) {
        if (checkLocationPermission(context)) {
            hasLocationPermission = true
            action()
        } else {
            pendingActionAfterPermission = action
            val perms = buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (requestNotificationToo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    fun moveToCurrentDeviceLocation() {
        val recLoc = recordingState.currentLocation
        if (recLoc != null) {
            viewModel.centerOnLocation(recLoc.latitude, recLoc.longitude)
            return
        }
        val last = getLastKnownLocation(context)
        if (last != null) {
            viewModel.centerOnLocation(last.first, last.second)
        } else {
            viewModel.showMessage("Buscando señal GPS… asegúrate de tener la ubicación encendida")
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    MisRutasTheme(
        themeMode = uiState.preferences.themeMode,
        dynamicColor = uiState.preferences.dynamicColor
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = uiState.currentTab == MainTab.MAP,
                        onClick = { viewModel.selectTab(MainTab.MAP) },
                        icon = { Icon(Icons.Rounded.Map, contentDescription = null) },
                        label = { Text(MainTab.MAP.label) }
                    )
                    NavigationBarItem(
                        selected = uiState.currentTab == MainTab.MY_ROUTES,
                        onClick = { viewModel.selectTab(MainTab.MY_ROUTES) },
                        icon = { Icon(Icons.Rounded.Bookmark, contentDescription = null) },
                        label = { Text(MainTab.MY_ROUTES.label) }
                    )
                    NavigationBarItem(
                        selected = uiState.currentTab == MainTab.MEXICO,
                        onClick = { viewModel.selectTab(MainTab.MEXICO) },
                        icon = { Icon(Icons.Rounded.Explore, contentDescription = null) },
                        label = { Text(MainTab.MEXICO.label) }
                    )
                }
            }
        ) { innerPadding ->
            when (uiState.currentTab) {
                MainTab.MAP -> {
                    MapScreen(
                        uiState = uiState,
                        recordingState = recordingState,
                        safetyState = safetyState,
                        hasLocationPermission = hasLocationPermission,
                        onMapTap = viewModel::onMapTapped,
                        onCameraCommandConsumed = viewModel::consumeCameraCommand,
                        onSearchActiveChange = viewModel::setSearchActive,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onSearchSubmit = viewModel::performMexicoSearch,
                        onSelectSearchPlace = viewModel::selectMexicoPlace,
                        onClearSearchPin = viewModel::clearSearchedPin,
                        onOpenLayersSheet = {
                            viewModel.refreshCacheSize()
                            showLayersAndSettings = true
                        },
                        onOpenOfflineMapsSheet = {
                            viewModel.refreshOfflineMaps()
                            showOfflineMapsSheet = true
                        },
                        onOpenSafetySheet = {
                            viewModel.refreshDeviceLocationForSafety(context)
                            showSafetySheet = true
                        },
                        onRequestMyLocation = {
                            runWithLocationPermission { moveToCurrentDeviceLocation() }
                        },
                        onCenterMexico = viewModel::centerOnMexico,
                        onStartGpsRecording = {
                            runWithLocationPermission(requestNotificationToo = true) {
                                viewModel.startGpsRecording(context)
                                moveToCurrentDeviceLocation()
                            }
                        },
                        onTogglePauseGps = { viewModel.togglePauseGpsRecording(context) },
                        onToggleBatterySaver = { viewModel.toggleBatterySaverMode(context) },
                        onStopGpsRecording = { viewModel.requestStopGpsRecording(context) },
                        onDiscardGpsRecording = { viewModel.discardGpsRecording(context) },
                        onAddWaypoint = { viewModel.openAddWaypointDialog() },
                        onAttachLiveKmMedia = { km ->
                            pendingLiveKmForMedia = km
                            liveKmMediaLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        onStartManualDraw = viewModel::startManualDrawing,
                        onUndoManualPoint = viewModel::undoManualPoint,
                        onClearManualDraw = viewModel::clearManualDrawing,
                        onCancelManualDraw = viewModel::cancelManualDrawing,
                        onFinishManualDraw = viewModel::finishManualDrawing,
                        onFollowRoute = { viewModel.setGuidedRoute(it) },
                        onStopGuidedRoute = { viewModel.setGuidedRoute(null) },
                        onOpenRouteDetail = viewModel::openRouteDetail,
                        onOpenVideoStudio = viewModel::openVideoStudio,
                        onCloseViewedRoute = viewModel::closeViewedRoute,
                        modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
                    )
                }

                MainTab.MY_ROUTES -> {
                    MyRoutesScreen(
                        routes = uiState.savedRoutes,
                        onImportGpx = {
                            gpxImportLauncher.launch(
                                arrayOf(
                                    "application/gpx+xml",
                                    "application/xml",
                                    "text/xml",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        },
                        onOpenRouteDetail = viewModel::openRouteDetail,
                        onViewRouteOnMap = viewModel::viewRouteOnMap,
                        onCreateRouteVideo = viewModel::openVideoStudio,
                        onShareRouteGpx = { viewModel.shareRouteAsGpx(context, it) },
                        onStartGpsRecording = {
                            runWithLocationPermission(requestNotificationToo = true) {
                                viewModel.startGpsRecording(context)
                                moveToCurrentDeviceLocation()
                            }
                        },
                        onStartManualDraw = viewModel::startManualDrawing,
                        modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
                    )
                }

                MainTab.MEXICO -> {
                    MexicoExploreScreen(
                        catalogRoutes = uiState.catalogRoutes,
                        onOpenRouteDetail = viewModel::openRouteDetail,
                        onViewRouteOnMap = viewModel::viewRouteOnMap,
                        onSaveCatalogCopy = viewModel::saveCatalogCopy,
                        onOpenSettings = {
                            viewModel.refreshCacheSize()
                            showLayersAndSettings = true
                        },
                        modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
                    )
                }
            }
        }

        // Diálogo para guardar ruta nueva (GPS o trazada manualmente)
        uiState.pendingDraft?.let { draft ->
            SaveDraftDialog(
                draft = draft,
                onDismiss = viewModel::dismissSaveDraft,
                onConfirm = viewModel::confirmSaveDraft
            )
        }

        // Diálogo para agregar punto de interés (Waypoint)
        if (uiState.pendingWaypointCoords != null) {
            AddWaypointDialog(
                onDismiss = viewModel::dismissWaypointDialog,
                onConfirm = viewModel::confirmAddWaypoint
            )
        }

        // Hoja de detalles completos de una ruta + clima de cumbre + tiempo MIDE + mapa offline detallado + GPX
        uiState.detailRoute?.let { route ->
            val isSaved = uiState.savedRoutes.any { it.id == route.id }
            val corridorEst = remember(route.id, route.points.size) {
                viewModel.estimateRouteCorridor(route)
            }
            RouteDetailSheet(
                route = route,
                isUserSaved = isSaved,
                defaultMapLayer = uiState.preferences.mapLayer,
                corridorEstimate = corridorEst,
                offlineDownloadProgress = uiState.offlineDownloadProgress,
                summitWeather = uiState.detailWeather,
                isLoadingWeather = uiState.isLoadingDetailWeather,
                weatherError = uiState.detailWeatherError,
                checkedGearIds = uiState.detailChecklistCheckedIds,
                onToggleGearItem = { itemId -> viewModel.toggleRouteChecklistItem(route.id, itemId) },
                onRefreshWeather = { viewModel.loadRouteSummitWeather(route) },
                onDownloadRouteOffline = { layer -> viewModel.downloadRouteCorridorOffline(route, layer) },
                onCancelOfflineDownload = viewModel::cancelOfflineMapTransfer,
                onDismiss = viewModel::closeRouteDetail,
                onViewOnMap = { viewModel.viewRouteOnMap(route) },
                onFollowRoute = {
                    viewModel.closeRouteDetail()
                    viewModel.setGuidedRoute(route)
                },
                onOpenVideoStudio = { viewModel.openVideoStudio(route) },
                onShareGpx = { viewModel.shareRouteAsGpx(context, route) },
                onSaveGpxFile = {
                    pendingRouteToSaveGpx = route
                    gpxExportFileLauncher.launch(GpxHelper.suggestedGpxFileName(route))
                },
                onSaveCatalogCopy = {
                    viewModel.saveCatalogCopy(route)
                    viewModel.closeRouteDetail()
                },
                onEditRoute = { newName, newState, newDiff, newNotes ->
                    viewModel.updateRouteMetadata(route.id, newName, newState, newDiff, newNotes)
                },
                onDeleteRoute = { viewModel.deleteRoute(route.id) }
            )
        }

        // Hoja de estudio de video animado con fotos/videos cada 1 km
        uiState.videoStudio?.let { studioState ->
            RouteVideoStudioSheet(
                state = studioState,
                onDismiss = viewModel::closeVideoStudio,
                onSelectAspect = viewModel::selectVideoAspect,
                onSelectMapLayer = viewModel::selectVideoMapLayer,
                onSelectAvatar = viewModel::selectVideoAvatar,
                onAttachMedia = viewModel::attachMediaToStudioMilestone,
                onUpdateCaption = viewModel::updateStudioMilestoneCaption,
                onRemoveMedia = viewModel::removeStudioMilestoneMedia,
                onStartGenerate = { primaryArgb, tertiaryArgb ->
                    viewModel.generateRouteVideo(context, primaryArgb, tertiaryArgb)
                },
                onCancelGenerate = viewModel::cancelVideoGeneration,
                onClearGeneratedVideo = viewModel::clearGeneratedVideoPreview,
                onSaveToGallery = { viewModel.saveGeneratedVideoToGallery(context) },
                onShareVideo = { viewModel.shareGeneratedVideo(context) }
            )
        }

        // Hoja de Modo Montaña y Seguridad (SOS, Backtrack, Off-Track, Luz Solar, Barómetro)
        if (showSafetySheet) {
            val activeName = uiState.guidedRoute?.name ?: uiState.viewedRoute?.name
            MountainSafetySheet(
                safetyState = safetyState,
                preferences = uiState.preferences,
                activeRouteName = activeName,
                onDismiss = { showSafetySheet = false },
                onToggleSosTorch = viewModel::toggleSosTorch,
                onToggleWhistle = viewModel::toggleEmergencyWhistle,
                onToggleBacktrack = { viewModel.toggleBacktrack(context) },
                onSaveEmergencyContact = viewModel::updateEmergencyContact,
                onSetOffTrackEnabled = viewModel::setOffTrackAlertEnabled,
                onSetOffTrackThreshold = viewModel::setOffTrackThresholdMeters,
                onMessage = viewModel::showMessage
            )
        }

        // Hoja de gestión de Mapas Offline (por Estado de México, Mapsforge .map, .zip, .mbtiles)
        if (showOfflineMapsSheet) {
            OfflineMapsSheet(
                localMaps = uiState.localOfflineMaps,
                activeOfflineMap = uiState.activeOfflineMap,
                defaultLayer = uiState.preferences.mapLayer,
                catalogPackages = viewModel.offlineCatalogPackages,
                downloadProgress = uiState.offlineDownloadProgress,
                onDismiss = { showOfflineMapsSheet = false },
                onActivateOfflineMap = viewModel::activateOfflineMap,
                onDeleteOfflineMap = viewModel::deleteOfflineMap,
                onDownloadStateMap = viewModel::downloadStateOfflineMap,
                onDownloadCatalogPackage = viewModel::downloadOfflinePackage,
                onCancelDownload = viewModel::cancelOfflineMapTransfer,
                onImportOfflineUri = viewModel::importOfflineMapUri
            )
        }

        // Hoja de capas Open Source, Material You y caché offline
        if (showLayersAndSettings) {
            MapLayerAndSettingsSheet(
                preferences = uiState.preferences,
                tileCacheSizeBytes = uiState.tileCacheSizeBytes,
                offlineMapsCount = uiState.localOfflineMaps.size,
                activeOfflineMapName = uiState.activeOfflineMap?.displayName,
                onDismiss = { showLayersAndSettings = false },
                onSelectMapLayer = viewModel::setMapLayer,
                onOpenOfflineMaps = {
                    viewModel.refreshOfflineMaps()
                    showOfflineMapsSheet = true
                },
                onOpenAboutAndCredits = { showAboutCreditsSheet = true },
                onSelectRouteAvatar = viewModel::setRouteAvatar,
                onToggleDynamicColor = viewModel::setDynamicColor,
                onSelectThemeMode = viewModel::setThemeMode,
                onClearTileCache = viewModel::clearMapCache
            )
        }

        // Hoja de Acerca de, Créditos (Gerardo Juárez @gjsalmoran) y Licencias Open-Source
        if (showAboutCreditsSheet) {
            AboutAndCreditsSheet(
                onDismiss = { showAboutCreditsSheet = false }
            )
        }

        // Aviso de seguridad en montaña la primera vez que se abre la app
        if (!uiState.preferences.hasAcceptedSafetyDisclaimer) {
            FirstLaunchSafetyDisclaimerDialog(
                onAccept = viewModel::acceptSafetyDisclaimer
            )
        }
    }
}

private fun checkLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

private fun getLastKnownLocation(context: Context): Pair<Double, Double>? {
    if (!checkLocationPermission(context)) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    return runCatching {
        val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        if (loc != null) loc.latitude to loc.longitude else null
    }.getOrNull()
}
