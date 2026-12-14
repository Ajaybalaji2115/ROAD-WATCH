package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.location.LocationFreshness
import com.roadwatch.cockpit.location.LocationUiState
import com.roadwatch.cockpit.navigation.GpsNavigationHealth
import com.roadwatch.cockpit.navigation.NavigationMode
import com.roadwatch.cockpit.navigation.NavigationStatus
import com.roadwatch.cockpit.navigation.NavigationUiState
import com.roadwatch.cockpit.routing.DrivingRoute
import kotlinx.coroutines.CoroutineDispatcher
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
import java.util.Locale

/**
 * Monitors vehicle progress along the selected route to identify the nearest
 * upcoming road hazard, maintain continuous countdowns, and manage warning states
 * across live GPS, simulated navigation, rerouting, and GPS loss.
 */
class HazardProximityEngine(
    private val config: HazardProximityConfig = HazardProximityConfig(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    mainDispatcher: CoroutineDispatcher? = Dispatchers.Main.immediate,
) {
    private val scope: CoroutineScope? = mainDispatcher?.let { CoroutineScope(SupervisorJob() + it) }
    private var passedExpiryJob: Job? = null

    private val _uiState = MutableStateFlow(HazardNavigationUiState())
    val uiState: StateFlow<HazardNavigationUiState> = _uiState.asStateFlow()

    private var tracker: HazardProgressTracker? = null
    private var currentRouteSignature: String? = null
    private val passedHazardIds = LinkedHashSet<String>()
    private var recentlyPassedHazard: RoadHazard? = null
    private var passedBannerExpiresAtMillis: Long = 0L

    fun startJourney(
        route: DrivingRoute,
        mode: NavigationMode,
        hazards: List<RoadHazard>,
        gpsAccuracyMeters: Float? = null,
    ) {
        passedExpiryJob?.cancel()
        passedHazardIds.clear()
        recentlyPassedHazard = null
        passedBannerExpiresAtMillis = 0L

        tracker = HazardProgressTracker(route = route, config = config)
        currentRouteSignature = buildRouteSignature(route)

        evaluateActiveProgress(
            route = route,
            mode = mode,
            progressAlongRouteMeters = 0.0,
            hazards = hazards,
            gpsAccuracyMeters = gpsAccuracyMeters,
            nowMillis = clock(),
        )
    }

    fun onNavigationStateChanged(
        navigationUiState: NavigationUiState,
        locationUiState: LocationUiState?,
        hazards: List<RoadHazard>,
    ) {
        if (!navigationUiState.isActive || navigationUiState.activeRoute == null) {
            if (_uiState.value.isJourneyActive) {
                endJourney()
            }
            return
        }

        val activeRoute = navigationUiState.activeRoute
        val routeSig = buildRouteSignature(activeRoute)
        val isSimulated = navigationUiState.mode == NavigationMode.SIMULATED
        val includeDemoHazards = isSimulated
        val now = clock()

        if (currentRouteSignature != routeSig || tracker == null) {
            tracker = HazardProgressTracker(route = activeRoute, config = config)
            currentRouteSignature = routeSig
            // Clear stale passed banner if route changed / rerouted
            recentlyPassedHazard = null
            passedBannerExpiresAtMillis = 0L
            passedExpiryJob?.cancel()
        }

        val activeTracker = tracker ?: return
        val matchedForRoute = activeTracker.matchHazardsForRoute(
            hazards = hazards,
            includeDemoHazards = includeDemoHazards,
        )
        val totalCount = matchedForRoute.size
        val hasDemo = isSimulated && matchedForRoute.any { it.hazard.source == HazardSource.DEMO }

        // Check journey lifecycle & GPS reliability before evaluating proximity
        when {
            navigationUiState.status == NavigationStatus.ARRIVED -> {
                passedExpiryJob?.cancel()
                recentlyPassedHazard = null
                passedBannerExpiresAtMillis = 0L
                val passedCount = matchedForRoute.count { it.hazard.id in passedHazardIds }
                _uiState.value = HazardNavigationUiState(
                    isJourneyActive = true,
                    mode = navigationUiState.mode,
                    availability = HazardMonitoringAvailability.COMPLETED_ARRIVED,
                    availabilityMessage = "Destination reached — hazard monitoring complete.",
                    warningState = HazardWarningState.NO_HAZARD,
                    activeHazard = null,
                    distanceToActiveHazardMeters = null,
                    formattedDistance = null,
                    upcomingHazard = null,
                    distanceToUpcomingHazardMeters = null,
                    formattedUpcomingDistance = null,
                    recentlyPassedHazard = null,
                    passedBannerExpiresAtMillis = 0L,
                    totalRouteHazards = totalCount,
                    upcomingHazardsCount = (totalCount - passedCount).coerceAtLeast(0),
                    passedHazardsCount = passedCount,
                    passedHazardIds = passedHazardIds.toSet(),
                    matchedRouteHazards = matchedForRoute,
                    hasDemoHazards = hasDemo,
                    lastEvaluatedMillis = now,
                )
                return
            }

            isSimulated && navigationUiState.status == NavigationStatus.PAUSED_SIMULATION -> {
                _uiState.update { current ->
                    current.copy(
                        isJourneyActive = true,
                        mode = navigationUiState.mode,
                        availability = HazardMonitoringAvailability.PAUSED_SIMULATION,
                        availabilityMessage = "Simulation paused — proximity countdown held.",
                        matchedRouteHazards = matchedForRoute,
                        totalRouteHazards = totalCount,
                        hasDemoHazards = hasDemo,
                        lastEvaluatedMillis = now,
                    )
                }
                return
            }

            navigationUiState.status == NavigationStatus.OFF_ROUTE_RECALCULATING ||
                navigationUiState.status == NavigationStatus.REROUTE_FAILED ||
                !navigationUiState.areInstructionsReliable -> {
                _uiState.update { current ->
                    current.copy(
                        isJourneyActive = true,
                        mode = navigationUiState.mode,
                        availability = HazardMonitoringAvailability.UNAVAILABLE_REROUTING,
                        availabilityMessage = "Recalculating route — hazard proximity paused.",
                        matchedRouteHazards = matchedForRoute,
                        totalRouteHazards = totalCount,
                        hasDemoHazards = hasDemo,
                        lastEvaluatedMillis = now,
                    )
                }
                return
            }

            !isSimulated && isLiveGpsUnavailableOrStale(navigationUiState, locationUiState) -> {
                val availability = when (navigationUiState.gpsHealth) {
                    GpsNavigationHealth.PERMISSION_DENIED,
                    GpsNavigationHealth.LOCATION_DISABLED,
                    GpsNavigationHealth.UNAVAILABLE,
                    -> HazardMonitoringAvailability.UNAVAILABLE_GPS_LOST
                    else -> HazardMonitoringAvailability.UNAVAILABLE_GPS_STALE_OR_WEAK
                }
                val message = if (availability == HazardMonitoringAvailability.UNAVAILABLE_GPS_LOST) {
                    "GPS unavailable — hazard proximity paused."
                } else {
                    "GPS signal weak or stale — hazard proximity paused."
                }
                _uiState.update { current ->
                    current.copy(
                        isJourneyActive = true,
                        mode = navigationUiState.mode,
                        availability = availability,
                        availabilityMessage = message,
                        matchedRouteHazards = matchedForRoute,
                        totalRouteHazards = totalCount,
                        hasDemoHazards = hasDemo,
                        lastEvaluatedMillis = now,
                    )
                }
                return
            }

            !isSimulated && !navigationUiState.isOnRoute -> {
                _uiState.update { current ->
                    current.copy(
                        isJourneyActive = true,
                        mode = navigationUiState.mode,
                        availability = HazardMonitoringAvailability.UNAVAILABLE_OFF_ROUTE,
                        availabilityMessage = "Off route — hazard proximity paused until back on route.",
                        matchedRouteHazards = matchedForRoute,
                        totalRouteHazards = totalCount,
                        hasDemoHazards = hasDemo,
                        lastEvaluatedMillis = now,
                    )
                }
                return
            }
        }

        val gpsAccuracy = if (isSimulated) null else locationUiState?.currentLocation?.accuracyMeters
        evaluateActiveProgress(
            route = activeRoute,
            mode = navigationUiState.mode,
            progressAlongRouteMeters = navigationUiState.progressAlongRouteMeters,
            hazards = hazards,
            gpsAccuracyMeters = gpsAccuracy,
            nowMillis = now,
        )
    }

    private fun evaluateActiveProgress(
        route: DrivingRoute,
        mode: NavigationMode,
        progressAlongRouteMeters: Double,
        hazards: List<RoadHazard>,
        gpsAccuracyMeters: Float?,
        nowMillis: Long,
    ) {
        val activeTracker = tracker ?: HazardProgressTracker(route = route, config = config).also {
            tracker = it
        }
        val isSimulated = mode == NavigationMode.SIMULATED
        val matchedForRoute = activeTracker.matchHazardsForRoute(
            hazards = hazards,
            includeDemoHazards = isSimulated,
        )

        val evaluation = activeTracker.evaluate(
            vehicleProgressGeomMeters = progressAlongRouteMeters,
            matchedHazards = matchedForRoute,
            alreadyPassedIds = passedHazardIds,
            gpsAccuracyMeters = gpsAccuracyMeters,
            isSimulated = isSimulated,
        )

        passedHazardIds.clear()
        passedHazardIds.addAll(evaluation.allPassedIdsForRoute)

        if (evaluation.newlyPassedHazards.isNotEmpty()) {
            recentlyPassedHazard = evaluation.newlyPassedHazards.last()
            passedBannerExpiresAtMillis = nowMillis + config.passedBannerDurationMillis
            schedulePassedBannerExpiry(config.passedBannerDurationMillis)
        } else if (nowMillis >= passedBannerExpiresAtMillis) {
            recentlyPassedHazard = null
            passedBannerExpiresAtMillis = 0L
        }

        val upcomingHazard = evaluation.nearestUpcoming?.hazard
        val upcomingDistance = evaluation.distanceToNearestMeters
        val upcomingState = evaluation.warningState

        // Safety priority: if the next upcoming hazard is already within WARNING/CRITICAL (<= 200 m),
        // transition directly to the active warning instead of delaying behind "Hazard Passed".
        val showPassedBanner = recentlyPassedHazard != null &&
            nowMillis < passedBannerExpiresAtMillis &&
            (upcomingHazard == null || (upcomingDistance ?: Double.MAX_VALUE) > config.warningThresholdMeters)

        val resolvedWarningState = if (showPassedBanner) {
            HazardWarningState.PASSED
        } else {
            upcomingState
        }

        val activeHazard = if (showPassedBanner) recentlyPassedHazard else upcomingHazard
        val activeDistance = if (showPassedBanner) 0.0 else upcomingDistance
        val formattedActiveDist = activeDistance?.let { HazardDistanceFormatter.formatCountdownDistance(it) }
        val formattedUpcomingDist = upcomingDistance?.let { HazardDistanceFormatter.formatCountdownDistance(it) }

        val totalCount = matchedForRoute.size
        val passedCount = evaluation.allPassedIdsForRoute.size
        val upcomingCount = evaluation.upcomingHazards.size
        val hasDemo = isSimulated && matchedForRoute.any { it.hazard.source == HazardSource.DEMO }

        _uiState.value = HazardNavigationUiState(
            isJourneyActive = true,
            mode = mode,
            availability = HazardMonitoringAvailability.ACTIVE,
            availabilityMessage = null,
            warningState = resolvedWarningState,
            activeHazard = activeHazard,
            distanceToActiveHazardMeters = activeDistance,
            formattedDistance = formattedActiveDist,
            upcomingHazard = upcomingHazard,
            distanceToUpcomingHazardMeters = upcomingDistance,
            formattedUpcomingDistance = formattedUpcomingDist,
            recentlyPassedHazard = if (showPassedBanner) recentlyPassedHazard else null,
            passedBannerExpiresAtMillis = if (showPassedBanner) passedBannerExpiresAtMillis else 0L,
            totalRouteHazards = totalCount,
            upcomingHazardsCount = upcomingCount,
            passedHazardsCount = passedCount,
            passedHazardIds = passedHazardIds.toSet(),
            matchedRouteHazards = matchedForRoute,
            hasDemoHazards = hasDemo,
            lastEvaluatedMillis = nowMillis,
        )
    }

    private fun schedulePassedBannerExpiry(delayMs: Long) {
        passedExpiryJob?.cancel()
        val activeScope = scope ?: return
        passedExpiryJob = activeScope.launch {
            delay(delayMs)
            val now = clock()
            val current = _uiState.value
            if (current.isJourneyActive &&
                current.warningState == HazardWarningState.PASSED &&
                now >= current.passedBannerExpiresAtMillis
            ) {
                recentlyPassedHazard = null
                passedBannerExpiresAtMillis = 0L
                val nextHazard = current.upcomingHazard
                val nextDist = current.distanceToUpcomingHazardMeters
                val nextState = tracker?.classifyDistance(nextDist) ?: HazardWarningState.NO_HAZARD
                _uiState.update { state ->
                    state.copy(
                        warningState = nextState,
                        activeHazard = nextHazard,
                        distanceToActiveHazardMeters = nextDist,
                        formattedDistance = nextDist?.let { HazardDistanceFormatter.formatCountdownDistance(it) },
                        recentlyPassedHazard = null,
                        passedBannerExpiresAtMillis = 0L,
                        lastEvaluatedMillis = now,
                    )
                }
            }
        }
    }

    private fun isLiveGpsUnavailableOrStale(
        navigationUiState: NavigationUiState,
        locationUiState: LocationUiState?,
    ): Boolean {
        if (navigationUiState.gpsHealth != GpsNavigationHealth.VALID) {
            return true
        }
        if (locationUiState != null) {
            val reading = locationUiState.currentLocation ?: return true
            if (reading.freshness != LocationFreshness.FRESH) return true
        }
        return false
    }

    fun endJourney() {
        passedExpiryJob?.cancel()
        passedExpiryJob = null
        tracker = null
        currentRouteSignature = null
        passedHazardIds.clear()
        recentlyPassedHazard = null
        passedBannerExpiresAtMillis = 0L
        _uiState.value = HazardNavigationUiState()
    }

    fun release() {
        endJourney()
        scope?.cancel()
    }

    private fun buildRouteSignature(route: DrivingRoute): String {
        val first = route.geometry.firstOrNull()
        val last = route.geometry.lastOrNull()
        return String.format(
            Locale.US,
            "%s_%.0f_%d_%.4f_%.4f",
            route.id,
            route.distanceMeters,
            route.geometry.size,
            first?.latitude ?: 0.0,
            last?.longitude ?: 0.0,
        )
    }
}
