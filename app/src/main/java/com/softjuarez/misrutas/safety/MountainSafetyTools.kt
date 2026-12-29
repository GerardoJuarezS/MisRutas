package com.softjuarez.misrutas.safety

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

enum class StormAlertLevel(val label: String, val advice: String) {
    CALIBRATING("Analizando presión…", "Recolectando lecturas del barómetro para medir la tendencia climática."),
    IMPROVING("Clima mejorando", "Presión en ascenso: condiciones estables o despejando."),
    STABLE("Presión estable", "Sin cambios bruscos de presión atmosférica."),
    CAUTION("Precaución climática", "Presión bajando: observa nubes de tormenta y ten impermeable listo."),
    STORM_WARNING("¡Alerta de Tormenta!", "Caída brusca de presión: evita crestas expuestas y busca refugio seguro.")
}

data class PressureSample(
    val timestampMillis: Long,
    val pressureHpa: Float
)

data class MountainSensorState(
    val headingDegrees: Float = 0f,
    val hasCompass: Boolean = false,
    val hasBarometer: Boolean = false,
    val pressureHpa: Float? = null,
    val pressureHistory: List<PressureSample> = emptyList(),
    val pressureTrendHpaPerHour: Float = 0f,
    val stormLevel: StormAlertLevel = StormAlertLevel.CALIBRATING
)

/**
 * Monitor unificado de Brújula magnética y Barómetro de tormentas usando sensores nativos del dispositivo.
 */
class MountainSensorsController(context: Context) {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val pressureSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)

    private val _state = MutableStateFlow(
        MountainSensorState(
            hasCompass = rotationSensor != null || (accelSensor != null && magnetSensor != null),
            hasBarometer = pressureSensor != null
        )
    )
    val state: StateFlow<MountainSensorState> = _state.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val lastAccel = FloatArray(3)
    private val lastMagnet = FloatArray(3)
    private var hasAccel = false
    private var hasMagnet = false
    private var smoothedHeading = 0f
    private var lastSampleRecordedMillis = 0L
    private var isStarted = false

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val e = event ?: return
            when (e.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, e.values)
                    SensorManager.getOrientation(rotationMatrix, orientationAngles)
                    val azimuthDeg = ((Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0).toFloat()
                    updateSmoothedHeading(azimuthDeg)
                }

                Sensor.TYPE_ACCELEROMETER -> {
                    System.arraycopy(e.values, 0, lastAccel, 0, 3)
                    hasAccel = true
                    computeFallbackHeading()
                }

                Sensor.TYPE_MAGNETIC_FIELD -> {
                    System.arraycopy(e.values, 0, lastMagnet, 0, 3)
                    hasMagnet = true
                    computeFallbackHeading()
                }

                Sensor.TYPE_PRESSURE -> {
                    val hPa = e.values.firstOrNull() ?: return
                    if (hPa in 300f..1100f) {
                        onPressureReading(hPa)
                    }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        if (isStarted) return
        isStarted = true
        if (rotationSensor != null) {
            sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        } else {
            accelSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
            magnetSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        }
        pressureSensor?.let {
            sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        runCatching { sensorManager.unregisterListener(listener) }
    }

    private fun computeFallbackHeading() {
        if (!hasAccel || !hasMagnet) return
        if (SensorManager.getRotationMatrix(rotationMatrix, null, lastAccel, lastMagnet)) {
            SensorManager.getOrientation(rotationMatrix, orientationAngles)
            val azimuthDeg = ((Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0).toFloat()
            updateSmoothedHeading(azimuthDeg)
        }
    }

    private fun updateSmoothedHeading(targetDeg: Float) {
        var delta = targetDeg - smoothedHeading
        while (delta > 180f) delta -= 360f
        while (delta < -180f) delta += 360f
        smoothedHeading = (smoothedHeading + delta * 0.22f + 360f) % 360f
        _state.update { it.copy(headingDegrees = smoothedHeading) }
    }

    private fun onPressureReading(hPa: Float) {
        val now = System.currentTimeMillis()
        _state.update { current ->
            val shouldAppend = current.pressureHistory.isEmpty() ||
                (now - lastSampleRecordedMillis >= 10_000L) ||
                kotlin.math.abs(hPa - (current.pressureHistory.lastOrNull()?.pressureHpa ?: hPa)) >= 0.35f

            val updatedHistory = if (shouldAppend) {
                lastSampleRecordedMillis = now
                val cutoff = now - 3L * 3_600_000L
                (current.pressureHistory.filter { it.timestampMillis >= cutoff } + PressureSample(now, hPa))
                    .takeLast(120)
            } else {
                current.pressureHistory
            }

            val (trend, level) = evaluateStormTrend(updatedHistory)
            current.copy(
                pressureHpa = hPa,
                pressureHistory = updatedHistory,
                pressureTrendHpaPerHour = trend,
                stormLevel = level
            )
        }
    }

    private fun evaluateStormTrend(history: List<PressureSample>): Pair<Float, StormAlertLevel> {
        if (history.size < 2) return 0f to StormAlertLevel.CALIBRATING
        val first = history.first()
        val last = history.last()
        val elapsedMillis = last.timestampMillis - first.timestampMillis
        if (elapsedMillis < 20_000L) {
            return 0f to StormAlertLevel.STABLE
        }
        val elapsedHours = (elapsedMillis / 3_600_000.0).coerceAtLeast(0.08)
        val deltaHpa = last.pressureHpa - first.pressureHpa
        // Extrapolación acotada para evitar falsas alarmas por pequeñas variaciones en pocos segundos
        val hpaPerHour = (deltaHpa / elapsedHours).toFloat().coerceIn(-12f, 12f)
        val level = when {
            deltaHpa <= -2.2f || (elapsedMillis >= 120_000L && hpaPerHour <= -2.4f) -> StormAlertLevel.STORM_WARNING
            deltaHpa <= -1.0f || (elapsedMillis >= 120_000L && hpaPerHour <= -1.2f) -> StormAlertLevel.CAUTION
            deltaHpa >= 1.0f || (elapsedMillis >= 120_000L && hpaPerHour >= 1.1f) -> StormAlertLevel.IMPROVING
            else -> StormAlertLevel.STABLE
        }
        return hpaPerHour to level
    }
}

/**
 * Controlador de linterna en Código Morse internacional SOS (··· --- ···).
 */
class SosTorchController(context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var job: Job? = null

    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    private fun findTorchCameraId(): String? = runCatching {
        cameraManager.cameraIdList.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
            hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK
        } ?: cameraManager.cameraIdList.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    fun toggle(scope: CoroutineScope): Boolean {
        if (_isActive.value) {
            stop()
            return true
        }
        val camId = findTorchCameraId() ?: return false
        _isActive.value = true
        job = scope.launch(Dispatchers.Default) {
            try {
                while (isActive) {
                    // S (···)
                    repeat(3) { flash(camId, 180L, 180L) }
                    delay(260L)
                    // O (---)
                    repeat(3) { flash(camId, 520L, 180L) }
                    delay(260L)
                    // S (···)
                    repeat(3) { flash(camId, 180L, 180L) }
                    delay(1200L)
                }
            } finally {
                runCatching { cameraManager.setTorchMode(camId, false) }
                _isActive.value = false
            }
        }
        return true
    }

    private suspend fun flash(cameraId: String, onMs: Long, offMs: Long) {
        runCatching { cameraManager.setTorchMode(cameraId, true) }
        delay(onMs)
        runCatching { cameraManager.setTorchMode(cameraId, false) }
        delay(offMs)
    }

    fun stop() {
        job?.cancel()
        job = null
        findTorchCameraId()?.let { id ->
            runCatching { cameraManager.setTorchMode(id, false) }
        }
        _isActive.value = false
    }
}

/**
 * Silbato alpino de rescate sintetizado (~3,100 Hz con modulación tipo silbato sin bolita).
 */
class EmergencyWhistlePlayer {

    private var job: Job? = null
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    fun toggle(scope: CoroutineScope) {
        if (_isPlaying.value) {
            stop()
            return
        }
        _isPlaying.value = true
        job = scope.launch(Dispatchers.Default) {
            val sampleRate = 44100
            val blastSamples = (sampleRate * 1.15).toInt()
            val pcm = ShortArray(blastSamples)
            for (i in 0 until blastSamples) {
                val t = i.toDouble() / sampleRate
                // Dos tonos cercanos (3100 Hz + 3280 Hz) crean el sonido penetrante de silbato de montaña
                val wave = 0.55 * sin(2.0 * PI * 3100.0 * t) + 0.45 * sin(2.0 * PI * 3280.0 * t)
                val envelope = when {
                    i < 800 -> i / 800.0
                    i > blastSamples - 800 -> (blastSamples - i) / 800.0
                    else -> 1.0
                }
                pcm[i] = (wave * envelope * Short.MAX_VALUE * 0.92).toInt().toShort()
            }

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(minBuf, pcm.size * 2))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()
                while (isActive) {
                    track.write(pcm, 0, pcm.size)
                    delay(550L)
                }
            } catch (_: Throwable) {
                // Silencia errores de hardware de audio en dispositivos restringidos
            } finally {
                runCatching {
                    track?.stop()
                    track?.release()
                }
                _isPlaying.value = false
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _isPlaying.value = false
    }
}

object SosActions {

    fun getBatteryPercent(context: Context): Int? {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return null
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (pct in 0..100) pct else null
    }

    fun buildSosMessage(
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double?,
        batteryPercent: Int?,
        routeName: String?
    ): String {
        val utm = MountainMath.latLonToUtm(latitude, longitude).format()
        val coordsDec = String.format(Locale.US, "%.6f, %.6f", latitude, longitude)
        val osmLink = String.format(
            Locale.US,
            "https://www.openstreetmap.org/?mlat=%.6f&mlon=%.6f#map=16/%.6f/%.6f",
            latitude,
            longitude,
            latitude,
            longitude
        )
        return buildString {
            appendLine("🆘 ALERTA SOS - MIS RUTAS MÉXICO")
            appendLine("Necesito ayuda en montaña. Mi ubicación exacta:")
            appendLine("• GPS: $coordsDec")
            appendLine("• UTM (Rescate): $utm")
            altitudeMeters?.let { appendLine("• Altitud: ${it.roundToInt()} msnm") }
            batteryPercent?.let { appendLine("• Batería: $it%") }
            if (!routeName.isNullOrBlank()) appendLine("• Sendero: $routeName")
            append("• Mapa: $osmLink")
        }
    }

    fun openSosSms(context: Context, phone: String, message: String): Result<Unit> = runCatching {
        val uri = Uri.parse("smsto:${Uri.encode(phone.trim())}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun shareSosMessage(context: Context, message: String): Result<Unit> = runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "🆘 ALERTA SOS - Ubicación en montaña")
            putExtra(Intent.EXTRA_TEXT, message)
        }
        val chooser = Intent.createChooser(intent, "Enviar alerta SOS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun dial911(context: Context): Result<Unit> = dialPhone(context, "911")

    fun dialPhone(context: Context, phoneNumber: String): Result<Unit> = runCatching {
        val clean = phoneNumber.replace(Regex("[^0-9+]"), "")
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun copySosToClipboard(context: Context, message: String) {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cb.setPrimaryClip(ClipData.newPlainText("Ubicación SOS Mis Rutas", message))
    }

    fun vibrateAlert(context: Context, urgent: Boolean) {
        runCatching {
            val pattern = if (urgent) {
                longArrayOf(0, 260, 140, 260, 140, 420)
            } else {
                longArrayOf(0, 200, 120, 200)
            }
            val effect = VibrationEffect.createWaveform(pattern, -1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.vibrate(effect)
            }
        }
    }
}
