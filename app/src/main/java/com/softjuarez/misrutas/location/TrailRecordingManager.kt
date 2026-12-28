package com.softjuarez.misrutas.location

import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.data.TrailWaypoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveRecordingState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val points: List<TrackPoint> = emptyList(),
    val waypoints: List<TrailWaypoint> = emptyList(),
    val distanceMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val currentAltitudeMeters: Double? = null,
    val currentLocation: TrackPoint? = null,
    val accuracyMeters: Float? = null,
    val elapsedMillis: Long = 0L
)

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

            current.copy(
                points = newPoints,
                distanceMeters = newDist,
                elevationGainMeters = newGain,
                currentAltitudeMeters = altitudeMeters ?: current.currentAltitudeMeters,
                currentLocation = incoming,
                accuracyMeters = accuracyMeters
            )
        }
    }

    fun addWaypoint(waypoint: TrailWaypoint) {
        _state.update { current ->
            current.copy(waypoints = current.waypoints + waypoint)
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
