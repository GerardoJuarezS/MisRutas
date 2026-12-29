package com.softjuarez.misrutas.offline

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
                LocalOfflineMap(
                    fileName = file.name,
                    displayName = cleanDisplayName(file.name),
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
