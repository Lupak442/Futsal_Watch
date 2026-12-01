package com.example.futsalwatch.wear

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveTrackingSnapshot(
    val distanceMeters: Double = 0.0,
    val currentHeartRate: Int = 0,
    val avgHeartRate: Int = 0,
    val maxHeartRate: Int = 0,
    val maxSpeedMps: Float = 0f,
    val pointCount: Int = 0,
    val isServiceActive: Boolean = false
)

/**
 * Shared in-memory store updated by MatchTrackingService even while the Watch screen is off.
 * GPS points & telemetry are recorded locally with zero Bluetooth chatter during play,
 * and flushed in one batch on match end, pause, host sync request, or manual tap.
 */
object MatchTrackingRepository {
    private val _snapshot = MutableStateFlow(LiveTrackingSnapshot())
    val snapshot: StateFlow<LiveTrackingSnapshot> = _snapshot.asStateFlow()

    private val gpsPoints = mutableListOf<GpsPoint>()
    private var hrSum: Long = 0L
    private var hrCount: Int = 0

    fun setServiceActive(active: Boolean) {
        _snapshot.update { it.copy(isServiceActive = active) }
    }

    fun recordLocation(point: GpsPoint, deltaDist: Double, speed: Float) {
        synchronized(gpsPoints) {
            gpsPoints.add(point)
        }
        _snapshot.update { cur ->
            cur.copy(
                distanceMeters = cur.distanceMeters + deltaDist,
                maxSpeedMps = if (speed in 0.1f..13f && speed > cur.maxSpeedMps) speed else cur.maxSpeedMps,
                pointCount = synchronized(gpsPoints) { gpsPoints.size }
            )
        }
    }

    fun recordHeartRate(bpm: Int) {
        if (bpm !in 40..230) return
        hrSum += bpm
        hrCount += 1
        val avg = (hrSum / hrCount).toInt()
        _snapshot.update { cur ->
            cur.copy(
                currentHeartRate = bpm,
                avgHeartRate = avg,
                maxHeartRate = maxOf(cur.maxHeartRate, bpm)
            )
        }
    }

    fun getPointsSnapshot(): List<GpsPoint> = synchronized(gpsPoints) {
        if (gpsPoints.size <= 500) gpsPoints.toList()
        else {
            val step = (gpsPoints.size + 499) / 500
            gpsPoints.filterIndexed { idx, _ -> idx % step == 0 }
        }
    }

    fun reset() {
        synchronized(gpsPoints) { gpsPoints.clear() }
        hrSum = 0L
        hrCount = 0
        _snapshot.value = LiveTrackingSnapshot(isServiceActive = _snapshot.value.isServiceActive)
    }
}

class MatchTrackingService : Service(), SensorEventListener {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager
    private var heartRateSensor: Sensor? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastLocation: Location? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            if (loc.accuracy > 25f) return

            val pt = GpsPoint(
                latitude = loc.latitude,
                longitude = loc.longitude,
                timestamp = System.currentTimeMillis(),
                speed = loc.speed
            )
            var delta = 0.0
            lastLocation?.let { prev ->
                val d = prev.distanceTo(loc).toDouble()
                if (d in 0.3..25.0) delta = d
            }
            lastLocation = loc
            MatchTrackingRepository.recordLocation(pt, delta, loc.speed)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        heartRateSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        acquireWakeLock()
        startGps()
        startHeartRate()
        MatchTrackingRepository.setServiceActive(true)
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startGps() {
        try {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
                .setMinUpdateIntervalMillis(1500L)
                .build()
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (e: Exception) {
            Log.e("MatchTrackingService", "GPS start failed", e)
        }
    }

    private fun startHeartRate() {
        try {
            heartRateSensor?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
        } catch (e: Exception) {
            Log.e("MatchTrackingService", "HR start failed", e)
        }
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FutsalWatch::MatchTrackingLock")
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(2 * 60 * 60 * 1000L) // up to 2 hours
            }
        } catch (e: Exception) {
            Log.e("MatchTrackingService", "WakeLock error", e)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_HEART_RATE) {
            val bpm = event.values.firstOrNull()?.toInt() ?: return
            MatchTrackingRepository.recordHeartRate(bpm)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDestroy() {
        super.onDestroy()
        MatchTrackingRepository.setServiceActive(false)
        try { fusedLocationClient.removeLocationUpdates(locationCallback) } catch (_: Exception) {}
        try { sensorManager.unregisterListener(this) } catch (_: Exception) {}
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "풋살 경기 GPS & 심박 기록",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("⚽ 풋살 경기 기록 중")
            .setContentText("화면이 꺼져도 GPS·심박수가 자동 기록됩니다.")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "futsal_tracking_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"

        fun start(context: Context) {
            val intent = Intent(context, MatchTrackingService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, MatchTrackingService::class.java).apply { action = ACTION_STOP }
            context.stopService(intent)
        }
    }
}
