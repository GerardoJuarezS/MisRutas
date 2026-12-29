package com.softjuarez.misrutas

import android.app.Application
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.osmdroid.config.Configuration
import java.io.File

class MisRutasApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Inicializa el motor vectorial Mapsforge una sola vez para mapas offline (.map)
        runCatching {
            AndroidGraphicFactory.createInstance(this)
        }
        configureOsmdroid()
    }

    private fun configureOsmdroid() {
        val osmdroidConfig = Configuration.getInstance()
        val prefs = getSharedPreferences("osmdroid_prefs", MODE_PRIVATE)
        osmdroidConfig.load(this, prefs)

        // Cumple con la política de uso de OpenStreetMap y OpenTopoMap
        osmdroidConfig.userAgentValue = "$packageName/1.0 (Android; Senderismo Mexico)"

        // Caché interna (no requiere permisos de almacenamiento externo)
        val baseDir = File(cacheDir, "osmdroid")
        val tileCache = File(baseDir, "tiles")
        if (!tileCache.exists()) {
            tileCache.mkdirs()
        }
        osmdroidConfig.osmdroidBasePath = baseDir
        osmdroidConfig.osmdroidTileCache = tileCache
        // Hasta 250 MB de caché offline para senderos sin señal en montaña
        osmdroidConfig.tileFileSystemCacheMaxBytes = 250L * 1024L * 1024L
        osmdroidConfig.tileFileSystemCacheTrimBytes = 200L * 1024L * 1024L
        osmdroidConfig.tileDownloadThreads = 4
        osmdroidConfig.tileDownloadMaxQueueSize = 40
    }
}
