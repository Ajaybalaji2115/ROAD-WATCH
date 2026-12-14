package com.roadwatch.cockpit.navigation

import android.content.Context
import android.content.ContextWrapper
import com.roadwatch.cockpit.location.LocationAcquisitionStatus
import com.roadwatch.cockpit.location.LocationFreshness
import com.roadwatch.cockpit.location.LocationReading
import com.roadwatch.cockpit.location.LocationUiState
import com.roadwatch.cockpit.routing.DirectionsProvider
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.ManeuverType
import com.roadwatch.cockpit.routing.RouteCalculationResult
import com.roadwatch.cockpit.routing.RouteManeuverStep
import com.roadwatch.cockpit.routing.RoutePoint
import com.roadwatch.cockpit.routing.RoutingException
import com.roadwatch.cockpit.routing.TurnDirection
import com.roadwatch.cockpit.search.Destination
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationEngineTest {

    private class DummyContext : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
    }

    private fun sampleRoute(id: String = "route_1"): DrivingRoute {
        val p0 = RoutePoint(13.0000, 80.0000)
        val p1 = RoutePoint(13.0050, 80.0000)
        val p2 = RoutePoint(13.0050, 80.0050)
        return DrivingRoute(
            id = id,
            index = 0,
            label = "Route 1",
            summaryTag = "Fastest",
            geometry = listOf(p0, p1, p2),
            distanceMeters = 1100.0,
            durationSeconds = 120.0,
            steps = listOf(
                RouteManeuverStep(
                    stepIndex = 0,
                    maneuverType = ManeuverType.DEPART,
                    rawManeuverType = "depart",
                    rawModifier = "straight",
                    turnDirection = TurnDirection.DEPART,
                    instructionText = "Head north",
                    streetName = "Main Rd",
                    coordinate = p0,
                    distanceMeters = 550.0,
                    durationSeconds = 60.0,
                    stepGeometry = listOf(p0, p1),
                ),
                RouteManeuverStep(
                    stepIndex = 1,
                    maneuverType = ManeuverType.TURN,
                    rawManeuverType = "turn",
                    rawModifier = "right",
                    turnDirection = TurnDirection.RIGHT,
                    instructionText = "Turn right onto Cross St",
                    streetName = "Cross St",
                    coordinate = p1,
                    distanceMeters = 550.0,
                    durationSeconds = 60.0,
                    stepGeometry = listOf(p1, p2),
                ),
                RouteManeuverStep(
                    stepIndex = 2,
                    maneuverType = ManeuverType.ARRIVE,
                    rawManeuverType = "arrive",
                    rawModifier = null,
                    turnDirection = TurnDirection.ARRIVE,
                    instructionText = "Arrive",
                    streetName = "Cross St",
                    coordinate = p2,
                    distanceMeters = 0.0,
                    durationSeconds = 0.0,
                    stepGeometry = listOf(p2),
                ),
            ),
        )
    }

    private fun sampleDestination(): Destination = Destination(
        id = "dest_1",
        title = "Test Destination",
        fullAddress = "Cross St, Chennai",
        latitude = 13.0050,
        longitude = 80.0050,
    )

    private fun gpsState(
        lat: Double,
        lon: Double,
        timestamp: Long,
        accuracy: Float = 8f,
        freshness: LocationFreshness = LocationFreshness.FRESH,
        enabled: Boolean = true,
        permissionGranted: Boolean = true,
    ): LocationUiState = LocationUiState(
        isLocationHardwareAvailable = true,
        isLocationEnabled = enabled,
        hasFineLocationPermission = permissionGranted,
        hasCoarseLocationPermission = permissionGranted,
        acquisitionStatus = if (freshness == LocationFreshness.FRESH) {
            LocationAcquisitionStatus.ACQUIRED
        } else {
            LocationAcquisitionStatus.STALE_ONLY
        },
        currentLocation = LocationReading(
            latitude = lat,
            longitude = lon,
            accuracyMeters = accuracy,
            provider = "gps",
            timestampMillis = timestamp,
            elapsedRealtimeNanos = timestamp * 1_000_000L,
            freshness = freshness,
        ),
    )

    @Test
    fun offRoute_requiresMultipleConsecutiveReadingsAndRespectsCooldown() {
        var nowMs = 1_000_000L
        var providerCalls = 0
        val fakeProvider = object : DirectionsProvider {
            override suspend fun calculateDrivingRoutes(
                origin: RoutePoint,
                destination: RoutePoint,
            ): RouteCalculationResult {
                providerCalls++
                return RouteCalculationResult(
                    routes = listOf(sampleRoute(id = "rerouted_$providerCalls")),
                    calculatedAtMillis = nowMs,
                    hasLiveTraffic = false,
                )
            }
        }

        val engine = NavigationEngine(
            context = DummyContext(),
            directionsProvider = fakeProvider,
            clock = { nowMs },
            networkChecker = { true },
            mainDispatcher = Dispatchers.Unconfined,
        )

        engine.startLiveNavigation(
            route = sampleRoute(),
            destination = sampleDestination(),
            initialLocationState = gpsState(13.0005, 80.0000, timestamp = nowMs),
        )
        assertEquals(0, providerCalls)

        // 1st off-route reading -> must NOT reroute immediately
        nowMs += 2_000L
        engine.onLiveLocationUpdate(gpsState(13.0005, 80.0020, timestamp = nowMs))
        assertEquals(0, providerCalls)

        // 2nd off-route reading -> still below 3 consecutive
        nowMs += 2_000L
        engine.onLiveLocationUpdate(gpsState(13.0006, 80.0020, timestamp = nowMs))
        assertEquals(0, providerCalls)

        // 3rd consecutive off-route reading -> triggers single reroute
        nowMs += 2_000L
        engine.onLiveLocationUpdate(gpsState(13.0007, 80.0020, timestamp = nowMs))
        assertEquals(1, providerCalls)
        assertEquals("rerouted_1", engine.uiState.value.activeRoute?.id)
        assertTrue(engine.uiState.value.areInstructionsReliable)

        engine.release()
    }

    @Test
    fun offRoute_failedRerouteMarksInstructionsUnreliable() {
        var nowMs = 2_000_000L
        val failingProvider = object : DirectionsProvider {
            override suspend fun calculateDrivingRoutes(
                origin: RoutePoint,
                destination: RoutePoint,
            ): RouteCalculationResult {
                throw RoutingException.NetworkError("No network")
            }
        }

        val engine = NavigationEngine(
            context = DummyContext(),
            directionsProvider = failingProvider,
            clock = { nowMs },
            networkChecker = { true },
            mainDispatcher = Dispatchers.Unconfined,
        )

        engine.startLiveNavigation(
            route = sampleRoute(),
            destination = sampleDestination(),
            initialLocationState = gpsState(13.0005, 80.0000, timestamp = nowMs),
        )

        repeat(3) {
            nowMs += 2_000L
            engine.onLiveLocationUpdate(gpsState(13.0006 + it * 0.0001, 80.0020, timestamp = nowMs))
        }

        assertEquals(NavigationStatus.REROUTE_FAILED, engine.uiState.value.status)
        assertFalse(engine.uiState.value.areInstructionsReliable)
        assertFalse(engine.uiState.value.phase8Snapshot.isLocationValid)

        engine.release()
    }

    @Test
    fun liveNavigation_doesNotAdvanceWhenGpsDisabledOrLost() {
        var nowMs = 3_000_000L
        val engine = NavigationEngine(
            context = DummyContext(),
            directionsProvider = object : DirectionsProvider {
                override suspend fun calculateDrivingRoutes(origin: RoutePoint, destination: RoutePoint) =
                    RouteCalculationResult(emptyList(), nowMs)
            },
            clock = { nowMs },
            networkChecker = { false },
            mainDispatcher = Dispatchers.Unconfined,
        )

        engine.startLiveNavigation(
            route = sampleRoute(),
            destination = sampleDestination(),
            initialLocationState = gpsState(13.0010, 80.0000, timestamp = nowMs),
        )
        val initialRemaining = engine.uiState.value.remainingRouteDistanceMeters

        nowMs += 2_000L
        engine.onLiveLocationUpdate(
            gpsState(13.0050, 80.0050, timestamp = nowMs, enabled = false),
        )

        assertEquals(NavigationStatus.GPS_UNAVAILABLE, engine.uiState.value.status)
        assertEquals(GpsNavigationHealth.LOCATION_DISABLED, engine.uiState.value.gpsHealth)
        assertEquals(initialRemaining, engine.uiState.value.remainingRouteDistanceMeters, 0.01)
        assertFalse(engine.uiState.value.phase8Snapshot.isLocationValid)

        engine.release()
    }

    @Test
    fun simulatedNavigation_setsSimulatedModeAndPopulatesPhase8Snapshot() {
        val nowMs = 4_000_000L
        val engine = NavigationEngine(
            context = DummyContext(),
            clock = { nowMs },
            networkChecker = { false },
            mainDispatcher = Dispatchers.Unconfined,
        )

        engine.startSimulatedNavigation(
            route = sampleRoute(),
            destination = sampleDestination(),
            initialSpeed = SimulationSpeed.X2,
        )

        val state = engine.uiState.value
        assertEquals(NavigationMode.SIMULATED, state.mode)
        assertEquals(GpsNavigationHealth.SIMULATED, state.gpsHealth)
        assertTrue(state.phase8Snapshot.isNavigationActive)
        assertEquals(NavigationMode.SIMULATED, state.phase8Snapshot.mode)
        assertFalse(state.phase8Snapshot.isLocationValid)

        engine.pauseSimulation()
        assertEquals(NavigationStatus.PAUSED_SIMULATION, engine.uiState.value.status)
        assertTrue(engine.uiState.value.isSimulationPaused)

        engine.resumeSimulation()
        assertEquals(NavigationStatus.ACTIVE, engine.uiState.value.status)
        assertFalse(engine.uiState.value.isSimulationPaused)

        engine.endNavigation()
        assertEquals(NavigationStatus.IDLE, engine.uiState.value.status)

        engine.release()
    }
}
