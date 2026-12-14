package com.roadwatch.cockpit.routing

import com.roadwatch.cockpit.cloud.CoimbatoreSampleHazards
import com.roadwatch.cockpit.hazard.HazardSeverity
import com.roadwatch.cockpit.hazard.HazardSource
import com.roadwatch.cockpit.hazard.HazardStatus
import com.roadwatch.cockpit.hazard.HazardType
import com.roadwatch.cockpit.hazard.RoadHazard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRouteAnalyzerTest {

    @Test
    fun analyze_distinguishesMinPotholesMinDistanceAndAiBestRoutes() {
        // Route 1: Shortest distance (10.0 km) but 3 severe potholes along Avinashi corridor
        val routeShortHazardous = DrivingRoute(
            id = "route_short",
            index = 0,
            label = "Route 1",
            summaryTag = "Shortest",
            geometry = listOf(
                RoutePoint(11.0168, 76.9674),
                RoutePoint(11.0170, 76.9900),
                RoutePoint(11.0227, 77.0002),
                RoutePoint(11.0300, 77.0434),
            ),
            distanceMeters = 10_000.0,
            durationSeconds = 900.0,
            steps = emptyList(),
        )

        // Route 2: Balanced mid detour (10.7 km) with 1 minor pothole -> AI Best
        val routeBalancedAi = DrivingRoute(
            id = "route_balanced",
            index = 1,
            label = "Route 2",
            summaryTag = "Alternative",
            geometry = listOf(
                RoutePoint(11.0168, 76.9674),
                RoutePoint(11.0330, 76.9781),
                RoutePoint(11.0300, 77.0434),
            ),
            distanceMeters = 10_700.0,
            durationSeconds = 960.0,
            steps = emptyList(),
        )

        // Route 3: Huge 18.0 km detour with 0 potholes -> Min Potholes
        val routeLongZeroPotholes = DrivingRoute(
            id = "route_long_clean",
            index = 2,
            label = "Route 3",
            summaryTag = "Alternative",
            geometry = listOf(
                RoutePoint(11.0168, 76.9674),
                RoutePoint(11.0700, 77.0100),
                RoutePoint(11.0300, 77.0434),
            ),
            distanceMeters = 18_000.0,
            durationSeconds = 1600.0,
            steps = emptyList(),
        )

        val hazards = listOf(
            RoadHazard("s1", 11.0170, 76.9900, HazardType.POTHOLE, HazardSeverity.SEVERE, HazardStatus.CONFIRMED, 1L, HazardSource.SENSOR, 5),
            RoadHazard("s2", 11.0227, 77.0002, HazardType.POTHOLE, HazardSeverity.SEVERE, HazardStatus.CONFIRMED, 2L, HazardSource.SENSOR, 7),
            RoadHazard("s3", 11.0260, 77.0200, HazardType.POTHOLE, HazardSeverity.SEVERE, HazardStatus.CONFIRMED, 3L, HazardSource.SENSOR, 4),
            RoadHazard("m1", 11.0330, 76.9781, HazardType.POTHOLE, HazardSeverity.MINOR, HazardStatus.CONFIRMED, 4L, HazardSource.SENSOR, 2),
        )

        val summary = AiRouteAnalyzer.analyze(
            routes = listOf(routeShortHazardous, routeBalancedAi, routeLongZeroPotholes),
            hazards = hazards,
        )

        assertEquals(0, summary.minDistanceRouteIndex)
        assertEquals(2, summary.minPotholesRouteIndex)
        assertEquals(1, summary.aiRecommendedRouteIndex)
        assertTrue(summary.aiRecommendationHeadline.contains("Route 2"))
        assertTrue(
            summary.metricsByRouteId["route_short"]!!.assignedRoles.contains(RoutePossibilityRole.MIN_DISTANCE),
        )
        assertTrue(
            summary.metricsByRouteId["route_long_clean"]!!.assignedRoles.contains(RoutePossibilityRole.MIN_POTHOLES),
        )
        assertTrue(
            summary.metricsByRouteId["route_balanced"]!!.assignedRoles.contains(RoutePossibilityRole.AI_BEST),
        )
    }

    @Test
    fun coimbatoreSampleHazards_containsTenSensorHazardsInCoimbatoreRegion() {
        val sample = CoimbatoreSampleHazards.createDefaultHazards()
        assertEquals(10, sample.size)
        assertTrue(sample.all { it.latitude in 10.95..11.10 && it.longitude in 76.90..77.10 })
        assertTrue(sample.all { it.source == HazardSource.SENSOR })
    }
}
