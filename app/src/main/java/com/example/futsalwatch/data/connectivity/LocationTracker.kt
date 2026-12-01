package com.example.futsalwatch.data.connectivity

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.example.futsalwatch.data.model.GpsPoint
import com.google.android.gms.location.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.*

class LocationTracker(private val context: Context) {

    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private val _currentPoints = MutableStateFlow<List<GpsPoint>>(emptyList())
    val currentPoints: StateFlow<List<GpsPoint>> = _currentPoints

    private val _totalDistanceMeters = MutableStateFlow(0.0)
    val totalDistanceMeters: StateFlow<Double> = _totalDistanceMeters

    private var lastLocation: Location? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            
            // Filter inaccurate GPS noise
            if (location.accuracy > 20f) return

            val point = GpsPoint(
                latitude = location.latitude,
                longitude = location.longitude,
                timestamp = System.currentTimeMillis(),
                speed = location.speed
            )

            lastLocation?.let { prev ->
                val dist = prev.distanceTo(location).toDouble()
                // Filter unrealistic spikes (e.g. over 15 m/s for futsal)
                if (dist in 0.3..30.0) {
                    _totalDistanceMeters.value += dist
                }
            }

            lastLocation = location
            _currentPoints.value = _currentPoints.value + point
        }
    }

    @SuppressLint("MissingPermission")
    fun startTracking() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .setMinUpdateDistanceMeters(0.5f)
            .build()

        try {
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun stopTracking() {
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun reset() {
        stopTracking()
        _currentPoints.value = emptyList()
        _totalDistanceMeters.value = 0.0
        lastLocation = null
    }

    companion object {
        fun calculateHaversineDistance(p1: GpsPoint, p2: GpsPoint): Double {
            val r = 6371000.0 // Earth radius in meters
            val dLat = Math.toRadians(p2.latitude - p1.latitude)
            val dLng = Math.toRadians(p2.longitude - p1.longitude)
            val a = sin(dLat / 2).pow(2) +
                    cos(Math.toRadians(p1.latitude)) * cos(Math.toRadians(p2.latitude)) *
                    sin(dLng / 2).pow(2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return r * c
        }
    }
}
