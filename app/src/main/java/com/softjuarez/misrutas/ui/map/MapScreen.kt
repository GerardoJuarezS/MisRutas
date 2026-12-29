package com.softjuarez.misrutas.ui.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UTurnLeft
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.data.TrailRoute
import com.softjuarez.misrutas.location.LiveRecordingState
import com.softjuarez.misrutas.network.MexicoPlaceResult
import com.softjuarez.misrutas.safety.MountainMath
import com.softjuarez.misrutas.safety.StormAlertLevel
import com.softjuarez.misrutas.ui.components.DifficultyBadge
import com.softjuarez.misrutas.ui.components.FuturisticAltimeterHud
import com.softjuarez.misrutas.viewmodel.ManualDrawingState
import com.softjuarez.misrutas.viewmodel.MisRutasUiState
import com.softjuarez.misrutas.viewmodel.MountainSafetyUiState

@Composable
fun MapScreen(
    uiState: MisRutasUiState,
    recordingState: LiveRecordingState,
    safetyState: MountainSafetyUiState,
    hasLocationPermission: Boolean,
    onMapTap: (Double, Double) -> Unit,
    onCameraCommandConsumed: () -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSelectSearchPlace: (MexicoPlaceResult) -> Unit,
    onClearSearchPin: () -> Unit,
    onOpenLayersSheet: () -> Unit,
    onOpenOfflineMapsSheet: () -> Unit,
    onOpenSafetySheet: () -> Unit,
    onRequestMyLocation: () -> Unit,
    onCenterMexico: () -> Unit,
    onStartGpsRecording: () -> Unit,
    onTogglePauseGps: () -> Unit,
    onToggleBatterySaver: () -> Unit,
    onStopGpsRecording: () -> Unit,
    onDiscardGpsRecording: () -> Unit,
    onAddWaypoint: () -> Unit,
    onAttachLiveKmMedia: (kmNumber: Int) -> Unit,
    onStartManualDraw: () -> Unit,
    onUndoManualPoint: () -> Unit,
    onClearManualDraw: () -> Unit,
    onCancelManualDraw: () -> Unit,
    onFinishManualDraw: () -> Unit,
    onFollowRoute: (TrailRoute) -> Unit,
    onStopGuidedRoute: () -> Unit,
    onOpenRouteDetail: (TrailRoute) -> Unit,
    onOpenVideoStudio: (TrailRoute) -> Unit,
    onCloseViewedRoute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current

    val backtrackPair = if (safetyState.isBacktrackActive && safetyState.backtrackTarget != null) {
        TrackPoint(safetyState.referenceLat, safetyState.referenceLon) to safetyState.backtrackTarget
    } else if (safetyState.isOffTrack && safetyState.offTrackNearestPoint != null) {
        TrackPoint(safetyState.referenceLat, safetyState.referenceLon) to
            TrackPoint(safetyState.offTrackNearestPoint.first, safetyState.offTrackNearestPoint.second)
    } else {
        null
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Mapa Open Source a pantalla completa (Offline .map/.mbtiles o Online Satelital/Topo/OSM/CyclOSM)
        OsmTrailMapView(
            mapLayer = uiState.preferences.mapLayer,
            activeOfflineMap = uiState.activeOfflineMap,
            routeAvatar = uiState.preferences.routeAvatar,
            hasLocationPermission = hasLocationPermission,
            recordingPoints = recordingState.points,
            recordingWaypoints = recordingState.waypoints,
            recordingMilestoneMedia = recordingState.milestoneMedia,
            isRecordingActive = recordingState.isRecording && !recordingState.isPaused,
            manualPoints = uiState.manualDrawing.points,
            manualWaypoints = uiState.manualDrawing.waypoints,
            isManualDrawing = uiState.manualDrawing.isActive,
            viewedRoute = uiState.viewedRoute,
            guidedRoute = uiState.guidedRoute,
            backtrackLine = backtrackPair,
            searchedPin = uiState.searchedPin,
            cameraCommand = uiState.cameraCommand,
            onCameraCommandConsumed = onCameraCommandConsumed,
            onMapTap = onMapTap,
            modifier = Modifier.fillMaxSize()
        )

        // Barra flotante superior: Buscador en México + banner de guía si está activo
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MexicoSearchOverlay(
                query = uiState.searchQuery,
                isActive = uiState.isSearchActive,
                isSearching = uiState.isSearching,
                results = uiState.searchResults,
                hasPin = uiState.searchedPin != null,
                onActiveChange = onSearchActiveChange,
                onQueryChange = onSearchQueryChange,
                onSearch = {
                    keyboard?.hide()
                    onSearchSubmit()
                },
                onSelectPlace = {
                    keyboard?.hide()
                    onSelectSearchPlace(it)
                },
                onClearPin = onClearSearchPin
            )

            // Alerta prioritaria de Fuera de Ruta (Off-Track)
            AnimatedVisibility(visible = safetyState.isOffTrack) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.error,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenSafetySheet)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.size(20.dp)
                        )
                        val dist = safetyState.offTrackDistanceMeters?.let { GeoMath.formatDistance(it) } ?: ""
                        val dir = safetyState.offTrackBearingDegrees?.let { MountainMath.cardinalDirectionEs(it) } ?: ""
                        Text(
                            text = "¡Fuera de ruta! A $dist del sendero · Regresa hacia el $dir (toca para brújula)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Banner de Backtrack activo
            AnimatedVisibility(visible = safetyState.isBacktrackActive && !safetyState.isOffTrack) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.tertiary,
                    shadowElevation = 4.dp,
                    modifier = Modifier.clickable(onClick = onOpenSafetySheet)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.UTurnLeft,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        val dist = safetyState.backtrackDistanceMeters?.let { GeoMath.formatDistance(it) } ?: "—"
                        val dir = safetyState.backtrackBearingDegrees?.let { MountainMath.cardinalDirectionEs(it) } ?: ""
                        Text(
                            text = "Backtrack al inicio: $dist rumbo $dir",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiary
                        )
                    }
                }
            }

            // Banner de Modo Offline activo (.map / .mbtiles)
            AnimatedVisibility(visible = uiState.activeOfflineMap != null) {
                uiState.activeOfflineMap?.let { offline ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shadowElevation = 4.dp,
                        modifier = Modifier.clickable(onClick = onOpenOfflineMapsSheet)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "MODO OFFLINE · ${offline.displayName}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Banner de ruta guía activa
            AnimatedVisibility(visible = uiState.guidedRoute != null) {
                uiState.guidedRoute?.let { guided ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Navigation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Siguiendo: ${guided.name}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            IconButton(
                                onClick = onStopGuidedRoute,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Quitar guía",
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Altímetro futurista flotante en tiempo real durante grabación / simulación o al ver una ruta con altitud
        val showAltimeter = !uiState.isSearchActive && (
            recordingState.isRecording ||
                (uiState.viewedRoute?.maxAltitudeMeters != null)
            )
        AnimatedVisibility(
            visible = showAltimeter,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 12.dp)
        ) {
            if (recordingState.isRecording) {
                FuturisticAltimeterHud(
                    altitudeMeters = recordingState.currentAltitudeMeters,
                    minAltitudeMeters = recordingState.minAltitudeMeters,
                    maxAltitudeMeters = recordingState.maxAltitudeMeters,
                    elevationGainMeters = recordingState.elevationGainMeters,
                    verticalDeltaMeters = recordingState.verticalDeltaMeters,
                    slopePercent = recordingState.slopePercent
                )
            } else {
                uiState.viewedRoute?.let { route ->
                    FuturisticAltimeterHud(
                        altitudeMeters = route.maxAltitudeMeters,
                        minAltitudeMeters = route.minAltitudeMeters,
                        maxAltitudeMeters = route.maxAltitudeMeters,
                        elevationGainMeters = route.elevationGainMeters,
                        verticalDeltaMeters = if (route.elevationGainMeters > 15.0) 2.0 else 0.0,
                        slopePercent = 0.0
                    )
                }
            }
        }

        // Controles flotantes del lado derecho (SOS Seguridad, Capas, Mi Ubicación, Centrar México)
        AnimatedVisibility(
            visible = !uiState.isSearchActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
        ) {
            val isSafetyUrgent = safetyState.isOffTrack ||
                safetyState.sensorState.stormLevel == StormAlertLevel.STORM_WARNING ||
                safetyState.isSosTorchOn ||
                safetyState.isWhistleOn
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.End
            ) {
                SmallFloatingActionButton(
                    onClick = onOpenSafetySheet,
                    containerColor = if (isSafetyUrgent) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    contentColor = if (isSafetyUrgent) {
                        MaterialTheme.colorScheme.onError
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.HealthAndSafety, contentDescription = "Modo Montaña y SOS")
                }
                SmallFloatingActionButton(
                    onClick = onOpenLayersSheet,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.Layers, contentDescription = "Capas de mapa")
                }
                SmallFloatingActionButton(
                    onClick = onRequestMyLocation,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = "Mi ubicación")
                }
                SmallFloatingActionButton(
                    onClick = onCenterMexico,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.Public, contentDescription = "Centrar en México")
                }
            }
        }

        // Panel inferior contextual (Grabando / Trazando / Vista de ruta / Botones de inicio)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Atribución obligatoria y orgullosa de mapas Open Source
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                modifier = Modifier.align(Alignment.Start)
            ) {
                Text(
                    text = uiState.activeOfflineMap?.let {
                        "Mapa Offline (${it.format.badge}) · © OpenStreetMap"
                    } ?: uiState.preferences.mapLayer.attribution,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }

            when {
                recordingState.isRecording -> {
                    LiveRecordingDock(
                        state = recordingState,
                        safetyState = safetyState,
                        onOpenSafetySheet = onOpenSafetySheet,
                        onTogglePause = onTogglePauseGps,
                        onToggleBatterySaver = onToggleBatterySaver,
                        onAddWaypoint = onAddWaypoint,
                        onAttachKmMedia = onAttachLiveKmMedia,
                        onStopAndSave = onStopGpsRecording,
                        onDiscard = onDiscardGpsRecording
                    )
                }

                uiState.manualDrawing.isActive -> {
                    ManualDrawingDock(
                        state = uiState.manualDrawing,
                        onUndo = onUndoManualPoint,
                        onAddWaypoint = onAddWaypoint,
                        onClear = onClearManualDraw,
                        onCancel = onCancelManualDraw,
                        onFinish = onFinishManualDraw
                    )
                }

                uiState.viewedRoute != null -> {
                    ViewedRoutePreviewCard(
                        route = uiState.viewedRoute,
                        onFollow = { onFollowRoute(uiState.viewedRoute) },
                        onCreateVideo = { onOpenVideoStudio(uiState.viewedRoute) },
                        onDetails = { onOpenRouteDetail(uiState.viewedRoute) },
                        onClose = onCloseViewedRoute
                    )
                }

                else -> {
                    IdleActionDock(
                        onStartGps = onStartGpsRecording,
                        onStartManual = onStartManualDraw
                    )
                }
            }
        }

        // Pantalla OLED Negro Puro de Ahorro Extremo de Batería en Montaña
        AnimatedVisibility(
            visible = recordingState.isRecording && recordingState.isBatterySaverMode,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            AmoledBatterySaverOverlay(
                state = recordingState,
                safetyState = safetyState,
                onExitBatterySaver = onToggleBatterySaver,
                onTogglePause = onTogglePauseGps,
                onAddWaypoint = onAddWaypoint,
                onOpenSafetySheet = onOpenSafetySheet,
                onStopAndSave = onStopGpsRecording
            )
        }
    }
}

@Composable
private fun MexicoSearchOverlay(
    query: String,
    isActive: Boolean,
    isSearching: Boolean,
    results: List<MexicoPlaceResult>,
    hasPin: Boolean,
    onActiveChange: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectPlace: (MexicoPlaceResult) -> Unit,
    onClearPin: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (isActive) onActiveChange(false) else onActiveChange(true)
                }) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Buscar en México",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                TextField(
                    value = query,
                    onValueChange = {
                        if (!isActive) onActiveChange(true)
                        onQueryChange(it)
                    },
                    placeholder = {
                        Text(
                            text = "Buscar cerro, parque o ciudad en México…",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onActiveChange(true) }
                )
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(20.dp),
                        strokeWidth = 2.5.dp
                    )
                } else if (query.isNotEmpty() || isActive || hasPin) {
                    IconButton(onClick = {
                        if (query.isNotEmpty() || hasPin) {
                            onClearPin()
                            onActiveChange(false)
                        } else {
                            onActiveChange(false)
                        }
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
                    }
                }
            }

            AnimatedVisibility(visible = isActive) {
                Column {
                    HorizontalDivider()
                    if (query.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSearch() }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Buscar \"$query\" en OpenStreetMap México",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        HorizontalDivider()
                    }

                    if (results.isEmpty() && !isSearching) {
                        Text(
                            text = "Sin resultados en México. Intenta con el nombre de un municipio o parque nacional.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                        ) {
                            items(results) { place ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectPlace(place) }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Place,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = place.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = place.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IdleActionDock(
    onStartGps: () -> Unit,
    onStartManual: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ExtendedFloatingActionButton(
            onClick = onStartGps,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(22.dp),
            icon = { Icon(Icons.Rounded.FiberManualRecord, contentDescription = null) },
            text = { Text("Grabar GPS", fontWeight = FontWeight.SemiBold) },
            modifier = Modifier.weight(1f)
        )
        ExtendedFloatingActionButton(
            onClick = onStartManual,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = RoundedCornerShape(22.dp),
            icon = { Icon(Icons.Rounded.Draw, contentDescription = null) },
            text = { Text("Trazar mapa", fontWeight = FontWeight.SemiBold) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LiveRecordingDock(
    state: LiveRecordingState,
    safetyState: MountainSafetyUiState,
    onOpenSafetySheet: () -> Unit,
    onTogglePause: () -> Unit,
    onToggleBatterySaver: () -> Unit,
    onAddWaypoint: () -> Unit,
    onAttachKmMedia: (Int) -> Unit,
    onStopAndSave: () -> Unit,
    onDiscard: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (state.isPaused) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.size(10.dp)
                    ) {}
                    Text(
                        text = if (state.isPaused) "Grabación en pausa" else "Grabando sendero GPS",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.clickable(onClick = onToggleBatterySaver)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.BatterySaver,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Ahorro OLED",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Text(
                        text = state.accuracyMeters?.let { "±${it.toInt()}m" } ?: "GPS…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryColumn("Distancia", GeoMath.formatDistance(state.distanceMeters))
                TelemetryColumn("Tiempo", GeoMath.formatDuration(state.elapsedMillis))
                TelemetryColumn("Altitud", GeoMath.formatAltitude(state.currentAltitudeMeters))
                TelemetryColumn("Desnivel +", GeoMath.formatElevationGain(state.elevationGainMeters))
            }

            // Franja compacta de Luz Solar y Barómetro en vivo
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSafetySheet)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.WbTwilight,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Text(
                            text = "Atardecer ${safetyState.solarInfo.formatMinutes(safetyState.solarInfo.sunsetMinutesOfDay)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = safetyState.sensorState.stormLevel.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (safetyState.sensorState.stormLevel == StormAlertLevel.STORM_WARNING) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (state.completedKilometers >= 1) {
                val currentKm = state.completedKilometers
                val hasMedia = state.milestoneMedia.any { it.kmNumber == currentKm }
                FilledTonalButton(
                    onClick = { onAttachKmMedia(currentKm) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (hasMedia) {
                            "Km $currentKm alcanzado · Cambiar foto/video"
                        } else {
                            "¡Km $currentKm alcanzado! Agregar foto o video"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (state.isPaused) "Reanudar" else "Pausar")
                }

                FilledTonalIconButton(
                    onClick = onAddWaypoint,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.AddLocationAlt, contentDescription = "Marcar punto")
                }

                Button(
                    onClick = onStopAndSave,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Guardar")
                }

                IconButton(onClick = onDiscard) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Descartar grabación",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun ManualDrawingDock(
    state: ManualDrawingState,
    onUndo: () -> Unit,
    onAddWaypoint: () -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
    onFinish: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Trazar sendero en el mapa",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Toca el mapa para ir marcando tu recorrido",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancelar trazado")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryColumn("Distancia", GeoMath.formatDistance(state.distanceMeters))
                TelemetryColumn("Puntos", "${state.points.size}")
                TelemetryColumn("Referencias", "${state.waypoints.size}")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onUndo,
                    enabled = state.points.isNotEmpty(),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Deshacer")
                }

                FilledTonalIconButton(
                    onClick = onAddWaypoint,
                    enabled = state.points.isNotEmpty(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.AddLocationAlt, contentDescription = "Agregar referencia")
                }

                IconButton(
                    onClick = onClear,
                    enabled = state.points.isNotEmpty()
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Limpiar trazo")
                }

                Button(
                    onClick = onFinish,
                    enabled = state.points.size >= 2,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Guardar")
                }
            }
        }
    }
}

@Composable
private fun ViewedRoutePreviewCard(
    route: TrailRoute,
    onFollow: () -> Unit,
    onCreateVideo: () -> Unit,
    onDetails: () -> Unit,
    onClose: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DifficultyBadge(difficulty = route.difficulty)
                        Text(
                            text = route.stateMexico,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = route.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar vista previa")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryColumn("Distancia", GeoMath.formatDistance(route.distanceMeters))
                TelemetryColumn("Desnivel +", GeoMath.formatElevationGain(route.elevationGainMeters))
                TelemetryColumn("Altitud máx.", GeoMath.formatAltitude(route.maxAltitudeMeters))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCreateVideo,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1.1f)
                ) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Crear video")
                }
                FilledTonalButton(
                    onClick = onFollow,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Seguir")
                }
                FilledTonalIconButton(
                    onClick = onDetails,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = "Detalles y GPX")
                }
            }
        }
    }
}

@Composable
private fun TelemetryColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Pantalla negra pura AMOLED (#000000) para ahorro extremo de batería en ascensos largos (6-10 h).
 * Apaga píxeles OLED y reduce el muestreo GPS a 12 s / 8 m manteniendo acceso instantáneo a SOS.
 */
@Composable
private fun AmoledBatterySaverOverlay(
    state: LiveRecordingState,
    safetyState: MountainSafetyUiState,
    onExitBatterySaver: () -> Unit,
    onTogglePause: () -> Unit,
    onAddWaypoint: () -> Unit,
    onOpenSafetySheet: () -> Unit,
    onStopAndSave: () -> Unit
) {
    val accentMint = Color(0xFF5EF2A0)
    val mutedWhite = Color(0xFFAAB8B0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Encabezado mínimo
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.BatterySaver, contentDescription = null, tint = accentMint, modifier = Modifier.size(18.dp))
                Text(
                    text = "AHORRO MONTAÑA · GPS 12s",
                    color = accentMint,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = onExitBatterySaver,
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("Ver mapa", color = Color.White)
            }
        }

        // Métricas gigantes de alto contraste
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("DISTANCIA", color = mutedWhite, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
                Text(
                    text = GeoMath.formatDistance(state.distanceMeters),
                    color = Color.White,
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ALTITUD", color = mutedWhite, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    Text(
                        text = GeoMath.formatAltitude(state.currentAltitudeMeters),
                        color = accentMint,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("DESNIVEL +", color = mutedWhite, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    Text(
                        text = GeoMath.formatElevationGain(state.elevationGainMeters),
                        color = Color.White,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("TIEMPO", color = mutedWhite, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    Text(
                        text = GeoMath.formatDuration(state.elapsedMillis),
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ATARDECER", color = mutedWhite, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    Text(
                        text = safetyState.solarInfo.formatMinutes(safetyState.solarInfo.sunsetMinutesOfDay),
                        color = Color(0xFFFFB74D),
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            if (safetyState.isOffTrack) {
                Text(
                    text = "⚠️ FUERA DE RUTA · Toca SOS para brújula",
                    color = Color(0xFFFF6B6B),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Controles esenciales en modo ahorro
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenSafetySheet,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, tint = Color(0xFFFF6B6B))
                    Spacer(Modifier.width(6.dp))
                    Text("SOS / Brújula", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onAddWaypoint,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("+ Punto", color = Color.White)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        tint = Color.White
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.isPaused) "Reanudar" else "Pausar", color = Color.White)
                }
                Button(
                    onClick = onStopAndSave,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentMint,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Guardar", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
