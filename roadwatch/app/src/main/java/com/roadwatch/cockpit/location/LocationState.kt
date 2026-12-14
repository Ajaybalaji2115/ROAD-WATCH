package com.roadwatch.cockpit.location

enum class LocationFreshness {
    NONE,
    STALE_CACHED,
    FRESH,
}

enum class LocationAcquisitionStatus {
    IDLE,
    ACQUIRING,
    ACQUIRED,
    STALE_ONLY,
    TIMED_OUT,
    UNAVAILABLE,
    PERMISSION_DENIED,
    LOCATION_DISABLED,
}

data class LocationReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val provider: String,
    val timestampMillis: Long,
    val elapsedRealtimeNanos: Long,
    val freshness: LocationFreshness,
    val bearingDegrees: Float? = null,
    val bearingAccuracyDegrees: Float? = null,
    val speedMetersPerSecond: Float? = null,
) {
    /**
     * Bearing is considered reliable only for a fresh fix with reasonable horizontal accuracy
     * and non-stationary movement so stationary GPS compass jitter does not spin the map.
     */
    val hasReliableBearing: Boolean
        get() {
            val bearing = bearingDegrees ?: return false
            if (bearing.isNaN() || freshness != LocationFreshness.FRESH) return false
            if ((accuracyMeters ?: Float.MAX_VALUE) > 35f) return false
            val speed = speedMetersPerSecond ?: 0f
            val bearingAccOk = bearingAccuracyDegrees?.let { it <= 45f } ?: false
            return speed >= 1.2f || (bearingAccOk && speed >= 0.5f)
        }
}

data class LocationUiState(
    val isLocationHardwareAvailable: Boolean = true,
    val isLocationEnabled: Boolean = false,
    val hasFineLocationPermission: Boolean = false,
    val hasCoarseLocationPermission: Boolean = false,
    val permissionDenied: Boolean = false,
    val isUpdating: Boolean = false,
    val acquisitionStatus: LocationAcquisitionStatus = LocationAcquisitionStatus.IDLE,
    val currentLocation: LocationReading? = null,
    val statusMessage: String? = null,
) {
    val hasAnyLocationPermission: Boolean
        get() = hasFineLocationPermission || hasCoarseLocationPermission

    val isApproximateOnly: Boolean
        get() = hasCoarseLocationPermission && !hasFineLocationPermission
}
