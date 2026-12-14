package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.location.LocationAcquisitionStatus
import com.roadwatch.cockpit.location.LocationFreshness
import com.roadwatch.cockpit.location.LocationReading
import com.roadwatch.cockpit.location.LocationUiState
import com.roadwatch.cockpit.navigation.GpsNavigationHealth
import com.roadwatch.cockpit.navigation.NavigationMode
import com.roadwatch.cockpit.navigation.NavigationStatus
import com.roadwatch.cockpit.navigation.NavigationUiState
import com.roadwatch.cockpit.navigation.RouteProgressTracker
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HazardProximityEngineTest {

    private fun buildStraightEastRoute(
        id: String = "east_2km",
        lonEnd: Double = 80.0185, // ~2000m east at 13.0 deg lat
    ): DrivingRoute {
        val p0 = RoutePoint(13.0000, 80.0000)
        val p1 = RoutePoint(13.0000, lonEnd)
        val length = RouteProgressTracker.haversineMeters(p0, p1)
        return DrivingRoute(
            id = id,
            index = 0,
            label = "Route $id",
            summaryTag = "Fastest",
            geometry = listOf(p0, p1),
            distanceMeters = length,
            durationSeconds = 180.0,
            steps = emptyList(),
        )
    }

    private fun buildSCurveRoute(): DrivingRoute {
        // S-curve where straight-line distance to point near p2 temporarily increases along p0->p1
        val p0 = RoutePoint(13.0000, 80.0000)
        val p1 = RoutePoint(13.0040, 79.9970) // heads NW (~540m), moving away in straight line from east target
        val p2 = RoutePoint(13.0040, 80.0040) // heads E (~760m)
        val leg1 = RouteProgressTracker.haversineMeters(p0, p1)
        val leg2 = RouteProgressTracker.haversineMeters(p1, p2)
        return DrivingRoute(
            id = "scurve",
            index = 0,
            label = "S-Curve",
            summaryTag = "Fastest",
            geometry = listOf(p0, p1, p2),
            distanceMeters = leg1 + leg2,
            durationSeconds = 120.0,
            steps = emptyList(),
        )
    }

    private fun pointAtRouteDistance(route: DrivingRoute, distanceMeters: Double): RoutePoint {
        val cumulative = RouteProgressTracker.computeCumulativeDistances(route.geometry)
        return RouteProgressTracker.interpolatePointAtDistance(
            polyline = route.geometry,
            cumulativeDistances = cumulative,
            targetDistanceMeters = distanceMeters,
        )
    }

    private fun simNavState(
        route: DrivingRoute,
        progressMeters: Double,
        status: NavigationStatus = NavigationStatus.ACTIVE,
        areInstructionsReliable: Boolean = true,
    ): NavigationUiState = NavigationUiState(
        status = status,
        mode = NavigationMode.SIMULATED,
        activeRoute = route,
        gpsHealth = GpsNavigationHealth.SIMULATED,
        areInstructionsReliable = areInstructionsReliable,
        progressAlongRouteMeters = progressMeters,
        totalRouteGeometryMeters = route.distanceMeters,
        isOnRoute = true,
    )

    private fun liveNavState(
        route: DrivingRoute,
        progressMeters: Double,
        gpsHealth: GpsNavigationHealth = GpsNavigationHealth.VALID,
        status: NavigationStatus = NavigationStatus.ACTIVE,
        isOnRoute: Boolean = true,
        areInstructionsReliable: Boolean = true,
    ): NavigationUiState = NavigationUiState(
        status = status,
        mode = NavigationMode.LIVE,
        activeRoute = route,
        gpsHealth = gpsHealth,
        areInstructionsReliable = areInstructionsReliable,
        progressAlongRouteMeters = progressMeters,
        totalRouteGeometryMeters = route.distanceMeters,
        isOnRoute = isOnRoute,
    )

    private fun freshLocationState(accuracyMeters: Float = 8f): LocationUiState = LocationUiState(
        hasFineLocationPermission = true,
        isLocationEnabled = true,
        acquisitionStatus = LocationAcquisitionStatus.ACQUIRED,
        currentLocation = LocationReading(
            latitude = 13.0,
            longitude = 80.0,
            accuracyMeters = accuracyMeters,
            speedMetersPerSecond = 10f,
            bearingDegrees = 90f,
            provider = "gps",
            timestampMillis = 1_000_000L,
            elapsedRealtimeNanos = 1_000_000_000L,
            freshness = LocationFreshness.FRESH,
        ),
    )

    @Test
    fun warningTransitions_upcoming200m_warning50m_critical_passed_andNextHazard() {
        var now = 10_000L
        val engine = HazardProximityEngine(
            config = HazardProximityConfig(passedBannerDurationMillis = 3_000L),
            clock = { now },
            mainDispatcher = null,
        )
        val route = buildStraightEastRoute()
        val p1 = pointAtRouteDistance(route, 300.0)
        val p2 = pointAtRouteDistance(route, 800.0)

        val h1 = RoadHazard(
            id = "h1",
            latitude = p1.latitude,
            longitude = p1.longitude,
            severity = HazardSeverity.MODERATE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = 1_000L,
            source = HazardSource.DEMO,
            reportCount = 4,
        )
        val h2 = RoadHazard(
            id = "h2",
            latitude = p2.latitude,
            longitude = p2.longitude,
            severity = HazardSeverity.SEVERE,
            status = HazardStatus.SUSPECTED,
            detectedAtMillis = 2_000L,
            source = HazardSource.DEMO,
            reportCount = 6,
        )
        val hazards = listOf(h1, h2)

        engine.startJourney(route, NavigationMode.SIMULATED, hazards)
        assertEquals(HazardWarningState.UPCOMING, engine.uiState.value.warningState)
        assertEquals("h1", engine.uiState.value.activeHazard?.id)
        assertEquals(300.0, engine.uiState.value.distanceToActiveHazardMeters ?: 0.0, 3.0)
        assertEquals(2, engine.uiState.value.totalRouteHazards)
        assertEquals(2, engine.uiState.value.upcomingHazardsCount)
        assertEquals(0, engine.uiState.value.passedHazardsCount)

        // Within 200 m -> WARNING
        now += 1_000L
        engine.onNavigationStateChanged(simNavState(route, 120.0), null, hazards)
        assertEquals(HazardWarningState.WARNING, engine.uiState.value.warningState)
        assertEquals(180.0, engine.uiState.value.distanceToActiveHazardMeters ?: 0.0, 3.0)

        // Within 50 m -> CRITICAL
        now += 1_000L
        engine.onNavigationStateChanged(simNavState(route, 260.0), null, hazards)
        assertEquals(HazardWarningState.CRITICAL, engine.uiState.value.warningState)
        assertEquals(40.0, engine.uiState.value.distanceToActiveHazardMeters ?: 0.0, 3.0)

        // Exactly past tolerance (300 + 8 = 308m) -> PASSED
        now += 1_000L
        engine.onNavigationStateChanged(simNavState(route, 312.0), null, hazards)
        assertEquals(HazardWarningState.PASSED, engine.uiState.value.warningState)
        assertEquals("h1", engine.uiState.value.recentlyPassedHazard?.id)
        assertEquals("h2", engine.uiState.value.upcomingHazard?.id)
        assertEquals(1, engine.uiState.value.passedHazardsCount)
        assertEquals(1, engine.uiState.value.upcomingHazardsCount)

        // After brief PASSED duration expires, transitions automatically to UPCOMING h2
        now += 3_500L
        engine.onNavigationStateChanged(simNavState(route, 350.0), null, hazards)
        assertEquals(HazardWarningState.UPCOMING, engine.uiState.value.warningState)
        assertEquals("h2", engine.uiState.value.activeHazard?.id)
        assertEquals(450.0, engine.uiState.value.distanceToActiveHazardMeters ?: 0.0, 3.0)
    }

    @Test
    fun filtering_excludesDuplicatesRepairedUnrelatedAndBehindVehicle() {
        var now = 10_000L
        val engine = HazardProximityEngine(clock = { now }, mainDispatcher = null)
        val route = buildStraightEastRoute()

        val behindCoord = pointAtRouteDistance(route, 100.0)
        val repairedCoord = pointAtRouteDistance(route, 400.0)
        val validCoord = pointAtRouteDistance(route, 600.0)

        val behind = RoadHazard("h_behind", behindCoord.latitude, behindCoord.longitude, status = HazardStatus.CONFIRMED, detectedAtMillis = 1L, source = HazardSource.SENSOR)
        val repaired = RoadHazard("h_repaired", repairedCoord.latitude, repairedCoord.longitude, status = HazardStatus.REPAIRED, detectedAtMillis = 1L, source = HazardSource.SENSOR)
        val offRoute = RoadHazard("h_off", 13.0050, 80.0050, status = HazardStatus.CONFIRMED, detectedAtMillis = 1L, source = HazardSource.SENSOR)
        val valid = RoadHazard("h_valid", validCoord.latitude, validCoord.longitude, severity = HazardSeverity.SEVERE, status = HazardStatus.CONFIRMED, detectedAtMillis = 1L, source = HazardSource.SENSOR)
        val duplicateValid = valid.copy(reportCount = 9)

        val hazards = listOf(behind, repaired, offRoute, valid, duplicateValid)

        engine.startJourney(route, NavigationMode.LIVE, hazards, gpsAccuracyMeters = 8f)
        // Progress moves to 250m (past h_behind at 100m)
        now += 1_000L
        engine.onNavigationStateChanged(liveNavState(route, 250.0), freshLocationState(), hazards)

        val state = engine.uiState.value
        assertEquals(2, state.totalRouteHazards) // behind + unique valid (repaired & offRoute excluded, duplicate collapsed)
        assertEquals(1, state.passedHazardsCount)
        assertEquals(1, state.upcomingHazardsCount)
        assertEquals("h_valid", state.upcomingHazard?.id)
        assertEquals(350.0, state.distanceToUpcomingHazardMeters ?: 0.0, 3.0)

        // Once brief passed notice expires, active warning monitors h_valid
        now += 4_000L
        engine.onNavigationStateChanged(liveNavState(route, 250.0), freshLocationState(), hazards)
        assertEquals("h_valid", engine.uiState.value.activeHazard?.id)
        assertEquals(350.0, engine.uiState.value.distanceToActiveHazardMeters ?: 0.0, 3.0)
    }

    @Test
    fun curvedRoad_doesNotMarkPassedWhenStraightLineDistanceTemporarilyIncreases() {
        val route = buildSCurveRoute()
        val tracker = HazardProgressTracker(route)
        val targetPoint = pointAtRouteDistance(route, 900.0)
        val hazard = RoadHazard(
            id = "h_curve",
            latitude = targetPoint.latitude,
            longitude = targetPoint.longitude,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = 1L,
            source = HazardSource.SENSOR,
        )
        val matched = tracker.matchHazardsForRoute(listOf(hazard), includeDemoHazards = true)

        // At 100m vs 450m along leg1 (moving NW away in straight line from east target),
        // route distance must decrease monotonically and hazard must remain upcoming.
        val evalAt100 = tracker.evaluate(100.0, matched, emptySet(), null, isSimulated = true)
        val evalAt450 = tracker.evaluate(450.0, matched, emptySet(), null, isSimulated = true)

        assertEquals(HazardWarningState.UPCOMING, evalAt100.warningState)
        assertEquals(HazardWarningState.UPCOMING, evalAt450.warningState)
        assertTrue((evalAt450.distanceToNearestMeters ?: 0.0) < (evalAt100.distanceToNearestMeters ?: 0.0))
        assertTrue(evalAt450.allPassedIdsForRoute.isEmpty())
    }

    @Test
    fun largeSimulatedJump_marksSkippedHazardPassedAndTransitionsToNextOrNoHazard() {
        var now = 20_000L
        val engine = HazardProximityEngine(clock = { now }, mainDispatcher = null)
        val route = buildStraightEastRoute()
        val p1 = pointAtRouteDistance(route, 300.0)
        val p2 = pointAtRouteDistance(route, 1_100.0)
        val h1 = RoadHazard("h1", p1.latitude, p1.longitude, status = HazardStatus.CONFIRMED, detectedAtMillis = 1L, source = HazardSource.DEMO)
        val h2 = RoadHazard("h2", p2.latitude, p2.longitude, status = HazardStatus.CONFIRMED, detectedAtMillis = 1L, source = HazardSource.DEMO)
        val hazards = listOf(h1, h2)

        engine.startJourney(route, NavigationMode.SIMULATED, hazards)
        // Jump from 0m straight to 950m (skipping h1 completely, landing 150m before h2 -> WARNING!)
        now += 1_000L
        engine.onNavigationStateChanged(simNavState(route, 950.0), null, hazards)

        val state = engine.uiState.value
        assertTrue("h1" in state.passedHazardIds)
        // Because h2 is within 200m (150m), safety priority transitions straight to WARNING for h2
        assertEquals(HazardWarningState.WARNING, state.warningState)
        assertEquals("h2", state.activeHazard?.id)
        assertEquals(150.0, state.distanceToActiveHazardMeters ?: 0.0, 3.0)

        // Jump past h2 to 1500m -> PASSED, then after timer -> NO_HAZARD
        now += 1_000L
        engine.onNavigationStateChanged(simNavState(route, 1_500.0), null, hazards)
        assertEquals(HazardWarningState.PASSED, engine.uiState.value.warningState)
        assertEquals(2, engine.uiState.value.passedHazardsCount)
        assertEquals(0, engine.uiState.value.upcomingHazardsCount)

        now += 4_000L
        engine.onNavigationStateChanged(simNavState(route, 1_600.0), null, hazards)
        assertEquals(HazardWarningState.NO_HAZARD, engine.uiState.value.warningState)
        assertNull(engine.uiState.value.activeHazard)
    }

    @Test
    fun lifecycle_liveExcludesDemo_staleGpsPauses_routeChangeAndJourneyRestartReset() {
        var now = 30_000L
        val engine = HazardProximityEngine(clock = { now }, mainDispatcher = null)
        val routeA = buildStraightEastRoute(id = "routeA")
        val routeB = buildStraightEastRoute(id = "routeB", lonEnd = 80.0250)

        val pDemo = pointAtRouteDistance(routeA, 300.0)
        val pReal = pointAtRouteDistance(routeA, 500.0)
        val demoHazard = RoadHazard("demo_1", pDemo.latitude, pDemo.longitude, status = HazardStatus.CONFIRMED, detectedAtMillis = 1L, source = HazardSource.DEMO)
        val realHazard = RoadHazard("real_1", pReal.latitude, pReal.longitude, status = HazardStatus.CONFIRMED, detectedAtMillis = 1L, source = HazardSource.SENSOR)
        val hazards = listOf(demoHazard, realHazard)

        // Live GPS must never include DEMO hazards
        engine.startJourney(routeA, NavigationMode.LIVE, hazards, gpsAccuracyMeters = 8f)
        assertEquals(1, engine.uiState.value.totalRouteHazards)
        assertEquals("real_1", engine.uiState.value.activeHazard?.id)

        // Stale GPS pauses monitoring without advancing or marking passed
        now += 1_000L
        engine.onNavigationStateChanged(
            liveNavState(routeA, 600.0, gpsHealth = GpsNavigationHealth.STALE),
            freshLocationState().copy(
                currentLocation = freshLocationState().currentLocation!!.copy(freshness = LocationFreshness.STALE_CACHED),
            ),
            hazards,
        )
        assertEquals(HazardMonitoringAvailability.UNAVAILABLE_GPS_STALE_OR_WEAK, engine.uiState.value.availability)
        assertEquals(0, engine.uiState.value.passedHazardsCount)

        // Resume valid GPS past real_1 -> marked passed
        now += 1_000L
        engine.onNavigationStateChanged(
            liveNavState(routeA, 550.0, gpsHealth = GpsNavigationHealth.VALID),
            freshLocationState(),
            hazards,
        )
        assertEquals(HazardMonitoringAvailability.ACTIVE, engine.uiState.value.availability)
        assertEquals(1, engine.uiState.value.passedHazardsCount)

        // Rerouting pauses, then switching to routeB recalculates
        now += 1_000L
        engine.onNavigationStateChanged(
            liveNavState(routeA, 550.0, status = NavigationStatus.OFF_ROUTE_RECALCULATING, areInstructionsReliable = false),
            freshLocationState(),
            hazards,
        )
        assertEquals(HazardMonitoringAvailability.UNAVAILABLE_REROUTING, engine.uiState.value.availability)

        // Journey restart resets passed states cleanly
        now += 1_000L
        engine.startJourney(routeB, NavigationMode.SIMULATED, hazards)
        assertEquals(2, engine.uiState.value.totalRouteHazards)
        assertEquals(0, engine.uiState.value.passedHazardsCount)
        assertEquals(2, engine.uiState.value.upcomingHazardsCount)
    }
}
