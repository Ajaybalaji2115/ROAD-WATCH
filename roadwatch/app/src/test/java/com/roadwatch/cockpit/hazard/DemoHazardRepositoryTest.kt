package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.navigation.RouteProgressTracker
import com.roadwatch.cockpit.routing.DrivingRoute
import com.roadwatch.cockpit.routing.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoHazardRepositoryTest {

    private fun buildLShapedRoute(id: String, eastOffset: Double = 0.0092): DrivingRoute {
        val p0 = RoutePoint(13.0000, 80.0000)
        val p1 = RoutePoint(13.0090, 80.0000)
        val p2 = RoutePoint(13.0090, 80.0000 + eastOffset)
        val total = RouteProgressTracker.haversineMeters(p0, p1) +
            RouteProgressTracker.haversineMeters(p1, p2)
        return DrivingRoute(
            id = id,
            index = 0,
            label = "Route $id",
            summaryTag = "Fastest",
            geometry = listOf(p0, p1, p2),
            distanceMeters = total,
            durationSeconds = 220.0,
            steps = emptyList(),
        )
    }

    @Test
    fun loadDemoHazardsForRoute_placesThreeSeveritiesAlongCumulativeRouteDistance() {
        val repo = DemoHazardRepository(clock = { 1_700_000_000_000L })
        val route = buildLShapedRoute("route_a")
        val cumulative = RouteProgressTracker.computeCumulativeDistances(route.geometry)
        val totalLength = cumulative.last()

        repo.loadDemoHazardsForRoute(route)

        val state = repo.uiState.value
        assertTrue(state.isDemoDataActive)
        assertEquals(3, state.matchedCount)

        val matched = state.routeMatchedHazards
        assertEquals(HazardSeverity.MINOR, matched[0].hazard.severity)
        assertEquals(HazardSeverity.MODERATE, matched[1].hazard.severity)
        assertEquals(HazardSeverity.SEVERE, matched[2].hazard.severity)

        assertTrue(matched.all { it.hazard.source == HazardSource.DEMO })
        assertEquals(totalLength * 0.20, matched[0].distanceAlongRouteMeters, 20.0)
        assertEquals(totalLength * 0.50, matched[1].distanceAlongRouteMeters, 20.0)
        assertEquals(totalLength * 0.80, matched[2].distanceAlongRouteMeters, 20.0)
    }

    @Test
    fun setActiveRoute_regeneratesDemoHazardsWhenSwitchingRoutesAndExcludesFromLiveNav() {
        val repo = DemoHazardRepository(clock = { 1_700_000_000_000L })
        val routeA = buildLShapedRoute("route_a", eastOffset = 0.0092)
        val routeB = buildLShapedRoute("route_b", eastOffset = 0.0184)

        repo.loadDemoHazardsForRoute(routeA)
        val firstHazardIds = repo.uiState.value.activeHazardList.map { it.id }
        assertEquals(3, firstHazardIds.size)

        // Switching alternative route updates demo hazard coordinates & count for the new route
        repo.setActiveRoute(routeB)
        val secondHazardIds = repo.uiState.value.activeHazardList.map { it.id }
        assertEquals(3, secondHazardIds.size)
        assertNotEquals(firstHazardIds, secondHazardIds)

        // Demo hazards must appear in simulated navigation, never in live GPS navigation
        assertEquals(3, repo.hazardsForNavigationMode(isSimulated = true).size)
        assertEquals(0, repo.hazardsForNavigationMode(isSimulated = false).size)

        repo.clearDemoHazards()
        assertFalse(repo.uiState.value.isDemoDataActive)
        assertEquals(0, repo.uiState.value.matchedCount)
    }

    @Test
    fun loadSimulationProximityTestHazards_placesAt300_650_1000MetersWhenRouteLongEnough() {
        val repo = DemoHazardRepository(clock = { 1_700_000_000_000L })
        val shortRoute = buildLShapedRoute("short", eastOffset = 0.0005) // ~1050m < 1100m
        assertFalse(repo.loadSimulationProximityTestHazardsForRoute(shortRoute))

        val longRoute = buildLShapedRoute("long", eastOffset = 0.0092) // ~2000m >= 1100m
        assertTrue(repo.loadSimulationProximityTestHazardsForRoute(longRoute))

        val state = repo.uiState.value
        assertEquals(DemoHazardPreset.SIMULATION_TEST_DISTANCES, state.demoPreset)
        assertEquals(3, state.matchedCount)
        assertEquals(300.0, state.routeMatchedHazards[0].distanceAlongRouteMeters, 15.0)
        assertEquals(650.0, state.routeMatchedHazards[1].distanceAlongRouteMeters, 15.0)
        assertEquals(1_000.0, state.routeMatchedHazards[2].distanceAlongRouteMeters, 15.0)
        assertEquals(HazardStatus.CONFIRMED, state.routeMatchedHazards[0].hazard.status)
        assertEquals(HazardStatus.SUSPECTED, state.routeMatchedHazards[1].hazard.status)
        assertEquals(HazardStatus.CONFIRMED, state.routeMatchedHazards[2].hazard.status)
    }
}
