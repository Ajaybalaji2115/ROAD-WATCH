package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.navigation.RouteProgressTracker
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HazardRouteMatcherTest {

    private fun buildStraightEastRoute(): DrivingRoute {
        val p0 = RoutePoint(13.0000, 80.0000)
        val p1 = RoutePoint(13.0000, 80.0180) // ~1950m east
        val total = RouteProgressTracker.haversineMeters(p0, p1)
        return DrivingRoute(
            id = "route_east",
            index = 0,
            label = "Route 1",
            summaryTag = "Fastest",
            geometry = listOf(p0, p1),
            distanceMeters = total,
            durationSeconds = 180.0,
            steps = emptyList(),
        )
    }

    @Test
    fun matchHazardsToRoute_deduplicatesExcludesRepairedAndFiltersOffCorridor() {
        val route = buildStraightEastRoute()

        val onRouteEarly = RoadHazard(
            id = "h_early",
            latitude = 13.0001, // ~11m north of route
            longitude = 80.0040,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MINOR,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = 1_000L,
            source = HazardSource.SENSOR,
            reportCount = 2,
        )
        val duplicateEarly = onRouteEarly.copy(reportCount = 5)
        val onRouteLater = RoadHazard(
            id = "h_later",
            latitude = 13.0000,
            longitude = 80.0120,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.SEVERE,
            status = HazardStatus.SUSPECTED,
            detectedAtMillis = 2_000L,
            source = HazardSource.MANUAL,
            reportCount = 4,
        )
        val repairedOnRoute = RoadHazard(
            id = "h_repaired",
            latitude = 13.0000,
            longitude = 80.0080,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MODERATE,
            status = HazardStatus.REPAIRED,
            detectedAtMillis = 3_000L,
            source = HazardSource.MANUAL,
            reportCount = 3,
        )
        val offRouteFar = RoadHazard(
            id = "h_off_route",
            latitude = 13.0020, // ~222m north, outside 60m corridor
            longitude = 80.0090,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.SEVERE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = 4_000L,
            source = HazardSource.SENSOR,
            reportCount = 6,
        )

        val matched = HazardRouteMatcher.matchHazardsToRoute(
            route = route,
            hazards = listOf(onRouteLater, duplicateEarly, repairedOnRoute, offRouteFar, onRouteEarly),
            includeDemoHazards = true,
        )

        assertEquals(2, matched.size)
        assertEquals("h_early", matched[0].hazard.id)
        assertEquals("h_later", matched[1].hazard.id)
        assertTrue(matched[0].distanceAlongRouteMeters < matched[1].distanceAlongRouteMeters)
        assertTrue(matched[0].crossTrackErrorMeters <= HazardRouteMatcher.DEFAULT_ROUTE_CORRIDOR_METERS)
    }

    @Test
    fun matchHazardsToRoute_excludesDemoHazardsWhenFlagDisabled() {
        val route = buildStraightEastRoute()

        val demoHazard = RoadHazard(
            id = "demo_1",
            latitude = 13.0000,
            longitude = 80.0050,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MODERATE,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = 1_000L,
            source = HazardSource.DEMO,
            reportCount = 5,
        )
        val realHazard = RoadHazard(
            id = "real_1",
            latitude = 13.0000,
            longitude = 80.0100,
            type = HazardType.POTHOLE,
            severity = HazardSeverity.MINOR,
            status = HazardStatus.CONFIRMED,
            detectedAtMillis = 2_000L,
            source = HazardSource.MANUAL,
            reportCount = 2,
        )

        val matchedLive = HazardRouteMatcher.matchHazardsToRoute(
            route = route,
            hazards = listOf(demoHazard, realHazard),
            includeDemoHazards = false,
        )
        assertEquals(1, matchedLive.size)
        assertEquals("real_1", matchedLive[0].hazard.id)

        val matchedSim = HazardRouteMatcher.matchHazardsToRoute(
            route = route,
            hazards = listOf(demoHazard, realHazard),
            includeDemoHazards = true,
        )
        assertEquals(2, matchedSim.size)
    }
}
