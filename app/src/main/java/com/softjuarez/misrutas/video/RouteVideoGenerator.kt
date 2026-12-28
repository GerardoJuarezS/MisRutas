package com.softjuarez.misrutas.video

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.KilometerMilestone
import com.softjuarez.misrutas.data.MapLayerType
import com.softjuarez.misrutas.data.MilestoneMedia
import com.softjuarez.misrutas.data.RouteAvatar
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.data.TrailRoute
import com.softjuarez.misrutas.ui.components.AvatarCanvasDrawer
import com.softjuarez.misrutas.ui.components.FuturisticAltimeterCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

enum class VideoAspect(
    val label: String,
    val subtitle: String,
    val width: Int,
    val height: Int
) {
    VERTICAL_9_16("Vertical 9:16", "Reels, TikTok y WhatsApp", 720, 1280),
    SQUARE_1_1("Cuadrado 1:1", "Compacto para compartir", 720, 720)
}

data class VideoRenderProgress(
    val fraction: Float,
    val statusText: String
)

private data class WorldPoint(val x: Float, val y: Float)

private data class TileAtlas(
    val zoom: Int,
    val tiles: Map<Pair<Int, Int>, Bitmap>,
    val worldPoints: List<WorldPoint>,
    val centerX: Float,
    val centerY: Float,
    val overviewScale: Float,
    val trackingScale: Float
) {
    fun recycle() {
        tiles.values.forEach { runCatching { it.recycle() } }
    }
}

object RouteVideoGenerator {

    private const val FPS = 30
    private const val FRAME_DURATION_US = 1_000_000L / FPS
    private const val BIT_RATE = 4_800_000
    private const val TILE_SIZE = 256

    suspend fun generateRouteVideo(
        context: Context,
        route: TrailRoute,
        aspect: VideoAspect,
        mapLayer: MapLayerType,
        avatar: RouteAvatar,
        accentPrimaryArgb: Int,
        accentTertiaryArgb: Int,
        onProgress: (VideoRenderProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.Default) {
        runCatching {
            require(route.points.size >= 2) { "La ruta necesita al menos 2 puntos para generar video." }

            val width = aspect.width
            val height = aspect.height
            val videosDir = File(context.cacheDir, "videos").apply { if (!exists()) mkdirs() }
            val safeName = route.name
                .replace(Regex("[^a-zA-Z0-9_-]+"), "_")
                .trim('_')
                .ifBlank { "sendero_mx" }
            val outFile = File(videosDir, "${safeName}_${System.currentTimeMillis()}.mp4")

            val milestones = GeoMath.computeKilometerMilestones(route.points)
            val mediaByKm = route.milestoneMedia
                .filter { File(it.mediaPath).exists() }
                .associateBy { it.kmNumber }

            // 1. Descarga / carga de mosaicos reales del mapa (Satelital, Topográfico, OSM o CyclOSM)
            onProgress(VideoRenderProgress(0.03f, "Descargando mapa (${mapLayer.title})…"))
            val atlas = prepareMapTileAtlas(
                context = context,
                points = route.points,
                mapLayer = mapLayer,
                frameW = width,
                frameH = height,
                onTileProgress = { p ->
                    onProgress(
                        VideoRenderProgress(
                            0.03f + p * 0.14f,
                            "Cargando vista ${mapLayer.title}…"
                        )
                    )
                }
            )

            // 2. Precarga bitmaps de fotos adjuntas
            val photoBitmaps = mutableMapOf<Int, Bitmap>()
            mediaByKm.forEach { (km, media) ->
                if (!media.isVideo) {
                    decodeImageSoftware(File(media.mediaPath), width, height)?.let { bmp ->
                        photoBitmaps[km] = bmp
                    }
                }
            }

            // Plan de cuadros para rastreo dinámico fluido
            val introFrames = 60 // 2.0 s: vista general -> zoom suave al inicio
            val journeyFrames = (180 + milestones.size * 30).coerceIn(180, 330) // 6..11 s de rastreo dinámico
            val photoShowcaseFrames = 66 // 2.2 s por foto
            val videoShowcaseFrames = 90 // 3.0 s por clip de video
            val outroFrames = 72 // 2.4 s: zoom-out dinámico -> resumen completo

            val mediaTriggerMap = mutableMapOf<Int, Pair<KilometerMilestone, MilestoneMedia>>()
            milestones.forEach { ms ->
                val m = mediaByKm[ms.kmNumber]
                if (m != null) {
                    val triggerFrame = (ms.progressFraction * (journeyFrames - 1)).toInt()
                        .coerceIn(1, journeyFrames - 1)
                    var f = triggerFrame
                    while (mediaTriggerMap.containsKey(f) && f < journeyFrames - 1) f++
                    mediaTriggerMap[f] = ms to m
                }
            }

            val totalMediaFrames = mediaTriggerMap.values.sumOf { (_, m) ->
                if (m.isVideo) videoShowcaseFrames else photoShowcaseFrames
            }
            val totalFrames = introFrames + journeyFrames + totalMediaFrames + outroFrames

            val cumDist = computeCumulativeDistances(route.points)
            val totalDist = cumDist.lastOrNull()?.coerceAtLeast(1.0) ?: 1.0
            val routeAlts = route.points.mapNotNull { it.altitudeMeters }
            val minRouteAlt = routeAlts.minOrNull() ?: 0.0
            val maxRouteAlt = routeAlts.maxOrNull() ?: (minRouteAlt + 100.0)

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }

            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            var muxer: MediaMuxer? = null
            var inputSurface: android.view.Surface? = null

            try {
                encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = encoder.createInputSurface()
                encoder.start()

                muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val bufferInfo = MediaCodec.BufferInfo()
                var trackIndex = -1
                var muxerStarted = false
                var emittedFrames = 0L
                var renderedFrames = 0

                fun reportEncodeProgress(status: String) {
                    val base = 0.17f + (renderedFrames.toFloat() / totalFrames.coerceAtLeast(1)) * 0.82f
                    onProgress(VideoRenderProgress(base.coerceIn(0.17f, 0.99f), status))
                }

                fun drainEncoder(endOfStream: Boolean) {
                    if (endOfStream) {
                        encoder.signalEndOfInputStream()
                    }
                    while (true) {
                        val outIdx = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                        when {
                            outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                                if (!endOfStream) break
                            }
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                if (!muxerStarted) {
                                    trackIndex = muxer!!.addTrack(encoder.outputFormat)
                                    muxer!!.start()
                                    muxerStarted = true
                                }
                            }
                            outIdx >= 0 -> {
                                val encoded = encoder.getOutputBuffer(outIdx)
                                if (encoded != null && bufferInfo.size > 0) {
                                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                    if (!isConfig && muxerStarted) {
                                        encoded.position(bufferInfo.offset)
                                        encoded.limit(bufferInfo.offset + bufferInfo.size)
                                        bufferInfo.presentationTimeUs = emittedFrames * FRAME_DURATION_US
                                        muxer!!.writeSampleData(trackIndex, encoded, bufferInfo)
                                        emittedFrames++
                                    }
                                }
                                encoder.releaseOutputBuffer(outIdx, false)
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    break
                                }
                            }
                        }
                    }
                }

                fun submitCanvasFrame(drawBlock: (Canvas) -> Unit) {
                    val surface = inputSurface!!
                    val canvas = surface.lockCanvas(null)
                    try {
                        drawBlock(canvas)
                    } finally {
                        surface.unlockCanvasAndPost(canvas)
                    }
                    drainEncoder(endOfStream = false)
                    renderedFrames++
                }

                val startPt = atlas.worldPoints.first()
                val endPt = atlas.worldPoints.last()

                // --- 1. ESCENA DE INTRO: vista panorámica del mapa -> zoom dinámico al punto de partida ---
                reportEncodeProgress("Creando inicio dinámico sobre ${mapLayer.title}…")
                for (f in 0 until introFrames) {
                    coroutineContext.ensureActive()
                    val t = f.toFloat() / (introFrames - 1).coerceAtLeast(1)
                    // Primer 45%: muestra la portada panorámica; 45%..100%: zoom suave hacia el inicio
                    val zoomT = ((t - 0.42f) / 0.58f).coerceIn(0f, 1f)
                    val easeZoom = easeInOutCubic(zoomT)
                    val camX = lerp(atlas.centerX, startPt.x, easeZoom)
                    val camY = lerp(atlas.centerY, startPt.y, easeZoom)
                    val camScale = lerp(atlas.overviewScale, atlas.trackingScale, easeZoom)

                    submitCanvasFrame { canvas ->
                        drawMapWorldLayer(
                            canvas = canvas,
                            width = width,
                            height = height,
                            atlas = atlas,
                            camX = camX,
                            camY = camY,
                            camScale = camScale,
                            accentPrimary = accentPrimaryArgb
                        )
                        // Muestra el trazo guía sobre el mapa real
                        drawWorldGhostTrack(canvas, width, height, atlas.worldPoints, camX, camY, camScale)
                        drawIntroOverlayCard(
                            canvas = canvas,
                            width = width,
                            height = height,
                            route = route,
                            mapLayer = mapLayer,
                            milestonesCount = milestones.count { it.kmNumber > 0 },
                            accentPrimary = accentPrimaryArgb,
                            accentTertiary = accentTertiaryArgb,
                            cardAlpha = (1f - easeZoom * 1.15f).coerceIn(0f, 1f)
                        )
                    }
                    if (f % 8 == 0) reportEncodeProgress("Creando portada…")
                }

                // --- 2. RASTREO DINÁMICO: cámara siguiendo suavemente al Monito / Bicicleta ---
                var smoothCamX = startPt.x
                var smoothCamY = startPt.y
                var lastFacingLeft = false

                for (f in 0 until journeyFrames) {
                    coroutineContext.ensureActive()
                    val progress = f.toFloat() / (journeyFrames - 1).coerceAtLeast(1)
                    val currentDist = progress * totalDist
                    val sample = sampleTrackAtDistance(route.points, atlas.worldPoints, cumDist, currentDist)

                    // Lookahead ligero hacia adelante para que el seguimiento se sienta cinematográfico
                    val lookAheadDist = (currentDist + totalDist * 0.035).coerceAtMost(totalDist)
                    val lookAhead = sampleTrackAtDistance(route.points, atlas.worldPoints, cumDist, lookAheadDist)
                    val targetCamX = lerp(sample.worldX, lookAhead.worldX, 0.35f)
                    val targetCamY = lerp(sample.worldY, lookAhead.worldY, 0.35f)

                    smoothCamX += (targetCamX - smoothCamX) * 0.16f
                    smoothCamY += (targetCamY - smoothCamY) * 0.16f

                    if (kotlin.math.abs(sample.dirX) > 0.02f) {
                        lastFacingLeft = sample.dirX < 0f
                    }

                    val animPhase = f * 0.28f
                    val climbDelta = if (sample.altitudeMeters != null && lookAhead.altitudeMeters != null) {
                        lookAhead.altitudeMeters - sample.altitudeMeters
                    } else {
                        0.0
                    }

                    submitCanvasFrame { canvas ->
                        drawDynamicJourneyFrame(
                            canvas = canvas,
                            width = width,
                            height = height,
                            route = route,
                            mapLayer = mapLayer,
                            avatar = avatar,
                            atlas = atlas,
                            cumDist = cumDist,
                            milestones = milestones,
                            mediaByKm = mediaByKm,
                            progress = progress,
                            currentDist = currentDist,
                            sample = sample,
                            minRouteAlt = minRouteAlt,
                            maxRouteAlt = maxRouteAlt,
                            climbDelta = climbDelta,
                            camX = smoothCamX,
                            camY = smoothCamY,
                            camScale = atlas.trackingScale,
                            facingLeft = lastFacingLeft,
                            animPhase = animPhase,
                            accentPrimary = accentPrimaryArgb,
                            accentTertiary = accentTertiaryArgb
                        )
                    }

                    if (f % 6 == 0) {
                        reportEncodeProgress("Rastreo dinámico (${GeoMath.formatDistance(currentDist)})…")
                    }

                    // Interludio multimedia cuando el personaje llega a un hito de 1 km con foto o video
                    val trigger = mediaTriggerMap[f]
                    if (trigger != null) {
                        val (milestone, media) = trigger
                        if (!media.isVideo) {
                            val bmp = photoBitmaps[milestone.kmNumber]
                            if (bmp != null) {
                                reportEncodeProgress("Mostrando foto en ${milestone.label}…")
                                for (sf in 0 until photoShowcaseFrames) {
                                    coroutineContext.ensureActive()
                                    val st = sf.toFloat() / (photoShowcaseFrames - 1).coerceAtLeast(1)
                                    submitCanvasFrame { canvas ->
                                        drawMapWorldLayer(
                                            canvas = canvas,
                                            width = width,
                                            height = height,
                                            atlas = atlas,
                                            camX = smoothCamX,
                                            camY = smoothCamY,
                                            camScale = atlas.trackingScale,
                                            accentPrimary = accentPrimaryArgb
                                        )
                                        drawMediaShowcaseOverlay(
                                            canvas = canvas,
                                            width = width,
                                            height = height,
                                            bitmap = bmp,
                                            milestone = milestone,
                                            media = media,
                                            route = route,
                                            accentTertiary = accentTertiaryArgb,
                                            animT = st,
                                            applyKenBurns = true
                                        )
                                    }
                                    if (sf % 10 == 0) reportEncodeProgress("Mostrando foto en ${milestone.label}…")
                                }
                            }
                        } else {
                            reportEncodeProgress("Integrando clip de video en ${milestone.label}…")
                            renderAttachedVideoInterlude(
                                videoFile = File(media.mediaPath),
                                totalOutFrames = videoShowcaseFrames,
                                targetWidth = width,
                                targetHeight = height,
                                onFrameReady = { frameBmp, st ->
                                    submitCanvasFrame { canvas ->
                                        drawMapWorldLayer(
                                            canvas = canvas,
                                            width = width,
                                            height = height,
                                            atlas = atlas,
                                            camX = smoothCamX,
                                            camY = smoothCamY,
                                            camScale = atlas.trackingScale,
                                            accentPrimary = accentPrimaryArgb
                                        )
                                        drawMediaShowcaseOverlay(
                                            canvas = canvas,
                                            width = width,
                                            height = height,
                                            bitmap = frameBmp,
                                            milestone = milestone,
                                            media = media,
                                            route = route,
                                            accentTertiary = accentTertiaryArgb,
                                            animT = st,
                                            applyKenBurns = false
                                        )
                                    }
                                    reportEncodeProgress("Integrando video en ${milestone.label}…")
                                }
                            )
                        }
                    }
                }

                // --- 3. ESCENA FINAL: zoom-out dinámico para mostrar la ruta completa sobre el mapa ---
                reportEncodeProgress("Cerrando con vista general de la ruta…")
                for (f in 0 until outroFrames) {
                    coroutineContext.ensureActive()
                    val t = f.toFloat() / (outroFrames - 1).coerceAtLeast(1)
                    val easeOut = easeInOutCubic((t * 1.45f).coerceIn(0f, 1f))
                    val camX = lerp(smoothCamX, atlas.centerX, easeOut)
                    val camY = lerp(smoothCamY, atlas.centerY, easeOut)
                    val camScale = lerp(atlas.trackingScale, atlas.overviewScale, easeOut)

                    submitCanvasFrame { canvas ->
                        drawOutroDynamicFrame(
                            canvas = canvas,
                            width = width,
                            height = height,
                            route = route,
                            mapLayer = mapLayer,
                            avatar = avatar,
                            atlas = atlas,
                            cumDist = cumDist,
                            milestones = milestones,
                            mediaByKm = mediaByKm,
                            camX = camX,
                            camY = camY,
                            camScale = camScale,
                            endPt = endPt,
                            minRouteAlt = minRouteAlt,
                            maxRouteAlt = maxRouteAlt,
                            facingLeft = lastFacingLeft,
                            accentPrimary = accentPrimaryArgb,
                            accentTertiary = accentTertiaryArgb,
                            overlayAlpha = easeOut
                        )
                    }
                }

                drainEncoder(endOfStream = true)
                onProgress(VideoRenderProgress(1f, "¡Video con rastreo dinámico listo!"))
                outFile
            } finally {
                atlas.recycle()
                photoBitmaps.values.forEach { runCatching { it.recycle() } }
                runCatching { encoder.stop() }
                runCatching { encoder.release() }
                runCatching { inputSurface?.release() }
                runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
            }
        }
    }

    // --- Descarga y caché de mosaicos reales de mapa (Satelital / Topo / OSM / CyclOSM) ---

    private suspend fun prepareMapTileAtlas(
        context: Context,
        points: List<TrackPoint>,
        mapLayer: MapLayerType,
        frameW: Int,
        frameH: Int,
        onTileProgress: (Float) -> Unit
    ): TileAtlas {
        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLon = points.minOf { it.longitude }
        val maxLon = points.maxOf { it.longitude }

        val maxSupportedZ = when (mapLayer) {
            MapLayerType.SATELLITE -> 16
            MapLayerType.OPEN_TOPO_MAP -> 15
            MapLayerType.OSM_STANDARD -> 16
            MapLayerType.CYCLOSM_TRAILS -> 16
        }

        // Busca el nivel de zoom ideal donde la ruta + margen de cámara quepan en <= 64 tiles
        var tileZ = maxSupportedZ
        while (tileZ > 10) {
            val x1 = lonToWorldX(minLon, tileZ)
            val x2 = lonToWorldX(maxLon, tileZ)
            val y1 = latToWorldY(maxLat, tileZ)
            val y2 = latToWorldY(minLat, tileZ)
            val txCount = (floor(x2 / TILE_SIZE).toInt() - floor(x1 / TILE_SIZE).toInt() + 1) + 4
            val tyCount = (floor(y2 / TILE_SIZE).toInt() - floor(y1 / TILE_SIZE).toInt() + 1) + 4
            if (txCount * tyCount <= 64) break
            tileZ--
        }

        val worldPts = points.map { pt ->
            WorldPoint(
                x = lonToWorldX(pt.longitude, tileZ).toFloat(),
                y = latToWorldY(pt.latitude, tileZ).toFloat()
            )
        }

        val minWX = worldPts.minOf { it.x }
        val maxWX = worldPts.maxOf { it.x }
        val minWY = worldPts.minOf { it.y }
        val maxWY = worldPts.maxOf { it.y }
        val centerX = (minWX + maxWX) / 2f
        val centerY = (minWY + maxWY) / 2f

        val spanX = (maxWX - minWX).coerceAtLeast(120f)
        val spanY = (maxWY - minWY).coerceAtLeast(120f)
        val safeW = frameW * 0.72f
        val safeH = frameH * 0.56f
        val overviewScale = minOf(safeW / spanX, safeH / spanY).coerceIn(0.45f, 1.55f)
        val trackingScale = (overviewScale * 2.15f).coerceIn(1.25f, 2.35f)

        // Calcula qué tiles cubrirán toda la pantalla tanto en vista general como en seguimiento dinámico
        val halfNeedW = (frameW / 2f) / overviewScale + TILE_SIZE
        val halfNeedH = (frameH / 2f) / overviewScale + TILE_SIZE

        val maxTileIndex = (1 shl tileZ) - 1
        val minTX = floor((minOf(minWX, centerX - halfNeedW)) / TILE_SIZE).toInt().coerceIn(0, maxTileIndex)
        val maxTX = floor((maxOf(maxWX, centerX + halfNeedW)) / TILE_SIZE).toInt().coerceIn(0, maxTileIndex)
        val minTY = floor((minOf(minWY, centerY - halfNeedH)) / TILE_SIZE).toInt().coerceIn(0, maxTileIndex)
        val maxTY = floor((maxOf(maxWY, centerY + halfNeedH)) / TILE_SIZE).toInt().coerceIn(0, maxTileIndex)

        val coords = buildList {
            for (tx in minTX..maxTX) {
                for (ty in minTY..maxTY) {
                    add(tx to ty)
                }
            }
        }.take(72)

        val cacheDir = File(context.cacheDir, "video_tiles/${mapLayer.id}/$tileZ").apply {
            if (!exists()) mkdirs()
        }

        val loadedTiles = mutableMapOf<Pair<Int, Int>, Bitmap>()
        val semaphore = Semaphore(6)
        var completed = 0

        withContext(Dispatchers.IO) {
            coroutineScope {
                coords.map { (tx, ty) ->
                    async {
                        semaphore.withPermit {
                            coroutineContext.ensureActive()
                            val bmp = fetchOrLoadTile(cacheDir, mapLayer, tileZ, tx, ty)
                            synchronized(loadedTiles) {
                                if (bmp != null) loadedTiles[tx to ty] = bmp
                                completed++
                                onTileProgress(completed.toFloat() / coords.size.coerceAtLeast(1))
                            }
                        }
                    }
                }.awaitAll()
            }
        }

        return TileAtlas(
            zoom = tileZ,
            tiles = loadedTiles,
            worldPoints = worldPts,
            centerX = centerX,
            centerY = centerY,
            overviewScale = overviewScale,
            trackingScale = trackingScale
        )
    }

    private fun fetchOrLoadTile(
        cacheDir: File,
        layer: MapLayerType,
        z: Int,
        x: Int,
        y: Int
    ): Bitmap? {
        val file = File(cacheDir, "${x}_${y}.tile")
        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        if (file.exists() && file.length() > 100L) {
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)?.let { return it }
        }

        val urlString = tileUrlFor(layer, z, x, y)
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "com.softjuarez.misrutas/1.0 (Android; Senderismo Mexico)")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.size < 100) return@runCatching null
                runCatching { file.writeBytes(bytes) }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun tileUrlFor(layer: MapLayerType, z: Int, x: Int, y: Int): String {
        val server = listOf("a", "b", "c")[(x + y).mod(3)]
        return when (layer) {
            MapLayerType.SATELLITE ->
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
            MapLayerType.OPEN_TOPO_MAP ->
                "https://$server.tile.opentopomap.org/$z/$x/$y.png"
            MapLayerType.OSM_STANDARD ->
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            MapLayerType.CYCLOSM_TRAILS ->
                "https://$server.tile-cyclosm.openstreetmap.fr/cyclosm/$z/$x/$y.png"
        }
    }

    private fun lonToWorldX(lon: Double, zoom: Int): Double {
        return ((lon + 180.0) / 360.0) * TILE_SIZE * 2.0.pow(zoom)
    }

    private fun latToWorldY(lat: Double, zoom: Int): Double {
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val merc = ln(tan(latRad) + 1.0 / cos(latRad))
        return (1.0 - merc / PI) / 2.0 * TILE_SIZE * 2.0.pow(zoom)
    }

    private fun worldToScreenX(wx: Float, camX: Float, camScale: Float, width: Int): Float {
        return width / 2f + (wx - camX) * camScale
    }

    private fun worldToScreenY(wy: Float, camY: Float, camScale: Float, height: Int): Float {
        return height / 2f + (wy - camY) * camScale
    }

    // --- Renderizado de capas de mapa real + cámara dinámica ---

    private fun drawMapWorldLayer(
        canvas: Canvas,
        width: Int,
        height: Int,
        atlas: TileAtlas,
        camX: Float,
        camY: Float,
        camScale: Float,
        accentPrimary: Int
    ) {
        if (atlas.tiles.isEmpty()) {
            drawTopographicFallbackBackground(canvas, width, height, accentPrimary)
            return
        }

        // Fondo oscuro mientras se dibujan mosaicos
        canvas.drawColor(Color.rgb(16, 28, 22))

        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(camScale, camScale)
        canvas.translate(-camX, -camY)

        val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
        atlas.tiles.forEach { (coord, bmp) ->
            val left = coord.first * TILE_SIZE.toFloat()
            val top = coord.second * TILE_SIZE.toFloat()
            // +0.5f evita micro líneas entre mosaicos al escalar
            val dst = RectF(left, top, left + TILE_SIZE + 0.6f, top + TILE_SIZE + 0.6f)
            canvas.drawBitmap(bmp, null, dst, tilePaint)
        }
        canvas.restore()

        // Sutil viñeta superior e inferior para que el texto y HUD resalten sobre satélite o topo
        val topVignette = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                210f,
                Color.argb(155, 8, 16, 12),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), 210f, topVignette)

        val bottomVignette = Paint().apply {
            shader = LinearGradient(
                0f,
                height - 260f,
                0f,
                height.toFloat(),
                Color.TRANSPARENT,
                Color.argb(175, 8, 16, 12),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, height - 260f, width.toFloat(), height.toFloat(), bottomVignette)
    }

    private fun drawWorldGhostTrack(
        canvas: Canvas,
        width: Int,
        height: Int,
        worldPoints: List<WorldPoint>,
        camX: Float,
        camY: Float,
        camScale: Float
    ) {
        if (worldPoints.size < 2) return
        val path = Path()
        worldPoints.forEachIndexed { i, wp ->
            val sx = worldToScreenX(wp.x, camX, camScale, width)
            val sy = worldToScreenY(wp.y, camY, camScale, height)
            if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
        }
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeWidth = 14f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val ghost = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, outline)
        canvas.drawPath(path, ghost)
    }

    private fun drawIntroOverlayCard(
        canvas: Canvas,
        width: Int,
        height: Int,
        route: TrailRoute,
        mapLayer: MapLayerType,
        milestonesCount: Int,
        accentPrimary: Int,
        accentTertiary: Int,
        cardAlpha: Float
    ) {
        if (cardAlpha <= 0.02f) return
        val alpha = (cardAlpha * 255).toInt().coerceIn(0, 255)

        // Oscurece ligeramente el mapa durante la portada
        canvas.drawColor(Color.argb((alpha * 0.45f).toInt(), 8, 16, 12))

        val centerX = width / 2f
        val centerY = height * 0.48f

        val tagText = "MIS RUTAS · ${mapLayer.title.uppercase(Locale.US)}"
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alpha, 210, 248, 224)
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val tagBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((alpha * 0.85f).toInt(), Color.red(accentPrimary), Color.green(accentPrimary), Color.blue(accentPrimary))
        }
        val tagW = tagPaint.measureText(tagText) + 46f
        canvas.drawRoundRect(
            RectF(centerX - tagW / 2f, centerY - 175f, centerX + tagW / 2f, centerY - 127f),
            24f,
            24f,
            tagBg
        )
        canvas.drawText(tagText, centerX, centerY - 144f, tagPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alpha, 255, 255, 255)
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(12f, 0f, 3f, Color.argb((alpha * 0.85f).toInt(), 0, 0, 0))
        }
        val lines = wrapText(route.name, titlePaint, width * 0.84f, maxLines = 2)
        lines.forEachIndexed { idx, line ->
            canvas.drawText(line, centerX, centerY - 58f + idx * 56f, titlePaint)
        }

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alpha, 236, 244, 239)
            textSize = 27f
            textAlign = Paint.Align.CENTER
            setShadowLayer(8f, 0f, 2f, Color.argb((alpha * 0.8f).toInt(), 0, 0, 0))
        }
        val subY = centerY + (lines.size - 1) * 54f + 16f
        canvas.drawText("${route.stateMexico}, México · ${route.difficulty.label}", centerX, subY, subPaint)

        val cardTop = subY + 46f
        val cardRect = RectF(width * 0.08f, cardTop, width * 0.92f, cardTop + 144f)
        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((alpha * 0.88f).toInt(), 16, 30, 24)
        }
        canvas.drawRoundRect(cardRect, 32f, 32f, cardBg)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((alpha * 0.55f).toInt(), Color.red(accentTertiary), Color.green(accentTertiary), Color.blue(accentTertiary))
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 32f, 32f, borderPaint)

        val stats = listOf(
            "Distancia" to GeoMath.formatDistance(route.distanceMeters),
            "Desnivel +" to GeoMath.formatElevationGain(route.elevationGainMeters),
            "Hitos 1 km" to if (milestonesCount > 0) "$milestonesCount km" else "< 1 km"
        )
        val colW = cardRect.width() / stats.size
        stats.forEachIndexed { idx, (label, value) ->
            val cx = cardRect.left + colW * idx + colW / 2f
            drawCenteredStat(canvas, cx, cardRect.centerY(), label, value, alpha)
        }
    }

    private data class TrackSample(
        val worldX: Float,
        val worldY: Float,
        val altitudeMeters: Double?,
        val dirX: Float
    )

    private fun sampleTrackAtDistance(
        points: List<TrackPoint>,
        worldPoints: List<WorldPoint>,
        cumDist: List<Double>,
        targetDist: Double
    ): TrackSample {
        if (targetDist <= 0.0) {
            val dx = if (worldPoints.size > 1) worldPoints[1].x - worldPoints[0].x else 1f
            return TrackSample(worldPoints.first().x, worldPoints.first().y, points.first().altitudeMeters, dx)
        }
        for (i in 1 until cumDist.size) {
            if (cumDist[i] >= targetDist) {
                val seg = (cumDist[i] - cumDist[i - 1]).coerceAtLeast(0.0001)
                val r = ((targetDist - cumDist[i - 1]) / seg).toFloat().coerceIn(0f, 1f)
                val wx = lerp(worldPoints[i - 1].x, worldPoints[i].x, r)
                val wy = lerp(worldPoints[i - 1].y, worldPoints[i].y, r)
                val prevAlt = points[i - 1].altitudeMeters
                val nextAlt = points[i].altitudeMeters
                val alt = if (prevAlt != null && nextAlt != null) {
                    prevAlt + (nextAlt - prevAlt) * r
                } else {
                    nextAlt ?: prevAlt
                }
                val dx = worldPoints[i].x - worldPoints[i - 1].x
                return TrackSample(wx, wy, alt, dx)
            }
        }
        val lastIdx = worldPoints.lastIndex
        val dx = if (lastIdx > 0) worldPoints[lastIdx].x - worldPoints[lastIdx - 1].x else 1f
        return TrackSample(worldPoints.last().x, worldPoints.last().y, points.last().altitudeMeters, dx)
    }

    private fun drawDynamicJourneyFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        route: TrailRoute,
        mapLayer: MapLayerType,
        avatar: RouteAvatar,
        atlas: TileAtlas,
        cumDist: List<Double>,
        milestones: List<KilometerMilestone>,
        mediaByKm: Map<Int, MilestoneMedia>,
        progress: Float,
        currentDist: Double,
        sample: TrackSample,
        minRouteAlt: Double,
        maxRouteAlt: Double,
        climbDelta: Double,
        camX: Float,
        camY: Float,
        camScale: Float,
        facingLeft: Boolean,
        animPhase: Float,
        accentPrimary: Int,
        accentTertiary: Int
    ) {
        // 1. Mapa real (Satelital / Topográfico / OSM / CyclOSM) moviéndose dinámicamente
        drawMapWorldLayer(canvas, width, height, atlas, camX, camY, camScale, accentPrimary)

        // 2. Trazo guía completo en pantalla
        drawWorldGhostTrack(canvas, width, height, atlas.worldPoints, camX, camY, camScale)

        // 3. Trazo recorrido progresivo con contorno oscuro + brillo para leerse perfecto en satélite
        val activePath = Path()
        val startSX = worldToScreenX(atlas.worldPoints.first().x, camX, camScale, width)
        val startSY = worldToScreenY(atlas.worldPoints.first().y, camY, camScale, height)
        activePath.moveTo(startSX, startSY)

        for (i in 1 until atlas.worldPoints.size) {
            if (cumDist[i] <= currentDist) {
                activePath.lineTo(
                    worldToScreenX(atlas.worldPoints[i].x, camX, camScale, width),
                    worldToScreenY(atlas.worldPoints[i].y, camY, camScale, height)
                )
            } else {
                activePath.lineTo(
                    worldToScreenX(sample.worldX, camX, camScale, width),
                    worldToScreenY(sample.worldY, camY, camScale, height)
                )
                break
            }
        }

        val brightTrailColor = if (mapLayer == MapLayerType.SATELLITE) {
            Color.rgb(94, 242, 160) // Verde neón vibrante sobre satélite
        } else {
            lightenColor(accentPrimary, 0.25f)
        }

        val darkCasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeWidth = 20f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = brightTrailColor
            style = Paint.Style.STROKE
            strokeWidth = 12f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(activePath, darkCasePaint)
        canvas.drawPath(activePath, corePaint)

        // Punto de inicio verde
        val startFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(46, 160, 67) }
        val whiteBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawCircle(startSX, startSY, 12f, startFill)
        canvas.drawCircle(startSX, startSY, 12f, whiteBorder)

        // 4. Insignias reales cada 1 km fijadas al terreno en el mapa
        milestones.forEach { ms ->
            if (ms.kmNumber > 0 && progress >= ms.progressFraction - 0.005f) {
                val msSample = sampleTrackAtDistance(route.points, atlas.worldPoints, cumDist, ms.distanceMeters)
                val sx = worldToScreenX(msSample.worldX, camX, camScale, width)
                val sy = worldToScreenY(msSample.worldY, camY, camScale, height)
                val hasMedia = mediaByKm.containsKey(ms.kmNumber)
                val badgeBg = if (hasMedia) lightenColor(accentTertiary, 0.12f) else Color.rgb(24, 96, 62)
                drawKmPillOnCanvas(
                    canvas = canvas,
                    cx = sx,
                    cy = sy,
                    label = if (hasMedia) "${ms.kmNumber} km ★" else "${ms.kmNumber} km",
                    bgColor = badgeBg
                )
            }
        }

        // 5. Monito (Senderista) o Bicicleta animado en la posición exacta del recorrido
        val headSX = worldToScreenX(sample.worldX, camX, camScale, width)
        val headSY = worldToScreenY(sample.worldY, camY, camScale, height)
        AvatarCanvasDrawer.drawAvatarBadge(
            canvas = canvas,
            cx = headSX,
            cy = headSY,
            radius = 30f,
            avatar = avatar,
            accentColor = accentPrimary,
            facingLeft = facingLeft,
            animPhase = animPhase,
            drawPulseHalo = true
        )

        // 6. Cabecera, Altímetro futurista dinámico y telemetría inferior
        drawTopHeaderPill(canvas, width, route.name, "${route.stateMexico}, México · ${mapLayer.title}")
        sample.altitudeMeters?.let { liveAlt ->
            FuturisticAltimeterCanvas.drawAltimeterPod(
                canvas = canvas,
                rightEdgeX = width * 0.95f,
                topY = 136f,
                currentAltitudeMeters = liveAlt,
                minAltitudeMeters = minRouteAlt,
                maxAltitudeMeters = maxRouteAlt,
                climbRateDelta = climbDelta,
                pulsePhase = animPhase
            )
        }
        drawBottomTelemetryHud(
            canvas = canvas,
            width = width,
            height = height,
            distanceMeters = currentDist,
            altitudeMeters = sample.altitudeMeters,
            elevationGainMeters = route.elevationGainMeters * progress,
            progress = progress,
            accentColor = brightTrailColor
        )
    }

    private fun drawOutroDynamicFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        route: TrailRoute,
        mapLayer: MapLayerType,
        avatar: RouteAvatar,
        atlas: TileAtlas,
        cumDist: List<Double>,
        milestones: List<KilometerMilestone>,
        mediaByKm: Map<Int, MilestoneMedia>,
        camX: Float,
        camY: Float,
        camScale: Float,
        endPt: WorldPoint,
        minRouteAlt: Double,
        maxRouteAlt: Double,
        facingLeft: Boolean,
        accentPrimary: Int,
        accentTertiary: Int,
        overlayAlpha: Float
    ) {
        drawMapWorldLayer(canvas, width, height, atlas, camX, camY, camScale, accentPrimary)

        val brightTrailColor = if (mapLayer == MapLayerType.SATELLITE) {
            Color.rgb(94, 242, 160)
        } else {
            lightenColor(accentPrimary, 0.25f)
        }

        val fullPath = Path()
        atlas.worldPoints.forEachIndexed { idx, wp ->
            val sx = worldToScreenX(wp.x, camX, camScale, width)
            val sy = worldToScreenY(wp.y, camY, camScale, height)
            if (idx == 0) fullPath.moveTo(sx, sy) else fullPath.lineTo(sx, sy)
        }

        val darkCase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeWidth = 18f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = brightTrailColor
            style = Paint.Style.STROKE
            strokeWidth = 11f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(fullPath, darkCase)
        canvas.drawPath(fullPath, core)

        milestones.forEach { ms ->
            if (ms.kmNumber > 0) {
                val msSample = sampleTrackAtDistance(route.points, atlas.worldPoints, cumDist, ms.distanceMeters)
                val sx = worldToScreenX(msSample.worldX, camX, camScale, width)
                val sy = worldToScreenY(msSample.worldY, camY, camScale, height)
                val hasMedia = mediaByKm.containsKey(ms.kmNumber)
                drawKmPillOnCanvas(
                    canvas = canvas,
                    cx = sx,
                    cy = sy,
                    label = if (hasMedia) "${ms.kmNumber} km ★" else "${ms.kmNumber} km",
                    bgColor = if (hasMedia) lightenColor(accentTertiary, 0.12f) else Color.rgb(24, 96, 62)
                )
            }
        }

        AvatarCanvasDrawer.drawAvatarBadge(
            canvas = canvas,
            cx = worldToScreenX(endPt.x, camX, camScale, width),
            cy = worldToScreenY(endPt.y, camY, camScale, height),
            radius = 28f,
            avatar = avatar,
            accentColor = accentPrimary,
            facingLeft = facingLeft,
            animPhase = 0.5f,
            drawPulseHalo = false
        )

        drawTopHeaderPill(canvas, width, "¡Ruta completada!", "${route.name} · ${route.stateMexico}")

        route.maxAltitudeMeters?.let { peakAlt ->
            FuturisticAltimeterCanvas.drawAltimeterPod(
                canvas = canvas,
                rightEdgeX = width * 0.95f,
                topY = 136f,
                currentAltitudeMeters = route.points.last().altitudeMeters ?: peakAlt,
                minAltitudeMeters = minRouteAlt,
                maxAltitudeMeters = maxRouteAlt,
                climbRateDelta = 0.0,
                pulsePhase = overlayAlpha * 4f
            )
        }

        val alpha = (overlayAlpha * 255).toInt().coerceIn(0, 255)
        val cardH = 190f
        val cardRect = RectF(width * 0.06f, height - cardH - 42f, width * 0.94f, height - 42f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((alpha * 0.92f).toInt(), 16, 30, 24)
        }
        canvas.drawRoundRect(cardRect, 34f, 34f, cardPaint)

        val stats = listOf(
            "Distancia" to GeoMath.formatDistance(route.distanceMeters),
            "Desnivel +" to GeoMath.formatElevationGain(route.elevationGainMeters),
            "Altitud máx." to GeoMath.formatAltitude(route.maxAltitudeMeters)
        )
        val colW = cardRect.width() / stats.size
        stats.forEachIndexed { idx, (label, value) ->
            val cx = cardRect.left + colW * idx + colW / 2f
            drawCenteredStat(canvas, cx, cardRect.top + 74f, label, value, alpha)
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alpha, 169, 242, 197)
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Mis Rutas · México · ${mapLayer.title}", width / 2f, cardRect.bottom - 26f, footerPaint)
    }

    private fun drawMediaShowcaseOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        bitmap: Bitmap,
        milestone: KilometerMilestone,
        media: MilestoneMedia,
        route: TrailRoute,
        accentTertiary: Int,
        animT: Float,
        applyKenBurns: Boolean
    ) {
        val fade = when {
            animT < 0.12f -> animT / 0.12f
            animT > 0.88f -> (1f - animT) / 0.12f
            else -> 1f
        }.coerceIn(0f, 1f)

        // Oscurece el mapa detrás para destacar la foto o video del kilómetro
        canvas.drawColor(Color.argb((fade * 170).toInt(), 8, 16, 12))

        val cardMarginX = width * 0.06f
        val cardTop = if (height > width) height * 0.13f else height * 0.14f
        val cardBottom = if (height > width) height * 0.83f else height * 0.81f
        val cardRect = RectF(cardMarginX, cardTop, width - cardMarginX, cardBottom)

        val clipPath = Path().apply { addRoundRect(cardRect, 38f, 38f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        val scaleBase = maxOf(
            cardRect.width() / bitmap.width.coerceAtLeast(1),
            cardRect.height() / bitmap.height.coerceAtLeast(1)
        )
        val zoom = if (applyKenBurns) 1f + animT * 0.08f else 1f
        val finalScale = scaleBase * zoom
        val drawW = bitmap.width * finalScale
        val drawH = bitmap.height * finalScale
        val dx = cardRect.centerX() - drawW / 2f
        val dy = cardRect.centerY() - drawH / 2f

        val matrix = Matrix().apply {
            postScale(finalScale, finalScale)
            postTranslate(dx, dy)
        }
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (fade * 255).toInt().coerceIn(50, 255)
        }
        canvas.drawBitmap(bitmap, matrix, bmpPaint)

        val scrimPaint = Paint().apply {
            shader = LinearGradient(
                0f,
                cardRect.bottom - 240f,
                0f,
                cardRect.bottom,
                Color.TRANSPARENT,
                Color.argb(215, 10, 18, 14),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(cardRect.left, cardRect.bottom - 240f, cardRect.right, cardRect.bottom, scrimPaint)
        canvas.restore()

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((fade * 220).toInt(), 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRoundRect(cardRect, 38f, 38f, borderPaint)

        val badgeText = if (media.isVideo) {
            "${milestone.label.uppercase(Locale.US)} · VIDEO"
        } else {
            milestone.label.uppercase(Locale.US)
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lightenColor(accentTertiary, 0.1f)
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val badgeW = badgeTextPaint.measureText(badgeText) + 48f
        val badgeRect = RectF(cardRect.left + 24f, cardRect.top + 24f, cardRect.left + 24f + badgeW, cardRect.top + 78f)
        canvas.drawRoundRect(badgeRect, 27f, 27f, badgePaint)
        val fm = badgeTextPaint.fontMetrics
        canvas.drawText(
            badgeText,
            badgeRect.left + 24f,
            badgeRect.centerY() - (fm.ascent + fm.descent) / 2f,
            badgeTextPaint
        )

        val captionTitle = media.caption.ifBlank { "Recuerdo en ${milestone.label}" }
        val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val captionLines = wrapText(captionTitle, captionPaint, cardRect.width() - 56f, maxLines = 2)
        val baseY = cardRect.bottom - 68f - (captionLines.size - 1) * 38f
        captionLines.forEachIndexed { idx, line ->
            canvas.drawText(line, cardRect.left + 28f, baseY + idx * 38f, captionPaint)
        }

        val metaText = buildString {
            append(route.name)
            milestone.altitudeMeters?.let { append(" · ${it.toInt()} msnm") }
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(206, 228, 214)
            textSize = 22f
        }
        canvas.drawText(metaText, cardRect.left + 28f, cardRect.bottom - 26f, metaPaint)

        drawTopHeaderPill(canvas, width, route.name, "${route.stateMexico}, México")
    }

    private suspend fun renderAttachedVideoInterlude(
        videoFile: File,
        totalOutFrames: Int,
        targetWidth: Int,
        targetHeight: Int,
        onFrameReady: (Bitmap, Float) -> Unit
    ) {
        if (!videoFile.exists()) return
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(300L)
                ?: 3000L
            val clipDurationUs = (durationMs.coerceAtMost(3200L)) * 1000L

            val step = 2
            var lastBmp: Bitmap? = null
            try {
                for (i in 0 until totalOutFrames step step) {
                    coroutineContext.ensureActive()
                    val frac = i.toFloat() / (totalOutFrames - 1).coerceAtLeast(1)
                    val timeUs = (frac * clipDurationUs).toLong()
                    val decoded = runCatching {
                        retriever.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST,
                            targetWidth,
                            targetHeight
                        )
                    }.getOrNull() ?: runCatching {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }.getOrNull()

                    val frameToDraw = decoded ?: lastBmp
                    if (frameToDraw != null) {
                        if (decoded != null && lastBmp != null && lastBmp !== decoded) {
                            lastBmp.recycle()
                        }
                        lastBmp = frameToDraw
                        for (rep in 0 until step) {
                            val frameIdx = i + rep
                            if (frameIdx < totalOutFrames) {
                                val st = frameIdx.toFloat() / (totalOutFrames - 1).coerceAtLeast(1)
                                onFrameReady(frameToDraw, st)
                            }
                        }
                    }
                }
            } finally {
                lastBmp?.recycle()
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun loadThumbnailBitmap(path: String, isVideo: Boolean, maxSizePx: Int = 360): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        return if (isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.getScaledFrameAtTime(
                    500_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxSizePx,
                    maxSizePx
                ) ?: retriever.getFrameAtTime(0L)
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        } else {
            decodeImageSoftware(file, maxSizePx, maxSizePx)
        }
    }

    private fun decodeImageSoftware(file: File, maxW: Int, maxH: Int): Bitmap? {
        if (!file.exists()) return null
        return runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val scale = minOf(maxW.toFloat() / srcW, maxH.toFloat() / srcH, 1f)
                decoder.setTargetSize(
                    (srcW * scale).toInt().coerceAtLeast(1),
                    (srcH * scale).toInt().coerceAtLeast(1)
                )
            }
        }.getOrNull()
    }

    suspend fun saveVideoToGallery(
        context: Context,
        videoFile: File,
        routeName: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = routeName
                .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ _-]+"), "")
                .trim()
                .ifBlank { "MiRutaMexico" }
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "${safeName}_MisRutas.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/MisRutas")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo en la galería")
            resolver.openOutputStream(uri)?.use { out ->
                videoFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("No se pudo escribir el video en la galería")

            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        }
    }

    fun shareVideo(context: Context, videoFile: File, route: TrailRoute): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            videoFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                "Resumen dinámico de mi sendero \"${route.name}\" en ${route.stateMexico}, México · " +
                    "${GeoMath.formatDistance(route.distanceMeters)} (${GeoMath.formatElevationGain(route.elevationGainMeters)})"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Compartir video de ruta").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    // --- Utilidades de dibujo y respaldo offline ---

    private fun drawTopographicFallbackBackground(canvas: Canvas, width: Int, height: Int, accentPrimary: Int) {
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                intArrayOf(Color.rgb(11, 26, 19), Color.rgb(19, 43, 33), Color.rgb(12, 24, 21)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val contourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(28, Color.red(accentPrimary), Color.green(accentPrimary), Color.blue(accentPrimary))
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        for (i in 1..7) {
            val r = i * (width * 0.11f)
            canvas.drawOval(RectF(width * 0.22f - r * 1.2f, height * 0.28f - r * 0.8f, width * 0.22f + r * 1.2f, height * 0.28f + r * 0.8f), contourPaint)
            canvas.drawOval(RectF(width * 0.82f - r, height * 0.72f - r * 1.15f, width * 0.82f + r, height * 0.72f + r * 1.15f), contourPaint)
        }
    }

    private fun computeCumulativeDistances(points: List<TrackPoint>): List<Double> {
        val out = ArrayList<Double>(points.size)
        var acc = 0.0
        out.add(0.0)
        for (i in 1 until points.size) {
            acc += GeoMath.distanceMeters(
                points[i - 1].latitude,
                points[i - 1].longitude,
                points[i].latitude,
                points[i].longitude
            )
            out.add(acc)
        }
        return out
    }

    private fun drawTopHeaderPill(canvas: Canvas, width: Int, title: String, subtitle: String) {
        val rect = RectF(width * 0.05f, 34f, width * 0.95f, 122f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(205, 14, 26, 20)
        }
        canvas.drawRoundRect(rect, 30f, 30f, bg)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(198, 224, 208)
            textSize = 19f
        }
        canvas.drawText(clipSingleLine(title, titlePaint, rect.width() - 44f), rect.left + 22f, rect.top + 44f, titlePaint)
        canvas.drawText(clipSingleLine(subtitle, subPaint, rect.width() - 44f), rect.left + 22f, rect.top + 74f, subPaint)
    }

    private fun drawBottomTelemetryHud(
        canvas: Canvas,
        width: Int,
        height: Int,
        distanceMeters: Double,
        altitudeMeters: Double?,
        elevationGainMeters: Double,
        progress: Float,
        accentColor: Int
    ) {
        val hudH = 154f
        val rect = RectF(width * 0.05f, height - hudH - 34f, width * 0.95f, height - 34f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 14, 26, 20)
        }
        canvas.drawRoundRect(rect, 30f, 30f, bg)

        val items = listOf(
            "Recorrido" to GeoMath.formatDistance(distanceMeters),
            "Altitud" to GeoMath.formatAltitude(altitudeMeters),
            "Desnivel +" to GeoMath.formatElevationGain(elevationGainMeters)
        )
        val colW = rect.width() / items.size
        items.forEachIndexed { idx, (label, value) ->
            val cx = rect.left + colW * idx + colW / 2f
            drawCenteredStat(canvas, cx, rect.top + 58f, label, value, 255)
        }

        val barRect = RectF(rect.left + 26f, rect.bottom - 28f, rect.right - 26f, rect.bottom - 16f)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(75, 255, 255, 255) }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        canvas.drawRoundRect(barRect, 6f, 6f, trackPaint)
        val fillRight = barRect.left + barRect.width() * progress.coerceIn(0.02f, 1f)
        canvas.drawRoundRect(RectF(barRect.left, barRect.top, fillRight, barRect.bottom), 6f, 6f, fillPaint)
    }

    private fun drawKmPillOnCanvas(canvas: Canvas, cx: Float, cy: Float, label: String, bgColor: Int) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val tw = textPaint.measureText(label)
        val w = (tw + 26f).coerceAtLeast(74f)
        val h = 36f
        val rect = RectF(cx - w / 2f, cy - h - 14f, cx + w / 2f, cy - 14f)

        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 0, 0, 0) }
        canvas.drawRoundRect(RectF(rect.left, rect.top + 4f, rect.right, rect.bottom + 4f), h / 2f, h / 2f, shadow)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(rect, h / 2f, h / 2f, bg)
        canvas.drawRoundRect(rect, h / 2f, h / 2f, stroke)

        val fm = textPaint.fontMetrics
        canvas.drawText(label, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)

        canvas.drawCircle(cx, cy, 7f, bg)
        canvas.drawCircle(cx, cy, 7f, stroke)
    }

    private fun drawCenteredStat(canvas: Canvas, cx: Float, cy: Float, label: String, value: String, alpha: Int) {
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((alpha * 0.80f).toInt(), 202, 224, 210)
            textSize = 19f
            textAlign = Paint.Align.CENTER
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alpha, 255, 255, 255)
            textSize = 29f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(label, cx, cy - 12f, labelPaint)
        canvas.drawText(value, cx, cy + 25f, valPaint)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun easeInOutCubic(t: Float): Float {
        return if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
    }

    private fun lightenColor(argb: Int, factor: Float): Int {
        val r = (Color.red(argb) + (255 - Color.red(argb)) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(argb) + (255 - Color.green(argb)) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(argb) + (255 - Color.blue(argb)) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val words = text.trim().split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = word
                if (lines.size == maxLines - 1) break
            }
        }
        if (current.isNotEmpty() && lines.size < maxLines) {
            lines.add(clipSingleLine(current, paint, maxWidth))
        }
        return lines.ifEmpty { listOf(clipSingleLine(text, paint, maxWidth)) }
    }

    private fun clipSingleLine(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }
}
