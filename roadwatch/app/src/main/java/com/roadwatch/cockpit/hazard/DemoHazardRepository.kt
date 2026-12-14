package com.roadwatch.cockpit.hazard

import com.roadwatch.cockpit.navigation.RouteProgressTracker
import com.roadwatch.cockpit.routing.DrivingRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * In-memory demo implementation of [HazardRepository] for indoor testing.
 *
 * Supports:
 * - Standard sample DEMO DATA potholes at 20%, 50%, and 80% of cumulative route distance.
 * - Explicit simulation-only proximity test preset placing 3 hazards at ~300 m, ~650 m, and ~1000 m
 *   along a sufficiently long selected route (>= 1100 m).
 */
class DemoHazardRepository(
    private val clock: () -> Long = { System.currentTimeMillis() },
) : HazardRepository {

    private val _uiState = MutableStateFlow(HazardUiState())
    override val uiState: StateFlow<HazardUiState> = _uiState.asStateFlow()

    private var activeRoute: DrivingRoute? = null

    override fun setActiveRoute(route: DrivingRoute?) {
        activeRoute = route
        if (route == null) {
            _uiState.update { current ->
                val nonDemo = current.allHazards.filter { it.source != HazardSource.DEMO }
                current.copy(
                    allHazards = nonDemo,
                    routeMatchedHazards = emptyList(),
                    isDemoDataActive = false,
                    demoPreset = DemoHazardPreset.NONE,
                    demoRouteId = null,
                    selectedHazard = null,
                )
            }
            return
        }

        val currentState = _uiState.value
        if (currentState.isDemoDataActive) {
            val routeKey = buildRouteSignature(route)
            if (currentState.demoRouteId != routeKey) {
                when (currentState.demoPreset) {
                    DemoHazardPreset.SIMULATION_TEST_DISTANCES -> {
                        if (!loadSimulationProximityTestHazardsForRoute(route)) {
                            loadDemoHazardsForRoute(route)
                        }
                    }
                    DemoHazardPreset.ROUTE_PERCENTAGES,
                    DemoHazardPreset.NONE,
                    -> loadDemoHazardsForRoute(route)
                }
                return
            }
        }

        val matched = HazardRouteMatcher.matchHazardsToRoute(
            route = route,
            hazards = currentState.allHazards,
            includeDemoHazards = true,
        )
        _uiState.update { current ->
            val selectedStillValid = current.selectedHazard?.let { selected ->
                matched.any { it.hazard.id == selected.id }
            } == true
            current.copy(
                routeMatchedHazards = matched,
                selectedHazard = if (selectedStillValid) current.selectedHazard else null,
            )
        }
    }

    override fun loadDemoHazardsForRoute(route: DrivingRoute) {
        activeRoute = route
        val generated = generateSampleHazards(route = route, detectedAtMillis = clock())
        applyGeneratedDemoHazards(
            route = route,
            generated = generated,
            preset = DemoHazardPreset.ROUTE_PERCENTAGES,
        )
    }

    override fun loadSimulationProximityTestHazardsForRoute(route: DrivingRoute): Boolean {
        val polyline = route.geometry
        if (polyline.size < 2) return false

        val cumulativeDistances = RouteProgressTracker.computeCumulativeDistances(polyline)
        val totalDistance = cumulativeDistances.lastOrNull() ?: 0.0
        if (totalDistance < MIN_ROUTE_LENGTH_FOR_SIM_TEST_METERS) {
            return false
        }

        activeRoute = route
        val detectedAtMillis = clock()
        val routeKey = buildRouteSignature(route)
        val distanceSpecs = listOf(
            Quad(300.0, HazardSeverity.MINOR, HazardStatus.CONFIRMED, 3),
            Quad(650.0, HazardSeverity.MODERATE, HazardStatus.SUSPECTED, 2),
            Quad(1_000.0, HazardSeverity.SEVERE, HazardStatus.CONFIRMED, 7),
        )

        val generated = distanceSpecs.mapIndexed { idx, spec ->
            val point = RouteProgressTracker.interpolatePointAtDistance(
                polyline = polyline,
                cumulativeDistances = cumulativeDistances,
                targetDistanceMeters = spec.distanceMeters,
            )
            RoadHazard(
                id = "simtest_${routeKey}_${spec.distanceMeters.toInt()}_$idx",
                latitude = point.latitude,
                longitude = point.longitude,
                type = HazardType.POTHOLE,
                severity = spec.severity,
                status = spec.status,
                detectedAtMillis = detectedAtMillis - ((2 - idx) * 10 * 60_000L),
                source = HazardSource.DEMO,
                reportCount = spec.reportCount,
            )
        }

        applyGeneratedDemoHazards(
            route = route,
            generated = generated,
            preset = DemoHazardPreset.SIMULATION_TEST_DISTANCES,
        )
        return true
    }

    private fun applyGeneratedDemoHazards(
        route: DrivingRoute,
        generated: List<RoadHazard>,
        preset: DemoHazardPreset,
    ) {
        val routeKey = buildRouteSignature(route)
        _uiState.update { current ->
            val nonDemo = current.allHazards.filter { it.source != HazardSource.DEMO }
            val combined = (nonDemo + generated).distinctBy { it.id }
            val matched = HazardRouteMatcher.matchHazardsToRoute(
                route = route,
                hazards = combined,
                includeDemoHazards = true,
            )
            current.copy(
                allHazards = combined,
                routeMatchedHazards = matched,
                isDemoDataActive = generated.isNotEmpty(),
                demoPreset = if (generated.isNotEmpty()) preset else DemoHazardPreset.NONE,
                demoRouteId = if (generated.isNotEmpty()) routeKey else null,
                selectedHazard = null,
            )
        }
    }

    override fun clearDemoHazards() {
        _uiState.update { current ->
            val remaining = current.allHazards.filter { it.source != HazardSource.DEMO }
            val matched = HazardRouteMatcher.matchHazardsToRoute(
                route = activeRoute,
                hazards = remaining,
                includeDemoHazards = false,
            )
            val selectedStillValid = current.selectedHazard?.let { selected ->
                selected.source != HazardSource.DEMO && matched.any { it.hazard.id == selected.id }
            } == true
            current.copy(
                allHazards = remaining,
                routeMatchedHazards = matched,
                isDemoDataActive = false,
                demoPreset = DemoHazardPreset.NONE,
                demoRouteId = null,
                selectedHazard = if (selectedStillValid) current.selectedHazard else null,
            )
        }
    }

    override fun selectHazard(hazard: RoadHazard?) {
        _uiState.update { it.copy(selectedHazard = hazard) }
    }

    override fun selectHazardById(hazardId: String) {
        val match = _uiState.value.routeMatchedHazards
            .firstOrNull { it.hazard.id == hazardId }
            ?.hazard
            ?: _uiState.value.allHazards.firstOrNull { it.id == hazardId }
        _uiState.update { it.copy(selectedHazard = match) }
    }

    override fun hazardsForNavigationMode(isSimulated: Boolean): List<RoadHazard> {
        val matched = _uiState.value.activeHazardList
        return if (isSimulated) {
            matched
        } else {
            // Never automatically show fictional DEMO hazards during real-world live GPS navigation
            matched.filter { it.source != HazardSource.DEMO }
        }
    }

    override fun release() {
        activeRoute = null
    }

    internal fun generateSampleHazards(
        route: DrivingRoute,
        detectedAtMillis: Long,
    ): List<RoadHazard> {
        val polyline = route.geometry
        if (polyline.size < 2) return emptyList()

        val cumulativeDistances = RouteProgressTracker.computeCumulativeDistances(polyline)
        val totalDistance = cumulativeDistances.lastOrNull() ?: 0.0
        if (totalDistance <= 0.0) return emptyList()

        val routeKey = buildRouteSignature(route)
        val specs = listOf(
            Triple(0.20, HazardSeverity.MINOR, Pair(HazardStatus.CONFIRMED, 3)),
            Triple(0.50, HazardSeverity.MODERATE, Pair(HazardStatus.CONFIRMED, 5)),
            Triple(0.80, HazardSeverity.SEVERE, Pair(HazardStatus.SUSPECTED, 8)),
        )

        return specs.mapIndexed { idx, (fraction, severity, statusAndReports) ->
            val targetDistance = totalDistance * fraction
            val point = RouteProgressTracker.interpolatePointAtDistance(
                polyline = polyline,
                cumulativeDistances = cumulativeDistances,
                targetDistanceMeters = targetDistance,
            )
            RoadHazard(
                id = "demo_${routeKey}_${severity.name.lowercase(Locale.US)}_$idx",
                latitude = point.latitude,
                longitude = point.longitude,
                type = HazardType.POTHOLE,
                severity = severity,
                status = statusAndReports.first,
                detectedAtMillis = detectedAtMillis - ((2 - idx) * 15 * 60_000L),
                source = HazardSource.DEMO,
                reportCount = statusAndReports.second,
            )
        }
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

    private data class Quad(
        val distanceMeters: Double,
        val severity: HazardSeverity,
        val status: HazardStatus,
        val reportCount: Int,
    )

    companion object {
        const val MIN_ROUTE_LENGTH_FOR_SIM_TEST_METERS = 1_100.0
    }
}
