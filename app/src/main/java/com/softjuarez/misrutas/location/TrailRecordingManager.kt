package com.softjuarez.misrutas.location

import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.MilestoneMedia
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.data.TrailWaypoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveRecordingState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val isBatterySaverMode: Boolean = false,
    val points: List<TrackPoint> = emptyList(),
    val waypoints: List<TrailWaypoint> = emptyList(),
    val milestoneMedia: List<MilestoneMedia> = emptyList(),
    val distanceMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val currentAltitudeMeters: Double? = null,
    val minAltitudeMeters: Double? = null,
    val maxAltitudeMeters: Double? = null,
    val verticalDeltaMeters: Double = 0.0, // >0 subiendo, <0 bajando
    val slopePercent: Double = 0.0,
    val currentLocation: TrackPoint? = null,
    val accuracyMeters: Float? = null,
    val elapsedMillis: Long = 0L
) {
    val completedKilometers: Int get() = (distanceMeters / 1000.0).toInt()
}

object TrailRecordingManager {
    private val _state = MutableStateFlow(LiveRecordingState())
    val state: StateFlow<LiveRecordingState> = _state.asStateFlow()

    private var accumulatedActiveMillis: Long = 0L
    private var activeSegmentStartMillis: Long = 0L

    fun startRecording() {
        accumulatedActiveMillis = 0L
        activeSegmentStartMillis = System.currentTimeMillis()
        _state.value = LiveRecordingState(
            isRecording = true,
            isPaused = false,
            currentLocation = _state.value.currentLocation,
            accuracyMeters = _state.value.accuracyMeters
        )
    }

    fun pauseRecording() {
        val current = _state.value
        if (!current.isRecording || current.isPaused) return
        accumulatedActiveMillis += (System.currentTimeMillis() - activeSegmentStartMillis).coerceAtLeast(0L)
        _state.update {
            it.copy(
                isPaused = true,
                elapsedMillis = accumulatedActiveMillis
            )
        }
    }

    fun resumeRecording() {
        val current = _state.value
        if (!current.isRecording || !current.isPaused) return
        activeSegmentStartMillis = System.currentTimeMillis()
        _state.update { it.copy(isPaused = false) }
    }

    fun setBatterySaverMode(enabled: Boolean) {
        _state.update { it.copy(isBatterySaverMode = enabled) }
    }

    fun tickTimer() {
        val current = _state.value
        if (!current.isRecording || current.isPaused) return
        val elapsed = accumulatedActiveMillis + (System.currentTimeMillis() - activeSegmentStartMillis).coerceAtLeast(0L)
        _state.update { it.copy(elapsedMillis = elapsed) }
    }

    fun onLocationUpdate(
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double?,
        accuracyMeters: Float?
    ) {
        val now = System.currentTimeMillis()
        val incoming = TrackPoint(
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = altitudeMeters,
            timestampMillis = now
        )

        _state.update { current ->
            if (!current.isRecording || current.isPaused) {
                return@update current.copy(
                    currentLocation = incoming,
                    currentAltitudeMeters = altitudeMeters ?: current.currentAltitudeMeters,
                    accuracyMeters = accuracyMeters
                )
            }

            // Ignora lecturas con precisión GPS muy pobre si ya tenemos puntos
            if (accuracyMeters != null && accuracyMeters > 40f && current.points.isNotEmpty()) {
                return@update current.copy(
                    currentLocation = incoming,
                    accuracyMeters = accuracyMeters
                )
            }

            val lastPoint = current.points.lastOrNull()
            val shouldAppend = if (lastPoint == null) {
                true
            } else {
                val movedMeters = GeoMath.distanceMeters(
                    lastPoint.latitude,
                    lastPoint.longitude,
                    latitude,
                    longitude
                )
                movedMeters >= 4.0
            }

            if (!shouldAppend) {
                return@update current.copy(
                    currentLocation = incoming,
                    currentAltitudeMeters = altitudeMeters ?: current.currentAltitudeMeters,
                    accuracyMeters = accuracyMeters
                )
            }

            val newPoints = current.points + incoming
            val addedDist = if (lastPoint != null) {
                GeoMath.distanceMeters(lastPoint.latitude, lastPoint.longitude, latitude, longitude)
            } else {
                0.0
            }
            val newDist = current.distanceMeters + addedDist
            val newGain = GeoMath.elevationGainMeters(newPoints)
            val resolvedAlt = altitudeMeters ?: current.currentAltitudeMeters
            val prevAlt = lastPoint?.altitudeMeters ?: current.currentAltitudeMeters
            val rawDelta = if (resolvedAlt != null && prevAlt != null) resolvedAlt - prevAlt else 0.0
            val smoothDelta = current.verticalDeltaMeters * 0.45 + rawDelta * 0.55
            val slope = if (addedDist >= 5.0) {
                ((rawDelta / addedDist) * 100.0).coerceIn(-60.0, 60.0)
            } else {
                current.slopePercent * 0.8
            }
            val newMinAlt = when {
                resolvedAlt == null -> current.minAltitudeMeters
                current.minAltitudeMeters == null -> resolvedAlt
                else -> minOf(current.minAltitudeMeters, resolvedAlt)
            }
            val newMaxAlt = when {
                resolvedAlt == null -> current.maxAltitudeMeters
                current.maxAltitudeMeters == null -> resolvedAlt
                else -> maxOf(current.maxAltitudeMeters, resolvedAlt)
            }

            current.copy(
                points = newPoints,
                distanceMeters = newDist,
                elevationGainMeters = newGain,
                currentAltitudeMeters = resolvedAlt,
                minAltitudeMeters = newMinAlt,
                maxAltitudeMeters = newMaxAlt,
                verticalDeltaMeters = smoothDelta,
                slopePercent = slope,
                currentLocation = incoming,
                accuracyMeters = accuracyMeters
            )
        }
    }

    /**
     * Actualización fina de altitud desde el barómetro integrado del dispositivo (si existe)
     * para dar respuesta instantánea al altímetro futurista mientras el usuario escala.
     */
    fun onBarometricAltitudeUpdate(altitudeMeters: Double) {
        _state.update { current ->
            if (!current.isRecording || current.isPaused) return@update current
            val prev = current.currentAltitudeMeters ?: altitudeMeters
            val delta = altitudeMeters - prev
            val smoothDelta = current.verticalDeltaMeters * 0.65 + delta * 0.35
            val newMin = current.minAltitudeMeters?.let { minOf(it, altitudeMeters) } ?: altitudeMeters
            val newMax = current.maxAltitudeMeters?.let { maxOf(it, altitudeMeters) } ?: altitudeMeters
            current.copy(
                currentAltitudeMeters = altitudeMeters,
                minAltitudeMeters = newMin,
                maxAltitudeMeters = newMax,
                verticalDeltaMeters = smoothDelta
            )
        }
    }

    fun addWaypoint(waypoint: TrailWaypoint) {
        _state.update { current ->
            current.copy(waypoints = current.waypoints + waypoint)
        }
    }

    fun attachMilestoneMedia(media: MilestoneMedia) {
        _state.update { current ->
            val filtered = current.milestoneMedia.filterNot { it.kmNumber == media.kmNumber }
            current.copy(milestoneMedia = (filtered + media).sortedBy { it.kmNumber })
        }
    }

    fun stopAndReset(): LiveRecordingState {
        tickTimer()
        val snapshot = _state.value
        accumulatedActiveMillis = 0L
        activeSegmentStartMillis = 0L
        _state.value = LiveRecordingState(
            currentLocation = snapshot.currentLocation,
            accuracyMeters = snapshot.accuracyMeters
        )
        return snapshot
    }
}
