package com.softjuarez.misrutas.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Xml
import androidx.core.content.FileProvider
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object GpxHelper {

    private fun isoFormat(): SimpleDateFormat {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    fun toGpxXml(route: TrailRoute): String {
        val formatter = isoFormat()
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine(
            """<gpx version="1.1" creator="Mis Rutas México" xmlns="http://www.topografix.com/GPX/1/1">"""
        )
        sb.appendLine("  <metadata>")
        sb.appendLine("    <name>${escapeXml(route.name)}</name>")
        val descParts = buildList {
            if (route.stateMexico.isNotBlank()) add("Estado: ${route.stateMexico}")
            add("Dificultad: ${route.difficulty.label}")
            if (route.notes.isNotBlank()) add(route.notes)
        }
        sb.appendLine("    <desc>${escapeXml(descParts.joinToString(" | "))}</desc>")
        sb.appendLine("    <time>${formatter.format(Date(route.createdAtMillis))}</time>")
        sb.appendLine("  </metadata>")

        for (wp in route.waypoints) {
            sb.appendLine(
                String.format(
                    Locale.US,
                    """  <wpt lat="%.6f" lon="%.6f">""",
                    wp.latitude,
                    wp.longitude
                )
            )
            sb.appendLine("    <name>${escapeXml(wp.name)}</name>")
            if (wp.description.isNotBlank()) {
                sb.appendLine("    <desc>${escapeXml(wp.description)}</desc>")
            }
            sb.appendLine("    <type>${escapeXml(wp.type.label)}</type>")
            sb.appendLine("  </wpt>")
        }

        sb.appendLine("  <trk>")
        sb.appendLine("    <name>${escapeXml(route.name)}</name>")
        sb.appendLine("    <trkseg>")
        for (pt in route.points) {
            sb.appendLine(
                String.format(
                    Locale.US,
                    """      <trkpt lat="%.6f" lon="%.6f">""",
                    pt.latitude,
                    pt.longitude
                )
            )
            if (pt.altitudeMeters != null) {
                sb.appendLine(String.format(Locale.US, "        <ele>%.1f</ele>", pt.altitudeMeters))
            }
            sb.appendLine("        <time>${formatter.format(Date(pt.timestampMillis))}</time>")
            sb.appendLine("      </trkpt>")
        }
        sb.appendLine("    </trkseg>")
        sb.appendLine("  </trk>")
        sb.appendLine("</gpx>")
        return sb.toString()
    }

    fun suggestedGpxFileName(route: TrailRoute): String {
        val safeName = route.name
            .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_-]+"), "_")
            .trim('_')
            .ifBlank { "ruta_mexico" }
        return "$safeName.gpx"
    }

    fun saveGpxToUri(context: Context, destinationUri: Uri, route: TrailRoute): Result<Unit> = runCatching {
        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
            out.write(toGpxXml(route).toByteArray(Charsets.UTF_8))
        } ?: error("No se pudo escribir el archivo GPX en la ubicación seleccionada")
    }

    fun exportAndShareGpx(context: Context, route: TrailRoute): Result<Unit> = runCatching {
        val gpxDir = File(context.cacheDir, "gpx").apply { if (!exists()) mkdirs() }
        val gpxFile = File(gpxDir, suggestedGpxFileName(route))
        gpxFile.writeText(toGpxXml(route), Charsets.UTF_8)

        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            gpxFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Sendero GPX: ${route.name}")
            putExtra(
                Intent.EXTRA_TEXT,
                "Te comparto la ruta \"${route.name}\" (${route.stateMexico}) — " +
                    "${GeoMath.formatDistance(route.distanceMeters)} · Desnivel ${GeoMath.formatElevationGain(route.elevationGainMeters)}"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Compartir ruta GPX").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun importGpx(inputStream: InputStream, fallbackName: String = "Ruta importada"): Result<TrailRoute> =
        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(inputStream, "UTF-8")

            var routeName: String? = null
            var routeDesc = ""
            val points = mutableListOf<TrackPoint>()
            val waypoints = mutableListOf<TrailWaypoint>()

            var inTrkPt = false
            var inWpt = false
            var inTrk = false
            var inMetadata = false

            var currentLat = 0.0
            var currentLon = 0.0
            var currentEle: Double? = null
            var currentTime = System.currentTimeMillis()
            var wpName = ""
            var wpDesc = ""
            var wpType = WaypointType.NOTA
            var currentTag = ""

            val formatter = isoFormat()
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.substringAfter(':').lowercase(Locale.US)
                        when (currentTag) {
                            "metadata" -> inMetadata = true
                            "trk", "rte" -> inTrk = true
                            "trkpt", "rtept" -> {
                                inTrkPt = true
                                currentLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                                currentLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                                currentEle = null
                                currentTime = System.currentTimeMillis()
                            }
                            "wpt" -> {
                                inWpt = true
                                currentLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                                currentLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                                wpName = ""
                                wpDesc = ""
                                wpType = WaypointType.NOTA
                            }
                        }
                    }

                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when {
                                inTrkPt -> when (currentTag) {
                                    "ele" -> currentEle = text.toDoubleOrNull()
                                    "time" -> {
                                        currentTime = parseIsoTimestamp(text, formatter) ?: currentTime
                                    }
                                }
                                inWpt -> when (currentTag) {
                                    "name" -> wpName = text
                                    "desc" -> wpDesc = text
                                    "type" -> {
                                        wpType = WaypointType.entries.firstOrNull {
                                            it.label.equals(text, ignoreCase = true) ||
                                                it.name.equals(text, ignoreCase = true)
                                        } ?: WaypointType.NOTA
                                    }
                                }
                                inMetadata || inTrk -> when (currentTag) {
                                    "name" -> if (routeName.isNullOrBlank()) routeName = text
                                    "desc" -> if (routeDesc.isBlank()) routeDesc = text
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        when (parser.name.substringAfter(':').lowercase(Locale.US)) {
                            "metadata" -> inMetadata = false
                            "trk", "rte" -> inTrk = false
                            "trkpt", "rtept" -> {
                                if (inTrkPt && (currentLat != 0.0 || currentLon != 0.0)) {
                                    points.add(
                                        TrackPoint(
                                            latitude = currentLat,
                                            longitude = currentLon,
                                            altitudeMeters = currentEle,
                                            timestampMillis = currentTime
                                        )
                                    )
                                }
                                inTrkPt = false
                            }
                            "wpt" -> {
                                if (inWpt && (currentLat != 0.0 || currentLon != 0.0)) {
                                    waypoints.add(
                                        TrailWaypoint(
                                            name = wpName.ifBlank { "Punto ${waypoints.size + 1}" },
                                            description = wpDesc,
                                            latitude = currentLat,
                                            longitude = currentLon,
                                            type = wpType
                                        )
                                    )
                                }
                                inWpt = false
                            }
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }

            require(points.size >= 2) { "El archivo GPX no contiene suficientes puntos de ruta." }

            val duration = if (points.last().timestampMillis > points.first().timestampMillis) {
                points.last().timestampMillis - points.first().timestampMillis
            } else {
                0L
            }

            TrailRoute(
                name = routeName?.ifBlank { fallbackName } ?: fallbackName,
                stateMexico = "México",
                difficulty = TrailDifficulty.MODERADA,
                origin = RouteOrigin.GPX_IMPORTED,
                notes = routeDesc,
                points = points,
                waypoints = waypoints,
                durationMillis = duration
            )
        }

    private fun parseIsoTimestamp(raw: String, utcFormatter: SimpleDateFormat): Long? {
        return runCatching {
            val cleaned = raw.replace(Regex("\\.\\d+"), "")
            utcFormatter.parse(cleaned)?.time
        }.getOrNull() ?: runCatching {
            java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
