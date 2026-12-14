package com.roadwatch.cockpit.routing

import android.content.Context
import android.os.SystemClock
import com.roadwatch.cockpit.hazard.RoadHazard
import com.roadwatch.cockpit.location.LocationFreshness
import com.roadwatch.cockpit.location.LocationUiState
import com.roadwatch.cockpit.map.MapConfig
import com.roadwatch.cockpit.search.Destination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

class RoutingRepository(
    context: Context,
    private val service: DirectionsProvider = RoutingService(),
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(RouteUiState())
    val uiState: StateFlow<RouteUiState> = _uiState.asStateFlow()

    private data class CachedRouteEntry(
        val result: RouteCalculationResult,
        val cachedAtElapsedMs: Long,
    )

    private val routeCache = object : LinkedHashMap<String, CachedRouteEntry>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedRouteEntry>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    private var activeRouteJob: Job? = null
    private var activeRequestToken: Long = 0L
    private var inFlightSignature: String? = null
    private var latestHazardsForAnalysis: List<RoadHazard> = emptyList()

    fun updateAvailableHazards(hazards: List<RoadHazard>) {
        latestHazardsForAnalysis = hazards
        val current = _uiState.value
        if (current.routes.isNotEmpty()) {
            val analysis = AiRouteAnalyzer.analyze(
                routes = current.routes,
                hazards = hazards,
                includeDemoHazards = true,
            )
            _uiState.update { it.copy(comparisonSummary = analysis) }
        }
    }

    fun requestDirections(
        locationUiState: LocationUiState,
        destination: Destination?,
    ) {
        if (destination == null) {
            _uiState.update {
                it.copy(
                    status = RouteStatus.ERROR,
                    routes = emptyList(),
                    comparisonSummary = RouteComparisonSummary(),
                    errorMessage = "Please select a destination before requesting directions.",
                    isFromCache = false,
                )
            }
            return
        }

        val validationError = validateLocationForRouting(locationUiState)
        val currentReading = locationUiState.currentLocation
        if (validationError != null || currentReading == null) {
            activeRouteJob?.cancel()
            activeRequestToken++
            inFlightSignature = null
            _uiState.update {
                it.copy(
                    status = RouteStatus.ERROR,
                    routes = emptyList(),
                    comparisonSummary = RouteComparisonSummary(),
                    destination = destination,
                    errorMessage = validationError ?: "Current GPS location is unavailable.",
                    isFromCache = false,
                )
            }
            return
        }

        val originInfo = RouteOriginInfo(
            latitude = currentReading.latitude,
            longitude = currentReading.longitude,
            isStaleReading = currentReading.freshness == LocationFreshness.STALE_CACHED,
            accuracyMeters = currentReading.accuracyMeters,
            provider = currentReading.provider,
        )

        val cacheKey = buildCacheKey(originInfo, destination)
        val cachedResult = getValidCachedRoute(cacheKey)
        if (cachedResult != null) {
            activeRouteJob?.cancel()
            activeRequestToken++
            inFlightSignature = null
            val analysis = AiRouteAnalyzer.analyze(
                routes = cachedResult.routes,
                hazards = latestHazardsForAnalysis,
                includeDemoHazards = true,
            )
            _uiState.update {
                it.copy(
                    status = RouteStatus.READY,
                    routes = cachedResult.routes,
                    selectedRouteIndex = analysis.aiRecommendedRouteIndex.coerceIn(
                        0,
                        (cachedResult.routes.size - 1).coerceAtLeast(0),
                    ),
                    origin = originInfo,
                    destination = destination,
                    calculatedAtMillis = System.currentTimeMillis(),
                    errorMessage = null,
                    isStaleOriginWarning = originInfo.isStaleReading,
                    isFromCache = true,
                    hasLiveTraffic = cachedResult.hasLiveTraffic,
                    comparisonSummary = analysis,
                )
            }
            return
        }

        if (!MapConfig.isNetworkAvailable(appContext)) {
            activeRouteJob?.cancel()
            activeRequestToken++
            inFlightSignature = null
            _uiState.update {
                it.copy(
                    status = RouteStatus.ERROR,
                    routes = emptyList(),
                    comparisonSummary = RouteComparisonSummary(),
                    origin = originInfo,
                    destination = destination,
                    errorMessage = "No internet connection. Connect to Wi-Fi or mobile data to calculate a driving route.",
                    isFromCache = false,
                )
            }
            return
        }

        val requestSignature = buildRequestSignature(originInfo, destination)
        if (_uiState.value.status == RouteStatus.LOADING && inFlightSignature == requestSignature) {
            // Prevent duplicate identical request while already loading
            return
        }

        activeRouteJob?.cancel()
        val requestToken = ++activeRequestToken
        inFlightSignature = requestSignature

        _uiState.update {
            it.copy(
                status = RouteStatus.LOADING,
                routes = emptyList(),
                selectedRouteIndex = 0,
                origin = originInfo,
                destination = destination,
                calculatedAtMillis = null,
                errorMessage = null,
                isStaleOriginWarning = originInfo.isStaleReading,
                isFromCache = false,
                hasLiveTraffic = false,
                comparisonSummary = RouteComparisonSummary(),
            )
        }

        activeRouteJob = scope.launch {
            try {
                val result = service.calculateDrivingRoutes(
                    origin = RoutePoint(originInfo.latitude, originInfo.longitude),
                    destination = RoutePoint(destination.latitude, destination.longitude),
                )
                if (requestToken != activeRequestToken) return@launch
                inFlightSignature = null

                routeCache[cacheKey] = CachedRouteEntry(
                    result = result,
                    cachedAtElapsedMs = SystemClock.elapsedRealtime(),
                )

                val analysis = AiRouteAnalyzer.analyze(
                    routes = result.routes,
                    hazards = latestHazardsForAnalysis,
                    includeDemoHazards = true,
                )

                _uiState.update {
                    it.copy(
                        status = RouteStatus.READY,
                        routes = result.routes,
                        selectedRouteIndex = analysis.aiRecommendedRouteIndex.coerceIn(
                            0,
                            (result.routes.size - 1).coerceAtLeast(0),
                        ),
                        calculatedAtMillis = result.calculatedAtMillis,
                        errorMessage = null,
                        isFromCache = false,
                        hasLiveTraffic = result.hasLiveTraffic,
                        comparisonSummary = analysis,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (routingError: RoutingException) {
                if (requestToken != activeRequestToken) return@launch
                inFlightSignature = null
                _uiState.update {
                    it.copy(
                        status = RouteStatus.ERROR,
                        routes = emptyList(),
                        comparisonSummary = RouteComparisonSummary(),
                        errorMessage = routingError.message ?: "Unable to calculate driving route.",
                        isFromCache = false,
                    )
                }
            } catch (_: Exception) {
                if (requestToken != activeRequestToken) return@launch
                inFlightSignature = null
                _uiState.update {
                    it.copy(
                        status = RouteStatus.ERROR,
                        routes = emptyList(),
                        comparisonSummary = RouteComparisonSummary(),
                        errorMessage = "Unexpected error while calculating driving route. Please try again.",
                        isFromCache = false,
                    )
                }
            }
        }
    }

    fun selectRoute(index: Int) {
        _uiState.update { current ->
            if (index in current.routes.indices) {
                current.copy(selectedRouteIndex = index)
            } else {
                current
            }
        }
    }

    fun clearRoute() {
        activeRouteJob?.cancel()
        activeRequestToken++
        inFlightSignature = null
        _uiState.value = RouteUiState()
    }

    fun invalidateIfDestinationChanged(newDestination: Destination?) {
        val currentDestination = _uiState.value.destination
        if (currentDestination != null &&
            (newDestination == null ||
                currentDestination.id != newDestination.id ||
                currentDestination.latitude != newDestination.latitude ||
                currentDestination.longitude != newDestination.longitude)
        ) {
            clearRoute()
        }
    }

    fun release() {
        activeRouteJob?.cancel()
        scope.cancel()
    }

    private fun validateLocationForRouting(locationUiState: LocationUiState): String? {
        if (!locationUiState.isLocationHardwareAvailable) {
            return "Location hardware is unavailable on this device."
        }
        if (!locationUiState.hasAnyLocationPermission) {
            return "Location permission is required to calculate a route from your current position."
        }
        if (!locationUiState.isLocationEnabled) {
            return "Location services are turned off. Enable GPS / Location and try again."
        }
        val reading = locationUiState.currentLocation
            ?: return "Waiting for a valid GPS location fix. Tap Refresh Location and try again."

        if (reading.freshness == LocationFreshness.NONE) {
            return "No valid GPS location fix is available yet. Tap Refresh Location and try again."
        }

        if (reading.freshness == LocationFreshness.STALE_CACHED) {
            val ageMs = System.currentTimeMillis() - reading.timestampMillis
            if (ageMs > MAX_CACHED_AGE_MS) {
                return "Last cached GPS reading is too old to route accurately. Tap Refresh Location to acquire a live fix."
            }
        }
        return null
    }

    private fun getValidCachedRoute(cacheKey: String): RouteCalculationResult? {
        val entry = routeCache[cacheKey] ?: return null
        val ageMs = SystemClock.elapsedRealtime() - entry.cachedAtElapsedMs
        return if (ageMs <= CACHE_TTL_MS) {
            entry.result
        } else {
            routeCache.remove(cacheKey)
            null
        }
    }

    private fun buildCacheKey(
        origin: RouteOriginInfo,
        destination: Destination,
    ): String = String.format(
        Locale.US,
        "%.4f,%.4f->%.5f,%.5f",
        origin.latitude,
        origin.longitude,
        destination.latitude,
        destination.longitude,
    )

    private fun buildRequestSignature(
        origin: RouteOriginInfo,
        destination: Destination,
    ): String = "${origin.latitude}:${origin.longitude}->${destination.id}:${destination.latitude}:${destination.longitude}"

    companion object {
        private const val MAX_CACHED_AGE_MS = 10 * 60 * 1000L
        private const val MAX_CACHE_ENTRIES = 20
        private const val CACHE_TTL_MS = 10 * 60 * 1000L
    }
}
