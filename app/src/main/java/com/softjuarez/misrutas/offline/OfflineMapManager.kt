package com.softjuarez.misrutas.offline

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.MapLayerType
import com.softjuarez.misrutas.data.TrailRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

enum class OfflineMapFormat(val label: String, val badge: String) {
    MAPSFORGE_VECTOR("Vectorial Mapsforge", ".MAP"),
    MBTILES_ARCHIVE("Paquete MBTiles", ".MBTILES"),
    SQLITE_ARCHIVE("Archivo SQLite", ".SQLITE")
}

data class LocalOfflineMap(
    val fileName: String,
    val displayName: String,
    val filePath: String,
    val format: OfflineMapFormat,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
) {
    val file: File get() = File(filePath)
}

data class MbtilesMetadataInfo(
    val name: String?,
    val minZoom: Int,
    val maxZoom: Int,
    val west: Double?,
    val south: Double?,
    val east: Double?,
    val north: Double?
)

data class RouteCorridorEstimate(
    val minZoom: Int,
    val maxZoom: Int,
    val tileCount: Int,
    val estimatedBytes: Long,
    val tileCoords: List<Triple<Int, Int, Int>>
)

data class OfflineDownloadProgress(
    val itemId: String,
    val title: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val statusText: String
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

data class OfflineCatalogPackage(
    val id: String,
    val title: String,
    val subtitle: String,
    val targetFileName: String,
    val downloadUrls: List<String>,
    val approxSizeLabel: String
)

/**
 * Gestor local de mapas 100% offline para senderismo en México.
 * Soporta mapas vectoriales Mapsforge (.map / OpenAndroMaps), archivos .zip con .map dentro,
 * y paquetes raster .mbtiles / .sqlite compatibles de forma nativa con osmdroid.
 */
class OfflineMapManager(private val context: Context) {

    private val offlineDir: File by lazy {
        File(context.filesDir, "offline_maps").apply { if (!exists()) mkdirs() }
    }

    val mexicoDownloadCatalog: List<OfflineCatalogPackage> = listOf(
        OfflineCatalogPackage(
            id = "mapsforge_mexico_v5",
            title = "México Completo (Vectorial Mapsforge)",
            subtitle = "Todo el país offline con senderos, caminos, cumbres y poblados · OpenStreetMap",
            targetFileName = "mexico_mapsforge_v5.map",
            downloadUrls = listOf(
                "https://download.mapsforge.org/maps/v5/north-america/mexico.map",
                "https://ftp-stud.hs-esslingen.de/Mirrors/download.mapsforge.org/maps/v5/north-america/mexico.map"
            ),
            approxSizeLabel = "~360 MB"
        )
    )

    suspend fun listLocalMaps(): List<LocalOfflineMap> = withContext(Dispatchers.IO) {
        offlineDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.mapNotNull { file ->
                val format = detectFormat(file.name) ?: return@mapNotNull null
                val metaName = if (format == OfflineMapFormat.MBTILES_ARCHIVE) {
                    readMbtilesMetadata(file)?.name?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
                LocalOfflineMap(
                    fileName = file.name,
                    displayName = metaName ?: cleanDisplayName(file.name),
                    filePath = file.absolutePath,
                    format = format,
                    sizeBytes = file.length(),
                    lastModifiedMillis = file.lastModified()
                )
            }
            ?.sortedByDescending { it.lastModifiedMillis }
            ?: emptyList()
    }

    suspend fun findLocalMapByFileName(fileName: String?): LocalOfflineMap? {
        if (fileName.isNullOrBlank()) return null
        return listLocalMaps().firstOrNull { it.fileName == fileName && it.file.exists() }
    }

    suspend fun deleteLocalMap(fileName: String): Boolean = withContext(Dispatchers.IO) {
        val target = File(offlineDir, fileName)
        runCatching { target.delete() }.getOrDefault(false)
    }

    /**
     * Calcula los mosaicos exactos del corredor de un sendero en zoom alto (Z 12–16)
     * para descargar mapas offline quirúrgicos sin desperdiciar almacenamiento.
     */
    fun estimateRouteCorridor(route: TrailRoute): RouteCorridorEstimate {
        if (route.points.isEmpty()) {
            return RouteCorridorEstimate(12, 15, 0, 0L, emptyList())
        }
        val minZoom = 12
        val maxTileBudget = 480

        // Genera muestras densas cada ~250 m a lo largo de todos los segmentos de la ruta
        val samples = mutableListOf<Pair<Double, Double>>()
        samples.add(route.points.first().latitude to route.points.first().longitude)
        for (i in 1 until route.points.size) {
            val a = route.points[i - 1]
            val b = route.points[i]
            val dist = GeoMath.distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
            val steps = (dist / 250.0).toInt().coerceAtLeast(1)
            for (s in 1..steps) {
                val t = s.toDouble() / steps
                samples.add((a.latitude + (b.latitude - a.latitude) * t) to (a.longitude + (b.longitude - a.longitude) * t))
            }
        }

        fun collectTilesUpTo(maxZ: Int): List<Triple<Int, Int, Int>> {
            val set = LinkedHashSet<Triple<Int, Int, Int>>()
            for (z in minZoom..maxZ) {
                val maxIdx = (1 shl z) - 1
                val pad = if (z >= 15) 1 else 1
                for ((lat, lon) in samples) {
                    val cx = MexicoStateRegions.lonToTileX(lon, z)
                    val cy = MexicoStateRegions.latToTileY(lat, z)
                    for (dx in -pad..pad) {
                        for (dy in -pad..pad) {
                            val tx = (cx + dx).coerceIn(0, maxIdx)
                            val ty = (cy + dy).coerceIn(0, maxIdx)
                            set.add(Triple(z, tx, ty))
                        }
                    }
                }
            }
            return set.toList()
        }

        var chosenMaxZ = 13
        var chosenTiles = collectTilesUpTo(13)
        for (z in 14..16) {
            val candidate = collectTilesUpTo(z)
            if (candidate.size <= maxTileBudget) {
                chosenMaxZ = z
                chosenTiles = candidate
            } else {
                break
            }
        }

        return RouteCorridorEstimate(
            minZoom = minZoom,
            maxZoom = chosenMaxZ,
            tileCount = chosenTiles.size,
            estimatedBytes = chosenTiles.size * 22L * 1024L,
            tileCoords = chosenTiles
        )
    }

    /**
     * Descarga y empaqueta un mapa offline .mbtiles de alta precisión (Z 12–16)
     * específicamente a lo largo del corredor del sendero seleccionado.
     */
    suspend fun downloadRouteCorridorMbtiles(
        route: TrailRoute,
        mapLayer: MapLayerType,
        onProgress: (OfflineDownloadProgress) -> Unit
    ): Result<LocalOfflineMap> = withContext(Dispatchers.IO) {
        runCatching {
            require(route.points.size >= 2) { "La ruta necesita al menos 2 puntos." }
            val estimate = estimateRouteCorridor(route)
            val slug = sanitizeFileName(route.name.lowercase(Locale.US)).take(36).ifBlank { "sendero" }
            val fileName = "ruta_${slug}_${mapLayer.id}.mbtiles"
            val destFile = File(offlineDir, fileName)
            val tmpFile = File(offlineDir, "$fileName.tmp")
            if (tmpFile.exists()) tmpFile.delete()

            val north = route.points.maxOf { it.latitude } + 0.006
            val south = route.points.minOf { it.latitude } - 0.006
            val east = route.points.maxOf { it.longitude } + 0.006
            val west = route.points.minOf { it.longitude } - 0.006

            val totalTiles = estimate.tileCoords.size.coerceAtLeast(1)
            val title = "Detalle: ${route.name}"
            onProgress(
                OfflineDownloadProgress(
                    itemId = "route_${route.id}",
                    title = title,
                    downloadedBytes = 0L,
                    totalBytes = totalTiles.toLong(),
                    statusText = "Descargando $totalTiles mosaicos (Z ${estimate.minZoom}–${estimate.maxZoom})…"
                )
            )

            val db = SQLiteDatabase.openOrCreateDatabase(tmpFile, null)
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS metadata (name TEXT, value TEXT);")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS tiles (" +
                        "zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB);"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS tile_index ON tiles (zoom_level, tile_column, tile_row);"
                )

                listOf(
                    "name" to "${route.name} · Detalle (${mapLayer.title})",
                    "type" to "baselayer",
                    "version" to "1.3",
                    "description" to "Corredor de alta precisión Z ${estimate.minZoom}-${estimate.maxZoom} (${mapLayer.attribution})",
                    "format" to if (mapLayer == MapLayerType.SATELLITE) "jpg" else "png",
                    "bounds" to String.format(Locale.US, "%.5f,%.5f,%.5f,%.5f", west, south, east, north),
                    "minzoom" to estimate.minZoom.toString(),
                    "maxzoom" to estimate.maxZoom.toString()
                ).forEach { (k, v) ->
                    db.insert(
                        "metadata",
                        null,
                        ContentValues().apply {
                            put("name", k)
                            put("value", v)
                        }
                    )
                }

                val semaphore = Semaphore(4)
                var processed = 0
                var savedCount = 0
                var totalBytes = 0L

                for (chunk in estimate.tileCoords.chunked(24)) {
                    coroutineContext.ensureActive()
                    val batch = coroutineScope {
                        chunk.map { (z, x, y) ->
                            async {
                                semaphore.withPermit {
                                    coroutineContext.ensureActive()
                                    Triple(z, x, y) to fetchTileBytes(mapLayer, z, x, y)
                                }
                            }
                        }.awaitAll()
                    }
                    db.beginTransaction()
                    try {
                        batch.forEach { (coord, bytes) ->
                            processed++
                            if (bytes != null && bytes.isNotEmpty()) {
                                val (z, x, y) = coord
                                val tmsRow = (1 shl z) - 1 - y
                                db.insertWithOnConflict(
                                    "tiles",
                                    null,
                                    ContentValues().apply {
                                        put("zoom_level", z)
                                        put("tile_column", x)
                                        put("tile_row", tmsRow)
                                        put("tile_data", bytes)
                                    },
                                    SQLiteDatabase.CONFLICT_REPLACE
                                )
                                savedCount++
                                totalBytes += bytes.size
                            }
                        }
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }

                    onProgress(
                        OfflineDownloadProgress(
                            itemId = "route_${route.id}",
                            title = title,
                            downloadedBytes = processed.toLong(),
                            totalBytes = totalTiles.toLong(),
                            statusText = "$processed / $totalTiles mosaicos · ${formatBytes(totalBytes)}"
                        )
                    )
                }

                require(savedCount > 0) {
                    "No se pudieron descargar los mosaicos del sendero. Verifica tu conexión."
                }
            } finally {
                runCatching { db.close() }
            }

            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }

            LocalOfflineMap(
                fileName = destFile.name,
                displayName = "${route.name} · Detalle (${mapLayer.title})",
                filePath = destFile.absolutePath,
                format = OfflineMapFormat.MBTILES_ARCHIVE,
                sizeBytes = destFile.length(),
                lastModifiedMillis = destFile.lastModified()
            )
        }
    }

    /**
     * Descarga y empaqueta un mapa offline en formato estándar .mbtiles (SQLite)
     * exclusivamente para un Estado de México con el estilo de mapa elegido.
     */
    suspend fun downloadMexicanStateMbtiles(
        state: MexicoStateRegion,
        mapLayer: MapLayerType,
        highDetail: Boolean,
        onProgress: (OfflineDownloadProgress) -> Unit
    ): Result<LocalOfflineMap> = withContext(Dispatchers.IO) {
        runCatching {
            val estimate = MexicoStateRegions.estimateDownload(state, highDetail)
            val detailSuffix = if (highDetail) "detalle" else "ligero"
            val fileName = "${state.id}_${mapLayer.id}_$detailSuffix.mbtiles"
            val destFile = File(offlineDir, fileName)
            val tmpFile = File(offlineDir, "$fileName.tmp")
            if (tmpFile.exists()) tmpFile.delete()

            val tileCoords = buildList {
                for (z in estimate.minZoom..estimate.maxZoom) {
                    val minX = MexicoStateRegions.lonToTileX(state.west, z)
                    val maxX = MexicoStateRegions.lonToTileX(state.east, z)
                    val minY = MexicoStateRegions.latToTileY(state.north, z)
                    val maxY = MexicoStateRegions.latToTileY(state.south, z)
                    for (x in minX..maxX) {
                        for (y in minY..maxY) {
                            add(Triple(z, x, y))
                        }
                    }
                }
            }

            val totalTiles = tileCoords.size.coerceAtLeast(1)
            val title = "${state.name} (${mapLayer.title})"
            onProgress(
                OfflineDownloadProgress(
                    itemId = state.id,
                    title = title,
                    downloadedBytes = 0L,
                    totalBytes = totalTiles.toLong(),
                    statusText = "Preparando $totalTiles mosaicos (Z ${estimate.minZoom}–${estimate.maxZoom})…"
                )
            )

            val db = SQLiteDatabase.openOrCreateDatabase(tmpFile, null)
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS metadata (name TEXT, value TEXT);")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS tiles (" +
                        "zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB);"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS tile_index ON tiles (zoom_level, tile_column, tile_row);"
                )

                val metaPairs = listOf(
                    "name" to "${state.name} · ${mapLayer.title}",
                    "type" to "baselayer",
                    "version" to "1.3",
                    "description" to "Mapa offline de ${state.name}, México (${mapLayer.attribution})",
                    "format" to if (mapLayer == MapLayerType.SATELLITE) "jpg" else "png",
                    "bounds" to String.format(
                        Locale.US,
                        "%.5f,%.5f,%.5f,%.5f",
                        state.west,
                        state.south,
                        state.east,
                        state.north
                    ),
                    "center" to String.format(
                        Locale.US,
                        "%.5f,%.5f,%d",
                        state.centerLon,
                        state.centerLat,
                        (estimate.minZoom + 2).coerceAtMost(estimate.maxZoom)
                    ),
                    "minzoom" to estimate.minZoom.toString(),
                    "maxzoom" to estimate.maxZoom.toString()
                )
                metaPairs.forEach { (k, v) ->
                    db.insert(
                        "metadata",
                        null,
                        ContentValues().apply {
                            put("name", k)
                            put("value", v)
                        }
                    )
                }

                // Descarga en lotes corteses (máximo 4 hilos paralelos) y guarda en SQLite por transacción
                val semaphore = Semaphore(4)
                var processed = 0
                var savedCount = 0
                var totalBytesDownloaded = 0L

                val chunks = tileCoords.chunked(24)
                for (chunk in chunks) {
                    coroutineContext.ensureActive()
                    val downloadedBatch = coroutineScope {
                        chunk.map { (z, x, y) ->
                            async {
                                semaphore.withPermit {
                                    coroutineContext.ensureActive()
                                    val bytes = fetchTileBytes(mapLayer, z, x, y)
                                    Triple(z, x, y) to bytes
                                }
                            }
                        }.awaitAll()
                    }

                    db.beginTransaction()
                    try {
                        downloadedBatch.forEach { (coord, bytes) ->
                            processed++
                            if (bytes != null && bytes.isNotEmpty()) {
                                val (z, x, y) = coord
                                // Estándar MBTiles 1.3 usa eje Y invertido (TMS)
                                val tmsRow = (1 shl z) - 1 - y
                                val cv = ContentValues().apply {
                                    put("zoom_level", z)
                                    put("tile_column", x)
                                    put("tile_row", tmsRow)
                                    put("tile_data", bytes)
                                }
                                db.insertWithOnConflict("tiles", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                                savedCount++
                                totalBytesDownloaded += bytes.size
                            }
                        }
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }

                    onProgress(
                        OfflineDownloadProgress(
                            itemId = state.id,
                            title = title,
                            downloadedBytes = processed.toLong(),
                            totalBytes = totalTiles.toLong(),
                            statusText = "$processed / $totalTiles mosaicos · ${formatBytes(totalBytesDownloaded)}"
                        )
                    )
                }

                require(savedCount > 0) {
                    "No se pudieron descargar mosaicos. Verifica tu conexión a internet."
                }
            } finally {
                runCatching { db.close() }
            }

            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }

            LocalOfflineMap(
                fileName = destFile.name,
                displayName = "${state.name} (${mapLayer.title})",
                filePath = destFile.absolutePath,
                format = OfflineMapFormat.MBTILES_ARCHIVE,
                sizeBytes = destFile.length(),
                lastModifiedMillis = destFile.lastModified()
            )
        }
    }

    private fun fetchTileBytes(layer: MapLayerType, z: Int, x: Int, y: Int): ByteArray? {
        val server = listOf("a", "b", "c")[(x + y).mod(3)]
        val urlStr = when (layer) {
            MapLayerType.SATELLITE ->
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
            MapLayerType.OPEN_TOPO_MAP ->
                "https://$server.tile.opentopomap.org/$z/$x/$y.png"
            MapLayerType.OSM_STANDARD ->
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            MapLayerType.CYCLOSM_TRAILS ->
                "https://$server.tile-cyclosm.openstreetmap.fr/cyclosm/$z/$x/$y.png"
        }
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "com.softjuarez.misrutas/1.0 (Android; Senderismo Mexico)")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    fun readMbtilesMetadata(file: File): MbtilesMetadataInfo? {
        if (!file.exists()) return null
        return runCatching {
            val db = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                val map = mutableMapOf<String, String>()
                db.rawQuery("SELECT name, value FROM metadata", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val k = cursor.getString(0)?.lowercase(Locale.US) ?: continue
                        val v = cursor.getString(1) ?: continue
                        map[k] = v
                    }
                }
                val boundsParts = map["bounds"]?.split(",")?.mapNotNull { it.trim().toDoubleOrNull() }
                MbtilesMetadataInfo(
                    name = map["name"],
                    minZoom = map["minzoom"]?.toIntOrNull() ?: 6,
                    maxZoom = map["maxzoom"]?.toIntOrNull() ?: 14,
                    west = boundsParts?.getOrNull(0),
                    south = boundsParts?.getOrNull(1),
                    east = boundsParts?.getOrNull(2),
                    north = boundsParts?.getOrNull(3)
                )
            } finally {
                db.close()
            }
        }.getOrNull()
    }

    /**
     * Descarga un mapa vectorial open-source de México con respaldo de mirror y escritura atómica.
     */
    suspend fun downloadCatalogPackage(
        pkg: OfflineCatalogPackage,
        onProgress: (OfflineDownloadProgress) -> Unit
    ): Result<LocalOfflineMap> = withContext(Dispatchers.IO) {
        runCatching {
            val destFile = File(offlineDir, pkg.targetFileName)
            val tmpFile = File(offlineDir, "${pkg.targetFileName}.tmp")
            if (tmpFile.exists()) tmpFile.delete()

            var lastError: Throwable? = null
            var downloadedOk = false

            for ((idx, urlStr) in pkg.downloadUrls.withIndex()) {
                coroutineContext.ensureActive()
                onProgress(
                    OfflineDownloadProgress(
                        itemId = pkg.id,
                        title = pkg.title,
                        downloadedBytes = 0L,
                        totalBytes = -1L,
                        statusText = if (idx == 0) "Conectando al servidor libre…" else "Probando espejo alternativo…"
                    )
                )
                try {
                    streamDownloadToFile(urlStr, tmpFile) { readBytes, totalBytes ->
                        val status = if (totalBytes > 0L) {
                            "${formatBytes(readBytes)} / ${formatBytes(totalBytes)}"
                        } else {
                            "Descargado ${formatBytes(readBytes)}"
                        }
                        onProgress(
                            OfflineDownloadProgress(
                                itemId = pkg.id,
                                title = pkg.title,
                                downloadedBytes = readBytes,
                                totalBytes = totalBytes,
                                statusText = status
                            )
                        )
                    }
                    downloadedOk = true
                    break
                } catch (t: Throwable) {
                    lastError = t
                    runCatching { tmpFile.delete() }
                    coroutineContext.ensureActive()
                }
            }

            if (!downloadedOk) {
                throw lastError ?: IllegalStateException("No se pudo descargar el mapa de los servidores.")
            }

            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }

            LocalOfflineMap(
                fileName = destFile.name,
                displayName = cleanDisplayName(destFile.name),
                filePath = destFile.absolutePath,
                format = detectFormat(destFile.name) ?: OfflineMapFormat.MAPSFORGE_VECTOR,
                sizeBytes = destFile.length(),
                lastModifiedMillis = destFile.lastModified()
            )
        }
    }

    /**
     * Importa un mapa offline desde el almacenamiento del usuario:
     * soporta .map, .mbtiles, .sqlite y archivos .zip (como Mexico.zip de OpenAndroMaps).
     */
    suspend fun importOfflineMapFromUri(
        uri: Uri,
        onProgress: (OfflineDownloadProgress) -> Unit
    ): Result<LocalOfflineMap> = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = resolveDisplayName(uri) ?: "mapa_offline_${System.currentTimeMillis()}.map"
            val lower = rawName.lowercase(Locale.US)

            if (lower.endsWith(".zip")) {
                extractMapFromZipUri(uri, rawName, onProgress)
            } else {
                val format = detectFormat(lower)
                    ?: error("Formato no compatible. Usa archivos .map (Mapsforge/OpenAndroMaps), .zip, .mbtiles o .sqlite.")
                val safeName = sanitizeFileName(rawName)
                val destFile = File(offlineDir, safeName)
                val tmpFile = File(offlineDir, "$safeName.tmp")
                val totalBytes = resolveFileSize(uri)

                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            val buf = ByteArray(32 * 1024)
                            var copied = 0L
                            var lastNotify = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                copied += n
                                val now = System.currentTimeMillis()
                                if (now - lastNotify >= 150L) {
                                    lastNotify = now
                                    onProgress(
                                        OfflineDownloadProgress(
                                            itemId = "import",
                                            title = "Importando $rawName",
                                            downloadedBytes = copied,
                                            totalBytes = totalBytes,
                                            statusText = "Copiando ${formatBytes(copied)}…"
                                        )
                                    )
                                }
                            }
                        }
                    } ?: error("No se pudo abrir el archivo seleccionado.")

                    if (destFile.exists()) destFile.delete()
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }

                    LocalOfflineMap(
                        fileName = destFile.name,
                        displayName = cleanDisplayName(destFile.name),
                        filePath = destFile.absolutePath,
                        format = format,
                        sizeBytes = destFile.length(),
                        lastModifiedMillis = destFile.lastModified()
                    )
                } finally {
                    if (tmpFile.exists()) runCatching { tmpFile.delete() }
                }
            }
        }
    }

    private suspend fun extractMapFromZipUri(
        uri: Uri,
        zipName: String,
        onProgress: (OfflineDownloadProgress) -> Unit
    ): LocalOfflineMap {
        var extractedFile: File? = null
        var extractedFormat: OfflineMapFormat? = null

        context.contentResolver.openInputStream(uri)?.use { rawIn ->
            ZipInputStream(rawIn).use { zis ->
                while (true) {
                    coroutineContext.ensureActive()
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val entryBase = File(entry.name).name
                    val fmt = detectFormat(entryBase)
                    if (fmt != null) {
                        val safeName = sanitizeFileName(entryBase)
                        val dest = File(offlineDir, safeName)
                        val tmp = File(offlineDir, "$safeName.tmp")
                        try {
                            FileOutputStream(tmp).use { out ->
                                val buf = ByteArray(32 * 1024)
                                var written = 0L
                                var lastNotify = 0L
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val n = zis.read(buf)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                    written += n
                                    val now = System.currentTimeMillis()
                                    if (now - lastNotify >= 150L) {
                                        lastNotify = now
                                        onProgress(
                                            OfflineDownloadProgress(
                                                itemId = "import_zip",
                                                title = "Extrayendo $entryBase",
                                                downloadedBytes = written,
                                                totalBytes = entry.size,
                                                statusText = "Descomprimiendo ${formatBytes(written)}…"
                                            )
                                        )
                                    }
                                }
                            }
                            if (dest.exists()) dest.delete()
                            if (!tmp.renameTo(dest)) {
                                tmp.copyTo(dest, overwrite = true)
                                tmp.delete()
                            }
                            extractedFile = dest
                            extractedFormat = fmt
                            break
                        } finally {
                            if (tmp.exists()) runCatching { tmp.delete() }
                        }
                    }
                }
            }
        } ?: error("No se pudo leer el archivo ZIP ($zipName).")

        val file = extractedFile
            ?: error("El archivo ZIP no contiene ningún mapa .map, .mbtiles o .sqlite.")
        return LocalOfflineMap(
            fileName = file.name,
            displayName = cleanDisplayName(file.name),
            filePath = file.absolutePath,
            format = extractedFormat ?: OfflineMapFormat.MAPSFORGE_VECTOR,
            sizeBytes = file.length(),
            lastModifiedMillis = file.lastModified()
        )
    }

    private suspend fun streamDownloadToFile(
        urlStr: String,
        destTmp: File,
        onBytes: (read: Long, total: Long) -> Unit
    ) {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "com.softjuarez.misrutas/1.0 (Android; Senderismo Mexico)")
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                error("El servidor respondió HTTP $code")
            }
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                FileOutputStream(destTmp).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var downloaded = 0L
                    var lastNotify = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n <= 0) break
                        output.write(buffer, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        if (now - lastNotify >= 200L) {
                            lastNotify = now
                            onBytes(downloaded, total)
                        }
                    }
                    onBytes(downloaded, total)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull()

    private fun resolveFileSize(uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && c.moveToFirst()) c.getLong(idx) else -1L
        } ?: -1L
    }.getOrDefault(-1L)

    companion object {
        const val OPEN_ANDRO_MAPS_MEXICO_URL =
            "https://www.openandromaps.org/en/downloads/south-and-middle-america"

        fun detectFormat(fileName: String): OfflineMapFormat? {
            val lower = fileName.lowercase(Locale.US)
            return when {
                lower.endsWith(".map") -> OfflineMapFormat.MAPSFORGE_VECTOR
                lower.endsWith(".mbtiles") -> OfflineMapFormat.MBTILES_ARCHIVE
                lower.endsWith(".sqlite") -> OfflineMapFormat.SQLITE_ARCHIVE
                else -> null
            }
        }

        fun sanitizeFileName(raw: String): String {
            return raw.replace(Regex("[^a-zA-Z0-9._-]+"), "_").trim('_').ifBlank { "mapa.map" }
        }

        fun cleanDisplayName(fileName: String): String {
            return fileName
                .substringBeforeLast('.')
                .replace('_', ' ')
                .replace('-', ' ')
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes < 0L) return "—"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(Locale.US, "%.2f GB", mb / 1024.0)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }
    }
}
