package com.blindnavai.app.location

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import com.blindnavai.app.data.local.db.SavedWaypointEntity
import com.blindnavai.app.utilities.PermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LocationCompassManager(context: Context) : SensorEventListener, LocationListener {

    private val appContext = context.applicationContext
    private val sensorManager =
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometer = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasMagnetic = false

    private val _compass = MutableStateFlow(
        CompassReading(isAvailable = accelerometer != null && magnetometer != null)
    )
    val compass: StateFlow<CompassReading> = _compass.asStateFlow()

    private val _location = MutableStateFlow<LocationSnapshot?>(null)
    val location: StateFlow<LocationSnapshot?> = _location.asStateFlow()

    private val _availabilityState = MutableStateFlow(LocationAvailabilityState.PERMISSION_REQUIRED)
    val availabilityState: StateFlow<LocationAvailabilityState> = _availabilityState.asStateFlow()

    private val _statusMessage = MutableStateFlow("Location permission required")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private var isCompassStarted = false
    private var isLocationStarted = false

    fun startCompass() {
        if (isCompassStarted) return
        val sm = sensorManager ?: return
        if (accelerometer == null || magnetometer == null) {
            _compass.value = CompassReading(isAvailable = false)
            return
        }
        sm.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        sm.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_UI)
        isCompassStarted = true
    }

    fun stopCompass() {
        if (!isCompassStarted) return
        sensorManager?.unregisterListener(this)
        isCompassStarted = false
    }

    @SuppressLint("MissingPermission")
    fun startLocationUpdates() {
        if (!PermissionHelper.hasLocationPermission(appContext)) {
            _availabilityState.value = LocationAvailabilityState.PERMISSION_REQUIRED
            _statusMessage.value = "Foreground location permission is required."
            return
        }
        val lm = locationManager ?: run {
            _availabilityState.value = LocationAvailabilityState.UNAVAILABLE
            _statusMessage.value = "Location service unavailable on this device."
            return
        }

        val hasFine = PermissionHelper.hasFineLocationPermission(appContext)
        val gpsEnabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val networkEnabled = runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)

        if (!gpsEnabled && !networkEnabled) {
            _availabilityState.value = LocationAvailabilityState.GPS_DISABLED
            _statusMessage.value = "Device GPS and network location are turned off. Enable Location in system settings."
            return
        }

        val lastBest = listOfNotNull(
            if (gpsEnabled && hasFine) runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull() else null,
            if (networkEnabled) runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull() else null
        ).maxByOrNull { it.time }

        if (lastBest != null) {
            updateLocation(lastBest, isApproximateOnly = !hasFine)
        } else {
            _availabilityState.value = if (hasFine) {
                if (gpsEnabled) LocationAvailabilityState.SEARCHING_FOR_FIX else LocationAvailabilityState.GPS_DISABLED
            } else {
                LocationAvailabilityState.APPROXIMATE_SEARCHING
            }
            _statusMessage.value = if (!hasFine) {
                "Approximate location granted only; searching for coarse network fix..."
            } else if (!gpsEnabled) {
                "GPS is disabled; using network location if available."
            } else {
                "Searching for GPS location fix..."
            }
        }

        if (isLocationStarted) return

        if (gpsEnabled && hasFine) {
            runCatching {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    3000L,
                    2f,
                    this,
                    Looper.getMainLooper()
                )
            }
        }
        if (networkEnabled) {
            runCatching {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    5000L,
                    5f,
                    this,
                    Looper.getMainLooper()
                )
            }
        }
        isLocationStarted = true
    }

    fun stopLocationUpdates() {
        if (!isLocationStarted) return
        runCatching { locationManager?.removeUpdates(this) }
        isLocationStarted = false
    }

    fun computeGuidance(waypoint: SavedWaypointEntity): WaypointGuidance? {
        if (!waypoint.hasCoordinates) return null
        val current = _location.value ?: return null
        val distance = GeoNavigationMath.haversineDistanceMeters(
            current.latitude,
            current.longitude,
            waypoint.latitude,
            waypoint.longitude
        )
        val bearing = GeoNavigationMath.initialBearingDegrees(
            current.latitude,
            current.longitude,
            waypoint.latitude,
            waypoint.longitude
        )
        val compassAzimuth = _compass.value.azimuthDegrees
        val clock = GeoNavigationMath.relativeClockDirection(compassAzimuth, bearing)
        val formattedDistance = GeoNavigationMath.formatDistance(distance)
        val cardinal = GeoNavigationMath.cardinalDirection(bearing.toFloat())
        val approxPrefix = if (current.isApproximateOnly) "Approximate straight-line: " else ""
        val instruction = if (_compass.value.isAvailable) {
            "$approxPrefix${waypoint.name} is $formattedDistance away, toward $clock o'clock, bearing $cardinal."
        } else {
            "$approxPrefix${waypoint.name} is $formattedDistance away, bearing $cardinal."
        }
        return WaypointGuidance(
            waypoint = waypoint,
            distanceMeters = distance,
            bearingDegrees = bearing,
            relativeClockDirection = clock,
            spokenInstruction = instruction
        )
    }

    override fun onSensorChanged(event: SensorEvent) {
        val alpha = 0.2f
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                for (i in 0..2) {
                    gravity[i] = if (hasGravity) {
                        gravity[i] + alpha * (event.values[i] - gravity[i])
                    } else {
                        event.values[i]
                    }
                }
                hasGravity = true
            }

            Sensor.TYPE_MAGNETIC_FIELD -> {
                for (i in 0..2) {
                    geomagnetic[i] = if (hasMagnetic) {
                        geomagnetic[i] + alpha * (event.values[i] - geomagnetic[i])
                    } else {
                        event.values[i]
                    }
                }
                hasMagnetic = true
            }
        }

        if (hasGravity && hasMagnetic) {
            val r = FloatArray(9)
            val i = FloatArray(9)
            if (SensorManager.getRotationMatrix(r, i, gravity, geomagnetic)) {
                val orientation = FloatArray(3)
                SensorManager.getOrientation(r, orientation)
                val azimuthDegrees = ((Math.toDegrees(orientation[0].toDouble()).toFloat()) + 360f) % 360f
                _compass.value = CompassReading(
                    azimuthDegrees = azimuthDegrees,
                    cardinalDirection = GeoNavigationMath.cardinalDirection(azimuthDegrees),
                    isAvailable = true
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onLocationChanged(location: Location) {
        val hasFine = PermissionHelper.hasFineLocationPermission(appContext)
        updateLocation(location, isApproximateOnly = !hasFine)
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onProviderEnabled(provider: String) {
        startLocationUpdates()
    }

    override fun onProviderDisabled(provider: String) {
        val lm = locationManager ?: return
        val gpsEnabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val networkEnabled = runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
        if (!gpsEnabled && !networkEnabled) {
            _availabilityState.value = LocationAvailabilityState.GPS_DISABLED
            _statusMessage.value = "GPS and network location providers are disabled."
        } else if (!gpsEnabled) {
            _statusMessage.value = "GPS provider disabled; only network location active."
        }
    }

    private fun updateLocation(location: Location, isApproximateOnly: Boolean) {
        _location.value = LocationSnapshot(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = location.accuracy,
            provider = location.provider ?: "unknown",
            timestampMs = location.time,
            isApproximateOnly = isApproximateOnly
        )
        if (isApproximateOnly) {
            _availabilityState.value = LocationAvailabilityState.APPROXIMATE_READY
            _statusMessage.value = "Approximate location ready (±${location.accuracy.toInt()} m). Precise GPS permission recommended."
        } else {
            _availabilityState.value = LocationAvailabilityState.PRECISE_READY
            _statusMessage.value = "Precise GPS fix ready (±${location.accuracy.toInt()} m)"
        }
    }
}
