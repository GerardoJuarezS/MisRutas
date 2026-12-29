package com.softjuarez.misrutas.location

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.softjuarez.misrutas.MainActivity
import com.softjuarez.misrutas.R
import com.softjuarez.misrutas.data.GeoMath

class TrailRecordingService : Service() {

    private var locationManager: LocationManager? = null
    private var sensorManager: SensorManager? = null
    private var pressureSensor: Sensor? = null
    private var baroBaseAltitude: Double? = null
    private var gpsAnchorAltitude: Double? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isLocationRegistered = false

    private val pressureListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val hPa = event?.values?.firstOrNull() ?: return
            val rawBaroAlt = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, hPa).toDouble()
            if (baroBaseAltitude == null) {
                baroBaseAltitude = rawBaroAlt
            }
            val anchorGps = gpsAnchorAltitude
            val fusedAlt = if (anchorGps != null && baroBaseAltitude != null) {
                anchorGps + (rawBaroAlt - baroBaseAltitude!!)
            } else {
                rawBaroAlt
            }
            TrailRecordingManager.onBarometricAltitudeUpdate(fusedAlt)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val gpsAlt = if (location.hasAltitude()) location.altitude else null
            if (gpsAlt != null && gpsAnchorAltitude == null) {
                gpsAnchorAltitude = gpsAlt
            }
            TrailRecordingManager.onLocationUpdate(
                latitude = location.latitude,
                longitude = location.longitude,
                altitudeMeters = gpsAlt,
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else null
            )
        }

        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            val st = TrailRecordingManager.state.value
            if (st.isRecording) {
                TrailRecordingManager.tickTimer()
                updateNotification()
                mainHandler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        pressureSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                baroBaseAltitude = null
                gpsAnchorAltitude = null
                TrailRecordingManager.startRecording()
                startForeground(NOTIFICATION_ID, buildNotification())
                registerLocationUpdates()
                pressureSensor?.let { sensor ->
                    sensorManager?.registerListener(pressureListener, sensor, SensorManager.SENSOR_DELAY_UI)
                }
                mainHandler.removeCallbacks(timerRunnable)
                mainHandler.post(timerRunnable)
            }
            ACTION_PAUSE -> {
                TrailRecordingManager.pauseRecording()
                updateNotification()
            }
            ACTION_RESUME -> {
                TrailRecordingManager.resumeRecording()
                updateNotification()
            }
            ACTION_SET_BATTERY_SAVER -> {
                val enabled = intent.getBooleanExtra(EXTRA_BATTERY_SAVER, false)
                TrailRecordingManager.setBatterySaverMode(enabled)
                if (isLocationRegistered) {
                    runCatching { locationManager?.removeUpdates(locationListener) }
                    isLocationRegistered = false
                    registerLocationUpdates(batterySaver = enabled)
                }
                updateNotification()
            }
            ACTION_STOP -> {
                stopTracking()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun registerLocationUpdates(batterySaver: Boolean = TrailRecordingManager.state.value.isBatterySaverMode) {
        if (isLocationRegistered) return
        val fineGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) return

        val lm = locationManager ?: return
        val gpsIntervalMs = if (batterySaver) 12_000L else 2_500L
        val gpsMinDistM = if (batterySaver) 8f else 2f
        val netIntervalMs = if (batterySaver) 25_000L else 5_000L
        val netMinDistM = if (batterySaver) 15f else 5f

        runCatching {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    gpsIntervalMs,
                    gpsMinDistM,
                    locationListener,
                    Looper.getMainLooper()
                )
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    netIntervalMs,
                    netMinDistM,
                    locationListener,
                    Looper.getMainLooper()
                )
            }
            val lastGps = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (lastGps != null) {
                locationListener.onLocationChanged(lastGps)
            }
            isLocationRegistered = true
        }
    }

    private fun stopTracking() {
        mainHandler.removeCallbacks(timerRunnable)
        runCatching { sensorManager?.unregisterListener(pressureListener) }
        if (isLocationRegistered) {
            runCatching { locationManager?.removeUpdates(locationListener) }
            isLocationRegistered = false
        }
    }

    override fun onDestroy() {
        stopTracking()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.recording_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.recording_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val state = TrailRecordingManager.state.value
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusTitle = if (state.isPaused) "Grabación en pausa" else "Grabando sendero GPS"
        val details = "${GeoMath.formatDistance(state.distanceMeters)} · " +
            "${GeoMath.formatDuration(state.elapsedMillis)} · " +
            GeoMath.formatElevationGain(state.elevationGainMeters)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(statusTitle)
            .setContentText(details)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPending)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    companion object {
        const val ACTION_START = "com.softjuarez.misrutas.ACTION_START_RECORDING"
        const val ACTION_PAUSE = "com.softjuarez.misrutas.ACTION_PAUSE_RECORDING"
        const val ACTION_RESUME = "com.softjuarez.misrutas.ACTION_RESUME_RECORDING"
        const val ACTION_SET_BATTERY_SAVER = "com.softjuarez.misrutas.ACTION_SET_BATTERY_SAVER"
        const val ACTION_STOP = "com.softjuarez.misrutas.ACTION_STOP_RECORDING"
        const val EXTRA_BATTERY_SAVER = "extra_battery_saver"

        private const val CHANNEL_ID = "trail_recording_channel"
        private const val NOTIFICATION_ID = 4102

        fun setBatterySaver(context: Context, enabled: Boolean) {
            val intent = Intent(context, TrailRecordingService::class.java).apply {
                action = ACTION_SET_BATTERY_SAVER
                putExtra(EXTRA_BATTERY_SAVER, enabled)
            }
            context.startService(intent)
        }

        fun start(context: Context) {
            val intent = Intent(context, TrailRecordingService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pause(context: Context) {
            val intent = Intent(context, TrailRecordingService::class.java).apply {
                action = ACTION_PAUSE
            }
            context.startService(intent)
        }

        fun resume(context: Context) {
            val intent = Intent(context, TrailRecordingService::class.java).apply {
                action = ACTION_RESUME
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, TrailRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
