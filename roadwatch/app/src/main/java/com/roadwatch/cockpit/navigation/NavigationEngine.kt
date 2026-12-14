package com.roadwatch.cockpit.navigation

import android.content.Context
import com.roadwatch.cockpit.location.LocationAcquisitionStatus
import com.roadwatch.cockpit.location.LocationFreshness
import com.roadwatch.cockpit.location.LocationReading
import com.roadwatch.cockpit.location.LocationUiState
import com.roadwatch.cockpit.map.MapConfig
import com.roadwatch.cockpit.routing.DirectionsProvider
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.routing.RoutingService
import com.roadwatch.cockpit.routing.TurnDirection
import com.roadwatch.cockpit.search.Destination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Coordinates live GPS turn-by-turn navigation, indoor route simulation,
 * off-route detection with conservative OSRM rerouting cooldown, and
 * prepares the Phase 8 telemetry snapshot (without BLE transmission in Phase 7).
 */
class NavigationEngine(
    context: Context,
    private val directionsProvider: DirectionsProvider = RoutingService(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val networkChecker: () -> Boolean = { MapConfig.isNetworkAvailable(context.applicationContext) },
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val simulator = NavigationSimulator(scope = scope, clock = clock)

    private val _uiState = MutableStateFlow(NavigationUiState())
    val uiState: StateFlow<NavigationUiState> = _uiState.asStateFlow()

    private var tracker: RouteProgressTracker? = null
    private var rerouteJob: Job? = null
    private var lastLiveUpdateMillis: Long = 0L
    private var lastProcessedLocationStamp: Long = -1L
    private var consecutiveOffRouteReadings: Int = 0
    private var lastRerouteRequestMillis: Long = 0L

    fun startLiveNavigation(
        route: DrivingRoute,
        destination: Destination?,
        initialLocationState: LocationUiState,
    ) {
        stopInternalJobs()

        val newTracker = RouteProgressTracker(route)
        tracker = newTracker
        lastLiveUpdateMillis = clock()
        lastProcessedLocationStamp = -1L
        consecutiveOffRouteReadings = 0
        lastRerouteRequestMillis = 0L

        val initialEval = newTracker.initialEvaluation()
        val initialManeuver = ManeuverMapper.map(initialEval.upcomingStep)
        val (health, gpsLabel) = classifyLiveGpsHealth(initialLocationState, clock())
        val initialStatus = when (health) {
            GpsNavigationHealth.PERMISSION_DENIED,
            GpsNavigationHealth.LOCATION_DISABLED,
            GpsNavigationHealth.UNAVAILABLE,
            -> NavigationStatus.GPS_UNAVAILABLE
            GpsNavigationHealth.SIGNAL_WEAK,
            GpsNavigationHealth.STALE,
            -> NavigationStatus.GPS_SIGNAL_WEAK
            else -> NavigationStatus.ACTIVE
        }

        val now = clock()
        val initialMarker = initialLocationState.currentLocation?.let { reading ->
            buildLiveMarker(reading, initialEval.routeBearingDegrees)
        }

        _uiState.value = NavigationUiState(
            status = initialStatus,
            mode = NavigationMode.LIVE,
            activeRoute = route,
            destination = destination,
            gpsHealth = health,
            gpsStatusText = gpsLabel,
            areInstructionsReliable = true,
            statusBannerMessage = buildLiveGpsBanner(health, initialLocationState),
            upcomingManeuver = initialManeuver,
            nextManeuverCoordinate = initialEval.upcomingStep?.coordinate,
            currentRoadName = initialEval.currentRoadName,
            distanceToNextManeuverMeters = initialEval.distanceToNextManeuverMeters,
            remainingRouteDistanceMeters = initialEval.remainingRouteDistanceMeters,
            remainingDurationSeconds = initialEval.remainingDurationSeconds,
            etaMillis = now + (initialEval.remainingDurationSeconds * 1000.0).roundToLong(),
            progressFraction = 0f,
            progressAlongRouteMeters = 0.0,
            totalRouteGeometryMeters = newTracker.totalGeometryDistanceMeters,
            isOnRoute = true,
            travelledGeometry = initialEval.travelledGeometry,
            remainingGeometry = initialEval.remainingGeometry,
            simulatedPosition = null,
            liveMarker = initialMarker,
            isAutoFollowEnabled = true,
            lastUpdatedMillis = now,
            phase8Snapshot = buildPhase8Snapshot(
                active = true,
                maneuver = initialManeuver,
                distanceToNextMeters = initialEval.distanceToNextManeuverMeters,
                remainingRouteMeters = initialEval.remainingRouteDistanceMeters,
                remainingDurationSeconds = initialEval.remainingDurationSeconds,
                isLocationValid = health == GpsNavigationHealth.VALID,
                mode = NavigationMode.LIVE,
                timestampMillis = now,
            ),
        )

        // Immediately evaluate current reading if already valid and fresh
        onLiveLocationUpdate(initialLocationState)
    }

    fun startSimulatedNavigation(
        route: DrivingRoute,
        destination: Destination?,
        initialSpeed: SimulationSpeed = SimulationSpeed.X1,
    ) {
        stopInternalJobs()

        val newTracker = RouteProgressTracker(route)
        tracker = newTracker
        consecutiveOffRouteReadings = 0
        lastProcessedLocationStamp = -1L

        val initialEval = newTracker.initialEvaluation()
        val initialManeuver = ManeuverMapper.map(initialEval.upcomingStep)
        val now = clock()

        _uiState.value = NavigationUiState(
            status = NavigationStatus.ACTIVE,
            mode = NavigationMode.SIMULATED,
            activeRoute = route,
            destination = destination,
            gpsHealth = GpsNavigationHealth.SIMULATED,
            gpsStatusText = "Simulated Route (Indoor Test)",
            areInstructionsReliable = true,
            statusBannerMessage = null,
            upcomingManeuver = initialManeuver,
            nextManeuverCoordinate = initialEval.upcomingStep?.coordinate,
            currentRoadName = initialEval.currentRoadName,
            distanceToNextManeuverMeters = initialEval.distanceToNextManeuverMeters,
            remainingRouteDistanceMeters = initialEval.remainingRouteDistanceMeters,
            remainingDurationSeconds = initialEval.remainingDurationSeconds,
            etaMillis = now + (initialEval.remainingDurationSeconds * 1000.0).roundToLong(),
            progressFraction = 0f,
            progressAlongRouteMeters = 0.0,
            totalRouteGeometryMeters = newTracker.totalGeometryDistanceMeters,
            isOnRoute = true,
            travelledGeometry = initialEval.travelledGeometry,
            remainingGeometry = initialEval.remainingGeometry,
            simulationSpeed = initialSpeed,
            isSimulationPaused = false,
            isAutoFollowEnabled = true,
            lastUpdatedMillis = now,
            phase8Snapshot = buildPhase8Snapshot(
                active = true,
                maneuver = initialManeuver,
                distanceToNextMeters = initialEval.distanceToNextManeuverMeters,
                remainingRouteMeters = initialEval.remainingRouteDistanceMeters,
                remainingDurationSeconds = initialEval.remainingDurationSeconds,
                isLocationValid = false,
                mode = NavigationMode.SIMULATED,
                timestampMillis = now,
            ),
        )

        simulator.start(
            route = route,
            initialSpeed = initialSpeed,
            onPositionUpdate = { simulatedPos ->
                onSimulatedPositionUpdate(simulatedPos)
            },
            onSimulationCompleted = {
                markArrived(mode = NavigationMode.SIMULATED)
            },
        )
    }

    fun pauseSimulation() {
        val current = _uiState.value
        if (current.mode != NavigationMode.SIMULATED || current.status == NavigationStatus.ARRIVED) return
        simulator.pause()
        _uiState.update {
            it.copy(
                status = NavigationStatus.PAUSED_SIMULATION,
                isSimulationPaused = true,
            )
        }
    }

    fun resumeSimulation() {
        val current = _uiState.value
        if (current.mode != NavigationMode.SIMULATED || current.status == NavigationStatus.ARRIVED) return
        simulator.resume()
        _uiState.update {
            it.copy(
                status = NavigationStatus.ACTIVE,
                isSimulationPaused = false,
            )
        }
    }

    fun setSimulationSpeed(speed: SimulationSpeed) {
        simulator.setSpeed(speed)
        _uiState.update {
            it.copy(simulationSpeed = speed)
        }
    }

    fun setAutoFollow(enabled: Boolean) {
        _uiState.update { current ->
            if (current.isAutoFollowEnabled == enabled) current
            else current.copy(isAutoFollowEnabled = enabled)
        }
    }

    fun onLiveLocationUpdate(locationUiState: LocationUiState) {
        val currentState = _uiState.value
        if (!currentState.isActive || currentState.mode != NavigationMode.LIVE) return
        if (currentState.status == NavigationStatus.ARRIVED) return
        val activeTracker = tracker ?: return

        val now = clock()
        val (health, gpsLabel) = classifyLiveGpsHealth(locationUiState, now)
        val reading = locationUiState.currentLocation

        if (health == GpsNavigationHealth.PERMISSION_DENIED ||
            health == GpsNavigationHealth.LOCATION_DISABLED ||
            health == GpsNavigationHealth.UNAVAILABLE ||
            reading == null
        ) {
            // Do not falsely advance navigation during GPS loss
            _uiState.update { state ->
                val updatedMarker = reading?.let { buildLiveMarker(it, state.liveMarker?.bearingDegrees ?: 0f) }
                state.copy(
                    status = if (state.isRerouting) NavigationStatus.OFF_ROUTE_RECALCULATING else NavigationStatus.GPS_UNAVAILABLE,
                    gpsHealth = health,
                    gpsStatusText = gpsLabel,
                    statusBannerMessage = buildLiveGpsBanner(health, locationUiState),
                    liveMarker = updatedMarker,
                    lastUpdatedMillis = now,
                    phase8Snapshot = state.phase8Snapshot.copy(
                        isLocationValid = false,
                        timestampMillis = now,
                    ),
                )
            }
            return
        }

        // Ignore stale cached readings for route advancement
        if (health == GpsNavigationHealth.STALE) {
            _uiState.update { state ->
                state.copy(
                    status = if (state.isRerouting) NavigationStatus.OFF_ROUTE_RECALCULATING else NavigationStatus.GPS_SIGNAL_WEAK,
                    gpsHealth = health,
                    gpsStatusText = gpsLabel,
                    statusBannerMessage = buildLiveGpsBanner(health, locationUiState),
                    liveMarker = buildLiveMarker(reading, state.liveMarker?.bearingDegrees ?: 0f),
                    lastUpdatedMillis = now,
                    phase8Snapshot = state.phase8Snapshot.copy(
                        isLocationValid = false,
                        timestampMillis = now,
                    ),
                )
            }
            return
        }

        // Prevent duplicate processing of the exact same reading timestamp unless accuracy changed
        val stamp = if (reading.elapsedRealtimeNanos > 0L) reading.elapsedRealtimeNanos else reading.timestampMillis
        if (stamp == lastProcessedLocationStamp && health == currentState.gpsHealth) {
            return
        }
        lastProcessedLocationStamp = stamp

        val elapsedSec = ((now - lastLiveUpdateMillis).coerceAtLeast(250L)) / 1000.0
        lastLiveUpdateMillis = now

        val evaluation = activeTracker.evaluate(
            latitude = reading.latitude,
            longitude = reading.longitude,
            accuracyMeters = reading.accuracyMeters,
            elapsedSecondsSinceLastUpdate = elapsedSec,
            isSimulated = false,
        )

        val mappedManeuver = ManeuverMapper.map(evaluation.upcomingStep)
        val liveMarker = buildLiveMarker(reading, evaluation.routeBearingDegrees)

        if (evaluation.hasArrived) {
            markArrived(
                mode = NavigationMode.LIVE,
                finalMarker = liveMarker,
                gpsHealth = health,
                gpsStatusText = gpsLabel,
            )
            return
        }

        if (evaluation.isSignificantOffRouteReading) {
            consecutiveOffRouteReadings++
        } else if (evaluation.isOnRoute) {
            consecutiveOffRouteReadings = 0
        }

        val shouldTriggerReroute = consecutiveOffRouteReadings >= OFF_ROUTE_CONSECUTIVE_REQUIRED &&
            !_uiState.value.isRerouting &&
            (now - lastRerouteRequestMillis) >= REROUTE_COOLDOWN_MS

        val nextStatus: NavigationStatus
        val nextBanner: String?
        val reliableInstructions: Boolean

        when {
            _uiState.value.isRerouting -> {
                nextStatus = NavigationStatus.OFF_ROUTE_RECALCULATING
                nextBanner = "Off route — Recalculating driving route via OSRM..."
                reliableInstructions = false
            }
            shouldTriggerReroute -> {
                nextStatus = NavigationStatus.OFF_ROUTE_RECALCULATING
                nextBanner = "Off route detected — Recalculating Route..."
                reliableInstructions = false
            }
            consecutiveOffRouteReadings >= OFF_ROUTE_CONSECUTIVE_REQUIRED &&
                _uiState.value.status == NavigationStatus.REROUTE_FAILED -> {
                nextStatus = NavigationStatus.REROUTE_FAILED
                nextBanner = _uiState.value.statusBannerMessage
                reliableInstructions = false
            }
            health == GpsNavigationHealth.SIGNAL_WEAK -> {
                nextStatus = NavigationStatus.GPS_SIGNAL_WEAK
                nextBanner = buildLiveGpsBanner(health, locationUiState)
                reliableInstructions = _uiState.value.areInstructionsReliable
            }
            else -> {
                nextStatus = NavigationStatus.ACTIVE
                nextBanner = if (consecutiveOffRouteReadings in 1 until OFF_ROUTE_CONSECUTIVE_REQUIRED) {
                    "Checking route alignment..."
                } else {
                    null
                }
                reliableInstructions = true
            }
        }

        _uiState.update { state ->
            state.copy(
                status = nextStatus,
                gpsHealth = health,
                gpsStatusText = gpsLabel,
                areInstructionsReliable = reliableInstructions,
                statusBannerMessage = nextBanner,
                upcomingManeuver = mappedManeuver,
                nextManeuverCoordinate = evaluation.upcomingStep?.coordinate,
                currentRoadName = evaluation.currentRoadName,
                distanceToNextManeuverMeters = evaluation.distanceToNextManeuverMeters,
                remainingRouteDistanceMeters = evaluation.remainingRouteDistanceMeters,
                remainingDurationSeconds = evaluation.remainingDurationSeconds,
                etaMillis = now + (evaluation.remainingDurationSeconds * 1000.0).roundToLong(),
                progressFraction = evaluation.progressFraction,
                progressAlongRouteMeters = evaluation.progressAlongRouteMeters,
                totalRouteGeometryMeters = activeTracker.totalGeometryDistanceMeters,
                isOnRoute = evaluation.isOnRoute,
                travelledGeometry = evaluation.travelledGeometry,
                remainingGeometry = evaluation.remainingGeometry,
                liveMarker = liveMarker,
                lastUpdatedMillis = now,
                phase8Snapshot = buildPhase8Snapshot(
                    active = true,
                    maneuver = mappedManeuver,
                    distanceToNextMeters = evaluation.distanceToNextManeuverMeters,
                    remainingRouteMeters = evaluation.remainingRouteDistanceMeters,
                    remainingDurationSeconds = evaluation.remainingDurationSeconds,
                    isLocationValid = health == GpsNavigationHealth.VALID && reliableInstructions,
                    mode = NavigationMode.LIVE,
                    timestampMillis = now,
                ),
            )
        }

        if (shouldTriggerReroute) {
            triggerOsrmReroute(
                origin = RoutePoint(reading.latitude, reading.longitude),
                destination = _uiState.value.destination,
            )
        }
    }

    fun retryReroute(locationUiState: LocationUiState) {
        val current = _uiState.value
        if (!current.isActive || current.mode != NavigationMode.LIVE || current.isRerouting) return
        val reading = locationUiState.currentLocation ?: return
        val now = clock()
        if ((now - lastRerouteRequestMillis) < MANUAL_RETRY_COOLDOWN_MS) return

        triggerOsrmReroute(
            origin = RoutePoint(reading.latitude, reading.longitude),
            destination = current.destination,
        )
    }

    private fun triggerOsrmReroute(
        origin: RoutePoint,
        destination: Destination?,
    ) {
        if (destination == null) return
        val now = clock()
        lastRerouteRequestMillis = now

        if (!networkChecker()) {
            _uiState.update { state ->
                state.copy(
                    status = NavigationStatus.REROUTE_FAILED,
                    isRerouting = false,
                    areInstructionsReliable = false,
                    rerouteAttemptCount = state.rerouteAttemptCount + 1,
                    statusBannerMessage = "Off route and offline — unable to recalculate. Navigation instructions may no longer be valid.",
                    phase8Snapshot = state.phase8Snapshot.copy(
                        isLocationValid = false,
                        timestampMillis = now,
                    ),
                )
            }
            return
        }

        rerouteJob?.cancel()
        _uiState.update { state ->
            state.copy(
                status = NavigationStatus.OFF_ROUTE_RECALCULATING,
                isRerouting = true,
                areInstructionsReliable = false,
                rerouteAttemptCount = state.rerouteAttemptCount + 1,
                statusBannerMessage = "Off route — Recalculating Route via OSRM...",
            )
        }

        rerouteJob = scope.launch {
            try {
                val result = directionsProvider.calculateDrivingRoutes(
                    origin = origin,
                    destination = RoutePoint(destination.latitude, destination.longitude),
                )
                val newRoute = result.routes.firstOrNull()
                if (newRoute == null) {
                    handleRerouteFailure("No alternative driving route found. Current instructions may no longer be valid.")
                    return@launch
                }

                val updatedTracker = RouteProgressTracker(newRoute)
                tracker = updatedTracker
                consecutiveOffRouteReadings = 0
                val eval = updatedTracker.evaluate(
                    latitude = origin.latitude,
                    longitude = origin.longitude,
                    accuracyMeters = 15f,
                    elapsedSecondsSinceLastUpdate = 1.0,
                    isSimulated = false,
                )
                val mapped = ManeuverMapper.map(eval.upcomingStep)
                val timestamp = clock()

                _uiState.update { state ->
                    state.copy(
                        status = NavigationStatus.ACTIVE,
                        activeRoute = newRoute,
                        isRerouting = false,
                        areInstructionsReliable = true,
                        statusBannerMessage = null,
                        upcomingManeuver = mapped,
                        nextManeuverCoordinate = eval.upcomingStep?.coordinate,
                        currentRoadName = eval.currentRoadName,
                        distanceToNextManeuverMeters = eval.distanceToNextManeuverMeters,
                        remainingRouteDistanceMeters = eval.remainingRouteDistanceMeters,
                        remainingDurationSeconds = eval.remainingDurationSeconds,
                        etaMillis = timestamp + (eval.remainingDurationSeconds * 1000.0).roundToLong(),
                        progressFraction = eval.progressFraction,
                        progressAlongRouteMeters = eval.progressAlongRouteMeters,
                        totalRouteGeometryMeters = updatedTracker.totalGeometryDistanceMeters,
                        isOnRoute = eval.isOnRoute,
                        travelledGeometry = eval.travelledGeometry,
                        remainingGeometry = eval.remainingGeometry,
                        lastUpdatedMillis = timestamp,
                        phase8Snapshot = buildPhase8Snapshot(
                            active = true,
                            maneuver = mapped,
                            distanceToNextMeters = eval.distanceToNextManeuverMeters,
                            remainingRouteMeters = eval.remainingRouteDistanceMeters,
                            remainingDurationSeconds = eval.remainingDurationSeconds,
                            isLocationValid = state.gpsHealth == GpsNavigationHealth.VALID,
                            mode = NavigationMode.LIVE,
                            timestampMillis = timestamp,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                val reason = e.message?.takeIf { it.isNotBlank() } ?: "Unable to recalculate route."
                handleRerouteFailure("Reroute failed: $reason Navigation instructions may no longer be valid.")
            }
        }
    }

    private fun handleRerouteFailure(message: String) {
        val now = clock()
        _uiState.update { state ->
            state.copy(
                status = NavigationStatus.REROUTE_FAILED,
                isRerouting = false,
                areInstructionsReliable = false,
                statusBannerMessage = message,
                lastUpdatedMillis = now,
                phase8Snapshot = state.phase8Snapshot.copy(
                    isLocationValid = false,
                    timestampMillis = now,
                ),
            )
        }
    }

    private fun onSimulatedPositionUpdate(simulatedPos: SimulatedPosition) {
        val currentState = _uiState.value
        if (!currentState.isActive || currentState.mode != NavigationMode.SIMULATED) return
        val activeTracker = tracker ?: return

        val evaluation = activeTracker.evaluate(
            latitude = simulatedPos.latitude,
            longitude = simulatedPos.longitude,
            accuracyMeters = null,
            elapsedSecondsSinceLastUpdate = 0.5 * currentState.simulationSpeed.multiplier,
            isSimulated = true,
        )

        val mapped = ManeuverMapper.map(evaluation.upcomingStep)
        val simMarker = NavigationMapMarker(
            latitude = simulatedPos.latitude,
            longitude = simulatedPos.longitude,
            bearingDegrees = simulatedPos.bearingDegrees,
            hasReliableBearing = true,
            accuracyMeters = null,
            isSimulated = true,
        )

        if (evaluation.hasArrived) {
            markArrived(
                mode = NavigationMode.SIMULATED,
                finalMarker = simMarker,
                simulatedPosition = simulatedPos,
            )
            return
        }

        _uiState.update { state ->
            state.copy(
                status = if (state.isSimulationPaused) NavigationStatus.PAUSED_SIMULATION else NavigationStatus.ACTIVE,
                gpsHealth = GpsNavigationHealth.SIMULATED,
                gpsStatusText = "Simulated Route (Indoor Test)",
                areInstructionsReliable = true,
                upcomingManeuver = mapped,
                nextManeuverCoordinate = evaluation.upcomingStep?.coordinate,
                currentRoadName = evaluation.currentRoadName,
                distanceToNextManeuverMeters = evaluation.distanceToNextManeuverMeters,
                remainingRouteDistanceMeters = evaluation.remainingRouteDistanceMeters,
                remainingDurationSeconds = evaluation.remainingDurationSeconds,
                etaMillis = simulatedPos.timestampMillis + (evaluation.remainingDurationSeconds * 1000.0).roundToLong(),
                progressFraction = evaluation.progressFraction,
                progressAlongRouteMeters = evaluation.progressAlongRouteMeters,
                totalRouteGeometryMeters = activeTracker.totalGeometryDistanceMeters,
                isOnRoute = evaluation.isOnRoute,
                travelledGeometry = evaluation.travelledGeometry,
                remainingGeometry = evaluation.remainingGeometry,
                simulatedPosition = simulatedPos,
                liveMarker = simMarker,
                lastUpdatedMillis = simulatedPos.timestampMillis,
                phase8Snapshot = buildPhase8Snapshot(
                    active = true,
                    maneuver = mapped,
                    distanceToNextMeters = evaluation.distanceToNextManeuverMeters,
                    remainingRouteMeters = evaluation.remainingRouteDistanceMeters,
                    remainingDurationSeconds = evaluation.remainingDurationSeconds,
                    isLocationValid = false,
                    mode = NavigationMode.SIMULATED,
                    timestampMillis = simulatedPos.timestampMillis,
                ),
            )
        }
    }

    private fun markArrived(
        mode: NavigationMode,
        finalMarker: NavigationMapMarker? = _uiState.value.liveMarker,
        simulatedPosition: SimulatedPosition? = _uiState.value.simulatedPosition,
        gpsHealth: GpsNavigationHealth = _uiState.value.gpsHealth,
        gpsStatusText: String = _uiState.value.gpsStatusText,
    ) {
        simulator.stop()
        rerouteJob?.cancel()
        val now = clock()
        val destinationTitle = _uiState.value.destination?.title
        val arriveManeuver = MappedManeuver(
            iconType = ManeuverIconType.ARRIVE,
            maneuverType = ManeuverType.ARRIVE,
            turnDirection = TurnDirection.ARRIVE,
            directionTitle = "Arrived",
            instructionText = if (!destinationTitle.isNullOrBlank()) {
                "You have arrived at $destinationTitle"
            } else {
                "You have arrived at your destination"
            },
            roadName = destinationTitle,
        )

        _uiState.update { state ->
            state.copy(
                status = NavigationStatus.ARRIVED,
                gpsHealth = gpsHealth,
                gpsStatusText = gpsStatusText,
                areInstructionsReliable = true,
                statusBannerMessage = null,
                upcomingManeuver = arriveManeuver,
                distanceToNextManeuverMeters = 0.0,
                remainingRouteDistanceMeters = 0.0,
                remainingDurationSeconds = 0.0,
                etaMillis = now,
                progressFraction = 1f,
                progressAlongRouteMeters = tracker?.totalGeometryDistanceMeters ?: state.totalRouteGeometryMeters,
                isOnRoute = true,
                travelledGeometry = state.activeRoute?.geometry ?: state.travelledGeometry,
                remainingGeometry = emptyList(),
                simulatedPosition = simulatedPosition,
                isSimulationPaused = false,
                liveMarker = finalMarker,
                isRerouting = false,
                lastUpdatedMillis = now,
                phase8Snapshot = buildPhase8Snapshot(
                    active = true,
                    maneuver = arriveManeuver,
                    distanceToNextMeters = 0.0,
                    remainingRouteMeters = 0.0,
                    remainingDurationSeconds = 0.0,
                    isLocationValid = mode == NavigationMode.LIVE,
                    mode = mode,
                    timestampMillis = now,
                ),
            )
        }
    }

    fun endNavigation() {
        stopInternalJobs()
        tracker = null
        consecutiveOffRouteReadings = 0
        lastProcessedLocationStamp = -1L
        _uiState.value = NavigationUiState()
    }

    fun release() {
        endNavigation()
        scope.cancel()
    }

    private fun stopInternalJobs() {
        simulator.stop()
        rerouteJob?.cancel()
        rerouteJob = null
    }

    private fun buildLiveMarker(
        reading: LocationReading,
        routeBearingDegrees: Float,
    ): NavigationMapMarker {
        val reliableGpsBearing = reading.hasReliableBearing
        val resolvedBearing = if (reliableGpsBearing) {
            reading.bearingDegrees ?: routeBearingDegrees
        } else {
            routeBearingDegrees
        }
        return NavigationMapMarker(
            latitude = reading.latitude,
            longitude = reading.longitude,
            bearingDegrees = resolvedBearing,
            hasReliableBearing = reliableGpsBearing,
            accuracyMeters = reading.accuracyMeters,
            isSimulated = false,
        )
    }

    private fun classifyLiveGpsHealth(
        locationUiState: LocationUiState,
        nowMillis: Long,
    ): Pair<GpsNavigationHealth, String> {
        if (!locationUiState.isLocationHardwareAvailable) {
            return Pair(GpsNavigationHealth.UNAVAILABLE, "GPS Unavailable")
        }
        if (!locationUiState.hasAnyLocationPermission) {
            return Pair(GpsNavigationHealth.PERMISSION_DENIED, "Location Permission Denied")
        }
        if (!locationUiState.isLocationEnabled) {
            return Pair(GpsNavigationHealth.LOCATION_DISABLED, "GPS Turned Off")
        }

        val reading = locationUiState.currentLocation
            ?: return when (locationUiState.acquisitionStatus) {
                LocationAcquisitionStatus.TIMED_OUT -> Pair(GpsNavigationHealth.UNAVAILABLE, "GPS Fix Timed Out")
                else -> Pair(GpsNavigationHealth.UNAVAILABLE, "Acquiring GPS...")
            }

        if (reading.freshness == LocationFreshness.NONE) {
            return Pair(GpsNavigationHealth.UNAVAILABLE, "Location Unavailable")
        }
        if (reading.freshness == LocationFreshness.STALE_CACHED ||
            (nowMillis - reading.timestampMillis) > STALE_GPS_AGE_MS
        ) {
            return Pair(GpsNavigationHealth.STALE, "GPS Signal Stale")
        }
        val accuracy = reading.accuracyMeters
        if (accuracy != null && accuracy > RouteProgressTracker.MAX_ACCURACY_FOR_ADVANCEMENT_METERS) {
            return Pair(GpsNavigationHealth.SIGNAL_WEAK, "GPS Signal Weak (±${accuracy.roundToInt()} m)")
        }
        return if (accuracy != null) {
            Pair(GpsNavigationHealth.VALID, "GPS Live (±${accuracy.roundToInt()} m)")
        } else {
            Pair(GpsNavigationHealth.VALID, "GPS Live")
        }
    }

    private fun buildLiveGpsBanner(
        health: GpsNavigationHealth,
        locationUiState: LocationUiState,
    ): String? = when (health) {
        GpsNavigationHealth.PERMISSION_DENIED ->
            "Location permission denied. Grant location access for live turn-by-turn guidance."
        GpsNavigationHealth.LOCATION_DISABLED ->
            "GPS / Location services are turned off. Enable Location to continue live navigation."
        GpsNavigationHealth.UNAVAILABLE ->
            locationUiState.statusMessage ?: "Location unavailable. Waiting for valid smartphone GPS fix."
        GpsNavigationHealth.STALE ->
            "GPS Signal Weak / Stale. Holding route progress until a fresh fix arrives."
        GpsNavigationHealth.SIGNAL_WEAK ->
            "GPS Signal Weak (±${locationUiState.currentLocation?.accuracyMeters?.roundToInt() ?: "?"} m). Maneuver advancement paused to prevent GPS drift errors."
        GpsNavigationHealth.VALID,
        GpsNavigationHealth.SIMULATED,
        -> null
    }

    private fun buildPhase8Snapshot(
        active: Boolean,
        maneuver: MappedManeuver,
        distanceToNextMeters: Double,
        remainingRouteMeters: Double,
        remainingDurationSeconds: Double,
        isLocationValid: Boolean,
        mode: NavigationMode,
        timestampMillis: Long,
    ): NavigationInstructionSnapshot = NavigationInstructionSnapshot(
        isNavigationActive = active,
        maneuverType = maneuver.maneuverType,
        direction = maneuver.turnDirection,
        distanceToNextManeuverMeters = distanceToNextMeters.roundToInt().coerceAtLeast(0),
        instructionText = maneuver.instructionText,
        roadName = maneuver.roadName,
        roundaboutExitNumber = maneuver.exitNumber,
        remainingRouteDistanceMeters = remainingRouteMeters.roundToInt().coerceAtLeast(0),
        remainingDurationSeconds = remainingDurationSeconds.roundToInt().coerceAtLeast(0),
        isLocationValid = isLocationValid,
        mode = mode,
        timestampMillis = timestampMillis,
    )

    companion object {
        const val OFF_ROUTE_CONSECUTIVE_REQUIRED = 3
        const val REROUTE_COOLDOWN_MS = 15_000L
        const val MANUAL_RETRY_COOLDOWN_MS = 3_000L
        const val STALE_GPS_AGE_MS = 30_000L
    }
}
