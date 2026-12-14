package com.roadwatch.cockpit.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class LocationRepository(
    context: Context,
) : DefaultLifecycleObserver {

    private val appContext = context.applicationContext
    private val systemLocationManager: LocationManager? =
        appContext.getSystemService(LocationManager::class.java)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(LocationUiState())
    val uiState: StateFlow<LocationUiState> = _uiState.asStateFlow()

    private var acquisitionTimeoutJob: Job? = null
    private var isReceiverRegistered = false
    private var isListeningForUpdates = false
    private var isNavigationUpdateMode = false
    private val activeConsumers = linkedSetOf<String>()
    private var lastRawLocation: Location? = null

    private val locationModeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == LocationManager.MODE_CHANGED_ACTION ||
                intent?.action == LocationManager.PROVIDERS_CHANGED_ACTION
            ) {
                val wasEnabled = _uiState.value.isLocationEnabled
                refreshEnvironmentState()
                val nowEnabled = _uiState.value.isLocationEnabled
                if (wasEnabled && !nowEnabled) {
                    stopLocationUpdates(clearStatusToDisabled = true)
                }
            }
        }
    }

    private val locationListener = LocationListenerCompat { location ->
        scope.launch {
            handleNewLocation(location)
        }
    }

    init {
        refreshEnvironmentState()
    }

    override fun onStart(owner: LifecycleOwner) {
        registerLocationModeReceiver()
        refreshEnvironmentState()
        if (activeConsumers.isNotEmpty() && !isListeningForUpdates) {
            startForegroundUpdates()
        }
    }

    override fun onResume(owner: LifecycleOwner) {
        refreshEnvironmentState()
    }

    override fun onStop(owner: LifecycleOwner) {
        stopLocationUpdates()
        unregisterLocationModeReceiver()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        activeConsumers.clear()
        isNavigationUpdateMode = false
        release()
    }

    fun requiredPermissions(): Array<String> = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    fun refreshEnvironmentState() {
        val manager = systemLocationManager
        val hardwareAvailable = manager != null && (
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION) ||
                manager.allProviders.isNotEmpty()
            )
        val locationEnabled = manager != null && LocationManagerCompat.isLocationEnabled(manager)
        val fineGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val anyGranted = fineGranted || coarseGranted

        _uiState.update { current ->
            val updatedStatus = when {
                !hardwareAvailable -> LocationAcquisitionStatus.UNAVAILABLE
                !anyGranted -> if (current.permissionDenied) {
                    LocationAcquisitionStatus.PERMISSION_DENIED
                } else {
                    LocationAcquisitionStatus.IDLE
                }
                !locationEnabled -> LocationAcquisitionStatus.LOCATION_DISABLED
                current.acquisitionStatus == LocationAcquisitionStatus.PERMISSION_DENIED ||
                    current.acquisitionStatus == LocationAcquisitionStatus.LOCATION_DISABLED ->
                    LocationAcquisitionStatus.IDLE
                else -> current.acquisitionStatus
            }

            current.copy(
                isLocationHardwareAvailable = hardwareAvailable,
                isLocationEnabled = locationEnabled,
                hasFineLocationPermission = fineGranted,
                hasCoarseLocationPermission = coarseGranted,
                permissionDenied = if (anyGranted) false else current.permissionDenied,
                acquisitionStatus = updatedStatus,
            )
        }
    }

    fun onPermissionResult(results: Map<String, Boolean>) {
        refreshEnvironmentState()
        val state = _uiState.value
        if (!state.hasAnyLocationPermission || (results.isNotEmpty() && results.values.none { it })) {
            stopLocationUpdates()
            _uiState.update {
                it.copy(
                    permissionDenied = true,
                    acquisitionStatus = LocationAcquisitionStatus.PERMISSION_DENIED,
                    statusMessage = "Location permission denied. Grant location access to read GPS coordinates.",
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    permissionDenied = false,
                    statusMessage = if (it.isApproximateOnly) {
                        "Approximate location granted. Precise GPS is disabled."
                    } else {
                        null
                    },
                )
            }
            if (state.isLocationEnabled) {
                startForegroundUpdates()
            }
        }
    }

    fun acquireUpdates(
        consumerTag: String,
        navigationMode: Boolean? = null,
    ) {
        val added = activeConsumers.add(consumerTag)
        val modeChanged = navigationMode != null && navigationMode != isNavigationUpdateMode
        if (navigationMode != null) {
            isNavigationUpdateMode = navigationMode
        }
        if (added || modeChanged || !isListeningForUpdates) {
            startForegroundUpdates(forceRefresh = modeChanged)
        }
    }

    fun releaseUpdates(consumerTag: String) {
        activeConsumers.remove(consumerTag)
        if (activeConsumers.isEmpty()) {
            isNavigationUpdateMode = false
            stopLocationUpdates()
        }
    }

    fun setNavigationUpdateMode(enabled: Boolean) {
        if (isNavigationUpdateMode == enabled) return
        isNavigationUpdateMode = enabled
        if (isListeningForUpdates || activeConsumers.isNotEmpty()) {
            startForegroundUpdates(forceRefresh = true)
        }
    }

    @SuppressLint("MissingPermission")
    fun startForegroundUpdates(forceRefresh: Boolean = false) {
        refreshEnvironmentState()
        val state = _uiState.value

        if (!state.isLocationHardwareAvailable || systemLocationManager == null) {
            _uiState.update {
                it.copy(
                    isUpdating = false,
                    acquisitionStatus = LocationAcquisitionStatus.UNAVAILABLE,
                    statusMessage = "Location services are unavailable on this device.",
                )
            }
            return
        }

        if (!state.hasAnyLocationPermission) {
            _uiState.update {
                it.copy(
                    isUpdating = false,
                    acquisitionStatus = if (it.permissionDenied) {
                        LocationAcquisitionStatus.PERMISSION_DENIED
                    } else {
                        LocationAcquisitionStatus.IDLE
                    },
                    statusMessage = "Location permission is required to acquire coordinates.",
                )
            }
            return
        }

        if (!state.isLocationEnabled) {
            _uiState.update {
                it.copy(
                    isUpdating = false,
                    acquisitionStatus = LocationAcquisitionStatus.LOCATION_DISABLED,
                    statusMessage = "Location services are disabled. Turn on Location to acquire your position.",
                )
            }
            return
        }

        if (isListeningForUpdates && !forceRefresh) {
            return
        }

        if (forceRefresh) {
            removeUpdatesSafely()
        }

        // Load last known location strictly marked as STALE_CACHED until a live update arrives
        val cachedLocation = findBestCachedLocation(
            manager = systemLocationManager,
            allowFine = state.hasFineLocationPermission,
        )
        if (cachedLocation != null && (forceRefresh || lastRawLocation == null)) {
            val cachedReading = cachedLocation.toReading(LocationFreshness.STALE_CACHED)
            lastRawLocation = cachedLocation
            _uiState.update {
                it.copy(currentLocation = cachedReading)
            }
        } else if (forceRefresh && _uiState.value.currentLocation?.freshness == LocationFreshness.FRESH) {
            // Demote previous reading while explicitly waiting for a refreshed fix
            _uiState.update { current ->
                current.copy(
                    currentLocation = current.currentLocation?.copy(
                        freshness = LocationFreshness.STALE_CACHED,
                    ),
                )
            }
        }

        val targetProviders = buildActiveProviders(
            manager = systemLocationManager,
            allowFine = state.hasFineLocationPermission,
        )

        if (targetProviders.isEmpty()) {
            _uiState.update {
                it.copy(
                    isUpdating = false,
                    acquisitionStatus = if (it.currentLocation != null) {
                        LocationAcquisitionStatus.STALE_ONLY
                    } else {
                        LocationAcquisitionStatus.UNAVAILABLE
                    },
                    statusMessage = "No active location providers are available right now.",
                )
            }
            return
        }

        val updateIntervalMs = if (isNavigationUpdateMode) {
            NAV_UPDATE_INTERVAL_MS
        } else {
            MIN_UPDATE_INTERVAL_MS
        }
        val minDistanceMeters = if (isNavigationUpdateMode) {
            NAV_UPDATE_DISTANCE_METERS
        } else {
            MIN_UPDATE_DISTANCE_METERS
        }

        var registeredAny = false
        for (provider in targetProviders) {
            try {
                systemLocationManager.requestLocationUpdates(
                    provider,
                    updateIntervalMs,
                    minDistanceMeters,
                    locationListener,
                    Looper.getMainLooper(),
                )
                registeredAny = true
            } catch (_: SecurityException) {
                _uiState.update {
                    it.copy(
                        isUpdating = false,
                        permissionDenied = true,
                        acquisitionStatus = LocationAcquisitionStatus.PERMISSION_DENIED,
                        statusMessage = "Location permission was revoked.",
                    )
                }
                removeUpdatesSafely()
                return
            } catch (_: IllegalArgumentException) {
                // Provider unavailable on this device; continue checking others
            }
        }

        if (!registeredAny) {
            _uiState.update {
                it.copy(
                    isUpdating = false,
                    acquisitionStatus = LocationAcquisitionStatus.UNAVAILABLE,
                    statusMessage = "Unable to register any location provider.",
                )
            }
            return
        }

        isListeningForUpdates = true
        _uiState.update {
            it.copy(
                isUpdating = true,
                acquisitionStatus = LocationAcquisitionStatus.ACQUIRING,
                statusMessage = if (it.isApproximateOnly) {
                    "Acquiring approximate location..."
                } else {
                    "Acquiring live GPS fix..."
                },
            )
        }

        startAcquisitionTimeout()
    }

    fun refreshLocation() {
        startForegroundUpdates(forceRefresh = true)
    }

    fun stopLocationUpdates(clearStatusToDisabled: Boolean = false) {
        acquisitionTimeoutJob?.cancel()
        acquisitionTimeoutJob = null
        removeUpdatesSafely()

        _uiState.update { current ->
            current.copy(
                isUpdating = false,
                acquisitionStatus = if (clearStatusToDisabled) {
                    LocationAcquisitionStatus.LOCATION_DISABLED
                } else {
                    current.acquisitionStatus
                },
                statusMessage = if (clearStatusToDisabled) {
                    "Location services were turned off."
                } else {
                    current.statusMessage
                },
            )
        }
    }

    fun release() {
        stopLocationUpdates()
        unregisterLocationModeReceiver()
        scope.cancel()
    }

    private fun startAcquisitionTimeout() {
        acquisitionTimeoutJob?.cancel()
        acquisitionTimeoutJob = scope.launch {
            delay(ACQUISITION_TIMEOUT_MS.milliseconds)
            val current = _uiState.value
            if (current.acquisitionStatus == LocationAcquisitionStatus.ACQUIRING) {
                val hasCached = current.currentLocation != null
                _uiState.update {
                    it.copy(
                        acquisitionStatus = if (hasCached) {
                            LocationAcquisitionStatus.STALE_ONLY
                        } else {
                            LocationAcquisitionStatus.TIMED_OUT
                        },
                        statusMessage = if (hasCached) {
                            "Fresh fix timed out. Showing last cached location while listening."
                        } else {
                            "Location fix timed out. Move near a window or outdoors and tap Refresh Location."
                        },
                    )
                }
            }
        }
    }

    private fun handleNewLocation(location: Location) {
        val previous = lastRawLocation
        if (previous != null &&
            _uiState.value.currentLocation?.freshness == LocationFreshness.FRESH &&
            !isBetterLocation(location, previous)
        ) {
            return
        }

        acquisitionTimeoutJob?.cancel()
        acquisitionTimeoutJob = null
        lastRawLocation = location

        val freshReading = location.toReading(LocationFreshness.FRESH)
        _uiState.update { current ->
            val providerLabel = formatProviderName(freshReading.provider)
            val message = if (current.isApproximateOnly) {
                "Approximate location updated via $providerLabel."
            } else {
                "Live location acquired via $providerLabel."
            }
            current.copy(
                acquisitionStatus = LocationAcquisitionStatus.ACQUIRED,
                currentLocation = freshReading,
                statusMessage = message,
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun findBestCachedLocation(
        manager: LocationManager,
        allowFine: Boolean,
    ): Location? {
        val providers = buildList {
            if (allowFine) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.PASSIVE_PROVIDER)
        }

        var best: Location? = null
        for (provider in providers) {
            val candidate = try {
                if (manager.allProviders.contains(provider)) {
                    manager.getLastKnownLocation(provider)
                } else {
                    null
                }
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            if (candidate != null && (best == null || isBetterLocation(candidate, best))) {
                best = candidate
            }
        }
        return best
    }

    private fun buildActiveProviders(
        manager: LocationManager,
        allowFine: Boolean,
    ): List<String> {
        val candidates = buildList {
            if (allowFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (!allowFine) {
                add(LocationManager.PASSIVE_PROVIDER)
            }
        }
        return candidates.distinct().filter { provider ->
            try {
                manager.allProviders.contains(provider) && manager.isProviderEnabled(provider)
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun isBetterLocation(candidate: Location, currentBest: Location): Boolean {
        val candidateAgeDeltaMs = computeAgeDeltaMs(candidate, currentBest)
        val isSignificantlyNewer = candidateAgeDeltaMs > SIGNIFICANT_TIME_DELTA_MS
        val isSignificantlyOlder = candidateAgeDeltaMs < -SIGNIFICANT_TIME_DELTA_MS

        if (isSignificantlyNewer) return true
        if (isSignificantlyOlder) return false

        val accuracyDelta = (candidate.accuracy - currentBest.accuracy).toInt()
        val isLessAccurate = accuracyDelta > 0
        val isMoreAccurate = accuracyDelta < 0
        val isSignificantlyLessAccurate = accuracyDelta > 100
        val isSameProvider = candidate.provider == currentBest.provider

        return when {
            isMoreAccurate -> true
            candidateAgeDeltaMs >= 0 && !isLessAccurate -> true
            candidateAgeDeltaMs >= 0 && !isSignificantlyLessAccurate && isSameProvider -> true
            else -> false
        }
    }

    private fun computeAgeDeltaMs(candidate: Location, currentBest: Location): Long {
        val candidateElapsed = candidate.elapsedRealtimeNanos
        val bestElapsed = currentBest.elapsedRealtimeNanos
        return if (candidateElapsed > 0L && bestElapsed > 0L) {
            (candidateElapsed - bestElapsed) / 1_000_000L
        } else {
            candidate.time - currentBest.time
        }
    }

    private fun Location.toReading(freshness: LocationFreshness): LocationReading {
        val resolvedTimestamp = if (time > 0L) {
            time
        } else if (elapsedRealtimeNanos > 0L) {
            val ageMs = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000L
            (System.currentTimeMillis() - ageMs).coerceAtLeast(0L)
        } else {
            System.currentTimeMillis()
        }

        val bearingAccuracy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasBearingAccuracy()) {
            bearingAccuracyDegrees
        } else {
            null
        }

        return LocationReading(
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = if (hasAccuracy()) accuracy else null,
            provider = provider ?: "unknown",
            timestampMillis = resolvedTimestamp,
            elapsedRealtimeNanos = elapsedRealtimeNanos,
            freshness = freshness,
            bearingDegrees = if (hasBearing()) bearing else null,
            bearingAccuracyDegrees = bearingAccuracy,
            speedMetersPerSecond = if (hasSpeed()) speed else null,
        )
    }

    @SuppressLint("MissingPermission")
    private fun removeUpdatesSafely() {
        if (!isListeningForUpdates) return
        try {
            systemLocationManager?.removeUpdates(locationListener)
        } catch (_: SecurityException) {
            // Ignored if permission was revoked
        } catch (_: Exception) {
            // Ignored
        }
        isListeningForUpdates = false
    }

    private fun registerLocationModeReceiver() {
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(
            appContext,
            locationModeReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        isReceiverRegistered = true
    }

    private fun unregisterLocationModeReceiver() {
        if (!isReceiverRegistered) return
        try {
            appContext.unregisterReceiver(locationModeReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        }
        isReceiverRegistered = false
    }

    private fun formatProviderName(provider: String): String = when (provider) {
        LocationManager.GPS_PROVIDER -> "GPS"
        LocationManager.NETWORK_PROVIDER -> "Network"
        LocationManager.FUSED_PROVIDER -> "Fused"
        LocationManager.PASSIVE_PROVIDER -> "Passive"
        else -> provider.replaceFirstChar { it.uppercase() }
    }

    companion object {
        private const val MIN_UPDATE_INTERVAL_MS = 2_000L
        private const val MIN_UPDATE_DISTANCE_METERS = 1f
        private const val NAV_UPDATE_INTERVAL_MS = 1_000L
        private const val NAV_UPDATE_DISTANCE_METERS = 0f
        private const val ACQUISITION_TIMEOUT_MS = 20_000L
        private const val SIGNIFICANT_TIME_DELTA_MS = 15_000L
    }
}
