package com.softjuarez.misrutas.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.KilometerMilestone
import com.softjuarez.misrutas.data.MapLayerType
import com.softjuarez.misrutas.data.MexicoBounds
import com.softjuarez.misrutas.data.MilestoneMedia
import com.softjuarez.misrutas.data.RouteAvatar
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.data.TrailRoute
import com.softjuarez.misrutas.data.TrailWaypoint
import com.softjuarez.misrutas.network.MexicoPlaceResult
import com.softjuarez.misrutas.offline.LocalOfflineMap
import com.softjuarez.misrutas.offline.OfflineMapFormat
import com.softjuarez.misrutas.offline.OfflineMapManager
import com.softjuarez.misrutas.ui.components.AvatarCanvasDrawer
import com.softjuarez.misrutas.viewmodel.MapCameraCommand
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.mapsforge.MapsForgeTileProvider
import org.osmdroid.mapsforge.MapsForgeTileSource
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.modules.OfflineTileProvider
import org.osmdroid.tileprovider.tilesource.FileBasedTileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.ScaleBarOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

private fun buildTileSource(layer: MapLayerType): OnlineTileSourceBase {
    return when (layer) {
        MapLayerType.SATELLITE -> object : OnlineTileSourceBase(
            "EsriWorldImagery",
            0,
            18,
            256,
            "",
            arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"),
            layer.attribution
        ) {
            override fun getTileURLString(pMapTileIndex: Long): String {
                val z = MapTileIndex.getZoom(pMapTileIndex)
                val x = MapTileIndex.getX(pMapTileIndex)
                val y = MapTileIndex.getY(pMapTileIndex)
                return "$baseUrl$z/$y/$x"
            }
        }

        MapLayerType.OPEN_TOPO_MAP -> XYTileSource(
            "OpenTopoMap",
            0,
            17,
            256,
            ".png",
            arrayOf(
                "https://a.tile.opentopomap.org/",
                "https://b.tile.opentopomap.org/",
                "https://c.tile.opentopomap.org/"
            ),
            layer.attribution
        )

        MapLayerType.OSM_STANDARD -> TileSourceFactory.MAPNIK

        MapLayerType.CYCLOSM_TRAILS -> XYTileSource(
            "CyclOSM",
            0,
            19,
            256,
            ".png",
            arrayOf(
                "https://a.tile-cyclosm.openstreetmap.fr/cyclosm/",
                "https://b.tile-cyclosm.openstreetmap.fr/cyclosm/",
                "https://c.tile-cyclosm.openstreetmap.fr/cyclosm/"
            ),
            layer.attribution
        )
    }
}

private fun createPinDrawable(
    context: android.content.Context,
    fillColor: Int,
    strokeColor: Int = AndroidColor.WHITE,
    radiusPx: Int = 18
): BitmapDrawable {
    val size = radiusPx * 2 + 12
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = size / 2f
    val cy = size / 2f

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(65, 0, 0, 0)
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy + 3f, radiusPx.toFloat(), shadowPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, radiusPx.toFloat(), fillPaint)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    canvas.drawCircle(cx, cy, radiusPx.toFloat() - 2.5f, borderPaint)

    return BitmapDrawable(context.resources, bmp)
}

private fun createKilometerBadgeDrawable(
    context: android.content.Context,
    kmNumber: Int,
    hasMedia: Boolean,
    bgColor: Int
): BitmapDrawable {
    val label = if (hasMedia) "${kmNumber} km ★" else "${kmNumber} km"
    val density = context.resources.displayMetrics.density
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 11f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val textW = textPaint.measureText(label)
    val padH = 9f * density
    val height = (24f * density).toInt().coerceAtLeast(36)
    val width = (textW + padH * 2f).toInt().coerceAtLeast(60)
    val padShadow = (3f * density).toInt()

    val bmp = Bitmap.createBitmap(width + padShadow * 2, height + padShadow * 2, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val rect = RectF(
        padShadow.toFloat(),
        padShadow.toFloat(),
        (width + padShadow).toFloat(),
        (height + padShadow).toFloat()
    )
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(65, 0, 0, 0)
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(
        RectF(rect.left, rect.top + 2f * density, rect.right, rect.bottom + 2f * density),
        height / 2f,
        height / 2f,
        shadowPaint
    )

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bgColor
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(rect, height / 2f, height / 2f, fillPaint)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    canvas.drawRoundRect(rect, height / 2f, height / 2f, borderPaint)

    val fm = textPaint.fontMetrics
    val textX = rect.centerX() - textW / 2f
    val textY = rect.centerY() - (fm.ascent + fm.descent) / 2f
    canvas.drawText(label, textX, textY, textPaint)

    return BitmapDrawable(context.resources, bmp)
}

@Composable
fun OsmTrailMapView(
    mapLayer: MapLayerType,
    activeOfflineMap: LocalOfflineMap?,
    routeAvatar: RouteAvatar,
    hasLocationPermission: Boolean,
    recordingPoints: List<TrackPoint>,
    recordingWaypoints: List<TrailWaypoint>,
    recordingMilestoneMedia: List<MilestoneMedia>,
    isRecordingActive: Boolean,
    manualPoints: List<TrackPoint>,
    manualWaypoints: List<TrailWaypoint>,
    isManualDrawing: Boolean,
    viewedRoute: TrailRoute?,
    guidedRoute: TrailRoute?,
    backtrackLine: Pair<TrackPoint, TrackPoint>?,
    searchedPin: MexicoPlaceResult?,
    cameraCommand: MapCameraCommand?,
    onCameraCommandConsumed: () -> Unit,
    onMapTap: (Double, Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val primaryColor = MaterialTheme.colorScheme.primary.toArgb()
    val tertiaryColor = MaterialTheme.colorScheme.tertiary.toArgb()

    val latestOnMapTap by rememberUpdatedState(onMapTap)
    val latestIsManualDrawing by rememberUpdatedState(isManualDrawing)

    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var myLocationOverlayRef by remember { mutableStateOf<MyLocationNewOverlay?>(null) }
    var currentAppliedSourceKey by remember { mutableStateOf<String?>(null) }
    var lastHandledCommandId by remember { mutableStateOf<Long?>(null) }

    val mapView = remember {
        MapView(context).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 4.6
            maxZoomLevel = 18.5
            isHorizontalMapRepetitionEnabled = false
            isVerticalMapRepetitionEnabled = false
            setScrollableAreaLimitDouble(
                BoundingBox(
                    MexicoBounds.NORTH,
                    MexicoBounds.EAST,
                    MexicoBounds.SOUTH,
                    MexicoBounds.WEST
                )
            )
            setTileSource(buildTileSource(mapLayer))
            controller.setZoom(MexicoBounds.DEFAULT_ZOOM)
            controller.setCenter(GeoPoint(MexicoBounds.CENTER_LAT, MexicoBounds.CENTER_LON))
            currentAppliedSourceKey = "online:${mapLayer.id}"
        }
    }

    val scaleBarOverlay = remember(mapView) {
        ScaleBarOverlay(mapView).apply {
            setCentred(false)
            setScaleBarOffset(28, 220)
        }
    }

    val tapOverlay = remember {
        MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                if (p != null && latestIsManualDrawing) {
                    latestOnMapTap(p.latitude, p.longitude)
                    return true
                }
                return false
            }

            override fun longPressHelper(p: GeoPoint?): Boolean = false
        })
    }

    DisposableEffect(lifecycleOwner, mapView) {
        mapViewRef = mapView
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            myLocationOverlayRef?.disableMyLocation()
            mapView.onDetach()
        }
    }

    // Actualiza la capa de mapa: cambia entre Mapas Offline locales (.map / .mbtiles) y capas Online
    LaunchedEffect(mapLayer, activeOfflineMap?.filePath) {
        val desiredKey = if (activeOfflineMap != null && activeOfflineMap.file.exists()) {
            "offline:${activeOfflineMap.filePath}"
        } else {
            "online:${mapLayer.id}"
        }
        if (currentAppliedSourceKey == desiredKey) return@LaunchedEffect

        val oldProvider = mapView.tileProvider
        if (activeOfflineMap != null && activeOfflineMap.file.exists()) {
            val appliedOffline = runCatching {
                when (activeOfflineMap.format) {
                    OfflineMapFormat.MAPSFORGE_VECTOR -> {
                        val mfSource = MapsForgeTileSource.createFromFiles(arrayOf(activeOfflineMap.file))
                        val mfProvider = MapsForgeTileProvider(
                            SimpleRegisterReceiver(context.applicationContext),
                            mfSource,
                            null
                        )
                        mapView.setUseDataConnection(false)
                        mapView.tileProvider = mfProvider
                        mapView.setTileSource(mfSource)
                    }

                    OfflineMapFormat.MBTILES_ARCHIVE,
                    OfflineMapFormat.SQLITE_ARCHIVE -> {
                        val offlineProvider = OfflineTileProvider(
                            SimpleRegisterReceiver(context.applicationContext),
                            arrayOf(activeOfflineMap.file)
                        )
                        val meta = if (activeOfflineMap.format == OfflineMapFormat.MBTILES_ARCHIVE) {
                            OfflineMapManager(context).readMbtilesMetadata(activeOfflineMap.file)
                        } else {
                            null
                        }
                        mapView.setUseDataConnection(false)
                        mapView.tileProvider = offlineProvider
                        val sourceName = offlineProvider.archives
                            ?.firstOrNull()
                            ?.tileSources
                            ?.firstOrNull()
                        if (!sourceName.isNullOrBlank()) {
                            mapView.setTileSource(FileBasedTileSource.getSource(sourceName))
                        } else {
                            val minZ = meta?.minZoom ?: 6
                            val maxZ = meta?.maxZoom ?: 14
                            mapView.setTileSource(
                                XYTileSource(
                                    "mbtiles_local",
                                    minZ,
                                    maxZ,
                                    256,
                                    ".png",
                                    arrayOf()
                                )
                            )
                        }
                        if (meta?.north != null && meta.south != null && meta.east != null && meta.west != null) {
                            val bbox = BoundingBox(meta.north, meta.east, meta.south, meta.west)
                            mapView.post {
                                runCatching { mapView.zoomToBoundingBox(bbox, true, 64) }
                            }
                        }
                    }
                }
                true
            }.getOrDefault(false)

            if (appliedOffline) {
                runCatching { oldProvider?.detach() }
                currentAppliedSourceKey = desiredKey
                mapView.invalidate()
                return@LaunchedEffect
            }
        }

        // Respaldo / modo online normal
        val onlineSource = buildTileSource(mapLayer)
        val wasOffline = currentAppliedSourceKey?.startsWith("offline:") == true
        if (wasOffline) {
            val onlineProvider = MapTileProviderBasic(context.applicationContext, onlineSource)
            mapView.tileProvider = onlineProvider
            runCatching { oldProvider?.detach() }
        }
        mapView.setUseDataConnection(true)
        mapView.setTileSource(onlineSource)
        currentAppliedSourceKey = "online:${mapLayer.id}"
        mapView.invalidate()
    }

    // Habilita o deshabilita el punto azul de ubicación GPS
    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) {
            if (myLocationOverlayRef == null) {
                val locOverlay = MyLocationNewOverlay(GpsMyLocationProvider(context), mapView).apply {
                    enableMyLocation()
                }
                myLocationOverlayRef = locOverlay
            } else {
                myLocationOverlayRef?.enableMyLocation()
            }
        } else {
            myLocationOverlayRef?.disableMyLocation()
        }
    }

    // Seguimiento dinámico suave de cámara mientras se graba o simula la ruta
    LaunchedEffect(recordingPoints.size, isRecordingActive) {
        if (isRecordingActive && recordingPoints.isNotEmpty()) {
            val head = recordingPoints.last()
            val targetZoom = mapView.zoomLevelDouble.coerceAtLeast(15.2)
            mapView.controller.animateTo(GeoPoint(head.latitude, head.longitude), targetZoom, 280L)
        }
    }

    // Ejecuta comandos de cámara (ir a un lugar en México, ajustar a una ruta, centrar en México)
    LaunchedEffect(cameraCommand?.id) {
        val cmd = cameraCommand ?: return@LaunchedEffect
        if (cmd.id == lastHandledCommandId) return@LaunchedEffect
        lastHandledCommandId = cmd.id

        when (cmd) {
            is MapCameraCommand.MoveTo -> {
                mapView.controller.animateTo(GeoPoint(cmd.latitude, cmd.longitude), cmd.zoom, 650L)
            }

            is MapCameraCommand.ResetMexico -> {
                mapView.controller.animateTo(
                    GeoPoint(MexicoBounds.CENTER_LAT, MexicoBounds.CENTER_LON),
                    MexicoBounds.DEFAULT_ZOOM,
                    650L
                )
            }

            is MapCameraCommand.FitRoute -> {
                val pts = cmd.route.points
                if (pts.size >= 2) {
                    val north = pts.maxOf { it.latitude }
                    val south = pts.minOf { it.latitude }
                    val east = pts.maxOf { it.longitude }
                    val west = pts.minOf { it.longitude }
                    val latPad = ((north - south) * 0.25).coerceAtLeast(0.004)
                    val lonPad = ((east - west) * 0.25).coerceAtLeast(0.004)
                    val bbox = BoundingBox(
                        (north + latPad).coerceAtMost(MexicoBounds.NORTH),
                        (east + lonPad).coerceAtMost(MexicoBounds.EAST),
                        (south - latPad).coerceAtLeast(MexicoBounds.SOUTH),
                        (west - lonPad).coerceAtLeast(MexicoBounds.WEST)
                    )
                    mapView.post {
                        runCatching {
                            mapView.zoomToBoundingBox(bbox, true, 120)
                        }
                    }
                } else if (pts.size == 1) {
                    mapView.controller.animateTo(
                        GeoPoint(pts.first().latitude, pts.first().longitude),
                        15.0,
                        650L
                    )
                }
            }
        }
        onCameraCommandConsumed()
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        update = { view ->
            view.overlays.clear()
            view.overlays.add(tapOverlay)

            // 1. Ruta guía (cuando el usuario sigue un sendero guardado o de México)
            if (guidedRoute != null && guidedRoute.points.size >= 2) {
                val guideLine = Polyline(view).apply {
                    setPoints(guidedRoute.points.map { GeoPoint(it.latitude, it.longitude) })
                    outlinePaint.color = AndroidColor.argb(200, 0, 137, 123)
                    outlinePaint.strokeWidth = 11f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                }
                view.overlays.add(guideLine)
                addStartEndMarkers(view, context, guidedRoute.points, guidedRoute.name)
                addWaypointMarkers(view, context, guidedRoute.waypoints, AndroidColor.rgb(0, 137, 123))
            }

            // 2. Ruta en vista previa
            if (viewedRoute != null && viewedRoute.points.size >= 2) {
                val routeLine = Polyline(view).apply {
                    setPoints(viewedRoute.points.map { GeoPoint(it.latitude, it.longitude) })
                    outlinePaint.color = primaryColor
                    outlinePaint.strokeWidth = 13f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                }
                view.overlays.add(routeLine)
                addStartEndMarkers(view, context, viewedRoute.points, viewedRoute.name)
                addKilometerMilestoneMarkers(
                    view = view,
                    context = context,
                    points = viewedRoute.points,
                    milestoneMedia = viewedRoute.milestoneMedia,
                    defaultColor = primaryColor,
                    mediaColor = tertiaryColor
                )
                addWaypointMarkers(view, context, viewedRoute.waypoints, tertiaryColor)
            }

            // 3. Grabación GPS en vivo (o simulación) con Monito / Bicicleta en la punta
            if (recordingPoints.isNotEmpty()) {
                if (recordingPoints.size >= 2) {
                    val liveLine = Polyline(view).apply {
                        setPoints(recordingPoints.map { GeoPoint(it.latitude, it.longitude) })
                        outlinePaint.color = AndroidColor.rgb(211, 47, 47)
                        outlinePaint.strokeWidth = 14f
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                        outlinePaint.strokeJoin = Paint.Join.ROUND
                    }
                    view.overlays.add(liveLine)
                    addKilometerMilestoneMarkers(
                        view = view,
                        context = context,
                        points = recordingPoints,
                        milestoneMedia = recordingMilestoneMedia,
                        defaultColor = AndroidColor.rgb(198, 40, 40),
                        mediaColor = tertiaryColor
                    )
                }
                addStartMarkerOnly(view, context, recordingPoints.first(), "Inicio de grabación")
                addWaypointMarkers(view, context, recordingWaypoints, AndroidColor.rgb(245, 124, 0))

                // Avatar animado (Monito o Bicicleta) en la posición actual del recorrido
                val head = recordingPoints.last()
                val prev = if (recordingPoints.size >= 2) recordingPoints[recordingPoints.size - 2] else head
                val facingLeft = head.longitude < prev.longitude
                val avatarMarker = Marker(view).apply {
                    position = GeoPoint(head.latitude, head.longitude)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = routeAvatar.label
                    icon = AvatarCanvasDrawer.createMapMarkerDrawable(
                        context = context,
                        avatar = routeAvatar,
                        accentColor = primaryColor,
                        facingLeft = facingLeft
                    )
                }
                view.overlays.add(avatarMarker)
            }

            // 4. Trazado manual en el mapa
            if (manualPoints.isNotEmpty()) {
                if (manualPoints.size >= 2) {
                    val manualLine = Polyline(view).apply {
                        setPoints(manualPoints.map { GeoPoint(it.latitude, it.longitude) })
                        outlinePaint.color = tertiaryColor
                        outlinePaint.strokeWidth = 13f
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                        outlinePaint.strokeJoin = Paint.Join.ROUND
                    }
                    view.overlays.add(manualLine)
                    addKilometerMilestoneMarkers(
                        view = view,
                        context = context,
                        points = manualPoints,
                        milestoneMedia = emptyList(),
                        defaultColor = primaryColor,
                        mediaColor = tertiaryColor
                    )
                }
                manualPoints.forEachIndexed { index, pt ->
                    val isStart = index == 0
                    val isEnd = index == manualPoints.lastIndex && manualPoints.size > 1
                    val pinColor = when {
                        isStart -> AndroidColor.rgb(46, 125, 50)
                        isEnd -> AndroidColor.rgb(198, 40, 40)
                        else -> tertiaryColor
                    }
                    val radius = if (isStart || isEnd) 17 else 11
                    val marker = Marker(view).apply {
                        position = GeoPoint(pt.latitude, pt.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        title = when {
                            isStart -> "Inicio del sendero"
                            isEnd -> "Último punto trazado"
                            else -> "Punto ${index + 1}"
                        }
                        icon = createPinDrawable(context, pinColor, radiusPx = radius)
                    }
                    view.overlays.add(marker)
                }
                addWaypointMarkers(view, context, manualWaypoints, primaryColor)
            }

            // 5. Línea guía de Backtrack / Regreso seguro al inicio
            if (backtrackLine != null) {
                val (fromPt, toPt) = backtrackLine
                val btLine = Polyline(view).apply {
                    setPoints(
                        listOf(
                            GeoPoint(fromPt.latitude, fromPt.longitude),
                            GeoPoint(toPt.latitude, toPt.longitude)
                        )
                    )
                    outlinePaint.color = AndroidColor.rgb(255, 143, 0)
                    outlinePaint.strokeWidth = 10f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.pathEffect = DashPathEffect(floatArrayOf(26f, 16f), 0f)
                }
                view.overlays.add(btLine)
                val targetPin = Marker(view).apply {
                    position = GeoPoint(toPt.latitude, toPt.longitude)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = "Punto de retorno (Backtrack)"
                    icon = createPinDrawable(context, AndroidColor.rgb(255, 143, 0), radiusPx = 18)
                }
                view.overlays.add(targetPin)
            }

            // 6. Pin de búsqueda en México
            if (searchedPin != null) {
                val pin = Marker(view).apply {
                    position = GeoPoint(searchedPin.latitude, searchedPin.longitude)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = searchedPin.title
                    snippet = searchedPin.subtitle
                    icon = createPinDrawable(context, AndroidColor.rgb(25, 118, 210), radiusPx = 19)
                }
                view.overlays.add(pin)
            }

            // 6. Ubicación GPS y escala
            myLocationOverlayRef?.let { view.overlays.add(it) }
            view.overlays.add(scaleBarOverlay)
            view.invalidate()
        }
    )
}

private fun addStartMarkerOnly(
    view: MapView,
    context: android.content.Context,
    start: TrackPoint,
    label: String
) {
    val startMarker = Marker(view).apply {
        position = GeoPoint(start.latitude, start.longitude)
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        title = label
        icon = createPinDrawable(context, AndroidColor.rgb(46, 125, 50), radiusPx = 17)
    }
    view.overlays.add(startMarker)
}

private fun addStartEndMarkers(
    view: MapView,
    context: android.content.Context,
    points: List<TrackPoint>,
    routeName: String
) {
    if (points.isEmpty()) return
    addStartMarkerOnly(view, context, points.first(), "Inicio · $routeName")
    if (points.size > 1) {
        val end = points.last()
        val endMarker = Marker(view).apply {
            position = GeoPoint(end.latitude, end.longitude)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            title = "Meta · $routeName"
            icon = createPinDrawable(context, AndroidColor.rgb(198, 40, 40), radiusPx = 17)
        }
        view.overlays.add(endMarker)
    }
}

private fun addKilometerMilestoneMarkers(
    view: MapView,
    context: android.content.Context,
    points: List<TrackPoint>,
    milestoneMedia: List<MilestoneMedia>,
    defaultColor: Int,
    mediaColor: Int
) {
    val milestones: List<KilometerMilestone> = GeoMath.computeKilometerMilestones(points)
        .filter { it.kmNumber > 0 }
    if (milestones.isEmpty()) return

    val mediaByKm = milestoneMedia.associateBy { it.kmNumber }
    milestones.forEach { ms ->
        val attached = mediaByKm[ms.kmNumber]
        val marker = Marker(view).apply {
            position = GeoPoint(ms.latitude, ms.longitude)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            title = if (attached != null) {
                val typeLabel = if (attached.isVideo) "Video adjunto" else "Foto adjunta"
                "Kilómetro ${ms.kmNumber} · $typeLabel"
            } else {
                "Kilómetro ${ms.kmNumber}"
            }
            snippet = buildString {
                ms.altitudeMeters?.let { append("Altitud: ${it.toInt()} msnm") }
                if (!attached?.caption.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(attached?.caption)
                }
            }
            icon = createKilometerBadgeDrawable(
                context = context,
                kmNumber = ms.kmNumber,
                hasMedia = attached != null,
                bgColor = if (attached != null) mediaColor else defaultColor
            )
        }
        view.overlays.add(marker)
    }
}

private fun addWaypointMarkers(
    view: MapView,
    context: android.content.Context,
    waypoints: List<TrailWaypoint>,
    color: Int
) {
    waypoints.forEach { wp ->
        val marker = Marker(view).apply {
            position = GeoPoint(wp.latitude, wp.longitude)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            title = "${wp.type.label}: ${wp.name}"
            snippet = wp.description
            icon = createPinDrawable(context, color, radiusPx = 15)
        }
        view.overlays.add(marker)
    }
}
